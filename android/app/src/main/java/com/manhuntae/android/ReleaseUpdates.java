package com.manhuntae.android;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import javax.net.ssl.HttpsURLConnection;

/** Optional GitHub release check (as in the other ports). Nothing is downloaded or installed in the background. */
final class ReleaseUpdates {
    static final String REPO = "https://github.com/codepdbh/mh-androidevolved/";
    static final String LATEST_PAGE = REPO + "releases/latest";
    private static final String API = "https://api.github.com/repos/codepdbh/mh-androidevolved/releases/";
    private ReleaseUpdates() {}

    static final class Result {
        final String tag, url, error;
        Result(String tag, String url, String error) { this.tag = tag; this.url = url; this.error = error; }
    }
    static SharedPreferences prefs(Context context) { return context.getSharedPreferences("updates", 0); }
    static String installed(Context context) {
        try { return context.getPackageManager().getPackageInfo(context.getPackageName(), 0).versionName; }
        catch (Exception ignored) { return "0.0.0"; }
    }

    static void check(Context context, boolean force, Consumer<Result> callback) {
        Context app = context.getApplicationContext();
        Handler main = new Handler(Looper.getMainLooper());
        Thread worker = new Thread(() -> {
            Result result;
            try { result = fetch(app, force); }
            catch (Exception error) { result = new Result(null, null, Lang.t(app, "No se pudo consultar GitHub. Comprueba tu conexión e inténtalo después.")); }
            Result value = result;
            main.post(() -> callback.accept(value));
        }, "GitHubReleaseCheck");
        worker.setDaemon(true); worker.start();
    }

    /** The version whose "what's new" notice is still pending (versionCode grew since the last launch), or null. */
    static String pendingWhatsNew(Context context) {
        android.content.pm.PackageInfo info;
        try { info = context.getPackageManager().getPackageInfo(context.getPackageName(), 0); }
        catch (Exception ignored) { return null; }
        long current = info.getLongVersionCode();
        SharedPreferences prefs = prefs(context);
        long previous = prefs.getLong("seen_version_code", 0);
        if (previous != current) {
            boolean updated = previous != 0 ? current > previous : info.lastUpdateTime > info.firstInstallTime;
            SharedPreferences.Editor edit = prefs.edit().putLong("seen_version_code", current);
            if (updated) edit.putString("whats_new", installed(context)); else edit.remove("whats_new");
            edit.apply();
        }
        String pending = prefs.getString("whats_new", "");
        return pending.isEmpty() ? null : pending;
    }
    static void whatsNewSeen(Context context) { prefs(context).edit().remove("whats_new").apply(); }

    /** Release notes of v{version} as plain text, or null. */
    static void releaseNotes(Context context, String version, Consumer<String> callback) {
        Handler main = new Handler(Looper.getMainLooper());
        Thread worker = new Thread(() -> {
            String notes = null;
            try { notes = plainText(get(context, "tags/v" + Uri.encode(version)).optString("body")); }
            catch (Exception ignored) { }
            String value = notes;
            main.post(() -> callback.accept(value));
        }, "GitHubReleaseNotes");
        worker.setDaemon(true); worker.start();
    }

    static String plainText(String markdown) {
        if (markdown == null || markdown.trim().isEmpty()) return null;
        return markdown.replace("\r", "")
                .replaceAll("(?m)^#{1,6}\\s*", "").replaceAll("(?m)^>\\s?", "")
                .replaceAll("(?m)^(\\s*)[-*]\\s+", "$1• ").replace("**", "").replace("`", "")
                .replaceAll("\\[([^\\]]+)\\]\\([^)]+\\)", "$1").replaceAll("\n{3,}", "\n\n").trim();
    }

    /** A release from the API; null when there is none (404). */
    private static JSONObject get(Context context, String path) throws Exception {
        HttpsURLConnection connection = (HttpsURLConnection) new URL(API + path).openConnection();
        connection.setConnectTimeout(6000); connection.setReadTimeout(6000);
        connection.setRequestProperty("Accept", "application/vnd.github+json");
        connection.setRequestProperty("User-Agent", "Manhunt-Android-Evolved/" + installed(context));
        try {
            int code = connection.getResponseCode();
            if (code == 404) return null;
            if (code != 200) throw new IOException("GitHub " + code);
            ByteArrayOutputStream body = new ByteArrayOutputStream();
            try (InputStream input = connection.getInputStream()) {
                byte[] buffer = new byte[8192]; int n;
                while ((n = input.read(buffer)) != -1) {
                    if (body.size() + n > 512 * 1024) throw new IOException("respuesta demasiado grande");
                    body.write(buffer, 0, n);
                }
            }
            return new JSONObject(new String(body.toByteArray(), StandardCharsets.UTF_8));
        } finally { connection.disconnect(); }
    }

    private static Result fetch(Context context, boolean force) throws Exception {
        SharedPreferences prefs = prefs(context);
        long age = System.currentTimeMillis() - prefs.getLong("last_check", 0);
        if (!force && age >= 0 && age < TimeUnit.HOURS.toMillis(6)) {
            String url = prefs.getString("latest_url", LATEST_PAGE);
            return new Result(prefs.getString("latest_tag", ""), url.startsWith(REPO + "releases/") ? url : LATEST_PAGE, null);
        }
        JSONObject release = get(context, "latest");
        String tag = "", url = REPO + "releases";
        if (release != null && !release.optBoolean("draft") && !release.optBoolean("prerelease")) {
            tag = release.getString("tag_name");
            url = REPO + "releases/tag/" + Uri.encode(tag);
            // The APK of this build's variant (each installs over itself), only from this repository.
            String wanted = android.os.Process.is64Bit() ? "arm64" : "arm32";
            JSONArray assets = release.optJSONArray("assets");
            if (assets != null) for (int i = 0; i < assets.length(); i++) {
                JSONObject asset = assets.getJSONObject(i);
                String name = asset.optString("name").toLowerCase(java.util.Locale.ROOT), download = asset.optString("browser_download_url");
                if (name.endsWith(".apk") && name.contains(wanted) && download.startsWith(REPO + "releases/download/" + Uri.encode(tag) + "/")) { url = download; break; }
            }
        }
        prefs.edit().putLong("last_check", System.currentTimeMillis()).putString("latest_tag", tag).putString("latest_url", url).apply();
        return new Result(tag, url, null);
    }
}
