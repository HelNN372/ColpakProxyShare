package ru.colpak.share;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

/** Read-only PAC endpoint. Never serves credentials or forwards arbitrary HTTP requests. */
final class PacServer implements Closeable {
    private final ServerSocket listener;
    private final int proxyPort;
    private final java.util.function.Supplier<String> bypass;
    private volatile boolean closed;
    private volatile Socket client;
    volatile String domain="";

    PacServer(int proxyPort,java.util.function.Supplier<String> bypass) throws IOException {
        this.proxyPort=proxyPort;this.bypass=bypass;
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
    static final String BYPASS_RU="pac_bypass_ru", BYPASS_CUSTOM="pac_bypass_custom";
    static String normalizeDomains(String raw){
        java.util.LinkedHashSet<String> domains=new java.util.LinkedHashSet<>();
        for(String value:raw.split("[,;\\s]+")){
            String name=value.trim().toLowerCase(java.util.Locale.ROOT);
            if(name.isEmpty())continue;
            if(name.startsWith("*."))name=name.substring(2);
            else if(name.startsWith("."))name=name.substring(1);
            if(name.endsWith("."))name=name.substring(0,name.length()-1);
            name=java.net.IDN.toASCII(name,java.net.IDN.USE_STD3_ASCII_RULES);
            if(name.length()>253 || !name.matches("[a-z0-9-]+(?:\\.[a-z0-9-]+)*"))throw new IllegalArgumentException("Некорректный домен: "+value);
            domains.add(name);
            if(domains.size()>100)throw new IllegalArgumentException("Максимум 100 исключений");
        }
        return String.join(",",domains);
    }
    static String script(String host,int port,String rules){
        if(port<1 || port>65535 || !host.matches("[a-zA-Z0-9.-]+"))throw new IllegalArgumentException("Invalid PAC endpoint");
        StringBuilder out=new StringBuilder("function FindProxyForURL(url, host) {\n");
        String normalized=normalizeDomains(rules);
        if(!normalized.isEmpty()){
            out.append("  host = host.toLowerCase(); if (host.charAt(host.length-1) === '.') host = host.slice(0,-1);\n");
            for(String name:normalized.split(",")){
                out.append("  if (host === \"").append(name).append("\" || dnsDomainIs(host, \".").append(name).append("\")) return \"DIRECT\";\n");
                if(name.equals("xn--p1ai"))out.append("  var rf = String.fromCharCode(1088,1092); if (host === rf || dnsDomainIs(host, '.'+rf)) return \"DIRECT\";\n");
            }
        }
        return out.append("  return \"PROXY ").append(host).append(':').append(port).append("\";\n}\n").toString();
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
                String pac=script(named?name:s.getLocalAddress().getHostAddress(),proxyPort,bypass.get());
                byte[] body=(ok?pac:"Not found\n").getBytes(StandardCharsets.US_ASCII);
                OutputStream out=s.getOutputStream();
                String headers="HTTP/1.1 "+(ok?"200 OK":"404 Not Found")+"\r\nContent-Type: "+(ok?"application/x-ns-proxy-autoconfig":"text/plain")+"\r\nContent-Length: "+body.length+"\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n";
                out.write(headers.getBytes(StandardCharsets.US_ASCII));
                if(!first.startsWith("HEAD "))out.write(body);
                out.flush();
            }catch(IOException | IllegalArgumentException ignored){if(closed)return;}
            finally{client=null;}
        }
    }
    @Override public void close(){
        closed=true;
        try{listener.close();}catch(IOException ignored){}
        Socket s=client;if(s!=null)try{s.close();}catch(IOException ignored){}
    }
}
