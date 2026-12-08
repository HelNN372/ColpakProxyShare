package ru.colpak.share;

import org.json.JSONObject;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.GZIPInputStream;

public final class SubscriptionFetcher {
    private static final int LIMIT=2*1024*1024;
    public static final class Result {
        public final List<JSONObject> profiles; public final int skipped; public final List<String> warnings;
        public final SubscriptionStatus status;
        public final String routing;
        Result(List<JSONObject> p,int s,List<String> w,SubscriptionStatus status,String routing){
            profiles=p;skipped=s;warnings=w;this.status=status;this.routing=routing;
        }
    }
    public static String download(String address) throws Exception {return fetchBody(address).body;}
    public static Result fetch(String address) throws Exception {
        Response response=fetchBody(address);
        return parse(response.body,response.title,response.userInfo,response.routing,response.routingEnabled);
    }
    private static final class Response {
        final String body,title,userInfo,routing,routingEnabled;
        Response(String body,String title,String userInfo,String routing,String routingEnabled){this.body=body;this.title=title;this.userInfo=userInfo;this.routing=routing;this.routingEnabled=routingEnabled;}
    }
    private static Response fetchBody(String address) throws Exception {
        URL url=new URL(address.trim());
        for(int redirects=0;redirects<=5;redirects++) {
            if(!url.getProtocol().equalsIgnoreCase("https"))throw new IOException("Подписка и перенаправления должны использовать HTTPS");
            if(url.getHost().isEmpty() || url.getUserInfo()!=null)throw new IOException("Некорректный адрес подписки");
            HttpURLConnection c=(HttpURLConnection)url.openConnection();
            c.setInstanceFollowRedirects(false);c.setConnectTimeout(10000);c.setReadTimeout(15000);
            c.setRequestProperty("User-Agent","v2rayNG/1.10 ColpakProxyShare/1.3");
            c.setRequestProperty("Accept","text/plain, application/octet-stream, */*");
            try {
                int code=c.getResponseCode();
                if(code==301 || code==302 || code==303 || code==307 || code==308) {
                    String location=c.getHeaderField("Location");
                    if(location==null)throw new IOException("Сервер не указал адрес перенаправления");
                    url=new URL(url,location);continue;
                }
                if(code!=200)throw new IOException("Сервер подписки ответил HTTP "+code);
                if(c.getContentLengthLong()>LIMIT)throw new IOException("Подписка больше 2 МБ");
                try(InputStream raw=c.getInputStream();InputStream in="gzip".equalsIgnoreCase(c.getContentEncoding())?new GZIPInputStream(raw):raw;ByteArrayOutputStream out=new ByteArrayOutputStream()) {
                    byte[] chunk=new byte[8192];int n;
                    while((n=in.read(chunk))!=-1){if(out.size()+n>LIMIT)throw new IOException("Подписка больше 2 МБ");out.write(chunk,0,n);}
                    return new Response(new String(out.toByteArray(),StandardCharsets.UTF_8),
                        c.getHeaderField("Profile-Title"),c.getHeaderField("Subscription-Userinfo"),c.getHeaderField("routing"),c.getHeaderField("routing-enable"));
                }
            } finally {c.disconnect();}
        }
        throw new IOException("Слишком много перенаправлений подписки");
    }
    public static Result parse(String body) throws Exception {return parse(body,null,null,null,null);}
    private static Result parse(String body,String title,String userInfo,String routing,String routingEnabled) throws Exception {
        String text=body.trim();if(text.startsWith("\ufeff"))text=text.substring(1).trim();
        StringBuilder entries=new StringBuilder();
        for(String line:text.split("\\r?\\n")){
            String trimmed=line.trim();
            if(trimmed.startsWith("#")){
                if(title==null)title=metadata(trimmed,"profile-title");
                if(userInfo==null)userInfo=metadata(trimmed,"subscription-userinfo");
            }else entries.append(line).append('\n');
        }
        String payload=entries.toString().trim();
        if(!payload.contains("://") && !payload.startsWith("<") && !payload.startsWith("{") && !payload.startsWith("[")) {
            String base=payload.replaceAll("\\s","");
            try{text=new String(Base64.getDecoder().decode(base),StandardCharsets.UTF_8).trim();}
            catch(IllegalArgumentException e){try{text=new String(Base64.getUrlDecoder().decode(base),StandardCharsets.UTF_8).trim();}catch(IllegalArgumentException ignored){throw new IOException("Нужна подписка со списком VLESS/Hysteria2 или Base64-списком. YAML/JSON в этой версии не поддерживается.");}}
        }
        if(text.startsWith("<"))throw new IOException("По ссылке открылась HTML-страница сайта. Скопируйте в личном кабинете именно ссылку подписки для v2rayNG/VLESS.");
        if(text.startsWith("{") || text.startsWith("["))throw new IOException("JSON-подписка пока не поддерживается. Выберите ссылку подписки для v2rayNG или текстовый список URI.");
        List<JSONObject> profiles=new ArrayList<>();List<String> warnings=new ArrayList<>();int skipped=0,lineNumber=0;
        for(String line:text.split("\\r?\\n")) {
            lineNumber++;line=line.trim();
            if(line.startsWith("#")){
                if(title==null)title=metadata(line,"profile-title");
                if(userInfo==null)userInfo=metadata(line,"subscription-userinfo");
                continue;
            }
            if(line.isEmpty())continue;
            if(line.startsWith("happ://routing/")){if(routing==null)routing=line;continue;}
            String lower=line.toLowerCase(Locale.ROOT);
            if(lower.startsWith("vless://") || lower.startsWith("hy2://") || lower.startsWith("hysteria2://")) {
                try{profiles.add(LinkParser.parse(line));}catch(Exception e){skipped++;if(warnings.size()<10)warnings.add("Строка "+lineNumber+": "+(e instanceof URISyntaxException?"Некорректная ссылка":e.getMessage()));}
            } else if(line.contains("://")){skipped++;if(warnings.size()<10)warnings.add("Строка "+lineNumber+": неподдерживаемый протокол");}
            else throw new IOException("Неизвестный формат подписки в строке "+lineNumber+". Нужен список URI или Base64.");
            if(profiles.size()>500)throw new IOException("Максимум 500 серверов в подписке");
        }
        if(profiles.isEmpty())throw new IOException("Не удалось импортировать ни одного сервера. "+String.join("; ",warnings));
        boolean enabled=routingEnabled==null || !routingEnabled.trim().matches("(?i)0|false|off|no");
        String imported=enabled?HappRouting.decode(routing):"";
        return new Result(profiles,skipped,warnings,SubscriptionStatus.parse(title,userInfo),imported);
    }
    private static String metadata(String line,String key){
        int colon=line.indexOf(':');
        if(colon<0 || !line.substring(1,colon).trim().equalsIgnoreCase(key))return null;
        return line.substring(colon+1).trim();
    }
}
