package ru.colpak.share;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.AtomicFile;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

final class AdBlock {
    static final String ENABLED = "adblock_enabled", ALLOW = "adblock_allow";
    private static final String SOURCE = "https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/thirdparties/pgl.yoyo.org/as/serverlist";
    private static final Pattern HOST = Pattern.compile("(?=.{1,253}$)(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?");
    static String host(String name) {
        try {
            String ascii = IDN.toASCII(name, IDN.USE_STD3_ASCII_RULES).toLowerCase(Locale.ROOT);
            if (HOST.matcher(ascii).matches() && !ascii.matches("[0-9.]+")) return ascii;
        } catch (IllegalArgumentException ignored) {}
        return "";
    }
    private static AtomicFile cache(Context c) {
        return new AtomicFile(new File(c.getFilesDir(), "adblock-hosts.txt"));
    }
    static int update(Context c) throws IOException {
        HttpURLConnection conn = (HttpURLConnection)new URL(SOURCE).openConnection();
        conn.setConnectTimeout(12000);
        conn.setReadTimeout(15000);
        conn.setInstanceFollowRedirects(false);
        try {
            if (conn.getResponseCode() != 200) throw new IOException("HTTP " + conn.getResponseCode());
            Set<String> hosts;
            try (InputStream input = conn.getInputStream()) {
                hosts = readHosts(input);
            }
            writeCache(c, hosts);
            return hosts.size();
        } finally { conn.disconnect(); }
    }
    static Set<String> readHosts(InputStream input) throws IOException {
        Set<String> hosts = new TreeSet<>();
        int expected = -1;
        try (ByteArrayOutputStream data = new ByteArrayOutputStream()) {
            byte[] chunk = new byte[8192];
            int n;
            while ((n = input.read(chunk)) != -1) {
                if (data.size() + n > 2 * 1024 * 1024) throw new IOException("Слишком большой список");
                data.write(chunk, 0, n);
            }
            for (String line : data.toString("UTF-8").split("\n")) {
                line = line.trim();
                if (line.matches("# entries:\\s+[0-9]{1,6}")) expected = Integer.parseInt(line.substring("# entries:".length()).trim());
                String[] fields = line.split("\\s+", 3);
                if (fields.length < 2 || !("127.0.0.1".equals(fields[0]) || "0.0.0.0".equals(fields[0]))) continue;
                String domain = host(fields[1]);
                if (!domain.isEmpty()) hosts.add(domain);
            }
        }
        if (hosts.isEmpty() || hosts.size() != expected) throw new IOException("Список неполный");
        return hosts;
    }
    private static synchronized void writeCache(Context c, Set<String> hosts) throws IOException {
            AtomicFile target = cache(c);
            FileOutputStream out = target.startWrite();
            try {
                for (String domain : hosts) out.write((domain + "\n").getBytes(StandardCharsets.US_ASCII));
                target.finishWrite(out);
            } catch (IOException e) { target.failWrite(out); throw e; }
    }
    static synchronized void apply(Context c, SharedPreferences prefs, JSONObject config, boolean xray) throws Exception {
        if (!prefs.getBoolean(ENABLED, false)) return;
        Set<String> exceptions = prefs.getStringSet(ALLOW, Collections.emptySet());
        JSONArray names = new JSONArray();
        try (BufferedReader in = new BufferedReader(new InputStreamReader(cache(c).openRead(), StandardCharsets.US_ASCII))) {
            String domain;
            while ((domain = in.readLine()) != null) {
                String parent = domain;
                while (!exceptions.contains(parent) && parent.contains(".")) parent = parent.substring(parent.indexOf('.') + 1);
                if (!exceptions.contains(parent)) names.put(xray ? "full:" + domain : domain);
            }
        }
        if (names.length() == 0) return;
        JSONObject route = config.getJSONObject(xray ? "routing" : "route");
        JSONArray old = route.optJSONArray("rules"), rules = new JSONArray();
        if (!xray) rules.put(new JSONObject().put("action","sniff").put("timeout","300ms"));
        rules.put(xray ? new JSONObject().put("type","field").put("domain",names).put("outboundTag","block")
                       : new JSONObject().put("domain",names).put("action","reject"));
        if (old != null) for (int i = 0; i < old.length(); i++) {
            JSONObject rule = old.getJSONObject(i);
            if (!xray && "sniff".equals(rule.optString("action")) && rule.length() == 2
                    && "300ms".equals(rule.optString("timeout"))) continue;
            rules.put(rule);
        }
        route.put("rules",rules);
        if (!xray && config.has("dns")) {
            JSONObject dns = config.getJSONObject("dns");
            JSONArray previous = dns.optJSONArray("rules");
            JSONArray dnsRules = new JSONArray().put(new JSONObject().put("domain",names).put("action","predefined").put("rcode","NXDOMAIN"));
            if (previous != null) for (int i = 0; i < previous.length(); i++) dnsRules.put(previous.get(i));
            dns.put("rules",dnsRules);
        }
    }
}
