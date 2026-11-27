package ru.colpak.share;

import java.net.*;
import java.io.*;
import java.util.concurrent.*;
import java.util.function.Consumer;
import org.json.*;

/** Android InetAddress uses the system resolver, avoiding a fixed external UDP DNS server. */
public final class ServerResolver {
    public static JSONObject prepare(JSONObject stored,Consumer<String> log) throws Exception {
        JSONObject copy=new JSONObject(stored.toString()), outbound=copy.getJSONObject("outbound");
        String host=outbound.getString("server");int port=outbound.optInt("server_port",443);
        log.accept("Сервер: "+host+":"+port+" · "+outbound.getString("type"));
        InetAddress[] addresses;
        if(host.contains(":") || host.matches("[0-9.]+")) {
            log.accept("Адрес сервера уже задан IP; DNS не требуется.");addresses=new InetAddress[]{InetAddress.getByName(host)};
        } else {
        log.accept("DNS сервера: запрос через системный резолвер Android…");
        ExecutorService dns=Executors.newSingleThreadExecutor(r->{Thread t=new Thread(r,"server-dns");t.setDaemon(true);return t;});
        Future<InetAddress[]> result=dns.submit(()->InetAddress.getAllByName(host));
        try{addresses=result.get(10,TimeUnit.SECONDS);}
        catch(Exception e){result.cancel(true);throw new IOException("DNS сервера не ответил. Проверьте интернет/DNS телефона и адрес сервера.");}
        finally{dns.shutdownNow();}
        }
        if(addresses.length==0)throw new IOException("DNS сервера не вернул IP-адрес");
        JSONObject transport=outbound.optJSONObject("transport");
        boolean domainHost=!host.contains(":") && !host.matches("[0-9.]+");
        if(domainHost && transport!=null) {
            String type=transport.optString("type");
            // Preserve HTTP host/authority when replacing the dial address with an IP.
            if(type.equals("grpc") && transport.optString("authority","").isEmpty())transport.put("authority",host);
            if(type.equals("ws")) {
                JSONObject headers=transport.optJSONObject("headers");if(headers==null)headers=new JSONObject();
                if(!headers.has("Host"))headers.put("Host",host);transport.put("headers",headers);
            }
            if(type.equals("xhttp") && transport.optString("host","").isEmpty() && !outbound.has("tls"))transport.put("host",host);
        }
        InetAddress selected=addresses[0];
        if(outbound.getString("type").equals("vless")) {
            // Try the resolved addresses in system order; this checks TCP reachability, not TLS/Reality authentication.
            boolean connected=false;
            for(int i=0;i<Math.min(addresses.length,4);i++) {
                try(Socket test=new Socket()) {
                    test.connect(new InetSocketAddress(addresses[i],port),2000);selected=addresses[i];connected=true;break;
                }catch(IOException ignored){}
            }
            log.accept(connected?"TCP-порт сервера доступен; проверка TLS/Reality выполняется при запросе.":"TCP-проверка не получила ответа. Возможны блокировка, недоступный порт или выключенный сервер.");
        }
        outbound.put("server",selected.getHostAddress());
        log.accept("DNS сервера: выбран "+selected.getHostAddress()+". SNI и ключи оставлены из профиля.");
        return copy;
    }
}
