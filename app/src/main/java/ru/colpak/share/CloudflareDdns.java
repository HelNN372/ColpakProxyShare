package ru.colpak.share;

import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import org.json.*;
import javax.net.ssl.HttpsURLConnection;

/** Optional DNS-only Cloudflare record for a selected local interface. */
final class CloudflareDdns {
    static final String ENABLED="ddns_enabled", DOMAIN="ddns_domain", ZONE="ddns_zone", TOKEN="ddns_token", IFACE="ddns_iface";
    static boolean validDomain(String s){return s.length()<=253 && s.matches("(?i)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?");}
    static String interfaceFor(String ip)throws SocketException{
        for(NetworkInterface n:Collections.list(NetworkInterface.getNetworkInterfaces()))
            for(InetAddress a:Collections.list(n.getInetAddresses()))if(a.getHostAddress().equals(ip))return n.getName();
        return "";
    }
    static String addressFor(String iface)throws SocketException{
        NetworkInterface n=NetworkInterface.getByName(iface);
        if(n==null || !n.isUp() || n.isLoopback() || n.isPointToPoint() || iface.matches("(?i)(tun|wg|rmnet|ccmni|pdp|wwan).*"))return "";
        for(InetAddress a:Collections.list(n.getInetAddresses()))if(a instanceof Inet4Address && a.isSiteLocalAddress())return a.getHostAddress();
        return "";
    }
    static void update(String zone,String token,String domain,String ip)throws Exception{
        if(!zone.matches("[0-9a-fA-F]{32}") || !validDomain(domain) || token.isEmpty() || !PacServer.local(InetAddress.getByName(ip)))throw new IOException("Проверьте Zone ID, домен и токен");
        String path="/zones/"+zone+"/dns_records";
        JSONArray records=request("GET",path+"?type=A&name="+URLEncoder.encode(domain,"UTF-8"),token,null).getJSONArray("result");
        if(records.length()>1)throw new IOException("Найдено несколько A-записей; оставьте одну");
        JSONObject data=new JSONObject().put("type","A").put("name",domain).put("content",ip).put("ttl",60).put("proxied",false);
        if(records.length()==0){request("POST",path,token,data);return;}
        JSONObject record=records.getJSONObject(0);
        if(!domain.equalsIgnoreCase(record.getString("name")) || !"A".equals(record.getString("type")))throw new IOException("Несовпадение DNS-записи");
        if(ip.equals(record.optString("content")) && !record.optBoolean("proxied",true) && record.optInt("ttl")==60)return;
        String id=record.getString("id");
        if(!id.matches("[0-9a-fA-F]{32}"))throw new IOException("Некорректный ID записи");
        request("PUT",path+"/"+id,token,data);
    }
    private static JSONObject request(String method,String path,String token,JSONObject data)throws Exception{
        HttpsURLConnection c=(HttpsURLConnection)new URL("https://api.cloudflare.com/client/v4"+path).openConnection();
        try{
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(7000);c.setReadTimeout(7000);c.setRequestMethod(method);
            c.setRequestProperty("Authorization","Bearer "+token);c.setRequestProperty("Content-Type","application/json");
            if(data!=null){c.setDoOutput(true);try(OutputStream out=c.getOutputStream()){out.write(data.toString().getBytes(StandardCharsets.UTF_8));}}
            int status=c.getResponseCode();if(status<200 || status>=300)throw new IOException("Cloudflare HTTP "+status);
            ByteArrayOutputStream body=new ByteArrayOutputStream();
            try(InputStream in=c.getInputStream()){byte[] buf=new byte[4096];int count;while((count=in.read(buf))!=-1){if(body.size()+count>262144)throw new IOException("Ответ слишком большой");body.write(buf,0,count);}}
            JSONObject result=new JSONObject(new String(body.toByteArray(),StandardCharsets.UTF_8));
            if(!result.optBoolean("success"))throw new IOException("Cloudflare отклонил запрос");
            return result;
        }finally{c.disconnect();}
    }
}
