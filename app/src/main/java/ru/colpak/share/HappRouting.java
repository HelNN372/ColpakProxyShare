package ru.colpak.share;

import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import android.content.SharedPreferences;

final class HappRouting {
    static String key(String url){return "happ_routing_"+UUID.nameUUIDFromBytes(url.getBytes(StandardCharsets.UTF_8));}
    static String decode(String link)throws Exception{
        if(link==null || link.trim().isEmpty() || link.trim().equalsIgnoreCase("happ://routing/off"))return "";
        link=link.trim();
        String prefix=link.startsWith("happ://routing/onadd/")?"happ://routing/onadd/":link.startsWith("happ://routing/add/")?"happ://routing/add/":null;
        if(prefix==null || link.length()>131072)throw new IOException("Неизвестный формат Happ routing");
        String data=link.substring(prefix.length());
        byte[] raw;try{raw=Base64.getDecoder().decode(data);}catch(IllegalArgumentException e){raw=Base64.getUrlDecoder().decode(data);}
        if(raw.length>65536)throw new IOException("Профиль Happ слишком большой");
        JSONObject p=new JSONObject(new String(raw,StandardCharsets.UTF_8));
        for(String group:new String[]{"Direct","Proxy","Block"})for(String kind:new String[]{"Sites","Ip"}){
            String field=group+kind;
            if(p.has(field)){
                JSONArray arr=p.getJSONArray(field);
                if(arr.length()>2000)throw new IOException("Слишком много правил Happ");
                for(int i=0;i<arr.length();i++){String val=arr.getString(i);if(val.length()>2048 || val.trim().isEmpty())throw new IOException("Некорректное правило Happ");}
            }
        }
        return p.toString();
    }
    static JSONObject selected(SharedPreferences prefs,JSONObject stored)throws JSONException{
        String source=stored.optString("subscription","");
        String raw=source.isEmpty()?"":prefs.getString(key(source),"");
        return raw.isEmpty()?null:new JSONObject(raw);
    }
    interface ProxyProvider { Proxy open() throws Exception; }
    private static void checkCancelled(java.util.function.BooleanSupplier cancelled)throws IOException{
        if(cancelled.getAsBoolean())throw new IOException("Загрузка Happ отменена");
    }
    static File assets(JSONObject p,File base,java.util.function.Consumer<String> progress,java.util.function.BooleanSupplier cancelled,ProxyProvider fallback)throws Exception{
        File dir=new File(base,"happ-geo");if(!dir.isDirectory() && !dir.mkdirs())throw new IOException("Не удалось создать каталог geodata");
        for(String kind:new String[]{"geoip","geosite"}){
            boolean needed=false;
            for(String group:new String[]{"Direct","Proxy","Block"})for(String field:new String[]{"Sites","Ip"}){
                JSONArray a=p.optJSONArray(group+field);if(a==null)continue;
                for(int i=0;i<a.length();i++)if(a.getString(i).startsWith(kind+":"))needed=true;
            }
            if(!needed)continue;
            String key=kind.equals("geoip")?"Geoipurl":"Geositeurl";
            String url=p.optString(key,"").trim();
            if(url.isEmpty())url="https://github.com/Loyalsoldier/v2ray-rules-dat/releases/latest/download/"+kind+".dat";
            File folder=new File(dir,UUID.nameUUIDFromBytes(url.getBytes(StandardCharsets.UTF_8)).toString());
            if(!folder.isDirectory() && !folder.mkdirs())throw new IOException("Не удалось создать каталог geodata");
            File cached=new File(folder,kind+".dat");
            checkCancelled(cancelled);
            boolean valid=cached.isFile() && cached.length()>0;
            if(valid){progress.accept("Happ: "+kind+" из кеша ("+(cached.length()/1024)+" КиБ)");
                if(System.currentTimeMillis()-cached.lastModified()>7L*86400000L){
                    try{progress.accept("Happ: обновление "+kind);download(url,cached,Proxy.NO_PROXY,kind,progress,cancelled);}
                    catch(Exception stale){checkCancelled(cancelled);progress.accept("Happ: обновление "+kind+" не удалось, используем сохранённую копию");}
                }
            }
            else{
                progress.accept("Happ: скачивание "+kind+" напрямую");
                try{download(url,cached,Proxy.NO_PROXY,kind,progress,cancelled);}
                catch(Exception direct){
                    checkCancelled(cancelled);
                    progress.accept("Happ: прямое скачивание "+kind+" не удалось ("+direct.getClass().getSimpleName()+"); пробуем через VPN-сервер");
                    try{download(url,cached,fallback.open(),kind,progress,cancelled);}
                    catch(Exception via){throw new IOException("Happ: не удалось загрузить "+kind+" напрямую и через сервер ("+via.getClass().getSimpleName()+"). Проверьте интернет или другую локацию.",via);}
                }
            }
            File dest=new File(dir,kind+".dat"),tmp=new File(dir,kind+".copy");
            try(InputStream in=new FileInputStream(cached);OutputStream out=new FileOutputStream(tmp)){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}
            if(!tmp.renameTo(dest))throw new IOException("Не удалось применить geodata");
        }
        return dir;
    }
    private static void download(String address,File target,Proxy proxy,String kind,java.util.function.Consumer<String> progress,java.util.function.BooleanSupplier cancelled)throws Exception{
        URL url=new URL(address);File tmp=new File(target.getParentFile(),target.getName()+".tmp");
        long end=android.os.SystemClock.elapsedRealtime()+35000;
        try{
            for(int redirect=0;redirect<=5;redirect++){
                if(!"https".equalsIgnoreCase(url.getProtocol()) || url.getUserInfo()!=null)throw new IOException("Geodata требует HTTPS");
                checkCancelled(cancelled);
                long remaining=end-android.os.SystemClock.elapsedRealtime();
                if(remaining<=0)throw new SocketTimeoutException("Happ: тайм-аут "+kind);
                HttpURLConnection c=(HttpURLConnection)url.openConnection(proxy);
                c.setInstanceFollowRedirects(false);c.setConnectTimeout((int)Math.min(8000,remaining));c.setReadTimeout((int)Math.min(8000,remaining));
                try{
                    int code=c.getResponseCode();
                    if(code==301||code==302||code==303||code==307||code==308){String location=c.getHeaderField("Location");if(location==null)throw new IOException("Geodata redirect");url=new URL(url,location);continue;}
                    if(code!=200)throw new IOException("Geodata HTTP "+code);
                    int count=0,next=1024*1024;try(InputStream in=c.getInputStream();OutputStream out=new FileOutputStream(tmp)){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){
                        checkCancelled(cancelled);if(android.os.SystemClock.elapsedRealtime()>end)throw new SocketTimeoutException("Happ: тайм-аут "+kind);
                        count+=n;if(count>48*1024*1024)throw new IOException("Geodata слишком большая");out.write(buf,0,n);
                        if(count>=next){progress.accept("Happ: "+kind+" · "+(count/1024)+" КиБ");next+=1024*1024;}
                    }} 
                    checkCancelled(cancelled);
                    if(count==0 || !tmp.renameTo(target))throw new IOException("Не удалось сохранить geodata");
                    progress.accept("Happ: "+kind+" загружен ("+(count/1024)+" КиБ)");
                    return;
                }finally{c.disconnect();}
            }
            throw new IOException("Слишком много перенаправлений geodata");
        }finally{tmp.delete();}
    }
    static void apply(JSONObject config,JSONObject p)throws JSONException{
        JSONObject routing=config.getJSONObject("routing");
        JSONArray old=routing.getJSONArray("rules");
        JSONObject source=old.getJSONObject(0);
        JSONArray privateSources=source.getJSONArray("source");
        JSONArray inbounds=new JSONArray().put("lan");
        JSONArray rules=new JSONArray();
        String order=p.optString("RouteOrder","block-proxy-direct").toLowerCase(Locale.ROOT);
        if(!new HashSet<>(Arrays.asList(order.split("-"))).equals(new HashSet<>(Arrays.asList("block","proxy","direct"))) || order.split("-").length!=3)order="block-proxy-direct";
        config.getJSONArray("outbounds").put(new JSONObject().put("protocol","freedom").put("tag","happ-direct"));
        boolean udp=false;JSONArray outs=config.getJSONArray("outbounds");for(int i=0;i<outs.length();i++)if("udp-upstream".equals(outs.getJSONObject(i).optString("tag")))udp=true;
        for(String action:order.split("-")){
            String group=Character.toUpperCase(action.charAt(0))+action.substring(1);
            String dest=action.equals("block")?"block":action.equals("direct")?"happ-direct":"upstream";
            for(String kind:new String[]{"Sites","Ip"}){
                JSONArray values=p.optJSONArray(group+kind);if(values==null || values.length()==0)continue;
                JSONObject rule=new JSONObject().put("type","field").put("inboundTag",inbounds).put("source",privateSources).put(kind.equals("Sites")?"domain":"ip",values).put("outboundTag",dest);
                if(udp && action.equals("proxy"))rules.put(new JSONObject(rule.toString()).put("network","udp").put("outboundTag","udp-upstream"));
                rules.put(rule);
            }
        }
        if("false".equalsIgnoreCase(p.optString("GlobalProxy","true")))rules.put(new JSONObject().put("type","field").put("inboundTag",inbounds).put("source",privateSources).put("outboundTag","happ-direct"));
        for(int i=0;i<old.length();i++)rules.put(old.getJSONObject(i));
        String strategy=p.optString("DomainStrategy","IPIfNonMatch");
        if(!Arrays.asList("AsIs","IPIfNonMatch","IPOnDemand").contains(strategy))strategy="IPIfNonMatch";
        routing.put("domainStrategy",strategy).put("rules",rules);
    }
}
