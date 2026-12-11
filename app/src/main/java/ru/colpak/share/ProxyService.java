package ru.colpak.share;

import android.app.*;
import android.content.*;
import android.content.pm.ServiceInfo;
import android.net.wifi.WifiManager;
import android.os.*;
import org.json.*;
import java.io.*;
import java.lang.Process;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

public class ProxyService extends Service {
    public static final String START="start", STOP="stop", HOTSPOT="hotspot", HOTSPOT_OFF="hotspot_off", ALL_OFF="all_off";
    static final String REFRESH_BACKGROUND="refresh_background";
    static final String KEEP_RUNNING="keep_running";
    static final String RESUME_PROXY="resume_proxy";
    private static final String RESUME_HOTSPOT="resume_hotspot";
    public static final String MT_START="mt_start", MT_STOP="mt_stop";
    public static volatile boolean mtgRunning=false, mtgStarting=false;
    public static volatile int mtgPort=0;
    public static volatile String mtgStatus="MTProto выключен", mtgSecret="";
    public static volatile boolean running=false, starting=false, hotspotOn=false, hotspotPending=false;
    public static volatile String status="Прокси выключен", hotspotInfo="Wi-Fi-раздача выключена", error="";
    public static volatile int activePort=0;
    public static volatile String activeUser="", activePassword="", activeProfile="";
    public static volatile boolean activeAuth=true;
    public static volatile String activeEngine="ещё не выбрано";
    private static final LogJournal journal=new LogJournal();
    private final ExecutorService worker=Executors.newSingleThreadExecutor();
    private final Handler main=new Handler(Looper.getMainLooper());
    private volatile Process core;
    private volatile PacServer pac;
    private final ScheduledExecutorService ddnsWorker=Executors.newSingleThreadScheduledExecutor();
    public static volatile String ddnsStatus="DDNS выключен", ddnsReadyDomain="";
    private String ddnsLast="";
    private long ddnsLastTime;
    private void syncDdns(){
        try{
            SharedPreferences p=getSharedPreferences("share",MODE_PRIVATE);
            if(!running || pacPort!=10810 || !p.getBoolean(CloudflareDdns.ENABLED,false)){
                ddnsReadyDomain="";{PacServer current=pac;if(current!=null)current.domain="";}ddnsLast="";ddnsStatus=p.getBoolean(CloudflareDdns.ENABLED,false)?"Ожидание прокси и порта PAC 10810":"DDNS выключен";return;
            }
            String domain=p.getString(CloudflareDdns.DOMAIN,""),zone=p.getString(CloudflareDdns.ZONE,""),token=p.getString(CloudflareDdns.TOKEN,"");
            String ip=CloudflareDdns.addressFor(p.getString(CloudflareDdns.IFACE,""));
            if(ip.isEmpty()){ddnsReadyDomain="";ddnsLast="";ddnsStatus="Ожидание выбранного сетевого интерфейса";return;}
            String key=domain+"|"+zone+"|"+ip+"|"+token.hashCode();
            if(key.equals(ddnsLast) && SystemClock.elapsedRealtime()-ddnsLastTime<300000 && domain.equals(ddnsReadyDomain))return;
            ddnsReadyDomain="";ddnsStatus="Обновление DNS…";
            CloudflareDdns.update(zone,token,domain,ip);
            if(destroyed || !running || !p.getBoolean(CloudflareDdns.ENABLED,false) || !domain.equals(p.getString(CloudflareDdns.DOMAIN,"")) || !token.equals(p.getString(CloudflareDdns.TOKEN,"")) || !zone.equals(p.getString(CloudflareDdns.ZONE,"")))return;
            ddnsLast=key;ddnsLastTime=SystemClock.elapsedRealtime();ddnsReadyDomain=domain;PacServer current=pac;if(current!=null)current.domain=domain;ddnsStatus="DNS обновлён: "+ip;
        }catch(Exception e){ddnsReadyDomain="";ddnsLast="";ddnsStatus="Ошибка DDNS: "+(e instanceof IOException?e.getMessage():"проверьте настройки");}
    }
    public static volatile int pacPort=0;
    private synchronized void startPac(int port,int token){
        stopPac();
        if(destroyed || token!=generation)return;
        try{pac=new PacServer(port,()->{
            SharedPreferences preferences=getSharedPreferences("share",MODE_PRIVATE);
            return (preferences.getBoolean(PacServer.BYPASS_RU,false)?"ru,su,xn--p1ai,":"")+preferences.getString(PacServer.BYPASS_CUSTOM,"");
        });pacPort=pac.port();log("PAC: порт "+pacPort);}catch(IOException e){log("PAC недоступен: "+e.getMessage());}
    }
    private synchronized void stopPac(){ddnsReadyDomain="";pacPort=0;if(pac!=null){pac.close();pac=null;}}
    private volatile Process splitBridge;
    private volatile Process mtg;
    private volatile int mtgGeneration=0;
    private volatile int generation=0;
    private volatile boolean destroyed=false;
    private WifiManager.LocalOnlyHotspotReservation reservation;
    private PowerManager.WakeLock wake;
    private WifiManager.WifiLock wifiLock;
    public static synchronized String logs() { return journal.snapshot(0,""); }
    public static LogJournal.Preview journalPreview(int filter,String query){return journal.preview(filter,query);}
    public static long journalRevision(){return journal.revision();}
    public static String filteredLogs(int filter,String query){return journal.snapshot(filter,query);}
    public static void clearLogs(){journal.clear();}
    public static void clearOldLogs(long age){journal.clearOlder(age);}
    public static void diagnostic(String value) { log("Проверка: "+value); }
    private static synchronized void log(String value) {
        journal.add(value);
    }
    @Override public void onCreate() {
        super.onCreate(); destroyed=false;
        ddnsWorker.scheduleWithFixedDelay(this::syncDdns,0,15,TimeUnit.SECONDS);
        NotificationChannel ch=new NotificationChannel("proxy","Раздача прокси",NotificationManager.IMPORTANCE_LOW);
        ch.setDescription("Работа локального прокси и Wi-Fi в фоне");
        getSystemService(NotificationManager.class).createNotificationChannel(ch);
        wake=((PowerManager)getSystemService(POWER_SERVICE)).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"Colpak:ProxyShare");
        wake.acquire();
        WifiManager wm=(WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);
        if(wm!=null) { wifiLock=wm.createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF,"Colpak:WiFi"); wifiLock.acquire(); }
    }
    private Notification notification() {
        PendingIntent open=PendingIntent.getActivity(this,0,new Intent(this,MainActivity.class),PendingIntent.FLAG_IMMUTABLE);
        PendingIntent stop=PendingIntent.getService(this,1,new Intent(this,ProxyService.class).setAction(ALL_OFF),PendingIntent.FLAG_IMMUTABLE);
        String detail=(Edition.ROOT?(starting?status:running?"Внутренняя служба VPN":"VPN выключен"):(running?"Прокси · порт "+activePort:starting?"Запуск прокси…":"Прокси выключен"))+(mtgRunning?" · MTProto "+mtgPort:"")+(hotspotOn?" · Wi-Fi включён":hotspotPending?" · запуск Wi-Fi…":"");
        return new Notification.Builder(this,"proxy").setSmallIcon(ru.colpak.share.R.drawable.ic_app).setContentTitle("Колпак · Раздача")
            .setContentText(detail).setContentIntent(open).setOngoing(true).setCategory(Notification.CATEGORY_SERVICE)
            .addAction(new Notification.Action.Builder(null,"Остановить всё",stop).build()).build();
    }
    private void geoNotice(String message){
        if(destroyed)return;
        try{
            NotificationManager manager=getSystemService(NotificationManager.class);
            manager.createNotificationChannel(new NotificationChannel("geodata","Обновления геофайлов",NotificationManager.IMPORTANCE_LOW));
            boolean done=message.contains("загружен")||message.contains("из кеша")||message.contains("не удалось");
            int id=411;
            Notification.Builder n=new Notification.Builder(this,"geodata").setSmallIcon(R.drawable.ic_app).setContentTitle("Геофайлы").setContentText(message).setOnlyAlertOnce(true).setAutoCancel(done).setOngoing(!done);
            if(!done)n.setProgress(0,0,true);manager.notify(id,n.build());
        }catch(RuntimeException ignored){}
    }
    private void update() { if(!destroyed) getSystemService(NotificationManager.class).notify(1,notification()); }
    @Override public int onStartCommand(Intent intent,int flags,int startId) {
        if(Build.VERSION.SDK_INT>=34) startForeground(1,notification(),ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1,notification());
        SharedPreferences preferences=getSharedPreferences("share",MODE_PRIVATE);
        boolean keepRunning=preferences.getBoolean(KEEP_RUNNING,false);
        if(intent==null){
            if(keepRunning){
                if(preferences.getBoolean(RESUME_PROXY,false))requestProxyStart();
                if(preferences.getBoolean(RESUME_HOTSPOT,false))startHotspot();
            }
            finishIfIdle();
            if(running || starting || hotspotOn || hotspotPending)update();
            return keepRunning?START_STICKY:START_NOT_STICKY;
        }

        String action=intent.getAction();
        if(START.equals(action)){
            preferences.edit().putBoolean(RESUME_PROXY,true).apply();
            requestProxyStart();
        }else if(STOP.equals(action) || ALL_OFF.equals(action)){
            SharedPreferences.Editor edit=preferences.edit().remove(RESUME_PROXY);
            if(ALL_OFF.equals(action))edit.remove(RESUME_HOTSPOT);
            edit.apply();
            log("Команда остановки прокси: "+action);
            ++generation; ++mtgGeneration;
            worker.execute(()->{stopCore();main.post(this::finishIfIdle);});
            if(ALL_OFF.equals(action))stopHotspot();
        }else if(HOTSPOT.equals(action)){
            preferences.edit().putBoolean(RESUME_HOTSPOT,true).apply();
            startHotspot();
        }else if(HOTSPOT_OFF.equals(action)){
            preferences.edit().remove(RESUME_HOTSPOT).apply();
            stopHotspot();
            finishIfIdle();
        }else if(MT_START.equals(action)){
            if(running && !mtgRunning && !mtgStarting){mtgStarting=true;mtgStatus="Запуск MTProto…";int token=++mtgGeneration;worker.execute(()->startMtg(token));}
            else if(!running){mtgStatus="Сначала запустите основной прокси";finishIfIdle();}
        }else if(MT_STOP.equals(action)){
            ++mtgGeneration;
            worker.execute(this::stopMtg);
        }else if(REFRESH_BACKGROUND.equals(action)){
            finishIfIdle();
        }
        if(running || starting || hotspotOn || hotspotPending)update();
        return keepRunning?START_STICKY:START_NOT_STICKY;
    }
    private void requestProxyStart(){
        if(running || starting)return;
        int token=++generation;
        starting=true;
        error="";
        status="Запуск прокси…";
        worker.execute(()->startCore(token));
    }
    public static volatile boolean activeHapp=false;
    private static void enableNodeSniff(JSONObject config)throws JSONException{
        config.getJSONArray("inbounds").getJSONObject(0).put("sniffing",new JSONObject().put("enabled",true)
            .put("destOverride",new JSONArray().put("http").put("tls").put("quic")).put("routeOnly",false));
    }
    private void startCore(int token) {
        Process process=null;
        try {
            android.content.SharedPreferences p=getSharedPreferences("share",MODE_PRIVATE);
            JSONArray profiles=new JSONArray(p.getString("profiles","[]"));
            log("— Новый запуск VPN / прокси —");
            activeHapp=false;
            JSONObject stored=profiles.getJSONObject(p.getInt("selected",0));
            // Reparse the saved URI so older installations gain newly supported fields.
            JSONObject profile=ServerResolver.prepare(LinkParser.parse(stored.getString("link")),ProxyService::log);
            int port=Integer.parseInt(p.getString("port","10808"));
            String user=p.getString("user",""), password=p.getString("password","");
            boolean authenticate=p.getBoolean("auth",true);
            String udpLink=p.getString(ProxyRoutes.UDP_PROFILE,"");
            JSONObject udpProfile=null;
            if(!udpLink.isEmpty() && !udpLink.equals(stored.getString("link"))){
                if(ProxyRoutes.find(profiles,udpLink)<0) throw new IOException("UDP-локация исчезла из подписки. Выберите её заново.");
                udpProfile=ServerResolver.prepare(LinkParser.parse(udpLink),ProxyService::log);
            }
            boolean tcpVless=ProxyRoutes.isVless(profile);
            boolean mixed=udpProfile!=null && tcpVless!=ProxyRoutes.isVless(udpProfile);
            boolean useXray=tcpVless && !mixed;
            int bridgePort=0;
            String bridgeSecret="";
            if(mixed){
                do {
                    try(ServerSocket socket=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){
                        bridgePort=socket.getLocalPort();
                    }
                }while(bridgePort==port || String.valueOf(bridgePort).equals(p.getString("mtproto_port","10809")));
                bridgeSecret=java.util.UUID.randomUUID().toString();
                JSONObject vless=tcpVless?profile:udpProfile;
                JSONObject bridgeConfig=ProxyRoutes.bridge(vless,bridgePort,bridgeSecret);
                if(Edition.ROOT)enableNodeSniff(bridgeConfig);
                if(token!=generation || destroyed){starting=false;return;}
                Process bridge=launchSplitBridge(bridgeConfig,token);
                if(!awaitSocks(bridge,bridgePort,true,ProxyRoutes.BRIDGE_USER,bridgeSecret,token)){
                    throw new IOException("Внутренний Xray для раздельных локаций не запустился.");
                }
            }
            activeEngine=mixed?"sing-box + Xray":useXray?"Xray 26.11.9":"sing-box 1.12.12";
            log("Ядро: "+activeEngine);
            log("TCP: "+profile.getString("name")+" · UDP: "+(udpProfile==null?profile.getString("name"):udpProfile.getString("name")));
            JSONObject config=ProxyRoutes.build(profile,udpProfile,port,user,password,authenticate,bridgePort,bridgeSecret);
            if(useXray)enableNodeSniff(config);
            File happAssets=null;
            JSONObject happ=HappRouting.selected(p,stored);
            if(happ!=null && useXray){
                log("Happ: загрузка правил подписки");
                final int[] bootstrapPort={0};
                try{
                    happAssets=HappRouting.assets(happ,getFilesDir(),message->{status=message;log(message);main.post(()->{update();geoNotice(message);});},
                        ()->token!=generation||destroyed,()->{
                            if(token!=generation||destroyed)throw new IOException("Запуск отменён");
                            if(bootstrapPort[0]==0){
                                int localPort;
                                do{try(ServerSocket s=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))){localPort=s.getLocalPort();}}while(localPort==port);
                                JSONObject bootstrap=XrayConfig.build(profile,localPort,"","",false);
                                JSONObject inbound=bootstrap.getJSONArray("inbounds").getJSONObject(0);
                                inbound.put("listen","127.0.0.1");inbound.getJSONObject("settings").put("ip","127.0.0.1");
                                Process temp=launchSplitBridge(bootstrap,token);
                                if(!awaitSocks(temp,localPort,false,"","",token))throw new IOException("Временный Xray не запустился");
                                bootstrapPort[0]=localPort;
                            }
                            return new Proxy(Proxy.Type.HTTP,new InetSocketAddress("127.0.0.1",bootstrapPort[0]));
                        });
                }catch(Exception e){main.post(()->geoNotice("GeoIP / GeoSite: обновление не удалось"));throw e;}finally{if(splitBridge!=null)stopSplitBridge();}
                if(token!=generation||destroyed)throw new IOException("Запуск отменён");
                main.post(()->geoNotice("GeoIP / GeoSite: файлы загружены или взяты из кеша"));
                HappRouting.apply(config,happ);activeHapp=true;
                log("Happ: профиль маршрутизации применён к Xray");
            }else if(happ!=null)log("Happ: правила поддерживаются только при основном ядре Xray (VLESS)");
            AdBlock.apply(this,p,config,useXray);
            File file=new File(getFilesDir(),"active.json");
            try(FileOutputStream out=openFileOutput("active.json",MODE_PRIVATE)) { out.write(config.toString().getBytes(StandardCharsets.UTF_8)); }
            File binary=new File(getApplicationInfo().nativeLibraryDir,useXray?"libxray.so":"libsingbox.so");
            if(!binary.isFile()) throw new IOException("Ядро не найдено. Нужен телефон ARM64.");
            if(token!=generation || destroyed) { stopSplitBridge(); starting=false; return; }
            ProcessBuilder builder=new ProcessBuilder(binary.getAbsolutePath(),"run","-c",file.getAbsolutePath()).directory(getFilesDir()).redirectErrorStream(true);
            builder.environment().put("COLPAK_PROXY_ONLY","1");
            if(happAssets!=null)builder.environment().put("XRAY_LOCATION_ASSET",happAssets.getAbsolutePath());
            process=builder.start();
            core=process; final Process launched=process;
            Thread logger=new Thread(()->{
                try(BufferedReader reader=new BufferedReader(new InputStreamReader(launched.getInputStream()))) {
                    String line; while((line=reader.readLine())!=null) {
                        log(line.replaceAll("\\u001B\\[[;\\d]*m","").replaceAll("(?i)(password=|Proxy-Authorization=).*","$1[скрыто]"));
                        if(line.contains("no Proxy-Authorization header")) error="Клиент не передаёт логин и пароль. Остановите прокси и выключите «Требовать логин и пароль» либо используйте клиент с авторизацией.";
                    }
                } catch(IOException ignored) { }
                try { int code=launched.waitFor(); log("Процесс ядра прокси завершился: код="+code+", запуск="+token); main.post(()->{
                    if(core==launched && !destroyed && generation==token && running) {
                        PhoneVpnService.stop(this);
                        ++mtgGeneration;Process bridge=mtg;mtg=null;if(bridge!=null)bridge.destroyForcibly();mtgRunning=false;mtgStarting=false;mtgSecret="";mtgStatus="MTProto остановлен вместе с основным прокси";new File(getFilesDir(),"mtg.toml").delete();
                        getSharedPreferences("share",MODE_PRIVATE).edit().remove(RESUME_PROXY).apply();
                        stopPac(); running=false; starting=false; status="Прокси остановился"; error="Ядро завершилось, код "+code+". Откройте журнал.";
                        core=null; stopSplitBridge(); new File(getFilesDir(),"active.json").delete(); update(); finishIfIdle();
                    }
                }); } catch(InterruptedException ignored) { Thread.currentThread().interrupt(); }
            },"proxy-log"); logger.setDaemon(true); logger.start();
            boolean ready=awaitSocks(process,port,authenticate,user,password,token);
            if(token!=generation || destroyed) { stopCore(); return; }
            if(!ready || !process.isAlive() || (mixed && (splitBridge==null || !splitBridge.isAlive()))) throw new IOException("Не удалось запустить прокси на порту "+port+". Возможно, порт занят.");
            activePort=port; activeAuth=authenticate; activeUser=authenticate?user:""; activePassword=authenticate?password:""; activeProfile=profile.getString("name");
            running=true; starting=false; status="Прокси слушает · "+activeProfile;
            startPac(port,token);
            log("Локальный прокси запущен; "+(authenticate?"авторизация проверена.":"режим без пароля.")+" Для проверки VPN-сервера нажмите «Проверить интернет через прокси».");
            main.post(this::update);
            if(p.getBoolean("mtproto_enabled",false) && token==generation && !destroyed){mtgStarting=true;mtgStatus="Запуск MTProto…";startMtg(++mtgGeneration);}
        } catch(Exception e) {
            stopPac(); if(process!=null) process.destroy(); stopSplitBridge(); core=null; running=false; starting=false;
            if(token==generation && !destroyed) { getSharedPreferences("share",MODE_PRIVATE).edit().remove(RESUME_PROXY).apply(); error=e.getMessage()==null?"Ошибка запуска":e.getMessage(); status="Ошибка запуска"; log("Ошибка запуска: "+error); }
            new File(getFilesDir(),"active.json").delete();
            main.post(()->{ update(); finishIfIdle(); });
        }
    }
    private boolean awaitSocks(Process process,int port,boolean authenticate,String user,String password,int token) throws Exception {
        boolean ready=false;
        for(int i=0;i<70 && token==generation && !destroyed;i++) {
            if(!process.isAlive()) throw new IOException("Ядро завершилось при запуске. Подробности в журнале.");
            try(Socket s=new Socket()) {
                s.connect(new InetSocketAddress("127.0.0.1",port),150); s.setSoTimeout(300);
                s.getOutputStream().write(new byte[]{5,1,(byte)(authenticate?2:0)});
                int version=s.getInputStream().read(), method=s.getInputStream().read();
                if(version==5 && !authenticate && method==0) ready=true;
                if(version==5 && authenticate && method==2) {
                    byte[] ub=user.getBytes(StandardCharsets.UTF_8), pb=password.getBytes(StandardCharsets.UTF_8);
                    ByteArrayOutputStream a=new ByteArrayOutputStream(); a.write(1);a.write(ub.length);a.write(ub);a.write(pb.length);a.write(pb);
                    s.getOutputStream().write(a.toByteArray());
                    ready=s.getInputStream().read()==1 && s.getInputStream().read()==0;
                }
                if(ready) break;
            } catch(IOException ignored) { }
            Thread.sleep(100);
        }
        return ready;
    }
    private Process launchSplitBridge(JSONObject config,int token) throws IOException {
        File file=new File(getFilesDir(),"split-xray.json");
        try(FileOutputStream out=openFileOutput(file.getName(),MODE_PRIVATE)){
            out.write(config.toString().getBytes(StandardCharsets.UTF_8));
        }
        File binary=new File(getApplicationInfo().nativeLibraryDir,"libxray.so");
        Process process=new ProcessBuilder(binary.getAbsolutePath(),"run","-c",file.getAbsolutePath())
            .directory(getFilesDir()).redirectErrorStream(true).start();
        splitBridge=process;
        if(destroyed || token!=generation){stopSplitBridge();return process;}
        Thread logger=new Thread(()->{
            try(BufferedReader reader=new BufferedReader(new InputStreamReader(process.getInputStream()))){
                String line;
                while((line=reader.readLine())!=null)log("Внутренний Xray: "+line);
            }catch(IOException ignored){}
            try {
                int code=process.waitFor();
                main.post(()->{
                    if(splitBridge!=process || destroyed || token!=generation)return;
                    log("Внутренний Xray завершился: код="+code);
                    Process primary=core;
                    if(primary!=null)primary.destroyForcibly();
                });
            }catch(InterruptedException e){Thread.currentThread().interrupt();}
        },"split-xray-log");
        logger.setDaemon(true);
        logger.start();
        return process;
    }
    private void stopSplitBridge(){
        Process bridge=splitBridge;
        splitBridge=null;
        if(bridge!=null)bridge.destroyForcibly();
        new File(getFilesDir(),"split-xray.json").delete();
    }
    private void stopCore() {
        stopPac();
        PhoneVpnService.stop(this);
        stopMtg();
        Process old=core; core=null;
        if(old!=null) { old.destroy(); try { if(!old.waitFor(2,TimeUnit.SECONDS)) old.destroyForcibly(); } catch(InterruptedException e) { old.destroyForcibly(); Thread.currentThread().interrupt(); } }
        stopSplitBridge();
        running=false; starting=false; activePassword=""; status="Прокси выключен";
        new File(getFilesDir(),"active.json").delete();
        main.post(this::update);
    }
    private void startMtg(int token) {
        Process process=null;
        try {
            if(!running || destroyed || token!=mtgGeneration){mtgStarting=false;return;}
            android.content.SharedPreferences p=getSharedPreferences("share",MODE_PRIVATE);
            int port=Integer.parseInt(p.getString("mtproto_port","10809"));
            String secret=p.getString("mtproto_secret","");
            if(secret.isEmpty()){secret=MTProtoConfig.newSecret();p.edit().putString("mtproto_secret",secret).apply();}
            String config=MTProtoConfig.config(port,activePort,activeAuth,activeUser,activePassword,secret);
            try(FileOutputStream output=openFileOutput("mtg.toml",MODE_PRIVATE)){output.write(config.getBytes(StandardCharsets.UTF_8));}
            File binary=new File(getApplicationInfo().nativeLibraryDir,"libmtg.so");
            if(!binary.isFile())throw new IOException("Ядро MTProto не найдено");
            ProcessBuilder builder=new ProcessBuilder(binary.getAbsolutePath(),"run",new File(getFilesDir(),"mtg.toml").getAbsolutePath()).directory(getFilesDir()).redirectErrorStream(true);
            builder.environment().put("COLPAK_LAN_ONLY","1");
            process=builder.start();mtg=process;final Process launched=process;final String activeSecret=secret;
            Thread logger=new Thread(()->{
                try(BufferedReader reader=new BufferedReader(new InputStreamReader(launched.getInputStream()))){String line;while((line=reader.readLine())!=null)log("MTProto: "+line.replace(activeSecret,"[секрет скрыт]").replaceAll("(socks5://)[^@\\s\"]+@","$1[скрыто]@"));}catch(IOException ignored){}
                try{int code=launched.waitFor();main.post(()->{if(mtg==launched && token==mtgGeneration && mtgRunning && !destroyed){mtg=null;mtgRunning=false;mtgStarting=false;mtgStatus="MTProto завершился, код "+code+". Откройте журнал.";mtgSecret="";new File(getFilesDir(),"mtg.toml").delete();update();}});}catch(InterruptedException e){Thread.currentThread().interrupt();}
            },"mtproto-log");logger.setDaemon(true);logger.start();
            boolean ready=false;
            for(int i=0;i<50 && token==mtgGeneration && running && !destroyed;i++) {
                if(!process.isAlive())throw new IOException("Ядро MTProto завершилось при запуске; откройте журнал");
                try(Socket socket=new Socket()){socket.connect(new InetSocketAddress("127.0.0.1",port),150);ready=true;}catch(IOException ignored){}
                if(ready)break;Thread.sleep(100);
            }
            if(token!=mtgGeneration || destroyed || !running){stopMtg();return;}
            if(!ready || !process.isAlive())throw new IOException("Не удалось открыть порт MTProto "+port+"; проверьте, не занят ли он");
            mtgPort=port;mtgSecret=secret;mtgRunning=true;mtgStarting=false;mtgStatus="MTProto слушает · "+port+" → SOCKS5 "+activePort+" → VPN-сервер";
            log(mtgStatus+". Для Telegram используйте ссылку MTProto с секретом.");main.post(this::update);
        }catch(Exception e){if(process!=null)process.destroy();mtg=null;mtgRunning=false;mtgStarting=false;mtgSecret="";mtgStatus="Ошибка MTProto: "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage());log(mtgStatus);new File(getFilesDir(),"mtg.toml").delete();main.post(this::update);}
    }
    private void stopMtg(){
        Process old=mtg;mtg=null;if(old!=null){old.destroy();try{if(!old.waitFor(2,TimeUnit.SECONDS))old.destroyForcibly();}catch(InterruptedException e){old.destroyForcibly();Thread.currentThread().interrupt();}}
        mtgRunning=false;mtgStarting=false;mtgSecret="";mtgStatus="MTProto выключен";new File(getFilesDir(),"mtg.toml").delete();main.post(this::update);
    }
    private void startHotspot() {
        if(hotspotOn || hotspotPending) return;
        hotspotPending=true; error=""; hotspotInfo="Создание Wi-Fi-сети…";
        try {
            WifiManager wm=(WifiManager)getApplicationContext().getSystemService(WIFI_SERVICE);
            wm.startLocalOnlyHotspot(new WifiManager.LocalOnlyHotspotCallback() {
                @Override public void onStarted(WifiManager.LocalOnlyHotspotReservation value) {
                    if(!hotspotPending || destroyed) { value.close(); return; }
                    reservation=value; hotspotPending=false; hotspotOn=true;
                    String ssid, pass;
                    if(Build.VERSION.SDK_INT>=30) { ssid=value.getSoftApConfiguration().getSsid(); pass=value.getSoftApConfiguration().getPassphrase(); }
                    else { ssid=value.getWifiConfiguration().SSID; pass=value.getWifiConfiguration().preSharedKey; }
                    hotspotInfo="Локальная сеть: "+ssid+"\nПароль Wi-Fi: "+pass+"\n\n«Нет подключения к сети» допустимо. Интернет работает только через настроенный прокси. Оставайтесь подключены к этой Wi-Fi-сети.";
                    update();
                }
                @Override public void onStopped() { reservation=null; hotspotOn=false; hotspotPending=false; hotspotInfo="Wi-Fi-раздача выключена"; update(); finishIfIdle(); }
                @Override public void onFailed(int reason) {
                    getSharedPreferences("share",MODE_PRIVATE).edit().remove(RESUME_HOTSPOT).apply();
                    hotspotPending=false; hotspotOn=false; hotspotInfo="Не удалось создать Wi-Fi-сеть";
                    error="Wi-Fi: код "+reason+". Отключите системный хотспот; проверьте разрешения и геолокацию. Можно использовать системную раздачу.";
                    update(); finishIfIdle();
                }
            },main);
        } catch(Exception e) { getSharedPreferences("share",MODE_PRIVATE).edit().remove(RESUME_HOTSPOT).apply(); hotspotPending=false; hotspotInfo="Wi-Fi-раздача недоступна"; error="Проверьте разрешение на устройства поблизости / геолокацию или включите системную точку доступа."; log("Ошибка Wi-Fi: "+e.getClass().getSimpleName()); finishIfIdle(); }
    }
    private void stopHotspot() {
        hotspotPending=false;
        if(reservation!=null) { reservation.close(); reservation=null; }
        hotspotOn=false; hotspotInfo="Wi-Fi-раздача выключена";
    }
    private void finishIfIdle() { if(!running && !starting && !hotspotOn && !hotspotPending) { stopForeground(STOP_FOREGROUND_REMOVE); stopSelf(); } }
    @Override public void onDestroy() {
        log("Android завершает службу прокси; ядро работало="+running);
        destroyed=true; ++generation; ++mtgGeneration; stopPac(); ddnsWorker.shutdownNow(); ddnsReadyDomain="";
        Process oldMtg=mtg;mtg=null;if(oldMtg!=null)oldMtg.destroyForcibly();mtgRunning=false;mtgStarting=false;mtgSecret="";mtgStatus="MTProto выключен";new File(getFilesDir(),"mtg.toml").delete();
        stopHotspot(); Process old=core; core=null; if(old!=null) old.destroyForcibly();
        stopSplitBridge();
        worker.shutdownNow(); running=false; starting=false; status="Прокси выключен"; activePassword="";
        new File(getFilesDir(),"active.json").delete();
        if(wake!=null && wake.isHeld()) wake.release(); if(wifiLock!=null && wifiLock.isHeld()) wifiLock.release();
        super.onDestroy();
    }
    @Override public IBinder onBind(Intent intent) { return null; }
}
