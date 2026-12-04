package ru.colpak.share;
import android.app.Activity;
import android.content.*;
import android.content.pm.PackageManager;
import android.os.*;
import rikka.shizuku.Shizuku;

final class ShizukuNetwork {
    private final Activity activity;
    private final android.widget.TextView status;
    private IBinder remote;
    private boolean bound,closed;
    private final Shizuku.UserServiceArgs args;
    private final ServiceConnection connection=new ServiceConnection(){
        public void onServiceConnected(ComponentName name,IBinder binder){remote=binder;refresh();}
        public void onServiceDisconnected(ComponentName name){remote=null;bound=false;refresh();}
    };
    private final Shizuku.OnRequestPermissionResultListener permission=(request,result)->{if(request==7301){if(result==PackageManager.PERMISSION_GRANTED)connect();else refresh();}};
    private final Shizuku.OnBinderReceivedListener received=()->refresh();
    private final Shizuku.OnBinderDeadListener dead=()->{remote=null;bound=false;refresh();};
    ShizukuNetwork(Activity a,android.widget.TextView s){
        activity=a;status=s;args=new Shizuku.UserServiceArgs(new ComponentName(a,ShizukuNetworkService.class)).daemon(false).processNameSuffix("shizuku_network").version(22);
        Shizuku.addRequestPermissionResultListener(permission);Shizuku.addBinderReceivedListenerSticky(received);Shizuku.addBinderDeadListener(dead);refresh();
    }
    void refresh(){activity.runOnUiThread(()->{if(closed)return;try{status.setText(!Shizuku.pingBinder()?"Shizuku не запущен":Shizuku.checkSelfPermission()!=PackageManager.PERMISSION_GRANTED?"Требуется разрешение Shizuku":remote!=null?"Shizuku подключён · UID "+Shizuku.getUid():"Разрешение есть · нажмите Подключить");}catch(Exception e){status.setText("Shizuku недоступен");}});}
    void connect(){try{
        if(!Shizuku.pingBinder()){status.setText("Запустите Shizuku");return;}
        if(Shizuku.checkSelfPermission()!=PackageManager.PERMISSION_GRANTED){Shizuku.requestPermission(7301);return;}
        if(!bound){bound=true;Shizuku.bindUserService(args,connection);}else refresh();
    }catch(Exception e){bound=false;status.setText("Ошибка Shizuku: "+e.getMessage());}}
    void call(int code){IBinder binder=remote;if(binder==null){connect();return;}status.setText("Выполняется…");
        new Thread(()->{String result;Parcel input=Parcel.obtain(),output=Parcel.obtain();try{input.writeInterfaceToken(ShizukuNetworkService.DESCRIPTOR);if(!binder.transact(code,input,output,0))throw new RemoteException("Нет ответа");output.readException();result=output.readString();}catch(Exception e){result="Ошибка: "+e.getMessage();}finally{input.recycle();output.recycle();}
        final String message=result;activity.runOnUiThread(()->{if(!closed)status.setText(message);});},"shizuku-network-call").start();}
    void close(){closed=true;Shizuku.removeRequestPermissionResultListener(permission);Shizuku.removeBinderReceivedListener(received);Shizuku.removeBinderDeadListener(dead);if(bound)try{Shizuku.unbindUserService(args,connection,true);}catch(Exception ignored){}remote=null;bound=false;}
}
