package ru.colpak.share;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.function.Consumer;
import javax.net.ssl.*;

/** Check the selected upstream through the local proxy; never retry directly. */
public final class ProxyProbe {
    private static String headers(InputStream in) throws IOException {
        ByteArrayOutputStream out=new ByteArrayOutputStream(); int state=0;
        while(out.size()<16384) {
            int c=in.read(); if(c<0) throw new EOFException("Соединение закрылось до ответа");out.write(c);
            if((state==0 || state==2) && c==13) state++;
            else if((state==1 || state==3) && c==10) { state++;if(state==4)return new String(out.toByteArray(),StandardCharsets.ISO_8859_1); }
            else state=0;
        }
        throw new IOException("Слишком длинный ответ");
    }
    public static String check(int port,boolean authenticate,String user,String password) throws Exception {
        return checkEndpoint(port,authenticate,user,password,"www.google.com","/generate_204",s->{});
    }
    public static String checkAll(int port,boolean authenticate,String user,String password,Consumer<String> progress) throws Exception {
        StringBuilder errors=new StringBuilder();
        String[][] targets={{"www.google.com","/generate_204"},{"www.cloudflare.com","/cdn-cgi/trace"}};
        for(String[] target:targets) {
            try{return checkEndpoint(port,authenticate,user,password,target[0],target[1],progress);}
            catch(Exception e){errors.append(target[0]).append(": ").append(e.getMessage()).append('\n');progress.accept("Попытка не прошла: "+e.getMessage());}
        }
        throw new IOException(errors.toString().trim());
    }
    public static String checkEndpoint(int port,boolean authenticate,String user,String password,String host,String path,Consumer<String> progress) throws Exception {
        String stage="локальный HTTP-прокси";
        try(Socket raw=new Socket()) {
            progress.accept("Соединение с локальным прокси 127.0.0.1:"+port);
            raw.connect(new InetSocketAddress("127.0.0.1",port),3000); raw.setSoTimeout(15000);
            String auth=authenticate?"Proxy-Authorization: Basic "+Base64.getEncoder().encodeToString((user+":"+password).getBytes(StandardCharsets.UTF_8))+"\r\n":"";
            raw.getOutputStream().write(("CONNECT "+host+":443 HTTP/1.1\r\nHost: "+host+":443\r\n"+auth+"\r\n").getBytes(StandardCharsets.ISO_8859_1));
            String response=headers(raw.getInputStream()), first=response.split("\r\n",2)[0];
            if(!first.matches("HTTP/\\d(?:\\.\\d)? 200(?: .*)?")) throw new IOException("Прокси: "+first);
            progress.accept("Локальный прокси ответил CONNECT 200; начинаю TLS до "+host+" через VPN-сервер");
            stage="TLS до "+host+" через выбранный VPN-сервер";
            try(SSLSocket tls=(SSLSocket)((SSLSocketFactory)SSLSocketFactory.getDefault()).createSocket(raw,host,443,true)) {
                tls.setSoTimeout(15000); SSLParameters parameters=tls.getSSLParameters();parameters.setEndpointIdentificationAlgorithm("HTTPS");tls.setSSLParameters(parameters);tls.startHandshake();
                stage="HTTPS-ответ от "+host;progress.accept("TLS установлен, сертификат сайта проверен. Ожидаю HTTPS-ответ");
                tls.getOutputStream().write(("GET "+path+" HTTP/1.1\r\nHost: "+host+"\r\nConnection: close\r\n\r\n").getBytes(StandardCharsets.ISO_8859_1));
                String result=headers(tls.getInputStream()).split("\r\n",2)[0];
                if(!result.matches("HTTP/\\d(?:\\.\\d)? 2\\d\\d(?: .*)?")) throw new IOException("Внешний сайт: "+result);
                progress.accept("Успешно: "+host+" · "+result);
                return "Интернет через выбранный VPN-сервер работает.\n"+host+" · "+result+"\n\nЕсли другое устройство не открывает сайты, проверьте его IP/порт прокси и режим авторизации.";
            }
        } catch(Exception e) {throw new IOException(stage+": "+(e.getMessage()==null?e.getClass().getSimpleName():e.getMessage()),e);}
    }
}
