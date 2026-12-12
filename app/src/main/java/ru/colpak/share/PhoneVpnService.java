package ru.colpak.share;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.*;
import android.os.*;
import android.system.*;
import java.io.*;
import java.lang.Process;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

public class PhoneVpnService extends VpnService {
    static volatile boolean handlesDns;
    public static volatile boolean running=false,starting=false;
    public static volatile long connectedSince=0;
    public static volatile String status="VPN на телефоне выключен";
    private final Handler main=new Handler(Looper.getMainLooper());
    public static volatile boolean stopping=false;
    private static volatile PhoneVpnService owner;
    private final VpnRunState lifecycle=new VpnRunState();
    private Session session;
    private boolean destroyed=false;
    private long restoreDeadline;
    private final Runnable restore=this::restoreWhenProxyReady;
    private static final class Session {
        final long id;
        volatile boolean cancelled;
        Process engine;
        ParcelFileDescriptor tunnel;
        Session(long id){this.id=id;}
        synchronized void interrupt(){
            try{if(tunnel!=null)tunnel.close();}catch(IOException ignored){}tunnel=null;
            if(engine!=null)engine.destroyForcibly();
        }
    }
    private final Runnable monitor=new Runnable(){public void run(){if(destroyed || session==null || session.cancelled)return;if(!ProxyService.running){requestStop("VPN остановлен: основной прокси выключен");return;}main.postDelayed(this,500);}};
    public static void stop(Context context){
        PhoneVpnService service=owner;
        if(service!=null)service.main.post(()->service.requestStop("VPN на телефоне выключен"));
    }
    private void requestStop(String reason){
        if(destroyed)return;
        RootShare.stop();
        main.removeCallbacks(restore);
        status=reason;ProxyService.diagnostic("Остановка VPN телефона: "+reason);
        Session current=session;
        if(current==null){starting=false;stopSelf();return;}
        lifecycle.stop();current.cancelled=true;running=false;connectedSince=0;starting=false;stopping=true;
        main.removeCallbacks(monitor);
        // Closing the TUN drops Android's routes promptly. Never wait for native I/O on main.
        new Thread(current::interrupt,"phone-vpn-cancel").start();
    }
    private static IpPrefix prefix(String cidr)throws Exception{String[] parts=cidr.split("/");return new IpPrefix(java.net.InetAddress.getByName(parts[0]),Integer.parseInt(parts[1]));}
    private Notification notification(){
        PendingIntent open=PendingIntent.getActivity(this,30,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,31,new Intent(this,PhoneVpnService.class).setAction("stop"),PendingIntent.FLAG_IMMUTABLE);
        return new Notification.Builder(this,"phone-vpn").setSmallIcon(R.drawable.ic_app).setContentTitle("Колпак · VPN на телефоне").setContentText(status).setOngoing(true).setContentIntent(open)
            .addAction(new Notification.Action.Builder(null,"Выключить VPN",stop).build()).build();
    }
    @Override public void onCreate(){super.onCreate();owner=this;getSystemService(NotificationManager.class).createNotificationChannel(new NotificationChannel("phone-vpn","VPN на этом телефоне",NotificationManager.IMPORTANCE_LOW));}
    @Override public int onStartCommand(Intent intent,int flags,int startId){
        if(Build.VERSION.SDK_INT>=34)startForeground(2,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);else startForeground(2,notification());
        if(intent!=null && "stop".equals(intent.getAction())){requestStop("VPN на телефоне выключен");return START_NOT_STICKY;}
        SharedPreferences preferences=getSharedPreferences("share",MODE_PRIVATE);
        boolean keepRunning=preferences.getBoolean(ProxyService.KEEP_RUNNING,false);
        int restartMode=keepRunning?START_STICKY:START_NOT_STICKY;
        if(session!=null || starting)return stopping?START_NOT_STICKY:restartMode;
        if(intent!=null && ProxyService.REFRESH_BACKGROUND.equals(intent.getAction())){
            stopSelf();
            return START_NOT_STICKY;
        }
        if(intent==null){
            if(!keepRunning || !preferences.getBoolean(ProxyService.RESUME_PROXY,false)){
                stopSelf();
                return START_NOT_STICKY;
            }
            starting=true;
            status="Ожидание прокси для восстановления VPN…";
            restoreDeadline=SystemClock.elapsedRealtime()+90_000;
            restoreWhenProxyReady();
            return restartMode;
        }
        if(!ProxyService.running){status="Сначала запустите основной прокси";stopSelf();return START_NOT_STICKY;}
        beginTunnel();
        return restartMode;
    }
    private void restoreWhenProxyReady(){
        if(destroyed)return;
        SharedPreferences preferences=getSharedPreferences("share",MODE_PRIVATE);
        if(!preferences.getBoolean(ProxyService.KEEP_RUNNING,false)
            || !preferences.getBoolean(ProxyService.RESUME_PROXY,false)
            || VpnService.prepare(this)!=null || SystemClock.elapsedRealtime()>=restoreDeadline){
            requestStop("Восстановление VPN отменено или прокси недоступен");
            return;
        }
        if(ProxyService.running)beginTunnel();
        else main.postDelayed(restore,500);
    }
    private void beginTunnel(){
        Session current=new Session(lifecycle.start());
        session=current;
        stopping=false;
        starting=true;
        running=false;
        status="Запуск VPN через общий SOCKS5…";
        main.post(monitor);
        new Thread(()->startTunnel(current),"phone-vpn-run").start();
    }
    private void startTunnel(Session current){
        LocalServerSocket listener=null;LocalSocket socket=null;Process child=null;
        String failure=null;
        String configName="phone-vpn-"+UUID.randomUUID()+".json";
        try {
            if(current.cancelled)return;
            int port=ProxyService.activePort;boolean authenticate=ProxyService.activeAuth;String user=ProxyService.activeUser,password=ProxyService.activePassword;
            SharedPreferences preferences=getSharedPreferences("share",MODE_PRIVATE);
            boolean compatible=preferences.getBoolean("vpn_compatible",true);
            boolean allowUdp443=preferences.getBoolean("vpn_udp443",!compatible);
            ProxyService.diagnostic("VPN телефона: "+(compatible?"IPv4, DNS-over-HTTPS через VPN, MTU "+PhoneVpnConfig.tunMtu(compatible,Edition.ROOT):"IPv4/IPv6, MTU 1500")
                +" · UDP/443 "+(allowUdp443?"разрешён":"отклоняется"));
            java.util.List<String> domains=java.util.Collections.emptyList();
            if(!ProxyService.activeHapp && (Edition.ROOT ? preferences.getBoolean("root_direct_ru",true) : preferences.getBoolean(PacServer.BYPASS_RU,false))){
                String list=PacServer.normalizeDomains("ru,su,xn--p1ai,"+preferences.getString(PacServer.BYPASS_CUSTOM,""));
                domains=java.util.Arrays.asList(list.split(","));
                ProxyService.diagnostic("Root: прямые домены для клиентов: "+list);
            }
            boolean splitDns=compatible || !domains.isEmpty();
            Builder builder=new Builder().setSession("Колпак VPN + раздача").setMtu(PhoneVpnConfig.tunMtu(compatible,Edition.ROOT)).setBlocking(false)
                .addAddress("172.19.0.2",30).addAddress("fdfe:dcba:9876::2",126).addDnsServer(splitDns ? PhoneVpnConfig.TUN_DNS : "9.9.9.9");
            if(splitDns)builder.addRoute(PhoneVpnConfig.TUN_DNS,32);
            boolean only=preferences.getBoolean("vpn_apps_only",false);
            if(!only)builder.addDisallowedApplication(getPackageName());
            int applied=0;
            for(String pkg:preferences.getStringSet("vpn_app_exclusions",java.util.Collections.emptySet())){
                if(pkg.equals(getPackageName()))continue;
                try{
                    if(only)builder.addAllowedApplication(pkg);else builder.addDisallowedApplication(pkg);
                    applied++;ProxyService.diagnostic((only?"Приложение через VPN: ":"Приложение вне VPN: ")+pkg);
                }catch(android.content.pm.PackageManager.NameNotFoundException e){ProxyService.diagnostic("Приложение не найдено: "+pkg);}
            }
            if(only && applied==0)throw new IOException("Выберите хотя бы одно установленное приложение для режима «Только выбранные через VPN»");
            if(Build.VERSION.SDK_INT>=33){
                builder.addRoute("0.0.0.0",0);for(String cidr:PhoneVpnConfig.LAN4)builder.excludeRoute(prefix(cidr));
                builder.addRoute("::",0);for(String cidr:PhoneVpnConfig.LAN6)builder.excludeRoute(prefix(cidr));
            }else{
                for(String cidr:PhoneVpnConfig.publicIpv4Routes()){String[] parts=cidr.split("/");builder.addRoute(parts[0],Integer.parseInt(parts[1]));}builder.addRoute("::",0);
            }
            builder.setConfigureIntent(PendingIntent.getActivity(this,32,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE));
            ParcelFileDescriptor device=builder.establish();if(device==null)throw new IOException("Android не разрешил создание VPN-интерфейса");
            synchronized(current){current.tunnel=device;}
            if(current.cancelled)return;
            String name="colpak.vpn."+UUID.randomUUID();listener=new LocalServerSocket(name);
            java.util.List<String> systemDns=new java.util.ArrayList<>();
            ConnectivityManager connectivity=getSystemService(ConnectivityManager.class);
            Network underlying=null;
            for(Network network:connectivity.getAllNetworks()){
                NetworkCapabilities caps=connectivity.getNetworkCapabilities(network);
                if(caps==null || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) || !caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN))continue;
                LinkProperties properties=connectivity.getLinkProperties(network);
                if(properties==null)continue;
                for(java.net.InetAddress address:properties.getDnsServers()){
                    if(address instanceof java.net.Inet4Address)systemDns.add(address.getHostAddress());
                }
                if(!systemDns.isEmpty()){underlying=network;break;}
            }
            if(underlying!=null)setUnderlyingNetworks(new Network[]{underlying});
            ProxyService.diagnostic("DNS исключений: "+systemDns);
            org.json.JSONObject routingConfig=PhoneVpnConfig.build(port,authenticate,user,password,compatible,allowUdp443,domains,systemDns,Edition.ROOT);
            AdBlock.apply(this,preferences,routingConfig,false);
            String config=routingConfig.toString();
            try(FileOutputStream output=openFileOutput(configName,MODE_PRIVATE)){output.write(config.getBytes(StandardCharsets.UTF_8));}
            File binary=new File(getApplicationInfo().nativeLibraryDir,"libsingbox.so");
            ProcessBuilder processBuilder=new ProcessBuilder(binary.getAbsolutePath(),"run","-c",new File(getFilesDir(),configName).getAbsolutePath()).directory(getFilesDir()).redirectErrorStream(true);
            processBuilder.environment().put("COLPAK_PROXY_ONLY","1");processBuilder.environment().put("COLPAK_TUN_FD_SOCKET",name);
            if(current.cancelled)return;
            synchronized(current){if(current.cancelled)return;child=processBuilder.start();current.engine=child;}
            final Process loggedChild=child;
            Thread logger=new Thread(()->{
                try(BufferedReader reader=new BufferedReader(new InputStreamReader(loggedChild.getInputStream()))){String line;while((line=reader.readLine())!=null)ProxyService.diagnostic("VPN телефона: "+line.replaceAll("\\u001B\\[[;\\d]*m",""));}catch(IOException ignored){}
            },"phone-vpn-log");logger.setDaemon(true);logger.start();
            StructPollfd poll=new StructPollfd();poll.fd=listener.getFileDescriptor();poll.events=(short)OsConstants.POLLIN;
            long deadline=SystemClock.elapsedRealtime()+12000;
            while(!current.cancelled){
                if(Os.poll(new StructPollfd[]{poll},200)>0 && (poll.revents&OsConstants.POLLIN)!=0)break;
                if(!child.isAlive())throw new IOException("VPN-ядро завершилось при запуске");
                if(SystemClock.elapsedRealtime()>=deadline)throw new IOException("VPN-ядро не подключилось к интерфейсу за 12 секунд");
            }
            if(current.cancelled)return;
            socket=listener.accept();socket.setSoTimeout(500);
            if(socket.getPeerCredentials().getUid()!=android.os.Process.myUid())throw new IOException("Неверный UID процесса VPN");
            socket.setFileDescriptorsForSend(new FileDescriptor[]{device.getFileDescriptor()});socket.getOutputStream().write('T');socket.getOutputStream().flush();
            deadline=SystemClock.elapsedRealtime()+12000;
            while(!current.cancelled){
                try{if(socket.getInputStream().read()!='R')throw new IOException("VPN-ядро не подтвердило готовность");break;}
                catch(java.net.SocketTimeoutException e){if(SystemClock.elapsedRealtime()>=deadline)throw new IOException("Истекло ожидание готовности VPN-ядра");}
            }
            if(current.cancelled)return;
            socket.close();socket=null;listener.close();listener=null;
            if(!child.isAlive() || !ProxyService.running)throw new IOException("Основной прокси или VPN-ядро остановились");
            final int activePort=port;
            main.post(()->{
                if(destroyed || session!=current || !lifecycle.ready(current.id))return;
                handlesDns=splitDns;starting=false;connectedSince=SystemClock.elapsedRealtime();running=true;status="VPN включён → SOCKS5 "+activePort+" → "+ProxyService.activeProfile;
                if(Edition.ROOT)RootShare.start();
                ProxyService.diagnostic(status+". Общий порт продолжает обслуживать локальную сеть.");
                getSystemService(NotificationManager.class).notify(2,notification());
            });
            int code=child.waitFor();
            if(!current.cancelled)failure="VPN-ядро завершилось, код "+code+". Откройте журнал";
        }catch(Exception e){if(!current.cancelled)failure="Ошибка VPN: "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());}
        finally{
            current.interrupt();
            try{if(socket!=null)socket.close();}catch(IOException ignored){}
            try{if(listener!=null)listener.close();}catch(IOException ignored){}
            if(child!=null)try{child.waitFor();}catch(InterruptedException e){Thread.currentThread().interrupt();}
            new File(getFilesDir(),configName).delete();
            final String result=failure;
            main.post(()->{
                if(destroyed || session!=current || !lifecycle.finished(current.id))return;
                if(Edition.ROOT && !current.cancelled)RootShare.stop();
                session=null;running=false;connectedSince=0;starting=false;stopping=false;
                if(result!=null){status=result;ProxyService.diagnostic(result);}
                stopSelf();
            });
        }
    }
    @Override public void onRevoke(){requestStop("VPN отключён системой или другим VPN-приложением");}
    @Override public void onDestroy(){
        ProxyService.diagnostic("Android завершает службу VPN телефона; отменён="+(session!=null && session.cancelled));
        RootShare.stop();destroyed=true;main.removeCallbacksAndMessages(null);
        Session current=session;
        if(current!=null){lifecycle.stop();current.cancelled=true;new Thread(current::interrupt,"phone-vpn-destroy").start();}
        if(owner==this){owner=null;running=false;connectedSince=0;starting=false;stopping=false;if(Edition.ROOT&&!ProxyService.mtgRunning&&!ProxyService.mtgStarting&&!ProxyService.hotspotOn&&!ProxyService.hotspotPending&&(ProxyService.running||ProxyService.starting)){try{startForegroundService(new Intent(this,ProxyService.class).setAction(ProxyService.STOP));}catch(RuntimeException e){ProxyService.diagnostic("Не удалось остановить внутренний прокси: "+e.getMessage());}}}
        stopForeground(STOP_FOREGROUND_REMOVE);super.onDestroy();
    }
}
