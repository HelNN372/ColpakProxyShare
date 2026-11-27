import ru.colpak.share.LinkParser;
import org.json.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

public class ParserTest {
    private static int tests=0;
    static void check(boolean v,String message){tests++;if(!v)throw new AssertionError(message);}
    static void reject(String link) throws Exception {try{LinkParser.parse(link);throw new AssertionError("Accepted invalid link");}catch(IllegalArgumentException expected){tests++;}}
    public static void main(String[] args) throws Exception {
        String uuid="bf000d23-0752-40b4-affe-68f7707a9661";
        String key=args.length>0?args[0]:"2sSOBIdy5f8ZP31Ixmr8H5pQeg6lxXxFaJ_c5fKlHRI";
        String grpc="vless://"+uuid+"@127.0.0.1:24443?security=reality&type=grpc&serviceName=colpak&sni=localhost&pbk="+key+"&sid=0123456789abcdef&fp=chrome#Reality%20gRPC";
        JSONObject p=LinkParser.parse(grpc), o=p.getJSONObject("outbound");
        check(o.getJSONObject("transport").getString("service_name").equals("colpak"),"grpc service");
        check(o.getJSONObject("tls").getJSONObject("reality").getString("public_key").equals(key),"public key");
        check(p.getString("name").equals("Reality gRPC"),"fragment decode");
        JSONObject config=LinkParser.config(p,20808,"tester","test-password");
        Files.write(Paths.get("tests/reality-client.json"),config.toString(2).getBytes(StandardCharsets.UTF_8));
        JSONObject open=LinkParser.config(p,20812,"","",false);
        check(!open.getJSONArray("inbounds").getJSONObject(0).has("users"),"no authentication header required in open mode");
        check(config.getJSONArray("inbounds").getJSONObject(0).getJSONArray("users").length()==1,"authenticated mode preserved");
        check(open.getJSONObject("route").getJSONArray("rules").getJSONObject(0).getString("action").equals("reject"),"private-network restriction preserved");
        Files.write(Paths.get("tests/reality-open-client.json"),open.toString(2).getBytes(StandardCharsets.UTF_8));
        JSONObject h=LinkParser.parse("hy2://a%3Ab%2Bc@127.0.0.1:24444?sni=localhost&insecure=1&obfs=salamander&obfs-password=obfssecret#HY2");
        check(h.getJSONObject("outbound").getString("password").equals("a:b+c"),"password decoding");
        check(h.getJSONObject("outbound").getJSONObject("tls").getBoolean("insecure"),"insecure explicit");
        Files.write(Paths.get("tests/hy2-client.json"),LinkParser.config(h,20809,"tester","test-password").toString(2).getBytes(StandardCharsets.UTF_8));
        Files.write(Paths.get("tests/hy2-open-client.json"),LinkParser.config(h,20813,"","",false).toString(2).getBytes(StandardCharsets.UTF_8));
        JSONObject ipv6=LinkParser.parse("hysteria2://secret@[2001:db8::1]:443?sni=example.org&mport=443,5000-5010");
        check(ipv6.getJSONObject("outbound").getString("server").equals("2001:db8::1"),"ipv6");
        check(ipv6.getJSONObject("outbound").getJSONArray("server_ports").getString(1).equals("5000:5010"),"port hopping");
        Files.write(Paths.get("tests/hopping-client.json"),LinkParser.config(ipv6,20810,"tester","test-password").toString(2).getBytes(StandardCharsets.UTF_8));
        JSONObject ws=LinkParser.parse("vless://"+uuid+"@example.org:443?security=tls&type=ws&host=cdn.example.org&path=%2Fpath%3Fed%3D2048#Test+name");
        check(ws.getString("name").equals("Test+name"),"plus preserved");
        check(ws.getJSONObject("outbound").getJSONObject("transport").getString("path").equals("/path?ed=2048"),"path decode");
        Files.write(Paths.get("tests/ws-client.json"),LinkParser.config(ws,20811,"tester","test-password").toString(2).getBytes(StandardCharsets.UTF_8));
        check(LinkParser.parseMany(grpc+"\n"+h.getString("link")).size()==2,"multiple");
        check(LinkParser.parseMany(Base64.getEncoder().encodeToString(grpc.getBytes(StandardCharsets.UTF_8))).size()==1,"base64");
        check(LinkParser.parseMany(Base64.getUrlEncoder().withoutPadding().encodeToString(grpc.getBytes(StandardCharsets.UTF_8))).size()==1,"base64url");
        reject(grpc.replace("type=grpc","type=unsupported-transport"));
        check(LinkParser.parse(grpc.replace("type=grpc","type=grpc&mode=multi")).getJSONObject("outbound").getJSONObject("transport").getBoolean("multi_mode"),"gRPC multi supported");
        reject(grpc.replace("sid=0123456789abcdef","sid=abc"));
        reject(grpc.replace(uuid,"1-1-1-1-1"));
        reject(grpc.replace("127.0.0.1:24443","127.0.0.1:99999"));
        reject("hy2://secret@example.org?security=none");
        reject("hy2://secret@example.org?pinSHA256=123");
        reject("hy2://secret@example.org?obfs=salamander");
        try{LinkParser.config(p,80,"tester","test");throw new AssertionError("privileged port accepted");}catch(IllegalArgumentException ok){tests++;}
        try{LinkParser.config(p,10808,"tester","");throw new AssertionError("empty password accepted");}catch(IllegalArgumentException ok){tests++;}
        try{LinkParser.parseMany(grpc+"\ninvalid");throw new AssertionError("partial invalid import accepted");}catch(IllegalArgumentException ok){tests++;}
        System.out.println("Parser/config assertions passed: "+tests);
    }
}
