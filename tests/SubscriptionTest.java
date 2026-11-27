import ru.colpak.share.*;
import org.json.*;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPOutputStream;

public class SubscriptionTest {
    static int assertions=0;
    static void check(boolean value,String message){assertions++;if(!value)throw new AssertionError(message);}
    static final String LINK="vless://bf000d23-0752-40b4-affe-68f7707a9661@localhost:443?security=tls#Germany";
    static byte[] gzip(String value)throws Exception{ByteArrayOutputStream out=new ByteArrayOutputStream();try(GZIPOutputStream zip=new GZIPOutputStream(out)){zip.write(value.getBytes(StandardCharsets.UTF_8));}return out.toByteArray();}
    static void reject(String value,String expected)throws Exception{try{SubscriptionFetcher.parse(value);throw new AssertionError("accepted "+value);}catch(IOException e){check(e.getMessage().contains(expected),"error should explain "+expected);}}
    static class Mock extends HttpURLConnection {
        Mock(URL u){super(u);}
        public void connect(){} public boolean usingProxy(){return false;} public void disconnect(){}
        public int getResponseCode(){return url.getPath().equals("/error")?403:url.getPath().startsWith("/redirect")?302:200;}
        public String getHeaderField(String field){
            if(url.getPath().equals("/metadata")){
                if(field.equalsIgnoreCase("Profile-Title"))return "base64:0JrQvtC70L/QsNC6";
                if(field.equalsIgnoreCase("Subscription-Userinfo"))return "upload=1; download=12; total=100; expire=1790951622";
            }
            if(field.equalsIgnoreCase("Location"))return url.getPath().equals("/redirect-http")?"http://fixture.test/plain":"/plain";return null;}
        public String getContentEncoding(){return url.getPath().equals("/gzip")?"gzip":null;}
        public long getContentLengthLong(){return -1;}
        public InputStream getInputStream()throws IOException{try{
            if(url.getPath().equals("/gzip"))return new ByteArrayInputStream(gzip(LINK));
            if(url.getPath().equals("/large"))return new ByteArrayInputStream(new byte[2*1024*1024+1]);
            return new ByteArrayInputStream(LINK.getBytes(StandardCharsets.UTF_8));
        }catch(Exception e){throw new IOException(e);}}
    }
    public static void main(String[] args)throws Exception {
        URL.setURLStreamHandlerFactory(protocol->protocol.equals("https")?new URLStreamHandler(){protected URLConnection openConnection(URL u){return new Mock(u);}}:null);
        check(SubscriptionFetcher.parse(LINK).profiles.size()==1,"plain URI");
        String list=LINK+"\n"+"hy2://secret@example.org#Finland\nvmess://unsupported\n";
        SubscriptionFetcher.Result mixed=SubscriptionFetcher.parse(list);check(mixed.profiles.size()==2 && mixed.skipped==1,"mixed supported protocols");
        check(mixed.profiles.get(1).getString("name").equals("Finland"),"location names");
        check(SubscriptionFetcher.parse(Base64.getEncoder().encodeToString(list.getBytes(StandardCharsets.UTF_8))).profiles.size()==2,"base64");
        check(SubscriptionFetcher.parse(Base64.getUrlEncoder().withoutPadding().encodeToString(list.getBytes(StandardCharsets.UTF_8))).profiles.size()==2,"base64url");
        reject("<html><a href='https://example.org'>site</a></html>","HTML");reject("{\"outbounds\":[]}","JSON");reject("proxies:\n - type: vless","YAML");
        SubscriptionStatus header=SubscriptionFetcher.fetch("https://fixture.test/metadata").status;
        check(header.title.equals("Колпак"),"base64 header title");
        check(header.usedBytes==13 && header.limitBytes==100 && header.expirySeconds==1790951622,"headers carry traffic and expiry");
        String body="#profile-title: Мой VPN\n#subscription-userinfo: upload=10; download=20; total=0; expire=0\n"+LINK;
        for(String encoded:Arrays.asList(body,Base64.getEncoder().encodeToString(body.getBytes(StandardCharsets.UTF_8)),
                "#profile-title: Мой VPN\n#subscription-userinfo: upload=10; download=20; total=0; expire=0\n"+Base64.getEncoder().encodeToString(LINK.getBytes(StandardCharsets.UTF_8)))){
            SubscriptionStatus status=SubscriptionFetcher.parse(encoded).status;
            check(status.title.equals("Мой VPN") && status.usedBytes==30 && status.limitBytes==0 && status.expirySeconds==0,"body metadata with plain and base64 URI lists");
        }
        SubscriptionStatus bad=SubscriptionFetcher.parse("#subscription-userinfo: upload=oops; download=5; total=-1; expire=999999999999999999\n"+LINK).status;
        check(bad.usedBytes==-1 && bad.limitBytes==-1 && bad.expirySeconds==-1,"invalid fields remain unknown");
        check(SubscriptionFetcher.parse(LINK).status.expirySeconds==-1,"missing expiry stays unknown");
        check(SubscriptionFetcher.download("https://fixture.test/plain").equals(LINK),"HTTPS body");
        check(SubscriptionFetcher.download("https://fixture.test/redirect").equals(LINK),"relative HTTPS redirect");
        check(SubscriptionFetcher.download("https://fixture.test/gzip").equals(LINK),"gzip body");
        try{SubscriptionFetcher.download("https://fixture.test/redirect-http");throw new AssertionError("HTTP downgrade");}catch(IOException e){check(e.getMessage().contains("HTTPS"),"HTTP downgrade blocked");}
        try{SubscriptionFetcher.download("https://fixture.test/error");throw new AssertionError("error accepted");}catch(IOException e){check(e.getMessage().contains("403"),"HTTP error explained");}
        try{SubscriptionFetcher.download("https://fixture.test/large");throw new AssertionError("large accepted");}catch(IOException e){check(e.getMessage().contains("2 МБ"),"size limit");}
        try(ServerSocket listener=new ServerSocket(0,2,InetAddress.getByName("127.0.0.1"))){
            JSONObject profile=LinkParser.parse(LINK.replace("localhost:443","localhost:"+listener.getLocalPort()));
            List<String> lines=new ArrayList<>();JSONObject runtime=ServerResolver.prepare(profile,lines::add);
            check(runtime.getJSONObject("outbound").getString("server").equals("127.0.0.1"),"system DNS and TCP selection");
            check(profile.getJSONObject("outbound").getString("server").equals("localhost"),"stored domain preserved");
            check(runtime.getJSONObject("outbound").getJSONObject("tls").getString("server_name").equals("localhost"),"SNI preserved");
            check(lines.stream().anyMatch(line->line.contains("TCP-порт сервера доступен")),"TCP preflight logged");
            JSONObject grpc=LinkParser.parse(LINK.replace("localhost:443","localhost:"+listener.getLocalPort()).replace("?security=tls","?security=tls&type=grpc&serviceName=svc"));
            JSONObject resolved=ServerResolver.prepare(grpc,lines::add);
            check(resolved.getJSONObject("outbound").getJSONObject("transport").getString("authority").equals("localhost"),"gRPC authority preserved while dial address resolves to IP");
            check(!grpc.getJSONObject("outbound").getJSONObject("transport").has("authority"),"runtime host changes do not edit saved profile");
        }
        System.out.println("PASS subscription parsing, HTTPS redirects/gzip/errors/limits, Android-style system DNS runtime preparation: "+assertions+" assertions");
    }
}
