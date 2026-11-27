package ru.colpak.share;

import org.json.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Share links only; never accepts an arbitrary executable or raw sing-box config. */
public final class LinkParser {
    private static String dec(String value) throws Exception {
        return URLDecoder.decode(value.replace("+", "%2B"), "UTF-8");
    }
    private static String required(Map<String,String> q, String key) {
        String v=q.get(key); if(v==null || v.isEmpty()) throw new IllegalArgumentException("В ссылке отсутствует " + key); return v;
    }
    public static JSONObject parse(String input) throws Exception {
        String link=input.trim();
        URI uri=new URI(link);
        String scheme=uri.getScheme()==null?"":uri.getScheme().toLowerCase(Locale.ROOT);
        boolean vless=scheme.equals("vless");
        if(!vless && !scheme.equals("hy2") && !scheme.equals("hysteria2")) throw new IllegalArgumentException("Поддерживаются vless://, hy2:// и hysteria2://");
        String authority=uri.getRawAuthority();
        if(authority==null || !authority.contains("@")) throw new IllegalArgumentException("Нет адреса или данных авторизации сервера");
        int at=authority.lastIndexOf('@');
        String auth=dec(authority.substring(0,at));
        URI endpoint=new URI("https://"+authority.substring(at+1));
        String host=endpoint.getHost();
        if(host==null || host.isEmpty()) throw new IllegalArgumentException("Некорректный адрес сервера");
        if(host.startsWith("[")) host=host.substring(1,host.length()-1);
        int port=endpoint.getPort(); if(port==-1) port=443;
        if(port<1 || port>65535) throw new IllegalArgumentException("Порт сервера: 1–65535");
        Map<String,String> q=new HashMap<>();
        if(uri.getRawQuery()!=null) for(String pair:uri.getRawQuery().split("&")) { String[] kv=pair.split("=",2); q.put(dec(kv[0]),kv.length>1?dec(kv[1]):""); }
        JSONObject out=new JSONObject().put("type",vless?"vless":"hysteria2").put("tag","upstream").put("server",host).put("server_port",port);
        if(auth.isEmpty()) throw new IllegalArgumentException("Пустой UUID или пароль");
        String security=q.getOrDefault("security",vless?"none":"tls");
        if(!vless && !security.equals("tls")) throw new IllegalArgumentException("Hysteria2 требует TLS");
        if(q.containsKey("pinSHA256") || q.containsKey("pinsha256")) throw new IllegalArgumentException("Проверка pinSHA256 пока не поддерживается; импорт этой ссылки отменён");
        if(vless) {
            if(!UUID.fromString(auth).toString().equalsIgnoreCase(auth)) throw new IllegalArgumentException("Неверный UUID VLESS"); out.put("uuid",auth);
            String flow=q.getOrDefault("flow","");
            if(!flow.isEmpty()) { if(!flow.equals("xtls-rprx-vision")) throw new IllegalArgumentException("Неподдерживаемый flow: "+flow); out.put("flow",flow); }
            String transport=q.getOrDefault("type","tcp").toLowerCase(Locale.ROOT);
            if(transport.equals("raw"))transport="tcp";
            if(transport.equals("grpc")) {
                if(!flow.isEmpty()) throw new IllegalArgumentException("Для gRPC параметр flow должен быть пустым");
                JSONObject grpc=new JSONObject().put("type","grpc").put("service_name",q.getOrDefault("serviceName",q.getOrDefault("service_name","")));
                if(q.getOrDefault("mode","gun").equals("multi"))grpc.put("multi_mode",true);
                if(q.containsKey("authority") || q.containsKey("host"))grpc.put("authority",q.getOrDefault("authority",q.get("host")));
                out.put("transport",grpc);
            } else if(transport.equals("xhttp") || transport.equals("splithttp")) {
                if(!flow.isEmpty())throw new IllegalArgumentException("Для XHTTP параметр flow должен быть пустым");
                String mode=q.getOrDefault("mode","auto");if(!Arrays.asList("auto","stream-one","stream-up","packet-up").contains(mode))throw new IllegalArgumentException("Неизвестный режим XHTTP");
                JSONObject xhttp=new JSONObject().put("type","xhttp").put("host",q.getOrDefault("host","")).put("path",q.getOrDefault("path","/")).put("mode",mode);
                if(q.containsKey("extra") && !q.get("extra").isEmpty())xhttp.put("extra",new JSONObject(q.get("extra")));
                out.put("transport",xhttp);
            } else if(transport.equals("ws")) {
                JSONObject t=new JSONObject().put("type","ws").put("path",q.getOrDefault("path","/"));
                if(q.containsKey("host")) t.put("headers",new JSONObject().put("Host",q.get("host")));
                out.put("transport",t);
            } else if(!transport.equals("tcp")) throw new IllegalArgumentException("Транспорт не поддерживается: "+transport);
            if(q.containsKey("encryption") && !q.get("encryption").equals("none"))out.put("encryption",q.get("encryption"));
        } else {
            out.put("password",auth);
            if(q.containsKey("obfs")) {
                if(!q.get("obfs").equals("salamander")) throw new IllegalArgumentException("Поддерживается obfs=salamander");
                out.put("obfs",new JSONObject().put("type","salamander").put("password",required(q,"obfs-password")));
            }
            if(q.containsKey("mport")) {
                JSONArray ports=new JSONArray();
                for(String p:q.get("mport").split(",")) {
                    String[] ends=p.split("[-:]",-1); if(ends.length>2) throw new IllegalArgumentException("Некорректный mport");
                    int start=Integer.parseInt(ends[0]), end=ends.length==2?Integer.parseInt(ends[1]):start;
                    if(start<1 || end>65535 || start>end) throw new IllegalArgumentException("Некорректный диапазон mport");
                    ports.put(start+":"+end);
                }
                out.remove("server_port"); out.put("server_ports",ports);
            }
        }
        if(!security.equals("none")) {
            if(!security.equals("tls") && !security.equals("reality")) throw new IllegalArgumentException("Неизвестный security: "+security);
            JSONObject tls=new JSONObject().put("enabled",true).put("server_name",q.getOrDefault("sni",q.getOrDefault("peer",host)));
            boolean insecure=q.getOrDefault("insecure",q.getOrDefault("allowInsecure","0")).matches("(?i)1|true");
            tls.put("insecure",insecure);
            if(q.containsKey("alpn")) tls.put("alpn",new JSONArray(Arrays.asList(q.get("alpn").split(","))));
            if(vless && (security.equals("reality") || q.containsKey("fp"))) tls.put("utls",new JSONObject().put("enabled",true).put("fingerprint",q.getOrDefault("fp","chrome")));
            if(security.equals("reality")) {
                String key=required(q,"pbk");
                if(Base64.getUrlDecoder().decode(key).length!=32) throw new IllegalArgumentException("Reality: неверный публичный ключ");
                String sid=q.getOrDefault("sid","");
                if(!sid.matches("(?:[0-9a-fA-F]{2}){0,8}")) throw new IllegalArgumentException("Reality: sid — до 16 hex-символов, чётной длины");
                tls.put("reality",new JSONObject().put("enabled",true).put("public_key",key).put("short_id",sid));
                if(q.containsKey("spx"))tls.getJSONObject("reality").put("spider_x",q.get("spx"));
                if(q.containsKey("pqv"))tls.getJSONObject("reality").put("mldsa65_verify",q.get("pqv"));
            }
            out.put("tls",tls);
        }
        String name=uri.getRawFragment()==null?host:dec(uri.getRawFragment());
        if(name.isEmpty()) name=host;
        return new JSONObject().put("name",name).put("link",link).put("outbound",out);
    }
    public static List<JSONObject> parseMany(String input) throws Exception {
        String data=input.trim();
        if(!data.contains("://")) {
            String base=data.replaceAll("\\s","");
            try { data=new String(Base64.getDecoder().decode(base),StandardCharsets.UTF_8); }
            catch(IllegalArgumentException ex) { data=new String(Base64.getUrlDecoder().decode(base),StandardCharsets.UTF_8); }
        }
        List<JSONObject> result=new ArrayList<>();
        for(String line:data.split("\\r?\\n")) {
            line=line.trim(); if(line.isEmpty() || line.startsWith("#")) continue;
            try { result.add(parse(line)); }
            catch(Exception e) { throw new IllegalArgumentException("Ссылка №"+(result.size()+1)+": "+e.getMessage()); }
            if(result.size()>200) throw new IllegalArgumentException("Максимум 200 серверов за импорт");
        }
        if(result.isEmpty()) throw new IllegalArgumentException("Не найдены ссылки серверов");
        return result;
    }
    public static JSONObject config(JSONObject profile, int port, String user, String password) throws Exception {
        return config(profile,port,user,password,true);
    }
    public static JSONObject engineConfig(JSONObject profile,int port,String user,String password,boolean authenticate)throws Exception {
        return profile.getJSONObject("outbound").getString("type").equals("vless")?XrayConfig.build(profile,port,user,password,authenticate):config(profile,port,user,password,authenticate);
    }
    public static JSONObject config(JSONObject profile, int port, String user, String password, boolean authenticate) throws Exception {
        if(port<1024 || port>65535) throw new IllegalArgumentException("Порт прокси: 1024–65535");
        if(authenticate && (user.isEmpty() || password.isEmpty())) throw new IllegalArgumentException("Укажите логин и пароль");
        if(authenticate && (user.getBytes(StandardCharsets.UTF_8).length>255 || password.getBytes(StandardCharsets.UTF_8).length>255)) throw new IllegalArgumentException("Логин и пароль: не более 255 байт");
        JSONObject inbound=new JSONObject().put("type","mixed").put("tag","lan").put("listen","0.0.0.0").put("listen_port",port);
        if(authenticate) inbound.put("users",new JSONArray().put(new JSONObject().put("username",user).put("password",password)));
        JSONObject rule=new JSONObject().put("source_ip_cidr",new JSONArray(Arrays.asList("127.0.0.0/8","10.0.0.0/8","172.16.0.0/12","192.168.0.0/16","169.254.0.0/16"))).put("invert",true).put("action","reject");
        JSONObject outbound=new JSONObject(profile.getJSONObject("outbound").toString()).put("connect_timeout","10s");
        return new JSONObject().put("log",new JSONObject().put("level","info").put("timestamp",false))
            .put("certificate",new JSONObject().put("store","mozilla"))
            .put("dns",new JSONObject().put("servers",new JSONArray().put(new JSONObject().put("type","udp").put("tag","bootstrap").put("server","9.9.9.9").put("server_port",53))))
            .put("inbounds",new JSONArray().put(inbound)).put("outbounds",new JSONArray().put(outbound))
            .put("route",new JSONObject().put("rules",new JSONArray().put(rule)).put("default_domain_resolver","bootstrap").put("final","upstream"));
    }
}
