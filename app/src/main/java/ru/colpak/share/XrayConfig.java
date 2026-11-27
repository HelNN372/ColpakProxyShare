package ru.colpak.share;

import org.json.*;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Generate a client-only configuration; no direct fallback outbound. */
public final class XrayConfig {
    public static JSONObject build(JSONObject profile,int port,String user,String password,boolean authenticate)throws Exception {
        if(port<1024 || port>65535)throw new IllegalArgumentException("Порт прокси: 1024–65535");
        if(authenticate && (user.isEmpty() || password.isEmpty()))throw new IllegalArgumentException("Укажите логин и пароль");
        if(authenticate && (user.getBytes(StandardCharsets.UTF_8).length>255 || password.getBytes(StandardCharsets.UTF_8).length>255))throw new IllegalArgumentException("Логин и пароль: не более 255 байт");
        JSONObject o=profile.getJSONObject("outbound"), t=o.optJSONObject("transport"), tls=o.optJSONObject("tls");
        String network=t==null?"tcp":t.getString("type");
        JSONObject stream=new JSONObject().put("network",network).put("security","none");
        if(network.equals("grpc"))stream.put("grpcSettings",new JSONObject().put("serviceName",t.optString("service_name","")).put("multiMode",t.optBoolean("multi_mode",false)).put("authority",t.optString("authority","")));
        if(network.equals("ws")) {JSONObject ws=new JSONObject().put("path",t.optString("path","/"));if(t.has("headers"))ws.put("headers",t.getJSONObject("headers"));stream.put("wsSettings",ws);}
        if(network.equals("xhttp")) {
            JSONObject x=new JSONObject().put("host",t.optString("host","")).put("path",t.optString("path","/")).put("mode",t.optString("mode","auto"));
            if(t.has("extra"))x.put("extra",new JSONObject(t.getJSONObject("extra").toString()));stream.put("xhttpSettings",x);
        }
        if(tls!=null && tls.optBoolean("enabled",false)) {
            JSONObject utls=tls.optJSONObject("utls");String fp=utls==null?"chrome":utls.optString("fingerprint","chrome");
            if(tls.has("reality")) {
                JSONObject r=tls.getJSONObject("reality");
                JSONObject reality=new JSONObject().put("serverName",tls.optString("server_name","")).put("fingerprint",fp).put("password",r.getString("public_key")).put("shortId",r.optString("short_id","")).put("spiderX",r.optString("spider_x","/"));
                if(r.has("mldsa65_verify"))reality.put("mldsa65Verify",r.getString("mldsa65_verify"));
                stream.put("security","reality").put("realitySettings",reality);
            } else {
                JSONObject secure=new JSONObject().put("serverName",tls.optString("server_name","")).put("allowInsecure",tls.optBoolean("insecure",false)).put("fingerprint",fp);
                if(tls.has("alpn"))secure.put("alpn",tls.getJSONArray("alpn"));stream.put("security","tls").put("tlsSettings",secure);
            }
        }
        JSONObject account=new JSONObject().put("id",o.getString("uuid")).put("encryption",o.optString("encryption","none"));
        if(o.has("flow"))account.put("flow",o.getString("flow"));
        JSONObject upstream=new JSONObject().put("tag","upstream").put("protocol","vless")
            .put("settings",new JSONObject().put("vnext",new JSONArray().put(new JSONObject().put("address",o.getString("server")).put("port",o.getInt("server_port")).put("users",new JSONArray().put(account)))))
            .put("streamSettings",stream).put("mux",new JSONObject().put("enabled",false));
        JSONObject socks=new JSONObject().put("auth",authenticate?"password":"noauth").put("udp",true).put("ip","0.0.0.0");
        if(authenticate)socks.put("accounts",new JSONArray().put(new JSONObject().put("user",user).put("pass",password)));
        JSONObject inbound=new JSONObject().put("tag","lan").put("listen","0.0.0.0").put("port",port).put("protocol","socks").put("settings",socks);
        JSONArray privateSources=new JSONArray(Arrays.asList("127.0.0.0/8","10.0.0.0/8","172.16.0.0/12","192.168.0.0/16","169.254.0.0/16"));
        JSONArray rules=new JSONArray().put(new JSONObject().put("type","field").put("source",privateSources).put("inboundTag",new JSONArray().put("lan")).put("outboundTag","upstream"))
            .put(new JSONObject().put("type","field").put("inboundTag",new JSONArray().put("lan")).put("outboundTag","block"));
        return new JSONObject().put("log",new JSONObject().put("loglevel","info"))
            .put("inbounds",new JSONArray().put(inbound)).put("outbounds",new JSONArray().put(new JSONObject().put("protocol","blackhole").put("tag","block")).put(upstream))
            .put("routing",new JSONObject().put("domainStrategy","AsIs").put("rules",rules))
            .put("policy",new JSONObject().put("levels",new JSONObject().put("0",new JSONObject().put("handshake",10).put("connIdle",300))));
    }
}
