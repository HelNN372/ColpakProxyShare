package ru.colpak.share;
import android.content.*;
import android.app.*;
import java.util.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
final class ClientLimits {
    static volatile String portal="",status="Ограничения не запущены";
    static volatile android.content.Context context;
    static final Map<String,Long> baseline=new HashMap<>();
    static final Map<String,String> clientMac=new java.util.concurrent.ConcurrentHashMap<>();
    static final Set<String> warned=new HashSet<>();
    static volatile ServerSocket server;
    static volatile String applied="";
    static void init(Context c){context=c.getApplicationContext();}
    static android.content.SharedPreferences prefs(){return context.getSharedPreferences("client_limits",0);}
    static String mac(String m){return m==null?"":m.toLowerCase(Locale.ROOT);}
    static boolean valid(String m){return mac(m).matches("[0-9a-f]{2}(:[0-9a-f]{2}){5}");}
    static int down(String m){return prefs().getInt(mac(m)+".down",0);}
    static int up(String m){return prefs().getInt(mac(m)+".up",0);}
    static long quota(String m){return prefs().getLong(mac(m)+".quota",0);}
    static boolean blocked(String m){return prefs().getBoolean(mac(m)+".block",false);}
    static boolean monthly(String m){return prefs().getBoolean(mac(m)+".month",false);}
    static String period(boolean month){return new java.text.SimpleDateFormat(month?"yyyy-MM":"yyyy-MM-dd",Locale.ROOT).format(new Date());} static String period(String m){return period(monthly(m));}
    static long usage(String m){return prefs().getLong(mac(m)+".used."+period(m),0);}
    static boolean exhausted(String m){return quota(m)>0&&usage(m)>=quota(m);}
    static void save(String m,int d,int u,long q,boolean month,boolean block){m=mac(m);prefs().edit().putInt(m+".down",d).putInt(m+".up",u).putLong(m+".quota",q).putBoolean(m+".month",month).putBoolean(m+".block",block).apply();}
    static synchronized void reset(){baseline.clear();clientMac.clear();warned.clear();applied="initial";}
    static synchronized String desired(List<DeviceStats.Client> clients){
        if(context==null)return "";StringBuilder rules=new StringBuilder();android.content.SharedPreferences.Editor ed=prefs().edit();Map<String,Long> deltas=new HashMap<>();
        for(DeviceStats.Client c:clients){String m=mac(c.mac);if(!valid(m)||!c.ip.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))continue;
            String before=clientMac.put(c.ip,m);long total=c.up+c.down;Long old=baseline.put(c.ip,total);long delta=old==null?total:!m.equals(before)?0:Math.max(0,total-old);deltas.put(m,deltas.getOrDefault(m,0L)+delta); }
        for(Map.Entry<String,Long> e:deltas.entrySet()){String m=e.getKey();for(boolean month:new boolean[]{false,true}){String k=m+".used."+period(month);ed.putLong(k,prefs().getLong(k,0)+e.getValue());}}ed.apply();
        for(DeviceStats.Client c:clients){String m=mac(c.mac);if(!valid(m)||!c.ip.matches("[0-9]{1,3}(\\.[0-9]{1,3}){3}"))continue;long q=quota(m),used=usage(m);boolean b=blocked(m)||exhausted(m);if(q>0&&used>=q*.8){boolean reached=used>=q;String k=m+period(m)+(reached?"limit":"80");if(warned.add(k))notifyOwner(m,reached,used,q);}
            if(b||up(m)>0||down(m)>0)rules.append(" ").append(c.ip).append(",").append(b?1:0).append(",").append(up(m)*125).append(",").append(down(m)*125);}
        return rules.toString();
    }
    static void notifyOwner(String m,boolean b,long used,long q){try{NotificationManager nm=context.getSystemService(NotificationManager.class);nm.createNotificationChannel(new NotificationChannel("client_limits","Лимиты устройств",NotificationManager.IMPORTANCE_DEFAULT));String name=context.getSharedPreferences("device_names",0).getString(m,m);nm.notify((m+(b?"limit":"80")).hashCode(),new Notification.Builder(context,"client_limits").setSmallIcon(android.R.drawable.stat_notify_more).setContentTitle(name+": "+(b?"лимит исчерпан":"80% лимита")).setContentText("Израсходовано "+used/1048576+" из "+q/1048576+" МБ").setAutoCancel(true).build());}catch(Exception ignored){}}
    static void startPortal(InetAddress address){try{ServerSocket s=new ServerSocket();s.setReuseAddress(true);s.bind(new InetSocketAddress(address,18080),8);server=s;portal="http://"+address.getHostAddress()+":18080/";new Thread(()->{while(!s.isClosed()){try(Socket sock=s.accept()){sock.setSoTimeout(1500);InputStream in=sock.getInputStream();int prev=0,end=0;for(int j=0;j<8192;j++){int ch=in.read();if(ch<0)break;if(ch==10&&prev==10)break;if(ch==10){if(++end>=2)break;}else if(ch!=13)end=0;prev=ch;}String ip=sock.getInetAddress().getHostAddress();String m=clientMac.get(ip);String msg=m==null?"Клиент не определён":blocked(m)?"Интернет ограничен владельцем":exhausted(m)?"Лимит исчерпан":"Интернет разрешён";String detail=m==null?"":("Использовано: "+usage(m)/1048576+" МБ; лимит: "+(quota(m)==0?"без лимита":quota(m)/1048576+" МБ"));String html="<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width'><title>Колпак VPN</title><h1>Колпак VPN</h1><h2>"+msg+"</h2><p>"+detail+"</p><p>Обратитесь к владельцу точки доступа.</p>";byte[] body=html.getBytes(StandardCharsets.UTF_8);OutputStream out=sock.getOutputStream();out.write(("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nCache-Control: no-store\r\nContent-Length: "+body.length+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.US_ASCII));out.write(body);out.flush();}catch(IOException e){if(s.isClosed())break;}}},"client-portal").start();}catch(Exception e){portal="";}}
    static void stopPortal(){ServerSocket s=server;server=null;portal="";if(s!=null)try{s.close();}catch(IOException ignored){}}
}
