package com.manhuntae.android;

import android.content.Context;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/**
 * The game's own log, kept in files: Android drops the game's lines from logcat within minutes, and a
 * problem is usually reported after that. The :game process copies its own logcat lines (threadtime,
 * the layout Diagnostics reads) to files/game.log; the two sessions before stay as game-previous.log
 * and game-older.log. At most 8 MiB a session.
 */
final class GameLog {
    private static final String[] NAMES = {"game.log", "game-previous.log", "game-older.log"};
    private static final long LIMIT = 8L * 1024 * 1024;
    /** A session that ended badly. */
    static final Pattern STOPPED = Pattern.compile("guest stopped|guest fault|dispatch fault|Fatal signal|FATAL EXCEPTION");
    private GameLog() {}

    static File[] files(Context context) {
        File[] files = new File[NAMES.length];
        for (int i = 0; i < NAMES.length; i++) files[i] = new File(context.getFilesDir(), NAMES[i]);
        return files;
    }

    /** In the :game process, once: rotates the files and copies this process's log lines to game.log. */
    static void start(Context context) {
        File[] files = files(context);
        for (int i = files.length - 1; i > 0; i--) if (files[i - 1].isFile()) files[i - 1].renameTo(files[i]);
        Thread copier = new Thread(() -> {
            Process process = null;
            try (OutputStream out = new FileOutputStream(files[0])) {
                process = new ProcessBuilder("logcat", "-v", "threadtime", "--pid=" + android.os.Process.myPid())
                        .redirectErrorStream(true).start();
                byte[] buffer = new byte[16384]; long written = 0;
                try (InputStream in = process.getInputStream()) {
                    for (int n; (n = in.read(buffer)) != -1;) {
                        if (written + n > LIMIT) { out.write("… registro recortado (8 MiB)\n".getBytes(StandardCharsets.UTF_8)); break; }
                        out.write(buffer, 0, n); out.flush(); written += n;
                    }
                }
            } catch (IOException ignored) {   // only a convenience for reports
            } finally { if (process != null) process.destroy(); }
        }, "GameLog");
        copier.setDaemon(true);
        copier.start();
    }

    /** The session a report is about: the last one, or with a problem pending, the newest that ended badly.
     *  Falls back to logcat when the files are missing (a build before this log). */
    static String session(Context context, String problem) {
        String newest = null;
        for (File file : files(context)) {
            String text = tail(file);
            if (text.isEmpty()) continue;
            if (newest == null) newest = text;
            if (problem == null) break;
            if (STOPPED.matcher(text).find()) return text;
        }
        if (newest != null) return newest;
        try { return new String(Diagnostics.logcat(0, "mh_game:I", "*:S"), StandardCharsets.UTF_8); }
        catch (IOException error) { return ""; }
    }

    /** The last 1 MiB of a file (its first, partial line dropped). */
    private static String tail(File file) {
        if (!file.isFile() || file.length() == 0) return "";
        try (RandomAccessFile input = new RandomAccessFile(file, "r")) {
            long start = Math.max(0, input.length() - 1024 * 1024);
            byte[] data = new byte[(int) (input.length() - start)];
            input.seek(start);
            input.readFully(data);
            String text = new String(data, StandardCharsets.UTF_8);
            return start > 0 ? text.substring(text.indexOf('\n') + 1) : text;
        } catch (IOException error) { return ""; }
    }
}
