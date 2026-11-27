package ru.colpak.share;

import org.json.*;

final class ProxyRoutes {
    static final String UDP_PROFILE = "selected_udp_link";
    static final String BRIDGE_USER = "colpak-bridge";

    static int find(JSONArray profiles, String link) {
        if (link.isEmpty()) return -1;
        for (int i = 0; i < profiles.length(); i++) {
            JSONObject profile = profiles.optJSONObject(i);
            if (profile != null && link.equals(profile.optString("link"))) return i;
        }
        return -1;
    }

    static boolean isVless(JSONObject profile) throws JSONException {
        return profile.getJSONObject("outbound").getString("type").equals("vless");
    }

    static JSONObject build(JSONObject tcp, JSONObject udp, int port, String user,
                            String password, boolean auth, int bridgePort, String bridgeSecret) throws Exception {
        if (udp == null) return LinkParser.engineConfig(tcp, port, user, password, auth);
        boolean tcpVless = isVless(tcp);
        boolean udpVless = isVless(udp);
        if (tcpVless && udpVless) {
            JSONObject config = XrayConfig.build(tcp, port, user, password, auth);
            JSONObject udpOutbound = XrayConfig.build(udp, port, user, password, auth)
                .getJSONArray("outbounds").getJSONObject(1).put("tag", "udp-upstream");
            config.getJSONArray("outbounds").put(udpOutbound);
            JSONObject route = config.getJSONObject("routing");
            JSONArray old = route.getJSONArray("rules");
            JSONObject udpRule = new JSONObject(old.getJSONObject(0).toString())
                .put("network", "udp").put("outboundTag", "udp-upstream");
            route.put("rules", new JSONArray().put(udpRule).put(old.getJSONObject(0)).put(old.getJSONObject(1)));
            return config;
        }

        JSONObject hy2 = tcpVless ? udp : tcp;
        JSONObject config = LinkParser.config(hy2, port, user, password, auth);
        JSONObject hyOutbound = config.getJSONArray("outbounds").getJSONObject(0);
        JSONObject other = hyOutbound;
        if (tcpVless != udpVless) {
            other = new JSONObject().put("type", "socks").put("server", "127.0.0.1")
                .put("server_port", bridgePort).put("version", "5")
                .put("username", BRIDGE_USER).put("password", bridgeSecret);
        }
        JSONObject tcpOutbound = (tcpVless ? other : hyOutbound).put("tag", "upstream");
        JSONObject udpOutbound = tcpVless != udpVless
            ? (udpVless ? other : hyOutbound)
            : new JSONObject(udp.getJSONObject("outbound").toString()).put("connect_timeout", "10s");
        udpOutbound.put("tag", "udp-upstream");
        config.put("outbounds", new JSONArray().put(tcpOutbound).put(udpOutbound));
        config.getJSONObject("route").getJSONArray("rules")
            .put(new JSONObject().put("network", "udp").put("outbound", "udp-upstream"));
        return config;
    }

    static JSONObject bridge(JSONObject vless, int port, String secret) throws Exception {
        JSONObject config = XrayConfig.build(vless, port, BRIDGE_USER, secret, true);
        JSONObject inbound = config.getJSONArray("inbounds").getJSONObject(0);
        inbound.put("listen", "127.0.0.1");
        inbound.getJSONObject("settings").put("ip", "127.0.0.1");
        return config;
    }
}
