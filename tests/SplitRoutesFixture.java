package ru.colpak.share;

import java.nio.file.*;
import org.json.*;

public final class SplitRoutesFixture {
    public static void main(String[] args) throws Exception {
        Path out=Paths.get(args[0]);
        JSONObject vless=LinkParser.parse("vless://bf000d23-0752-40b4-affe-68f7707a9661@127.0.0.1:24443#LocalVless");
        JSONObject hy2=LinkParser.parse("hy2://test-hy2@127.0.0.1:24444?sni=localhost&insecure=1#LocalHY2");
        JSONObject hy2Second=LinkParser.parse("hy2://test-hy2@127.0.0.1:24445?sni=localhost&insecure=1#LocalHY2Second");
        JSONObject vlessSecond=LinkParser.parse("vless://bf000d23-0752-40b4-affe-68f7707a9661@127.0.0.1:24446#LocalVlessSecond");
        String secret="local-bridge-test";
        Files.writeString(out.resolve("bridge.json"),ProxyRoutes.bridge(vless,20819,secret).toString());
        JSONObject[] tcp={vless,hy2,hy2,vless};
        JSONObject[] udp={hy2,vless,hy2Second,vlessSecond};
        for(int i=0;i<tcp.length;i++)Files.writeString(out.resolve("split-"+i+".json"),
            ProxyRoutes.build(tcp[i],udp[i],20820+i,"tester","test-password",true,20819,secret).toString());
    }
}
