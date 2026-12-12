package ru.colpak.share;

import android.content.Context;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;

final class ReleaseCheck {
    private static final String REPO = "HelNN372/ColpakProxyShare";
    final String version, url;

    private ReleaseCheck(String version, String url) {
        this.version = version;
        this.url = url;
    }

    // Published tags and versionName use numeric major.minor.patch.
    static boolean newer(String candidate, String installed) {
        String pattern = "[0-9]{1,9}\\.[0-9]{1,9}\\.[0-9]{1,9}";
        if (!candidate.matches(pattern) || !installed.matches(pattern)) return false;
        String[] left = candidate.split("\\."), right = installed.split("\\.");
        for (int i = 0; i < left.length; i++) {
            int order = Integer.compare(Integer.parseInt(left[i]), Integer.parseInt(right[i]));
            if (order != 0) return order > 0;
        }
        return false;
    }

    static ReleaseCheck restore(String version, String url, String installed, boolean root) {
        if (!newer(version, installed)) return null;
        String base = "https://github.com/" + REPO + "/releases/download/";
        String file = "/ColpakProxyShare-" + (root ? "root" : "standard") + ".apk";
        if (!url.equals(base + "v" + version + file) && !url.equals(base + version + file)) return null;
        return new ReleaseCheck(version, url);
    }

    static ReleaseCheck select(JSONObject release, String installed, boolean root) throws JSONException {
        if (release.optBoolean("draft") || release.optBoolean("prerelease")) return null;
        String tag = release.getString("tag_name");
        String version = tag.startsWith("v") ? tag.substring(1) : tag;
        if (!newer(version, installed)) return null;
        String name = "ColpakProxyShare-" + (root ? "root" : "standard") + ".apk";
        JSONArray assets = release.getJSONArray("assets");
        String expected = "https://github.com/" + REPO + "/releases/download/" + tag + "/" + name;
        for (int i = 0; i < assets.length(); i++) {
            JSONObject asset = assets.getJSONObject(i);
            if (name.equals(asset.optString("name")) && "uploaded".equals(asset.optString("state"))
                    && expected.equals(asset.optString("browser_download_url"))) return new ReleaseCheck(version, expected);
        }
        return null;
    }

    static ReleaseCheck latest(Context c) throws Exception {
        String installed = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        HttpURLConnection conn = (HttpURLConnection)new URL("https://api.github.com/repos/" + REPO + "/releases/latest").openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setUseCaches(false);
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(20000);
            conn.setRequestProperty("Accept","application/vnd.github+json");
            conn.setRequestProperty("User-Agent","ColpakProxyShare/" + installed);
            int status = conn.getResponseCode();
            if (status == 401 || status == 403 || status == 404)
                throw new IOException("Релиз недоступен. Проверьте доступ к репозиторию и лимит GitHub.");
            if (status != 200) throw new IOException("GitHub вернул HTTP " + status);
            try (InputStream input = conn.getInputStream(); ByteArrayOutputStream data = new ByteArrayOutputStream()) {
                byte[] buffer = new byte[8192];
                int n;
                while ((n = input.read(buffer)) != -1) {
                    if (data.size() + n > 1024 * 1024) throw new IOException("Слишком большой ответ GitHub");
                    data.write(buffer,0,n);
                }
                return select(new JSONObject(data.toString("UTF-8")), installed, Edition.ROOT);
            }
        } finally { conn.disconnect(); }
    }
}
