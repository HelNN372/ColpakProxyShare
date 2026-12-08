package ru.colpak.share;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Explicit, temporary hotspot policy routing. No global settings or firewall flushes. */
final class RootShare {
    static volatile String status="Root-раздача выключена";
    private static Process process;
    private static boolean busy;
    private static volatile long generation;
    private static String hotspot()throws Exception{
        ArrayList<String> found=new ArrayList<>();
        Enumeration<NetworkInterface> all=NetworkInterface.getNetworkInterfaces();
        while(all!=null && all.hasMoreElements()){
            NetworkInterface n=all.nextElement();
            if(!n.isUp() || !n.getName().matches("(ap_br_(wlan|softap)[0-9]+|softap[0-9]+|ap[0-9]+)"))continue;
            for(InetAddress a:Collections.list(n.getInetAddresses()))if(a instanceof Inet4Address && a.isSiteLocalAddress()){found.add(n.getName());break;}
        }
        if(found.size()!=1)throw new IOException("Нужна одна активная системная точка доступа (ap_br_wlan / softap)");
        return found.get(0);
    }
    private static String tun()throws Exception{
        Enumeration<NetworkInterface> all=NetworkInterface.getNetworkInterfaces();
        while(all!=null && all.hasMoreElements()){
            NetworkInterface n=all.nextElement();
            if(!n.isUp() || !n.getName().matches("tun[0-9]+"))continue;
            for(InetAddress a:Collections.list(n.getInetAddresses()))if("172.19.0.2".equals(a.getHostAddress()))return n.getName();
        }
        throw new IOException("TUN Колпака не найден");
    }
    static synchronized void start(){
        if(busy || process!=null)return;
        if(!PhoneVpnService.running || !ProxyService.running){status="Сначала включите личный VPN и системную точку доступа";ProxyService.diagnostic("Root: "+status);return;}
        busy=true;status="Запрашиваем root…";ProxyService.diagnostic(status);long token=++generation;
        new Thread(()->run(token),"root-share").start();
    }
    private static void run(long token){
        Process child=null;
        try{
            String ap=hotspot(),vpn=tun();
            String tag="colpak-root-"+UUID.randomUUID().toString();
            String script="AP="+ap+"; VPN="+vpn+"; T=29988; P=10500; TAG="+tag+"; r4=0; r6=0; t4=0; t6=0; fwd=0; rev=0; "+
                "cleanup(){ [ \"$rev\" = 0 ] || iptables -w 2 -D tetherctrl_FORWARD -i $VPN -o $AP -m conntrack --ctstate ESTABLISHED,RELATED -m comment --comment $TAG -j ACCEPT; [ \"$fwd\" = 0 ] || iptables -w 2 -D tetherctrl_FORWARD -i $AP -o $VPN -m comment --comment $TAG -j ACCEPT; [ \"$r4\" = 0 ] || ip -4 rule del pref $P iif $AP lookup $T; [ \"$r6\" = 0 ] || ip -6 rule del pref $P iif $AP lookup $T; [ \"$t4\" = 0 ] || ip -4 route del default dev $VPN table $T; [ \"$t6\" = 0 ] || ip -6 route del default dev $VPN table $T; }; "+
                "trap cleanup EXIT; trap 'exit 1' HUP INT TERM; "+
                "[ \"$(id -u)\" = 0 ] || exit 11; "+
                "[ -z \"$(ip -4 rule show | grep \"^$P:\")\" ] && [ -z \"$(ip -6 rule show | grep \"^$P:\")\" ] || exit 12; "+
                "[ -z \"$(ip -4 route show table $T 2>/dev/null)\" ] && [ -z \"$(ip -6 route show table $T 2>/dev/null)\" ] || exit 13; "+
                "ip -4 route add default dev $VPN table $T || exit 14; t4=1; "+
                "ip -6 route add default dev $VPN table $T || exit 15; t6=1; "+
                "ip -4 rule add pref $P iif $AP lookup $T || exit 16; r4=1; "+
                "ip -6 rule add pref $P iif $AP lookup $T || exit 17; r6=1; "+
                "iptables -w 2 -I tetherctrl_FORWARD 2 -i $AP -o $VPN -m comment --comment $TAG -j ACCEPT || exit 18; fwd=1; "+
                "iptables -w 2 -I tetherctrl_FORWARD 2 -i $VPN -o $AP -m conntrack --ctstate ESTABLISHED,RELATED -m comment --comment $TAG -j ACCEPT || exit 19; rev=1; "+
                "echo COLPAK_READY; while read -r -t 5 line; do [ \"$line\" = ping ] || break; ip link show $VPN >/dev/null 2>&1 && ip link show $AP >/dev/null 2>&1 || break; iptables -w 2 -C tetherctrl_FORWARD -i $AP -o $VPN -m comment --comment $TAG -j ACCEPT >/dev/null 2>&1 && iptables -w 2 -C tetherctrl_FORWARD -i $VPN -o $AP -m conntrack --ctstate ESTABLISHED,RELATED -m comment --comment $TAG -j ACCEPT >/dev/null 2>&1 || break; done";
            child=new ProcessBuilder("su","-c",script).redirectErrorStream(true).start();
            synchronized(RootShare.class){if(token!=generation){child.getOutputStream().close();return;}process=child;}
            BufferedReader reader=new BufferedReader(new InputStreamReader(child.getInputStream()));
            long end=android.os.SystemClock.elapsedRealtime()+20000;boolean ready=false;
            while(child.isAlive() && android.os.SystemClock.elapsedRealtime()<end){
                if(reader.ready()){String line=reader.readLine();if("COLPAK_READY".equals(line)){ready=true;break;}if(line!=null)ProxyService.diagnostic("Root: "+line);}
                else Thread.sleep(100);
            }
            if(!ready)throw new IOException("Root/маршруты не подтверждены");
            synchronized(RootShare.class){if(token!=generation)return;status="Root-маршруты и IPv4 FORWARD установлены: "+ap+" → "+vpn+" (проверьте клиент)";ProxyService.diagnostic(status); }
            OutputStream pipe=child.getOutputStream();
            while(child.isAlive() && PhoneVpnService.running && ProxyService.running && token==generation){
                pipe.write("ping\n".getBytes(java.nio.charset.StandardCharsets.US_ASCII));pipe.flush();Thread.sleep(1000);
            }
        }catch(Exception e){synchronized(RootShare.class){if(token==generation){status="Root: "+e.getMessage();ProxyService.diagnostic(status); }}}
        finally{
            if(child!=null){try{child.getOutputStream().close();}catch(Exception ignored){}try{if(!child.waitFor(5,TimeUnit.SECONDS))child.destroy();}catch(Exception ignored){}}
            synchronized(RootShare.class){if(process==child)process=null;busy=false;if(status.startsWith("Root-маршруты") || status.startsWith("Запрашиваем"))status="Root-раздача выключена";}
        }
    }
    static synchronized void stop(){++generation;status="Root-раздача выключена";ProxyService.diagnostic(status);if(process!=null)try{process.getOutputStream().close();}catch(Exception ignored){}}
}
