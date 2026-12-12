package ru.colpak.share;

import android.app.Activity;
import android.app.DownloadManager;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.database.Cursor;
import android.net.Uri;
import android.os.Environment;
import android.provider.Settings;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.Locale;
import java.util.UUID;
import java.io.File;
import java.util.Arrays;

final class ApkUpdate {
    private static final String MIME = "application/vnd.android.package-archive";
    private static final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final MainActivity activity;
    private final SharedPreferences prefs;
    private final DownloadManager manager;
    private ReleaseCheck release;
    private int generation;
    private boolean active;
    private boolean hidden;
    private int missing;
    private long verifiedId = -1;
    private final Runnable poll = () -> inspect(false);

    ApkUpdate(MainActivity activity) {
        this.activity = activity;
        prefs = activity.getSharedPreferences("apk_update", 0);
        manager = activity.getSystemService(DownloadManager.class);
    }

    void resume() {
        active = true;
        int token = ++generation;
        worker.execute(() -> {
            String version = prefs.getString("version", "");
            ReleaseCheck saved = null;
            if (!version.isEmpty()) {
                try {
                    String installed = activity.getPackageManager().getPackageInfo(activity.getPackageName(), 0).versionName;
                    saved = ReleaseCheck.restore(version, prefs.getString("url", ""), installed, Edition.ROOT);
                    if (saved == null) clear();
                } catch (PackageManager.NameNotFoundException ignored) { return; }
            }
            ReleaseCheck restored = saved;
            post(token, () -> {
                if (restored != null) {
                    release = restored;
                    inspect(false);
                }
            });
        });
    }

    void pause() {
        active = false;
        generation++;
        handler.removeCallbacks(poll);
    }

    boolean hasDownload() {
        return release != null || prefs.contains("id");
    }

    void reopen() {
        hidden = false;
        missing = 0;
        if (release == null) resume();
        else inspect(false);
    }

    void hide() { hidden = true; }

    private void post(int token, Runnable action) {
        handler.post(() -> {
            if (active && token == generation && !activity.isDestroyed() && !activity.isFinishing()) action.run();
        });
    }

    private void clear() {
        long id = prefs.getLong("id", -1);
        if (id >= 0 && manager != null) {
            try { manager.remove(id); } catch (RuntimeException ignored) {}
        }
        prefs.edit().clear().commit();
    }

    void cancel() {
        handler.removeCallbacks(poll);
        generation++;
        release = null;
        verifiedId = -1;
        worker.execute(this::clear);
        activity.closeUpdate();
    }

    void start(ReleaseCheck candidate) {
        if (!active) return;
        release = candidate;
        hidden = false;
        missing = 0;
        verifiedId = -1;
        handler.removeCallbacks(poll);
        int token = ++generation;
        activity.updateSheet(candidate, "Подготовка загрузки…", -1, null, null, this::cancel, true);
        worker.execute(() -> {
            try {
                if (manager == null) throw new Exception("Системный диспетчер загрузок недоступен");
                if (activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS) == null)
                    throw new Exception("Хранилище недоступно");
                clear();
                String name = "colpak-" + UUID.randomUUID() + ".apk";
                DownloadManager.Request request = new DownloadManager.Request(Uri.parse(candidate.url))
                    .setTitle("Колпак " + candidate.version)
                    .setMimeType(MIME)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalFilesDir(activity, Environment.DIRECTORY_DOWNLOADS, name);
                long id = manager.enqueue(request);
                if (!prefs.edit().putLong("id", id).putString("version", candidate.version)
                        .putString("url", candidate.url).putString("file", name).commit()) {
                    manager.remove(id);
                    throw new Exception("Не удалось сохранить загрузку");
                }
                post(token, () -> inspect(false));
            } catch (Exception e) {
                post(token, () -> error("Не удалось начать загрузку. " + message(e)));
            }
        });
    }

    private static String message(Exception e) {
        return e.getMessage() == null ? "Повторите попытку" : e.getMessage();
    }

    private void error(String reason) {
        activity.updateSheet(release, reason, -2, "Повторить", () -> start(release), this::cancel, !hidden);
    }

    private void waitForDownload(String status, int progress) {
        activity.updateSheet(release, status, progress, null, null, this::cancel, !hidden);
        handler.postDelayed(poll, progress < 0 ? 1800 : 750);
    }

    private void inspect(boolean install) {
        if (!active || release == null) return;
        handler.removeCallbacks(poll);
        int token = ++generation;
        ReleaseCheck candidate = release;
        long checked = verifiedId;
        worker.execute(() -> {
            long id = prefs.getLong("id", -1);
            if (id < 0 || manager == null) {
                post(token, () -> error("Загрузка недоступна"));
                return;
            }
            int status, reason;
            long bytes, total;
            try (Cursor cursor = manager.query(new DownloadManager.Query().setFilterById(id))) {
                if (cursor == null) {
                    post(token, this::unavailable);
                    return;
                }
                if (!cursor.moveToFirst()) {
                    post(token, () -> {
                        if (++missing <= 4) waitForDownload("Проверяем загрузку…", -1);
                        else error("Android больше не видит эту загрузку");
                    });
                    return;
                }
                status = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                reason = cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_REASON));
                bytes = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR));
                total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES));
            } catch (RuntimeException e) {
                post(token, this::unavailable);
                return;
            }
            post(token, () -> missing = 0);
            if (status == DownloadManager.STATUS_FAILED) {
                post(token, () -> error(failure(reason)));
            } else if (status == DownloadManager.STATUS_SUCCESSFUL) {
                try {
                    File dir = activity.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
                    if (dir == null) throw new Exception("Хранилище недоступно");
                    File file = new File(dir, prefs.getString("file", ""));
                    if (!file.isFile() || (total > 0 && file.length() != total))
                        throw new Exception("Файл отсутствует или загружен не полностью");
                    if (checked != id || install) verify(file, candidate);
                    Uri uri = manager.getUriForDownloadedFile(id);
                    if (uri == null) throw new Exception("Файл недоступен");
                    post(token, () -> {
                        if (verifiedId != id) hidden = false;
                        verifiedId = id;
                        ready(uri, install);
                    });
                } catch (Exception e) {
                    post(token, () -> error(message(e)));
                }
            } else {
                int percent = total > 0 ? (int)Math.min(100, 100L * bytes / total) : -1;
                String detail = String.format(Locale.getDefault(), "%.1f МБ", bytes / 1048576.0);
                if (total > 0) detail = String.format(Locale.getDefault(), "%d%%  ·  %.1f из %.1f МБ",
                    percent, bytes / 1048576.0, total / 1048576.0);
                if (status == DownloadManager.STATUS_PAUSED) detail = pauseReason(reason) + " · " + detail;
                if (status == DownloadManager.STATUS_PENDING) detail = "В очереди на скачивание";
                String label = detail;
                post(token, () -> waitForDownload(label, percent));
            }
        });
    }

    private void unavailable() {
        if (++missing <= 4) waitForDownload("Уточняем состояние загрузки…", -1);
        else activity.updateSheet(release, "Нет ответа от диспетчера загрузок", -2,
            "Проверить", this::reopen, this::cancel, !hidden);
    }

    private void verify(File file, ReleaseCheck candidate) throws Exception {
        PackageManager pm = activity.getPackageManager();
        PackageInfo current = pm.getPackageInfo(activity.getPackageName(), PackageManager.GET_SIGNATURES);
        PackageInfo next = pm.getPackageArchiveInfo(file.getAbsolutePath(), PackageManager.GET_SIGNATURES);
        if (next == null || !activity.getPackageName().equals(next.packageName)
                || !candidate.version.equals(next.versionName) || next.versionCode <= current.versionCode
                || current.signatures == null || current.signatures.length == 0
                || !Arrays.equals(current.signatures, next.signatures))
            throw new Exception("APK не прошёл проверку версии или подписи");
    }

    private void ready(Uri uri, boolean install) {
        boolean allowed = activity.getPackageManager().canRequestPackageInstalls();
        activity.updateSheet(release, allowed ? "Файл проверен и готов к установке" :
            "Разрешите Колпаку устанавливать обновления в настройках Android.", 100,
            allowed ? "Установить" : "Настройки", () -> inspect(true), this::cancel, !hidden);
        if (!install) return;
        try {
            Intent intent = allowed ? new Intent(Intent.ACTION_VIEW).setDataAndType(uri, MIME)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) :
                new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + activity.getPackageName()));
            activity.startActivity(intent);
        } catch (RuntimeException e) {
            activity.updateSheet(release, "Android не смог открыть " + (allowed ? "установщик" : "настройки"),
                100, "Повторить", () -> inspect(true), this::cancel, true);
        }
    }

    private static String pauseReason(int reason) {
        switch (reason) {
            case DownloadManager.PAUSED_QUEUED_FOR_WIFI: return "Ожидание Wi-Fi";
            case DownloadManager.PAUSED_WAITING_FOR_NETWORK: return "Ожидание сети";
            default: return "Ожидание повтора";
        }
    }

    private static String failure(int reason) {
        switch (reason) {
            case DownloadManager.ERROR_INSUFFICIENT_SPACE: return "Недостаточно места для APK";
            case DownloadManager.ERROR_DEVICE_NOT_FOUND: return "Хранилище недоступно";
            case DownloadManager.ERROR_CANNOT_RESUME: return "Соединение прервалось. Начните загрузку заново";
            default: return "Ошибка загрузки " + (reason < 600 ? "HTTP " : "№ ") + reason;
        }
    }
}
