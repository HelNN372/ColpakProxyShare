package ru.colpak.share;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

/** Read-only PAC endpoint. Never serves credentials or forwards arbitrary HTTP requests. */
final class PacServer implements Closeable {
    private final ServerSocket listener;
    private final int proxyPort;
    private volatile boolean closed;
    private volatile Socket client;
    volatile String domain="";

    PacServer(int proxyPort) throws IOException {
        this.proxyPort=proxyPort;
        ServerSocket socket=new ServerSocket();
        try {
            socket.bind(new InetSocketAddress("0.0.0.0",10810),8);
        } catch(IOException preferredBusy) {
            socket.close();
            socket=new ServerSocket();
            try { socket.bind(new InetSocketAddress("0.0.0.0",0),8); }
            catch(IOException failed){socket.close();throw failed;}
        }
        listener=socket;
        Thread thread=new Thread(this::serve,"colpak-pac");
        thread.setDaemon(true);
        thread.start();
    }
    int port(){return listener.getLocalPort();}
    static boolean local(InetAddress ip){
        return ip instanceof Inet4Address && (ip.isSiteLocalAddress() || ip.isLinkLocalAddress() || ip.isLoopbackAddress());
    }
    static String script(InetAddress ip,int port){
        if(!local(ip) || port<1 || port>65535)throw new IllegalArgumentException("Invalid PAC endpoint");
        return "function FindProxyForURL(url, host) { return \"PROXY "+ip.getHostAddress()+":"+port+"\"; }\n";
    }
    private void serve(){
        while(!closed){
            try(Socket s=listener.accept()){
                client=s;
                if(closed || !local(s.getInetAddress()) || !local(s.getLocalAddress()))continue;
                s.setSoTimeout(1000);
                InputStream in=s.getInputStream();
                ByteArrayOutputStream request=new ByteArrayOutputStream();
                int end=0; long deadline=System.nanoTime()+2_000_000_000L;
                while(request.size()<8192 && System.nanoTime()<deadline){
                    int b=in.read();if(b<0)break;request.write(b);
                    end=(end<<8)|b;
                    if(end==0x0d0a0d0a)break;
                }
                if(end!=0x0d0a0d0a)continue;
                String first=new String(request.toByteArray(),StandardCharsets.US_ASCII).split("\r\n",2)[0];
                boolean ok=first.matches("(GET|HEAD) /(?:proxy\\.pac|wpad\\.dat) HTTP/1\\.[01]");
                String name=domain;
                boolean named=!name.isEmpty() && CloudflareDdns.validDomain(name) &&
                    new String(request.toByteArray(),StandardCharsets.US_ASCII).toLowerCase(java.util.Locale.ROOT).contains("\r\nhost: "+name.toLowerCase(java.util.Locale.ROOT)+":"+port()+"\r\n");
                String pac=named?"function FindProxyForURL(url, host) { return \"PROXY "+name+":"+proxyPort+"\"; }\n":script(s.getLocalAddress(),proxyPort);
                byte[] body=(ok?pac:"Not found\n").getBytes(StandardCharsets.US_ASCII);
                OutputStream out=s.getOutputStream();
                String headers="HTTP/1.1 "+(ok?"200 OK":"404 Not Found")+"\r\nContent-Type: "+(ok?"application/x-ns-proxy-autoconfig":"text/plain")+"\r\nContent-Length: "+body.length+"\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n";
                out.write(headers.getBytes(StandardCharsets.US_ASCII));
                if(!first.startsWith("HEAD "))out.write(body);
                out.flush();
            }catch(IOException ignored){if(closed)return;}
            finally{client=null;}
        }
    }
    @Override public void close(){
        closed=true;
        try{listener.close();}catch(IOException ignored){}
        Socket s=client;if(s!=null)try{s.close();}catch(IOException ignored){}
    }
}
