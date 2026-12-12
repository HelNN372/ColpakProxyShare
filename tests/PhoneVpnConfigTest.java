import ru.colpak.share.PhoneVpnConfig;
import org.json.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

public class PhoneVpnConfigTest {
    public static void main(String[] args)throws Exception {
        JSONObject config=PhoneVpnConfig.build(32808,true,"tester","test-password");
        if(config.getJSONArray("inbounds").length()!=1 || !config.getJSONArray("inbounds").getJSONObject(0).getString("type").equals("tun"))throw new AssertionError("phone VPN must use TUN, not a second proxy listener");
        JSONObject out=config.getJSONArray("outbounds").getJSONObject(0);
        if(!out.getString("type").equals("socks") || !out.getString("server").equals("127.0.0.1") || out.getInt("server_port")!=32808)throw new AssertionError("must reuse existing proxy");
        if(!out.getString("username").equals("tester"))throw new AssertionError("auth");
        JSONObject open=PhoneVpnConfig.build(32808,false,"","");if(open.getJSONArray("outbounds").getJSONObject(0).has("username"))throw new AssertionError("no-auth mode");
        for(String[] ranges:new String[][]{PhoneVpnConfig.LAN4,PhoneVpnConfig.LAN6})for(String cidr:ranges)if(java.net.InetAddress.getByName(cidr.split("/")[0]).isLoopbackAddress())throw new AssertionError("Android forbids explicit loopback exclusion routes");
        JSONObject compatible=PhoneVpnConfig.build(32808,true,"tester","test-password",true);
        if(compatible.getJSONArray("inbounds").getJSONObject(0).getInt("mtu")!=1280)throw new AssertionError("compat MTU");
        JSONObject dns=compatible.getJSONObject("dns");
        if(!dns.getString("strategy").equals("ipv4_only") || !dns.getJSONArray("servers").getJSONObject(0).getString("detour").equals("shared-proxy"))throw new AssertionError("DNS must stay inside proxy");
        if(compatible.getJSONArray("outbounds").length()!=1)throw new AssertionError("no direct bypass");
        Files.write(Paths.get("tests/phone-vpn-compatible.json"),compatible.toString(2).getBytes(StandardCharsets.UTF_8));
        Files.write(Paths.get("tests/phone-vpn-compatible-open.json"),PhoneVpnConfig.build(32808,false,"","",true).toString(2).getBytes(StandardCharsets.UTF_8));
        JSONObject udpEnabled=PhoneVpnConfig.build(32808,true,"tester","test-password",true,true);
        if(!udpEnabled.getJSONObject("dns").similar(dns))throw new AssertionError("UDP toggle must preserve compatibility DNS");
        Files.write(Paths.get("tests/phone-vpn-compatible-udp443.json"),udpEnabled.toString(2).getBytes(StandardCharsets.UTF_8));
        if(open.has("dns") || open.getJSONObject("route").has("rules"))throw new AssertionError("full mode must preserve original networking");
        JSONObject split=PhoneVpnConfig.build(32808,false,"","",true,true,
            java.util.Collections.singletonList("ru"),java.util.Arrays.asList("127.0.0.1","127.0.0.1"),true);
        if(split.getJSONArray("inbounds").getJSONObject(0).getInt("mtu")!=1500)throw new AssertionError("root MTU");
        Files.write(Paths.get("tests/phone-vpn-split.json"),split.toString(2).getBytes(StandardCharsets.UTF_8));
        JSONObject dual=PhoneVpnConfig.build(32808,false,"","",false,true,
            java.util.Collections.singletonList("ru"),java.util.Collections.singletonList("127.0.0.1"));
        if(dual.getJSONObject("dns").has("strategy") || dual.getJSONObject("dns").getJSONArray("rules").length()!=1)
            throw new AssertionError("domain exceptions must preserve dual-stack DNS");
        JSONArray routes=dual.getJSONObject("route").getJSONArray("rules");
        for(int i=0;i<routes.length();i++)if(routes.getJSONObject(i).optInt("ip_version")==6)
            throw new AssertionError("unexpected IPv6 block");
        long total=0;
        for(String cidr:PhoneVpnConfig.publicIpv4Routes()) {
            String[] p=cidr.split("/");int prefix=Integer.parseInt(p[1]);total+=1L<<(32-prefix);
            String[] octets=p[0].split("\\.");long start=0;for(String octet:octets)start=(start<<8)|Integer.parseInt(octet);
            long end=start+(1L<<(32-prefix))-1;
            for(long[] blocked:new long[][]{{0x0a000000L,0x0affffffL},{0x7f000000L,0x7fffffffL},{0xa9fe0000L,0xa9feffffL},{0xac100000L,0xac1fffffL},{0xc0a80000L,0xc0a8ffffL}})if(start<=blocked[1] && end>=blocked[0])throw new AssertionError("LAN overlap");
        }
        if(total!=(1L<<32)-(1L<<24)*2-(1L<<20)-(1L<<16)*2)throw new AssertionError("IPv4 route coverage");
        Files.write(Paths.get("tests/phone-vpn.json"),config.toString(2).getBytes(StandardCharsets.UTF_8));
        Files.write(Paths.get("tests/phone-vpn-open.json"),open.toString(2).getBytes(StandardCharsets.UTF_8));
        System.out.println("PASS phone VPN config: TUN to shared SOCKS5, auth and complete public IPv4 coverage excluding LAN");
    }
}
