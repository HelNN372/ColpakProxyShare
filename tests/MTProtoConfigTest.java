import ru.colpak.share.MTProtoConfig;
import java.nio.file.*;
import java.nio.charset.StandardCharsets;

public class MTProtoConfigTest {
    static void check(boolean v,String msg){if(!v)throw new AssertionError(msg);}
    public static void main(String[] args)throws Exception {
        String secret="ee000102030405060708090a0b0c0d0e0f7777772e636c6f7564666c6172652e636f6d";
        String cfg=MTProtoConfig.config(32009,32008,true,"test@user","p:a ss/+%",secret);
        check(cfg.contains("socks5://test%40user:p%3Aa%20ss%2F%2B%25@127.0.0.1:32008"),"credentials URL escaping");
        check(cfg.contains("proxies = ['socks5://"),"TOML literal strings, not Android JSONObject.quote");
        check(!cfg.contains("\\/"),"JSON escaped slash must never appear in TOML");
        check(!cfg.contains("proxies = []"),"mandatory SOCKS5 upstream");
        check(cfg.contains("auto-update = false"),"no Telegram config updater");
        check(cfg.contains("[defense.blocklist]\nenabled = false"),"LAN must not be rejected by bogon list");
        check(MTProtoConfig.link("10.146.108.201",10809,secret).equals("https://t.me/proxy?server=10.146.108.201&port=10809&secret="+secret),"MTProto URL");
        String random=MTProtoConfig.newSecret();check(random.startsWith("ee") && !random.equals(MTProtoConfig.newSecret()),"random per-device secret");
        try{MTProtoConfig.validate(10808,10808,secret);throw new AssertionError("port conflict");}catch(IllegalArgumentException expected){}
        try{MTProtoConfig.validate(80,10808,secret);throw new AssertionError("privileged port");}catch(IllegalArgumentException expected){}
        Files.write(Paths.get("tests/mtg-auth.toml"),cfg.getBytes(StandardCharsets.UTF_8));
        Files.write(Paths.get("tests/mtg-noauth.toml"),MTProtoConfig.config(32009,32008,false,"","",secret).getBytes(StandardCharsets.UTF_8));
        Files.write(Paths.get("tests/mtg-special.toml"),MTProtoConfig.config(32009,32008,true,"user\\\"'\nю","pass\\\"'\r\n/+%",secret).getBytes(StandardCharsets.UTF_8));
        System.out.println("PASS MTProto config: auth escaping, per-device secret, port validation, LAN settings and link");
    }
}
