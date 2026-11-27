import ru.colpak.share.*;
import org.json.*;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;
import java.net.URLEncoder;

public class XrayConfigTest {
    static int checks=0;
    static void check(boolean v,String s){checks++;if(!v)throw new AssertionError(s);}
    static final String UUID="bf000d23-0752-40b4-affe-68f7707a9661";
    static final String KEY="2sSOBIdy5f8ZP31Ixmr8H5pQeg6lxXxFaJ_c5fKlHRI";
    static String base(int port,String transport){return "vless://"+UUID+"@127.0.0.1:"+port+"?security=reality&type="+transport+"&sni=localhost&pbk="+KEY+"&sid=0123456789abcdef&fp=chrome";}
    static void save(String name,JSONObject p,int port)throws Exception {Files.write(Paths.get("tests/"+name+".json"),LinkParser.engineConfig(p,port,"tester","test-password",true).toString(2).getBytes(StandardCharsets.UTF_8));}
    public static void main(String[] args)throws Exception {
        JSONObject grpc=LinkParser.parse(base(24443,"grpc")+"&serviceName=colpak");save("xray-grpc-client",grpc,20820);
        int port=20821;
        for(String mode:new String[]{"auto","packet-up","stream-up","stream-one"}) {
            JSONObject p=LinkParser.parse(base(24445,"xhttp")+"&mode="+mode+"&path=%2Fxhttp&host=localhost");
            JSONObject c=LinkParser.engineConfig(p,port,"tester","test-password",true),stream=c.getJSONArray("outbounds").getJSONObject(1).getJSONObject("streamSettings");
            check(stream.getString("network").equals("xhttp"),"XHTTP engine");
            check(stream.getJSONObject("xhttpSettings").getString("mode").equals(mode),"XHTTP mode");
            check(stream.getJSONObject("realitySettings").getString("password").equals(KEY),"Reality password");
            save("xray-xhttp-"+mode+"-client",p,port++);
        }
        JSONObject tcp=LinkParser.parse(base(24446,"tcp")+"&flow=xtls-rprx-vision");save("xray-tcp-client",tcp,20825);
        JSONObject extra=new JSONObject().put("xmux",new JSONObject().put("maxConcurrency","4-8")).put("noGRPCHeader",true);
        JSONObject p=LinkParser.parse(base(24445,"xhttp")+"&mode=stream-one&path=%2Fxhttp&extra="+URLEncoder.encode(extra.toString(),"UTF-8"));
        JSONObject c=LinkParser.engineConfig(p,20826,"","",false);
        Files.write(Paths.get("tests/xray-open-client.json"),c.toString(2).getBytes(StandardCharsets.UTF_8));
        check(c.getJSONArray("outbounds").getJSONObject(1).getJSONObject("streamSettings").getJSONObject("xhttpSettings").getJSONObject("extra").getBoolean("noGRPCHeader"),"extra JSON");
        check(c.getJSONArray("inbounds").getJSONObject(0).getJSONObject("settings").getString("auth").equals("noauth"),"noauth");
        check(c.getJSONArray("outbounds").getJSONObject(0).getString("protocol").equals("blackhole"),"no direct fallback");
        JSONObject multi=LinkParser.parse(base(24443,"grpc")+"&mode=multi&authority=test.example&serviceName=svc");
        JSONObject gs=LinkParser.engineConfig(multi,20827,"","",false).getJSONArray("outbounds").getJSONObject(1).getJSONObject("streamSettings").getJSONObject("grpcSettings");
        check(gs.getBoolean("multiMode"),"gRPC multi");check(gs.getString("authority").equals("test.example"),"gRPC authority");
        SubscriptionFetcher.Result subscription=SubscriptionFetcher.parse(base(24445,"xhttp")+"&mode=auto#Germany\n"+base(24443,"grpc")+"#Finland\n"+base(24443,"unknown"));
        check(subscription.profiles.size()==2 && subscription.skipped==1,"bad transport cannot reject whole subscription");
        check(!subscription.warnings.isEmpty(),"skipped warnings shown");
        System.out.println("PASS XHTTP/gRPC/Reality configuration and partial subscription import: "+checks+" assertions");
    }
}
