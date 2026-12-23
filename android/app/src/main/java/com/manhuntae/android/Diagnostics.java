package com.manhuntae.android;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Process;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Problem reports for GitHub (as in the other ports). A report holds this app's own log, the device
 * and the launcher options; never game files or saves. Nothing is sent by the app: it opens the
 * new-issue page with the text written, and the player decides whether to submit it.
 */
final class Diagnostics {
    static final String ISSUES = ReleaseUpdates.REPO + "issues/new";
    private static final int LIMIT = 4 * 1024 * 1024;
    private static final String PREFS = "diagnostics";
    private Diagnostics() {}

    /** How the last game session ended badly and has not been asked about yet, or null.
     *  A crash or ANR of the :game process, or the guest reaching code that is not translated yet
     *  (game_jni.c logs "guest stopped" and keeps the last frame on screen). Slow: off the UI thread. */
    static String unreportedProblem(Context context) {
        SharedPreferences prefs = context.getSharedPreferences(PREFS, 0);
        if (Build.VERSION.SDK_INT >= 30) {
            ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            long seen = prefs.getLong("crash_seen", 0);
            try {
                if (manager != null) for (ApplicationExitInfo exit : manager.getHistoricalProcessExitReasons(context.getPackageName(), 0, 8)) {
                    if (exit.getTimestamp() <= seen || !exit.getProcessName().endsWith(":game")) continue;
                    int reason = exit.getReason();
                    if (reason == ApplicationExitInfo.REASON_CRASH || reason == ApplicationExitInfo.REASON_CRASH_NATIVE || reason == ApplicationExitInfo.REASON_ANR)
                        return Lang.t(context, reason == ApplicationExitInfo.REASON_ANR ? "El juego dejó de responder" : "El juego se cerró inesperadamente")
                                + (exit.getDescription() == null ? "" : " (" + exit.getDescription() + ")");
                }
            } catch (RuntimeException ignored) { }
        }
        String stop = lastStop(context);
        if (stop != null && !stop.equals(prefs.getString("stop_seen", ""))) return Lang.t(context, "El juego se detuvo en una parte aún no traducida");
        return null;
    }
    static void acknowledge(Context context) {
        String stop = lastStop(context);
        context.getSharedPreferences(PREFS, 0).edit().putLong("crash_seen", System.currentTimeMillis())
                .putString("stop_seen", stop == null ? "" : stop).apply();
    }
    /** The stop line of the newest session (its time and pid make it unique), or null. Read from the game's own
     *  log file (GameLog), else from logcat. */
    private static String lastStop(Context context) {
        String found = null;
        for (String line : GameLog.session(context, null).split("\n"))
            if (line.contains("guest stopped") || line.contains("guest fault")) found = line.trim();
        return found;
    }

    static String summary(Context context) {
        return "Manhunt Android Evolved " + ReleaseUpdates.installed(context)
                + "\nAPK ABI: " + (Process.is64Bit() ? "arm64-v8a" : "armeabi-v7a")
                + "\nTeléfono: " + Build.MANUFACTURER + " " + Build.MODEL
                + "\nAndroid: " + Build.VERSION.RELEASE + " (API " + Build.VERSION.SDK_INT + ")"
                + "\nSoC: " + (Build.VERSION.SDK_INT >= 31 ? Build.SOC_MANUFACTURER + " " + Build.SOC_MODEL : Build.HARDWARE)
                + "\nRAM: " + memory(context)
                + "\nOpciones: " + MainActivity.describeOptions(context) + "\n";
    }
    private static String memory(Context context) {
        ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
        if (manager == null) return "?";
        ActivityManager.MemoryInfo info = new ActivityManager.MemoryInfo(); manager.getMemoryInfo(info);
        return Math.round(info.totalMem / 1073741824.0 * 10) / 10.0 + " GB";
    }

    // Lines that explain a stop or a crash (game_runner.c, port_api.c, game_jni.c, Android's crash lines).
    private static final Pattern KEY_LINE = Pattern.compile(
            "guest stopped|guest fault|dispatch fault|game run ended|WinMain returned|left esp|cannot open|\\(return 0x|port: "
            + "|unresolved|not translated|missing|failed|unavailable|error|Fatal signal|abort"
            + "| [EF] |#[0-9]{2} pc [0-9a-f]+ ", Pattern.CASE_INSENSITIVE);
    // Per-frame chatter.
    private static final Pattern NOISE = Pattern.compile("draw kind=|dumped |touch |perf 120");
    // GitHub refuses the new-issue link past roughly 8 KB once it is URL-encoded.
    private static final int URL_BUDGET = 7500;

    /** "20:30:40.892 W text" from a threadtime line, to save room in the link. */
    private static String compact(String line) {
        if (line.contains(" pc ")) line = line.replaceAll("/data/app/\\S*/", "").replaceAll(" \\(BuildId: [0-9a-f]+\\)", "");
        String[] parts = line.trim().split("\\s+", 6);
        if (parts.length < 6) return line;
        String message = parts[5];
        int colon = message.indexOf(": ");
        String text = parts[1] + " " + parts[4] + " " + (colon >= 0 ? message.substring(colon + 2) : message);
        return text.length() > 420 ? text.substring(0, 420) + "…" : text;
    }
    /** Lines that only differ in their time or numbers become one, with how often it came. */
    private static List<String> distinct(List<String> lines) {
        LinkedHashMap<String, Integer> count = new LinkedHashMap<>();
        HashMap<String, String> last = new HashMap<>();
        for (String line : lines) {
            String text = line.length() > 13 ? line.substring(13) : line;
            String key = text.contains(" pc ") ? text : text.replaceAll("[0-9a-f]*[0-9][0-9a-f]*", "#");
            Integer seen = count.remove(key);
            count.put(key, seen == null ? 1 : seen + 1);
            last.put(key, line);
        }
        List<String> result = new ArrayList<>();
        for (Map.Entry<String, Integer> entry : count.entrySet())
            result.add(last.get(entry.getKey()) + (entry.getValue() > 1 ? " (x" + entry.getValue() + ")" : ""));
        return result;
    }
    private static <T> List<T> last(List<T> list, int count) {
        return list.size() <= count ? list : new ArrayList<>(list.subList(list.size() - count, list.size()));
    }

    /** The error lines of the last session, its last performance line and its last lines. */
    private static final class ErrorLog {
        final List<String> errors, tail; final String perf;
        ErrorLog(Context context, String problem) {
            List<String> key = new ArrayList<>(), rest = new ArrayList<>();
            String lastPerf = null, log = GameLog.session(context, problem);
            // Android's own lines about a crash (the dump comes from another process, so it is not in the game's file).
            try { log += new String(logcat(0, "AndroidRuntime:E", "DEBUG:F", "libc:F", "*:S"), StandardCharsets.UTF_8); }
            catch (IOException error) { log += error + "\n"; }
            for (String line : log.split("\n")) {
                if (line.contains("perf 120")) { lastPerf = compact(line); continue; }
                if (NOISE.matcher(line).find()) continue;
                if (KEY_LINE.matcher(line).find() || line.contains("AndroidRuntime") || line.contains(" DEBUG ")) key.add(compact(line));
                else if (line.contains(" mh_game")) rest.add(compact(line));   // the game's tag, not paths that name libmh_game
            }
            errors = last(distinct(key), 40); tail = distinct(rest); perf = lastPerf;
        }
        String text(int errorLines, int tailLines) {
            List<String> e = last(errors, errorLines), t = last(tail, tailLines);
            return (e.isEmpty() ? "(sin líneas de error)" : String.join("\n", e))
                    + (perf == null ? "" : "\nÚltimo rendimiento: " + perf)
                    + (t.isEmpty() ? "" : "\n--- últimas líneas del juego ---\n" + String.join("\n", t));
        }
    }

    /** The new-issue link with the report written, and the longer log for the clipboard. */
    static final class Issue {
        final Uri uri; final String log;
        Issue(Uri uri, String log) { this.uri = uri; this.log = log; }
    }
    /** kind: bug, crash, controls, graphics, performance, idea; it becomes the title prefix and a label. */
    static Issue issue(Context context, String kind, String title, String description, String problem) {
        ErrorLog log = new ErrorLog(context, problem);
        String fullTitle = "[" + kind + "] " + Build.MODEL + ": " + (title.isEmpty() ? (problem == null ? "" : problem) : title);
        int errors = log.errors.size(), tail = Math.min(log.tail.size(), 40);
        String described = description.isEmpty() ? "" : description + "\n";
        while (true) {
            String body = "### Qué ocurrió\n" + (problem == null ? "" : problem + "\n") + described
                    + "\n### Pasos para reproducirlo\n\n"
                    + "### Dispositivo\n" + summary(context)
                    + "\n### Resumen técnico\n```\n" + log.text(errors, tail) + "\n```\n"
                    + "\n_Enviado desde el launcher. No incluye archivos del juego ni partidas._\n";
            String link = ISSUES + "?title=" + encode(fullTitle) + "&labels=" + encode(label(kind)) + "&body=" + encode(body);
            if (link.length() <= URL_BUDGET || (tail == 0 && errors <= 1))
                return new Issue(Uri.parse(link), log.errors.isEmpty() && log.tail.isEmpty() ? null : "```\n" + log.text(40, 300) + "\n```\n");
            if (tail > 0) tail = Math.max(0, tail - 3); else --errors;
        }
    }
    private static String label(String kind) {
        switch (kind) {
            case "idea": return "enhancement";
            case "cierre": return "bug,cierre";
            case "controles": return "bug,controles";
            case "gráficos": return "bug,gráficos";
            case "rendimiento": return "bug,rendimiento";
            default: return "bug";
        }
    }
    private static String encode(String text) {
        try { return java.net.URLEncoder.encode(text, "UTF-8"); }
        catch (java.io.UnsupportedEncodingException error) { throw new IllegalStateException(error); }
    }

    static File createReport(Context context) throws Exception {
        File directory = new File(context.getCacheDir(), "reports");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("No se pudo crear el informe.");
        File[] old = directory.listFiles();
        if (old != null) for (File file : old)
            if (file.isFile() && file.lastModified() < System.currentTimeMillis() - TimeUnit.DAYS.toMillis(7)) file.delete();
        File report = new File(directory, "Manhunt-diagnostico-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(new Date()) + ".zip");
        try (ZipOutputStream zip = new ZipOutputStream(new FileOutputStream(report))) {
            add(zip, "informe.txt", (summary(context) + "Fecha: " + new Date() + "\nABI: " + Arrays.toString(Build.SUPPORTED_ABIS) + "\n").getBytes(StandardCharsets.UTF_8));
            add(zip, "logcat.txt", logcat(0));
            for (File log : GameLog.files(context)) if (log.isFile())
                try (InputStream input = new java.io.FileInputStream(log)) { add(zip, log.getName(), readLimited(input)); }
            ActivityManager manager = (ActivityManager) context.getSystemService(Context.ACTIVITY_SERVICE);
            if (Build.VERSION.SDK_INT >= 30 && manager != null) addExitInfo(zip, manager, context);
        } catch (Exception error) { report.delete(); throw error; }
        return report;
    }
    /** Copies the report to Download/Manhunt (MediaStore: no permission needed for the app's own files). */
    static String saveToDownloads(Context context, File report) throws IOException {
        android.content.ContentValues values = new android.content.ContentValues();
        values.put(android.provider.MediaStore.MediaColumns.DISPLAY_NAME, report.getName());
        values.put(android.provider.MediaStore.MediaColumns.MIME_TYPE, "application/zip");
        values.put(android.provider.MediaStore.MediaColumns.RELATIVE_PATH, android.os.Environment.DIRECTORY_DOWNLOADS + "/Manhunt");
        android.content.ContentResolver resolver = context.getContentResolver();
        Uri target = resolver.insert(android.provider.MediaStore.Downloads.EXTERNAL_CONTENT_URI, values);
        if (target == null) throw new IOException("No se pudo crear el archivo en Descargas.");
        try (InputStream input = new java.io.FileInputStream(report); java.io.OutputStream output = resolver.openOutputStream(target, "w")) {
            if (output == null) throw new IOException("No se pudo escribir en Descargas.");
            byte[] buffer = new byte[65536];
            for (int n; (n = input.read(buffer)) != -1;) output.write(buffer, 0, n);
        } catch (IOException error) { resolver.delete(target, null, null); throw error; }
        return "Download/Manhunt/" + report.getName();
    }
    private static void add(ZipOutputStream zip, String name, byte[] data) throws IOException {
        zip.putNextEntry(new ZipEntry(name)); zip.write(data); zip.closeEntry();
    }
    private static byte[] readLimited(InputStream input) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[16384];
        while (output.size() < LIMIT) {
            int count = input.read(buffer, 0, Math.min(buffer.length, LIMIT - output.size()));
            if (count < 0) break;
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }
    /** This app's main and crash log buffers (all processes of our uid). */
    static byte[] logcat(int lines, String... filters) throws IOException {
        java.lang.Process process = null;
        try {
            List<String> command = new ArrayList<>(Arrays.asList("logcat", "-d", "-b", "main", "-b", "crash", "-v", "threadtime"));
            if (Build.VERSION.SDK_INT >= 31) command.add("--uid=" + Process.myUid());   // older logcat has no --uid; an app only reads its own lines there
            if (lines > 0) { command.add("-t"); command.add(String.valueOf(lines)); }
            command.addAll(Arrays.asList(filters));
            process = new ProcessBuilder(command).redirectErrorStream(true).start();
            java.lang.Process active = process;
            Thread timeout = new Thread(() -> {
                try { if (!active.waitFor(5, TimeUnit.SECONDS)) active.destroyForcibly(); }
                catch (InterruptedException ignored) { active.destroyForcibly(); Thread.currentThread().interrupt(); }
            }, "ReportLogcatTimeout");
            timeout.setDaemon(true); timeout.start();
            try (InputStream input = process.getInputStream()) { return readLimited(input); }
        } finally { if (process != null) process.destroy(); }
    }
    private static void addExitInfo(ZipOutputStream zip, ActivityManager manager, Context context) throws IOException {
        StringBuilder info = new StringBuilder();
        try {
            boolean traceAdded = false;
            for (ApplicationExitInfo exit : manager.getHistoricalProcessExitReasons(context.getPackageName(), 0, 5)) {
                info.append(new Date(exit.getTimestamp())).append(' ').append(exit.getProcessName()).append(" reason=").append(exit.getReason())
                        .append(" status=").append(exit.getStatus()).append(" description=").append(exit.getDescription()).append('\n');
                if (!traceAdded && (exit.getReason() == ApplicationExitInfo.REASON_CRASH_NATIVE || exit.getReason() == ApplicationExitInfo.REASON_ANR)) {
                    try (InputStream trace = exit.getTraceInputStream()) {
                        if (trace != null) {
                            add(zip, exit.getReason() == ApplicationExitInfo.REASON_CRASH_NATIVE ? "native-crash.pb" : "anr-trace.txt", readLimited(trace));
                            traceAdded = true;
                        }
                    } catch (IOException error) { info.append("Traza no disponible: ").append(error).append('\n'); }
                }
            }
        } catch (RuntimeException error) { info.append(error); }
        add(zip, "cierres.txt", info.toString().getBytes(StandardCharsets.UTF_8));
    }
}
