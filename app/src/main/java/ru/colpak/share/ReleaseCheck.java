package ru.colpak.share;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.*;
import javax.crypto.spec.GCMParameterSpec;

final class ReleaseCheck {
    private static final String REPO = "HelNN372/ColpakProxyShare";
    private static final String KEY = "colpak.release.access";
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

    private static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences("release_access", Context.MODE_PRIVATE);
    }

    private static SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(KEY)) return (SecretKey)store.getKey(KEY, null);
        KeyGenerator gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        gen.init(new KeyGenParameterSpec.Builder(KEY, KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return gen.generateKey();
    }

    static synchronized void saveToken(Context c, String token) throws Exception {
        if (token.isEmpty()) { prefs(c).edit().clear().apply(); return; }
        if (!token.matches("[A-Za-z0-9_]{20,255}")) throw new IOException("Проверьте формат токена GitHub");
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        prefs(c).edit().putString("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP))
            .putString("secret", Base64.encodeToString(cipher.doFinal(token.getBytes(StandardCharsets.US_ASCII)), Base64.NO_WRAP)).apply();
    }

    private static synchronized String token(Context c) throws Exception {
        String encrypted = prefs(c).getString("secret", "");
        if (encrypted.isEmpty()) return "";
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, Base64.decode(prefs(c).getString("iv",""), Base64.NO_WRAP)));
        return new String(cipher.doFinal(Base64.decode(encrypted, Base64.NO_WRAP)), StandardCharsets.US_ASCII);
    }

    static ReleaseCheck latest(Context c) throws Exception {
        String installed = c.getPackageManager().getPackageInfo(c.getPackageName(), 0).versionName;
        HttpURLConnection conn = (HttpURLConnection)new URL("https://api.github.com/repos/" + REPO + "/releases/latest").openConnection();
        try {
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(6000);
            conn.setReadTimeout(8000);
            conn.setRequestProperty("Accept","application/vnd.github+json");
            conn.setRequestProperty("User-Agent","ColpakProxyShare/" + installed);
            String token = token(c);
            if (!token.isEmpty()) conn.setRequestProperty("Authorization","Bearer " + token);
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
