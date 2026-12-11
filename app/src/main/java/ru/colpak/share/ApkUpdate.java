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
import android.widget.Toast;
import java.io.File;
import java.util.Arrays;

final class ApkUpdate {
    private static boolean running;
    static void start(Activity a, ReleaseCheck release) {
        if (running) return;
        if (!a.getPackageManager().canRequestPackageInstalls()) {
            new android.app.AlertDialog.Builder(a).setTitle("Разрешение на установку")
                .setMessage("Разрешите установку из этого приложения, затем повторите проверку обновлений.")
                .setNegativeButton("Отмена", null)
                .setPositiveButton("Настройки", (d,w) -> a.startActivity(new Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.getPackageName())))).show();
            return;
        }
        File dir = a.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (dir == null) { Toast.makeText(a,"Хранилище недоступно",Toast.LENGTH_LONG).show(); return; }
        String name = "colpak-update-" + release.version + ".apk";
        File apk = new File(dir,name);
        if (apk.exists() && !apk.delete()) return;
        DownloadManager dm = (DownloadManager)a.getSystemService(Activity.DOWNLOAD_SERVICE);
        final long id;
        try {
            DownloadManager.Request req = new DownloadManager.Request(Uri.parse(release.url))
                .setTitle("Колпак " + release.version)
                .setMimeType("application/vnd.android.package-archive")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(a,Environment.DIRECTORY_DOWNLOADS,name);
            id = dm.enqueue(req);
        } catch (Exception e) { Toast.makeText(a,"Не удалось начать загрузку",Toast.LENGTH_LONG).show(); return; }
        running = true;
        Toast.makeText(a,"Скачивание обновления…",Toast.LENGTH_LONG).show();
        new Thread(() -> {
            try {
                boolean done = false;
                for (int i=0;i<600;i++) {
                    try (Cursor c = dm.query(new DownloadManager.Query().setFilterById(id))) {
                        if (c == null || !c.moveToFirst()) throw new Exception("Загрузка недоступна");
                        int status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS));
                        if (status == DownloadManager.STATUS_FAILED) throw new Exception("Ошибка загрузки");
                        if (status == DownloadManager.STATUS_SUCCESSFUL) { done=true; break; }
                    }
                    Thread.sleep(1000);
                }
                if (!done) throw new Exception("Время загрузки истекло");
                PackageManager pm = a.getPackageManager();
                PackageInfo current = pm.getPackageInfo(a.getPackageName(), PackageManager.GET_SIGNATURES);
                PackageInfo next = pm.getPackageArchiveInfo(apk.getAbsolutePath(), PackageManager.GET_SIGNATURES);
                if (next == null || !a.getPackageName().equals(next.packageName)
                    || !release.version.equals(next.versionName) || next.versionCode <= current.versionCode
                    || current.signatures == null || next.signatures == null
                    || !Arrays.equals(current.signatures,next.signatures)) throw new Exception("APK не прошёл проверку");
                Uri uri = dm.getUriForDownloadedFile(id);
                if (uri == null) throw new Exception("Файл недоступен");
                a.runOnUiThread(() -> {
                    running=false;
                    if (a.isFinishing() || a.isDestroyed()) return;
                    new android.app.AlertDialog.Builder(a).setTitle("Обновление скачано")
                        .setMessage("Установить версию " + release.version + "?")
                        .setNegativeButton("Отмена",null)
                        .setPositiveButton("Установить",(d,w)->{
                            try {
                                a.startActivity(new Intent(Intent.ACTION_VIEW)
                                    .setDataAndType(uri,"application/vnd.android.package-archive")
                                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                            } catch (Exception e) { Toast.makeText(a,"Установщик недоступен",Toast.LENGTH_LONG).show(); }
                        }).show();
                });
            } catch (Exception e) {
                dm.remove(id);
                a.runOnUiThread(() -> { running=false; Toast.makeText(a,e.getMessage(),Toast.LENGTH_LONG).show(); });
            }
        },"apk-update").start();
    }
}
