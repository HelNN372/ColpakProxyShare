package ru.colpak.share;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;

public final class MTProtoConfig {
    public static String newSecret(){
        byte[] random=new byte[16];new SecureRandom().nextBytes(random);
        return "ee"+hex(random)+hex("www.cloudflare.com".getBytes(StandardCharsets.US_ASCII));
    }
    private static String hex(byte[] value){StringBuilder out=new StringBuilder();for(byte b:value)out.append(String.format(java.util.Locale.ROOT,"%02x",b&255));return out.toString();}
    private static String encoded(String value)throws Exception{return URLEncoder.encode(value,"UTF-8").replace("+","%20");}
    // Values here are validated hex or ASCII URLs with percent-encoded userinfo.
    // TOML literal strings deliberately have no JSON-style slash escaping.
    private static String literal(String value){
        for(int i=0;i<value.length();i++){char c=value.charAt(i);if(c=='\'' || c<0x20 || c==0x7f)throw new IllegalArgumentException("Недопустимый символ в конфигурации MTProto");}
        return "'"+value+"'";
    }
    public static void validate(int port,int proxyPort,String secret){
        if(port<1024 || port>65535)throw new IllegalArgumentException("Порт MTProto: 1024–65535");
        if(proxyPort<1024 || proxyPort>65535 || port==proxyPort)throw new IllegalArgumentException("У MTProto и HTTP/SOCKS5 должны быть разные порты");
        if(!secret.matches("ee[0-9a-f]{32}(?:[0-9a-f]{2}){1,253}"))throw new IllegalArgumentException("Неверный секрет MTProto");
    }
    public static String config(int port,int proxyPort,boolean auth,String user,String password,String secret)throws Exception {
        validate(port,proxyPort,secret);
        if(auth && (user.isEmpty() || password.isEmpty()))throw new IllegalArgumentException("Укажите логин и пароль SOCKS5");
        String proxy="socks5://"+(auth?encoded(user)+":"+encoded(password)+"@":"")+"127.0.0.1:"+proxyPort;
        return "secret = "+literal(secret)+"\nbind-to = \"0.0.0.0:"+port+"\"\nconcurrency = 256\nprefer-ip = \"only-ipv4\"\npublic-ipv4 = \"127.0.0.1\"\nauto-update = false\ntolerate-time-skewness = \"2m\"\n"+
            "[network]\ndns = \"https://1.1.1.1/dns-query\"\nproxies = ["+literal(proxy)+"]\n"+
            "[network.timeout]\ntcp = \"10s\"\nhttp = \"15s\"\nidle = \"5m\"\nhandshake = \"10s\"\n"+
            "[defense.blocklist]\nenabled = false\n[defense.allowlist]\nenabled = false\n"+
            "[defense.anti-replay]\nenabled = true\nmax-size = \"1mib\"\n"+
            "[defense.doppelganger]\nurls = []\n";
    }
    public static String link(String ip,int port,String secret)throws Exception {
        if(ip==null || ip.isEmpty())throw new IllegalArgumentException("Не выбран локальный IP");
        return "https://t.me/proxy?server="+encoded(ip)+"&port="+port+"&secret="+encoded(secret);
    }
}
