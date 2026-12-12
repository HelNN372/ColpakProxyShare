package ru.colpak.share;

import org.json.*;
import java.util.*;

public final class PhoneVpnConfig {
    // Android rejects explicit loopback VPN routes; the system's local table handles those.
    public static final String[] LAN4={"10.0.0.0/8","172.16.0.0/12","192.168.0.0/16","169.254.0.0/16"};
    public static final String[] LAN6={"fc00::/7","fe80::/10"};
    static final String TUN_DNS="172.19.0.1";
    public static final int COMPAT_MTU=1280;
    public static JSONObject build(int port,boolean authenticate,String user,String password)throws Exception {return build(port,authenticate,user,password,false);}
    public static JSONObject build(int port,boolean authenticate,String user,String password,boolean compatible)throws Exception {
        return build(port,authenticate,user,password,compatible,!compatible);
    }
    public static JSONObject build(int port,boolean authenticate,String user,String password,boolean compatible,boolean allowUdp443)throws Exception {
        return build(port,authenticate,user,password,compatible,allowUdp443,Collections.emptyList());
    }
    public static JSONObject build(int port,boolean authenticate,String user,String password,boolean compatible,boolean allowUdp443,List<String> directDomains)throws Exception {
        return build(port,authenticate,user,password,compatible,allowUdp443,directDomains,Collections.emptyList());
    }
    public static JSONObject build(int port,boolean authenticate,String user,String password,boolean compatible,boolean allowUdp443,List<String> directDomains,List<String> systemDns)throws Exception {
        return build(port,authenticate,user,password,compatible,allowUdp443,directDomains,systemDns,false);
    }
    // Forwarded Wi-Fi clients can send full Ethernet-sized packets before PMTU discovery.
    public static int tunMtu(boolean compatible,boolean root){return compatible && !root ? COMPAT_MTU : 1500;}
    public static JSONObject build(int port,boolean authenticate,String user,String password,boolean compatible,boolean allowUdp443,List<String> directDomains,List<String> systemDns,boolean root)throws Exception {
        if(port<1024 || port>65535)throw new IllegalArgumentException("Некорректный порт локального SOCKS5");
        JSONObject socks=new JSONObject().put("type","socks").put("tag","shared-proxy").put("server","127.0.0.1").put("server_port",port).put("version","5");
        if(authenticate){if(user.isEmpty() || password.isEmpty())throw new IllegalArgumentException("Не заданы данные SOCKS5");socks.put("username",user).put("password",password);}
        JSONObject tun=new JSONObject().put("type","tun").put("tag","phone-vpn").put("interface_name","colpak-vpn").put("mtu",tunMtu(compatible,root))
            .put("address",new JSONArray().put("172.19.0.1/30").put("fdfe:dcba:9876::1/126")).put("stack","gvisor").put("auto_route",false);
        JSONObject config=new JSONObject().put("log",new JSONObject().put("level","info").put("timestamp",false))
            .put("inbounds",new JSONArray().put(tun)).put("outbounds",new JSONArray().put(socks))
            .put("route",new JSONObject().put("final","shared-proxy"));
        JSONArray rules=new JSONArray();
        if(compatible || !directDomains.isEmpty()){
            JSONObject dns=new JSONObject().put("servers",new JSONArray().put(new JSONObject().put("type","https").put("tag","vpn-dns").put("server","1.1.1.1").put("server_port",443).put("path","/dns-query").put("tls",new JSONObject().put("enabled",true).put("server_name","cloudflare-dns.com")).put("detour","shared-proxy")))
                .put("final","vpn-dns").put("rules",new JSONArray());
            rules.put(new JSONObject().put("port",53).put("action","hijack-dns"));
            if(compatible){
                dns.put("strategy","ipv4_only");
                dns.getJSONArray("rules").put(new JSONObject().put("query_type",new JSONArray().put("AAAA").put("HTTPS"))
                    .put("action","predefined").put("rcode","NOERROR"));
                rules.put(new JSONObject().put("ip_version",6).put("action","reject").put("no_drop",true));
            }
            if(!directDomains.isEmpty() && !systemDns.isEmpty()){
                JSONArray servers=dns.getJSONArray("servers");
                for(int i=0;i<systemDns.size();i++)servers.put(new JSONObject().put("type","udp").put("tag","system-dns-"+i).put("server",systemDns.get(i)).put("server_port",53));
                JSONArray exactDns=new JSONArray(),suffixDns=new JSONArray();
                for(String domain:directDomains){exactDns.put(domain);suffixDns.put("."+domain);}
                JSONArray dnsRules=dns.getJSONArray("rules");
                dnsRules.put(new JSONObject().put("domain",exactDns).put("domain_suffix",suffixDns).put("action","route").put("server","system-dns-0"));
                dns.put("independent_cache",true).put("reverse_mapping",true);
            }
            config.put("dns",dns);
        }
        if(!allowUdp443){
            rules.put(new JSONObject().put("network","udp").put("port",443).put("action","reject").put("no_drop",true));
        }
        if(!directDomains.isEmpty()){
            JSONArray exact=new JSONArray(),suffix=new JSONArray();
            for(String domain:directDomains){exact.put(domain);suffix.put("."+domain);}
            config.getJSONArray("outbounds").put(new JSONObject().put("type","direct").put("tag","root-direct").put("domain_resolver",systemDns.isEmpty()?"vpn-dns":"system-dns-0"));
            // Apply exclusions to handset and forwarded hotspot traffic.
            rules.put(new JSONObject().put("action","sniff").put("timeout","300ms"));
            JSONArray match=new JSONArray()
                .put(new JSONObject().put("domain",exact).put("domain_suffix",suffix));
            rules.put(new JSONObject().put("type","logical").put("mode","and").put("rules",match).put("action","route").put("outbound","root-direct"));
        }
        if(rules.length()>0)config.getJSONObject("route").put("rules",rules);
        return config;
    }
    // Complement of private IPv4 routes for Android 8-12, which lacks excludeRoute().
    public static List<String> publicIpv4Routes(){
        long[][] blocked={{0x0a000000L,0x0affffffL},{0x7f000000L,0x7fffffffL},{0xa9fe0000L,0xa9feffffL},{0xac100000L,0xac1fffffL},{0xc0a80000L,0xc0a8ffffL}};
        List<String> result=new ArrayList<>();long start=0;
        for(long[] range:blocked){appendRange(result,start,range[0]-1);start=range[1]+1;}appendRange(result,start,0xffffffffL);return result;
    }
    private static void appendRange(List<String> out,long start,long end){
        while(start<=end){int power=start==0?32:Math.min(32,Long.numberOfTrailingZeros(start));long remaining=end-start+1;while((1L<<power)>remaining)power--;
            out.add(((start>>>24)&255)+"."+((start>>>16)&255)+"."+((start>>>8)&255)+"."+(start&255)+"/"+(32-power));start+=1L<<power;}
    }
}
