package ru.colpak.share;

import android.content.Context;
import android.os.*;
import java.io.*;
import java.lang.reflect.*;
import java.util.concurrent.*;

public final class ShizukuNetworkService extends Binder {
    static final String DESCRIPTOR="ru.colpak.share.ShizukuNetwork";
    private final Context context;
    public ShizukuNetworkService(Context context){this.context=context;}
    @Override protected boolean onTransact(int code,Parcel data,Parcel reply,int flags)throws RemoteException {
        if(code==1598968902){reply.writeString(DESCRIPTOR);return true;}
        if(code==16777115){System.exit(0);return true;}
        if(code<1 || code>3)return super.onTransact(code,data,reply,flags);
        data.enforceInterface(DESCRIPTOR);
        if(Binder.getCallingUid()!=context.getApplicationInfo().uid)throw new SecurityException("Unexpected caller");
        String result;
        final long identity=Binder.clearCallingIdentity();
        try{
            if(code==1)result=diagnose();
            else result=tether(code==2);
        }catch(Throwable e){Throwable cause=e instanceof InvocationTargetException && e.getCause()!=null?e.getCause():e;result="Ошибка: "+cause.getClass().getSimpleName()+": "+cause.getMessage();}
        finally{Binder.restoreCallingIdentity(identity);}
        reply.writeNoException();reply.writeString(result);return true;
    }
    private String diagnose()throws Exception{
        StringBuilder out=new StringBuilder("UID: "+android.os.Process.myUid()+"\n");
        java.util.Enumeration<java.net.NetworkInterface> interfaces=java.net.NetworkInterface.getNetworkInterfaces();
        while(interfaces!=null && interfaces.hasMoreElements()){
            java.net.NetworkInterface n=interfaces.nextElement();
            if(!n.isUp() || !n.getName().matches("(ap_br_.*|softap.*|wlan.*)"))continue;
            for(java.net.InetAddress a:java.util.Collections.list(n.getInetAddresses()))if(a instanceof java.net.Inet4Address && a.isSiteLocalAddress())out.append(n.getName()).append(": ").append(a.getHostAddress()).append('\n');
        }
        return out.toString();
    }
    private String tether(boolean start)throws Exception{
        final int uid=android.os.Process.myUid();
        if(uid!=2000)throw new SecurityException("Ожидается Shizuku shell UID 2000");
        final String pkg="com.android.shell";
        if(context.getPackageManager().getApplicationInfo(pkg,0).uid!=uid)throw new SecurityException("Несовпадение UID shell");
        Context shell=new android.content.ContextWrapper(context.createPackageContext(pkg,0)){
            @Override public String getPackageName(){return pkg;}
            public String getOpPackageName(){return pkg;}
            @Override public String getAttributionTag(){return null;}
        };
        Class<?> type=Class.forName("android.net.TetheringManager");
        java.lang.reflect.Method service=Class.forName("android.os.ServiceManager").getMethod("getService",String.class);
        java.util.function.Supplier<IBinder> connector=()->{try{return (IBinder)service.invoke(null,"tethering");}catch(Exception e){throw new IllegalStateException(e);}};
        Object manager=type.getConstructor(Context.class,java.util.function.Supplier.class).newInstance(shell,connector);
        android.util.Log.i("ColpakShizuku","Tethering context: "+shell.getPackageName()+" UID="+uid);
        if(!start){type.getMethod("stopTethering",int.class).invoke(manager,0);return "Запрос остановки отправлен Android";}
        Class<?> request=Class.forName("android.net.TetheringManager$TetheringRequest");
        Class<?> builder=Class.forName("android.net.TetheringManager$TetheringRequest$Builder");
        Object req=builder.getMethod("build").invoke(builder.getConstructor(int.class).newInstance(0));
        Class<?> callback=Class.forName("android.net.TetheringManager$StartTetheringCallback");
        CountDownLatch latch=new CountDownLatch(1);
        String[] status={"Android не подтвердил запуск"};
        Object cb=Proxy.newProxyInstance(callback.getClassLoader(),new Class<?>[]{callback},(p,m,args)->{
            if(m.getName().equals("onTetheringStarted")){status[0]="Системная раздача запущена";latch.countDown();}
            else if(m.getName().equals("onTetheringFailed")){status[0]=Integer.valueOf(18).equals(args[0])?"Повторный запрос: раздача уже запрошена":"Android отклонил запуск: "+args[0]+(Integer.valueOf(14).equals(args[0])?" (нет разрешения на управление раздачей)":"");latch.countDown();}
            else if(m.getName().equals("hashCode"))return System.identityHashCode(p);
            else if(m.getName().equals("equals"))return p==args[0];
            else if(m.getName().equals("toString"))return "Colpak tether callback";
            return null;
        });
        Executor executor=Runnable::run;
        type.getMethod("startTethering",request,Executor.class,callback).invoke(manager,req,executor,cb);
        latch.await(8,TimeUnit.SECONDS);return status[0];
    }
}
