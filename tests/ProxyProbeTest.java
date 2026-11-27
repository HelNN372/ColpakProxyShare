import ru.colpak.share.ProxyProbe;
import java.net.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.*;

public class ProxyProbeTest {
    public static void main(String[] args) throws Exception {
        for(boolean auth:new boolean[]{false,true}) {
            try(ServerSocket listener=new ServerSocket(0,1,InetAddress.getByName("127.0.0.1"))) {
                CompletableFuture<String> request=new CompletableFuture<>();
                Thread mock=new Thread(()->{
                    try(Socket socket=listener.accept()) {
                        socket.setSoTimeout(3000); ByteArrayOutputStream bytes=new ByteArrayOutputStream();
                        while(bytes.size()<16384) {
                            int c=socket.getInputStream().read();if(c<0)break;bytes.write(c);
                            String value=new String(bytes.toByteArray(),StandardCharsets.ISO_8859_1);
                            if(value.endsWith("\r\n\r\n")){request.complete(value);break;}
                        }
                        socket.getOutputStream().write("HTTP/1.1 407 Proxy Authentication Required\r\nContent-Length: 0\r\n\r\n".getBytes(StandardCharsets.ISO_8859_1));
                    }catch(Exception e){request.completeExceptionally(e);}
                });mock.start();
                try{ProxyProbe.check(listener.getLocalPort(),auth,"tester","test-password");throw new AssertionError("probe accepted 407");}
                catch(IOException expected){if(!expected.getMessage().contains("407"))throw expected;}
                String header=request.get(3,TimeUnit.SECONDS);
                if(!header.startsWith("CONNECT www.google.com:443 HTTP/1.1\r\n"))throw new AssertionError("wrong destination");
                if(auth && !header.contains("Proxy-Authorization: Basic dGVzdGVyOnRlc3QtcGFzc3dvcmQ=\r\n"))throw new AssertionError("missing auth");
                if(!auth && header.contains("Proxy-Authorization"))throw new AssertionError("credentials leaked in no-auth mode");
                mock.join(1000);
            }
        }
        System.out.println("PASS probe modes: correct CONNECT, optional authorization, 407 rejection without direct fallback");
    }
}
