package ru.colpak.share;

import java.io.*;
import java.net.*;
import java.util.*;
import java.util.concurrent.TimeUnit;

/** Explicit, temporary hotspot policy routing. No global settings or firewall flushes. */
final class RootShare {
    static final DeviceStats devices=new DeviceStats();
    private static final java.util.concurrent.atomic.AtomicBoolean refreshRequested=new java.util.concurrent.atomic.AtomicBoolean();
    static void refreshDevices(){refreshRequested.set(true);}
    static volatile String status="Root-раздача выключена";
    private static Process process;
    private static boolean busy;
    private static boolean requested;
    private static volatile long generation;
    private static String hotspot()throws Exception{
        ArrayList<String> found=new ArrayList<>();
        Enumeration<NetworkInterface> all=NetworkInterface.getNetworkInterfaces();
        while(all!=null && all.hasMoreElements()){
            NetworkInterface n=all.nextElement();
            if(!n.isUp() || !n.getName().matches("(ap_br_(wlan|softap)[0-9]+|softap[0-9]+|ap[0-9]+)"))continue;
            for(InetAddress a:Collections.list(n.getInetAddresses()))if(a instanceof Inet4Address && a.isSiteLocalAddress()){found.add(n.getName());break;}
        }
        if(found.isEmpty())return null;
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
        if(!PhoneVpnService.running || !ProxyService.running){
            status="Сначала включите личный VPN";
            return;
        }
        requested=true;
        if(busy)return;
        busy=true;
        long token=++generation;
        status="Проверяем точку доступа…";
        new Thread(()->run(token),"root-share").start();
    }

    private static boolean current(long token){
        return token==generation && PhoneVpnService.running && ProxyService.running;
    }

    private static String awaitHotspot(long token)throws Exception{
        while(current(token)){
            String ap=hotspot();
            synchronized(RootShare.class){
                if(!current(token))return null;
                if(ap!=null){
                    status="Запрашиваем root…";
                    ProxyService.diagnostic(status);
                    return ap;
                }
                status="Ожидание точки доступа Android";
                RootShare.class.wait(2000);
            }
        }
        return null;
    }

    private static void run(long token){
        Process child=null;
        boolean ready=false;
        try{
            String ap=awaitHotspot(token);
            if(ap==null)return;
            String vpn=tun(),gateway=null;
            for(InetAddress address:Collections.list(NetworkInterface.getByName(ap).getInetAddresses())){
                if(address instanceof Inet4Address && address.isSiteLocalAddress()){gateway=address.getHostAddress();break;}
            }
            if(gateway==null)throw new IOException("IPv4-адрес точки доступа не найден");
            String tag="colpak-root-"+UUID.randomUUID().toString();
            synchronized(RootShare.class){if(token!=generation)return;devices.reset();ClientLimits.reset();refreshRequested.set(false);}
            String script="AP="+ap+"; VPN="+vpn+"; GATEWAY="+gateway+"; T=29988; P=10500; TAG="+tag+"; r4=0; r6=0; t4=0; t6=0; fwd=0; rev=0; "+
                "dns_on="+(PhoneVpnService.handlesDns?"1":"0")+"; dns_udp=0; dns_tcp=0; "+
                "gateway_dns(){ iptables -w 2 -t nat $1 PREROUTING -i $AP -p $2 --dport 53 -d $GATEWAY/32 -m comment --comment $TAG -j DNAT --to-destination "+PhoneVpnConfig.TUN_DNS+":53; }; "+
                "qa=0; qv=0;\n" +
                "qclean(){ for dev in \"$AP\" \"$VPN\"; do\n" +
                "  [ \"$dev\" = \"$AP\" ] && own=$qa || own=$qv;\n" +
                "  [ \"$own\" = 1 ] && tc qdisc del dev \"$dev\" root handle ca24: ;\n" +
                "done; qa=0; qv=0; };\n" +
                "shape(){ dev=\"$1\"; field=\"$2\"; rate=\"$3\";\n" +
                "  [ \"$dev\" = \"$AP\" ] && own=$qa || own=$qv;\n" +
                "  if [ \"$own\" = 0 ]; then\n" +
                "    tc qdisc add dev \"$dev\" root handle ca24: htb || return 1;\n" +
                "    if [ \"$dev\" = \"$AP\" ]; then qa=1; else qv=1; fi;\n" +
                "  fi;\n" +
                "  class=$(printf '%x' \"$idx\");\n" +
                "  tc class add dev \"$dev\" parent ca24: classid \"ca24:$class\" htb rate \"$((rate*8))kbit\" &&\n" +
                "  tc qdisc add dev \"$dev\" parent \"ca24:$class\" fq_codel &&\n" +
                "  tc filter add dev \"$dev\" parent ca24: protocol ip prio 10 u32 match ip \"$field\" \"$addr/32\" flowid \"ca24:$class\";\n" +
                "}; \n" +
                "R=CPLIM_${TAG##*-}; lim=0; lu=0; ld=0; policycleanup(){ qclean; [ \"$lu\" = 0 ] || iptables -w 2 -D tetherctrl_FORWARD -i \"$AP\" -o \"$VPN\" -j \"$R\"; [ \"$ld\" = 0 ] || iptables -w 2 -D tetherctrl_FORWARD -i \"$VPN\" -o \"$AP\" -j \"$R\"; if [ \"$lim\" = 1 ]; then iptables -w 2 -F \"$R\"; iptables -w 2 -X \"$R\"; fi; }; policyinit(){ iptables -w 2 -N \"$R\" || return 1; lim=1; iptables -w 2 -I tetherctrl_FORWARD 1 -i \"$AP\" -o \"$VPN\" -j \"$R\" || return 1; lu=1; iptables -w 2 -I tetherctrl_FORWARD 1 -i \"$VPN\" -o \"$AP\" -j \"$R\" || return 1; ld=1; }; policy(){ [ \"$lu$ld\" = 11 ] || { echo CP_POLICY_ERROR; return; }; iptables -w 2 -F \"$R\" || { echo CP_POLICY_ERROR; return; }; qclean; ok=1; idx=0; for entry in \"$@\"; do oldifs=\"$IFS\"; IFS=,; set -- $entry; IFS=\"$oldifs\"; [ \"$#\" = 4 ] || { ok=0; continue; }; addr=\"$1\"; block=\"$2\"; u=\"$3\"; d=\"$4\"; case \"$addr\" in *[!0-9.]*|'') ok=0; continue;; esac; case \"$u$d$block\" in *[!0-9]*) ok=0; continue;; esac; idx=$((idx+1)); if [ \"$block\" = 1 ]; then iptables -w 2 -A \"$R\" -i \"$AP\" -s \"$addr/32\" -j DROP && iptables -w 2 -A \"$R\" -o \"$AP\" -d \"$addr/32\" -j DROP || ok=0; else if [ \"$u\" -gt 0 ] && ! shape \"$VPN\" src \"$u\"; then iptables -w 2 -A \"$R\" -i \"$AP\" -s \"$addr/32\" -m hashlimit --hashlimit-above \"${u}kb/s\" --hashlimit-burst 64kb --hashlimit-mode srcip --hashlimit-name \"cpu${idx}\" -j DROP || ok=0; fi; if [ \"$d\" -gt 0 ] && ! shape \"$AP\" dst \"$d\"; then iptables -w 2 -A \"$R\" -o \"$AP\" -d \"$addr/32\" -m hashlimit --hashlimit-above \"${d}kb/s\" --hashlimit-burst 64kb --hashlimit-mode dstip --hashlimit-name \"cpd${idx}\" -j DROP || ok=0; fi; fi; done; if [ \"$ok\" = 1 ]; then echo CP_POLICY_OK; else echo CP_POLICY_ERROR; fi; }; "+
                "C=CPSTAT_${TAG##*-}; stat=0; sujump=0; sdjump=0; seen=' '; n=0; tick=0; statcleanup(){ [ \"$sujump\" = 0 ] || iptables -w 2 -D tetherctrl_FORWARD -i \"$AP\" -o \"$VPN\" -j \"$C\"; [ \"$sdjump\" = 0 ] || iptables -w 2 -D tetherctrl_FORWARD -i \"$VPN\" -o \"$AP\" -j \"$C\"; if [ \"$stat\" = 1 ]; then iptables -w 2 -F \"$C\"; iptables -w 2 -X \"$C\"; fi; }; statinit(){ iptables -w 2 -N \"$C\" || return; stat=1; iptables -w 2 -I tetherctrl_FORWARD 1 -i \"$AP\" -o \"$VPN\" -j \"$C\" || return; sujump=1; iptables -w 2 -I tetherctrl_FORWARD 1 -i \"$VPN\" -o \"$AP\" -j \"$C\" || return; sdjump=1; }; sample(){ echo CP_BEGIN; ip -4 neigh show dev \"$AP\" | while read -r addr rest; do case \"$addr\" in *[!0-9.]*|'') continue;; esac; echo \"CP_NEIGH $addr $rest\"; done; for addr in $(ip -4 neigh show dev \"$AP\" | awk '/lladdr/ && !/FAILED|INCOMPLETE/ {print $1}'); do case \"$addr\" in *[!0-9.]*|'') continue;; esac; case \"$seen\" in *\" $addr \"*) continue;; esac; [ \"$n\" -lt 128 ] || break; if iptables -w 2 -A \"$C\" -i \"$AP\" -s \"$addr/32\" -j RETURN && iptables -w 2 -A \"$C\" -o \"$AP\" -d \"$addr/32\" -j RETURN; then seen=\"$seen$addr \"; n=$((n+1)); else iptables -w 2 -D \"$C\" -i \"$AP\" -s \"$addr/32\" -j RETURN 2>/dev/null; fi; done; if iptables -w 2 -C tetherctrl_FORWARD -i \"$AP\" -o \"$VPN\" -j \"$C\" && iptables -w 2 -C tetherctrl_FORWARD -i \"$VPN\" -o \"$AP\" -j \"$C\"; then counters=$(iptables -w 2 -L \"$C\" -n -v -x) || { echo CP_ERROR; return; }; printf '%s\\n' \"$counters\" | awk -v ap=\"$AP\" '$3==\"RETURN\" {if($6==ap) print \"CP_UP \"$8\" \"$2; else if($7==ap) print \"CP_DOWN \"$9\" \"$2} ' && echo CP_END || echo CP_ERROR; else echo CP_ERROR; fi; }; " +
                "cleanup(){ [ $dns_udp = 0 ] || gateway_dns -D udp; [ $dns_tcp = 0 ] || gateway_dns -D tcp; policycleanup; statcleanup; [ \"$rev\" = 0 ] || iptables -w 2 -D tetherctrl_FORWARD -i $VPN -o $AP -m conntrack --ctstate ESTABLISHED,RELATED -m comment --comment $TAG -j ACCEPT; [ \"$fwd\" = 0 ] || iptables -w 2 -D tetherctrl_FORWARD -i $AP -o $VPN -m comment --comment $TAG -j ACCEPT; [ \"$r4\" = 0 ] || ip -4 rule del pref $P iif $AP lookup $T; [ \"$r6\" = 0 ] || ip -6 rule del pref $P iif $AP lookup $T; [ \"$t4\" = 0 ] || ip -4 route del default dev $VPN table $T; [ \"$t6\" = 0 ] || ip -6 route del default dev $VPN table $T; }; "+
                "trap 'result=$?; [ $result = 0 ] || echo COLPAK_ROOT_EXIT=$result; cleanup' EXIT; trap 'exit 1' HUP INT TERM; "+
                "[ \"$(id -u)\" = 0 ] || exit 11; "+
                "[ -z \"$(ip -4 rule show | grep \"^$P:\")\" ] && [ -z \"$(ip -6 rule show | grep \"^$P:\")\" ] || exit 12; "+
                "[ -z \"$(ip -4 route show table $T 2>/dev/null)\" ] && [ -z \"$(ip -6 route show table $T 2>/dev/null)\" ] || exit 13; "+
                "ip -4 route add default dev $VPN table $T || exit 14; t4=1; "+
                "ip -6 route add default dev $VPN table $T || exit 15; t6=1; "+
                "ip -4 rule add pref $P iif $AP lookup $T || exit 16; r4=1; "+
                "ip -6 rule add pref $P iif $AP lookup $T || exit 17; r6=1; "+
                "iptables -w 2 -I tetherctrl_FORWARD 2 -i $AP -o $VPN -m comment --comment $TAG -j ACCEPT || exit 18; fwd=1; "+
                "iptables -w 2 -I tetherctrl_FORWARD 2 -i $VPN -o $AP -m conntrack --ctstate ESTABLISHED,RELATED -m comment --comment $TAG -j ACCEPT || exit 19; rev=1; "+
                "if [ $dns_on = 1 ]; then gateway_dns -I udp || exit 20; dns_udp=1; gateway_dns -I tcp || exit 21; dns_tcp=1; fi; "+
                "routes_ok(){\n" +
                "  for family in -4 -6; do\n" +
                "    ip \"$family\" rule show | awk -v p=\"$P:\" -v ap=\"$AP\" -v t=\"$T\" '\n" +
                "      $1==p {for(i=2;i<NF;i++){if($i==\"iif\" && $(i+1)==ap) iface=1; if(($i==\"lookup\" || $i==\"table\") && $(i+1)==t) tab=1}\n" +
                "             if(iface && tab) found=1; iface=tab=0}\n" +
                "      END {exit !found}' || { echo \"Missing $family rule $P for $AP\"; return 1; }\n" +
                "    ip \"$family\" route show table \"$T\" | awk -v vpn=\"$VPN\" '\n" +
                "      $1==\"default\" {for(i=2;i<NF;i++) if($i==\"dev\" && $(i+1)==vpn) found=1}\n" +
                "      END {exit !found}' || { echo \"Missing $family route $T to $VPN\"; return 1; }\n" +
                "  done\n" +
                "  return 0\n" +
                "};\n" +
                "routes_ok || exit 22; echo COLPAK_READY; statinit; policyinit || echo CP_POLICY_INIT_ERROR; if [ \"$sujump$sdjump\" = 11 ]; then sample; else echo CP_ERROR; fi; while read -r line; do case \"$line\" in ping|refresh) ;; policy*) set -- $line; shift; policy \"$@\"; continue;; *) break;; esac; ip link show $VPN >/dev/null 2>&1 && ip link show $AP >/dev/null 2>&1 || break; iptables -w 2 -C tetherctrl_FORWARD -i $AP -o $VPN -m comment --comment $TAG -j ACCEPT >/dev/null 2>&1 && iptables -w 2 -C tetherctrl_FORWARD -i $VPN -o $AP -m conntrack --ctstate ESTABLISHED,RELATED -m comment --comment $TAG -j ACCEPT >/dev/null 2>&1 || break; tick=$((tick+1)); if [ $((tick%3)) = 0 ] || [ \"$line\" = refresh ]; then routes_ok || exit 22; fi; if [ \"$sujump$sdjump\" = 11 ] && { [ $((tick%3)) = 0 ] || [ \"$line\" = refresh ]; }; then if [ \"$line\" = refresh ]; then for addr in $(ip -4 neigh show dev \"$AP\" | awk '/lladdr/ {print $1}' | head -n 32); do case \"$addr\" in *[!0-9.]*|'') continue;; esac; ping -I \"$AP\" -c 1 -W 1 \"$addr\" >/dev/null 2>&1 & done; wait; fi; sample; fi; done" ;
            child=new ProcessBuilder("su","-c",script).redirectErrorStream(true).start();
            synchronized(RootShare.class){if(token!=generation){child.getOutputStream().close();return;}process=child;}
            BufferedReader reader=new BufferedReader(new InputStreamReader(child.getInputStream()));
            long end=android.os.SystemClock.elapsedRealtime()+20000;
            while(current(token) && child.isAlive() && android.os.SystemClock.elapsedRealtime()<end){
                if(reader.ready()){String line=reader.readLine();if("COLPAK_READY".equals(line)){ready=true;break;}if(line!=null&&!devices.accept(line))ProxyService.diagnostic("Root: "+line);}
                else Thread.sleep(100);
            }
            if(!ready){
                // A short-lived su process may exit before the polling loop reads its buffered error.
                String lastError="";
                if(!child.isAlive()){
                    String line;
                    while((line=reader.readLine())!=null){
                        if(!line.isEmpty()){lastError=line;ProxyService.diagnostic("Root: "+line);}
                    }
                    int exitCode=child.exitValue();
                    throw new IOException("Запуск раздачи завершился, код="+exitCode+
                        (lastError.isEmpty()?"":" · "+lastError));
                }
                throw new IOException("Истекло ожидание root и маршрутов (20 секунд)");
            }
            synchronized(RootShare.class){if(token!=generation)return;status="Root-маршруты и IPv4 FORWARD установлены: "+ap+" → "+vpn+" (проверьте клиент)";ProxyService.diagnostic(status); }
            java.util.concurrent.atomic.AtomicReference<String> pending=new java.util.concurrent.atomic.AtomicReference<>();
            Thread drain=new Thread(()->{
                try{
                    String line;
                    while((line=reader.readLine())!=null){
                        if(token!=generation)break;
                        if(line.equals("CP_POLICY_OK") || line.equals("CP_POLICY_ERROR")){
                            String submitted=pending.get();
                            if(line.equals("CP_POLICY_OK") && submitted!=null){
                                ClientLimits.applied=submitted;
                                ClientLimits.status="Правила IPv4 применены";
                            }else{
                                ClientLimits.applied=null;
                                ClientLimits.status="Ошибка применения ограничений";
                            }
                            pending.set(null);
                        }else if(line.equals("CP_POLICY_INIT_ERROR")){
                            ClientLimits.status="Ошибка запуска ограничений";
                        }else if(!devices.accept(line))ProxyService.diagnostic("Root: "+line);
                    }
                }catch(IOException ignored){}
            },"root-device-stats");
            drain.setDaemon(true);
            drain.start();
            for(InetAddress a:Collections.list(NetworkInterface.getByName(ap).getInetAddresses()))if(a instanceof Inet4Address){ClientLimits.startPortal(a);break;}
            OutputStream pipe=child.getOutputStream();long lastStats=-1;
            while(child.isAlive() && PhoneVpnService.running && ProxyService.running && token==generation){
                if(devices.ready() && lastStats!=devices.revision() && pending.get()==null){
                    lastStats=devices.revision();
                    String rules=ClientLimits.desired(devices.snapshot());
                    if(!rules.equals(ClientLimits.applied)){
                        pending.set(rules);
                        ClientLimits.status="Применение ограничений…";
                        pipe.write(("policy"+rules+"\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));
                    }
                }
                pipe.write((refreshRequested.getAndSet(false)?"refresh\n":"ping\n").getBytes(java.nio.charset.StandardCharsets.US_ASCII));pipe.flush();Thread.sleep(1000);
            }
        }catch(Exception e){synchronized(RootShare.class){if(token==generation){status="Root: "+e.getMessage();ProxyService.diagnostic(status); }}}
        finally{
            if(child!=null){try{child.getOutputStream().close();}catch(Exception ignored){}try{if(!child.waitFor(5,TimeUnit.SECONDS))child.destroy();}catch(Exception ignored){}}
            // Resume waiting only after an active hotspot disappeared. A denied
            // root request or a route failure must not trigger repeated prompts.
            boolean disconnected=false;
            if(ready && current(token)){
                try{disconnected=hotspot()==null;}catch(Exception ignored){}
            }
            synchronized(RootShare.class){
                if(process==child)process=null;
                busy=false;
                ClientLimits.stopPortal();
                ClientLimits.status="Ограничения не запущены";
                devices.stop();
                boolean newSession=token!=generation;
                if(requested && (newSession || disconnected) && PhoneVpnService.running && ProxyService.running){
                    start();
                }else{
                    requested=false;
                    if(!newSession && status.startsWith("Root-маршруты"))
                        status="Раздача остановлена. Проверьте журнал";
                }
            }
        }
    }

    static synchronized void stop(){
        requested=false;
        ++generation;
        RootShare.class.notifyAll();
        devices.stop();
        status="Root-раздача выключена";
        ProxyService.diagnostic(status);
        if(process!=null)try{process.getOutputStream().close();}catch(IOException ignored){}
    }
}
