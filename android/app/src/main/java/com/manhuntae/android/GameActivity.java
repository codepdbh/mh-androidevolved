package com.manhuntae.android;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.provider.Settings;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.widget.Toast;
import java.io.File;

/**
 * Full-screen game view: runs the translated game (libmh_game, a private build) on a SurfaceView.
 * Runs in its own process, so a fault in the guest does not take the launcher with it.
 * Reads the user's own copy from /sdcard/mh-androidevolved (all-files access).
 */
public final class GameActivity extends Activity implements SurfaceHolder.Callback {
    static final String GAME_DIR = "/sdcard/mh-androidevolved";
    /** No frame limit: the game runs until it reaches code not translated yet (the last frame stays). */
    static final int FRAMES = 0;
    private static boolean loaded;
    private boolean started;

    private static native boolean nativeStart(Object surface, String exe, String dir, int frames, boolean realtime, int langid, float scale, int display, String saves);
    private static native void nativeMouseMove(int dx, int dy);
    private static native void nativeMouseWheel(int dz);
    /** 1 in gameplay, 0 in a menu, -1 before the first frame (game_jni.c reads the game's own flag). */
    private static native int nativeGameplay();
    private TouchControls controls;
    private final android.os.Handler poll = new android.os.Handler(android.os.Looper.getMainLooper());
    /** Five times a second: the touch controls follow gameplay / menus. */
    private final Runnable modePoll = new Runnable() {
        @Override public void run() {
            if (started && controls != null) controls.setGameplay(nativeGameplay() == 1);
            poll.postDelayed(this, 200);
        }
    };
    /** Intent extras: internal resolution (times the game's 640x480; 0 = the screen's), display mode
     *  (0 = 4:3 with bars, 1 = stretched, 2 = widescreen), on-screen controls. */
    static final String EXTRA_SCALE = "scale", EXTRA_DISPLAY = "display", EXTRA_CONTROLS = "controls";
    /** Intent extra: the game's clock follows real time instead of the deterministic virtual clock
     *  (1 ms per query, the one the x86 references were traced with). Smoother when the device is
     *  faster than the game's clock queries imply; off by default because only the virtual clock
     *  reproduces the validated paths exactly. */
    static final String EXTRA_REALTIME = "realtime";
    /** Intent extra: the game's language as a Windows LANGID (see LANGUAGES). */
    static final String EXTRA_LANGID = "langid";
    /** The languages of the game's texts (levels/GLOBAL/PC_TEXT) and the LANGID that selects each:
     *  the game reads GetUserDefaultLangID; its German is chosen by Austrian German (it gives
     *  English to German as spoken in Germany). */
    static final String[] LANGUAGE_NAMES = {"English", "Español", "Français", "Deutsch", "Italiano"};
    static final int[] LANGUAGES = {0x0409, 0x0c0a, 0x040c, 0x0c07, 0x0410};
    static final String[] LANGUAGE_CODES = {"en", "es", "fr", "de", "it"};
    /** DirectInput scan code, or 0x100 + n for mouse button n. */
    private static native void nativeKey(int key, boolean down);
    static final int MOUSE_LEFT = 0x100;

    /** Whether the private game library is part of this build (checked without loading it). */
    static boolean bundled(android.content.Context context) {
        return new File(context.getApplicationInfo().nativeLibraryDir, "libmh_game.so").isFile();
    }
    static boolean available() {
        if (loaded) return true;
        try { System.loadLibrary("mh_game"); loaded = true; } catch (LinkageError | SecurityException e) { loaded = false; }
        return loaded;
    }

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        GameLog.start(this);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        SurfaceView view = new SurfaceView(this);
        view.getHolder().addCallback(this);
        android.widget.FrameLayout root = new android.widget.FrameLayout(this);
        root.addView(view);
        if (getIntent().getBooleanExtra(EXTRA_CONTROLS, true)) {
            root.addView(controls = new TouchControls(this, getIntent().getIntExtra(EXTRA_LANGID, LANGUAGES[0]), new TouchControls.Input() {
                @Override public void key(int scanCode, boolean down) { if (started) nativeKey(scanCode, down); }
                @Override public void mouseMove(int dx, int dy) { if (started) nativeMouseMove(dx, dy); }
                @Override public void mouseWheel(int dz) { if (started) nativeMouseWheel(dz); }
            }));
        }
        setContentView(root);
        if (controls != null) poll.post(modePoll);
        immersive();
        if (!available()) { Toast.makeText(this, "Biblioteca del juego no incluida", Toast.LENGTH_LONG).show(); finish(); return; }
        if (Build.VERSION.SDK_INT >= 30 && !Environment.isExternalStorageManager()) {
            Toast.makeText(this, "Permite el acceso a archivos para leer " + GAME_DIR, Toast.LENGTH_LONG).show();
            startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName())));
        }
    }
    @Override public void onWindowFocusChanged(boolean focus) { super.onWindowFocusChanged(focus); if (focus) immersive(); }
    private void immersive() {
        if (Build.VERSION.SDK_INT >= 30) {
            WindowInsetsController c = getWindow().getInsetsController();
            if (c != null) {
                c.hide(WindowInsets.Type.systemBars());
                c.setSystemBarsBehavior(WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
            }
        } else {
            getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
        }
    }

    /** Without on-screen controls, a touch is the left mouse button (it skips the intro movie). */
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (!started) return super.onTouchEvent(e);
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) nativeKey(MOUSE_LEFT, true);
        else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) nativeKey(MOUSE_LEFT, false);
        return true;
    }
    /** DirectInput scan codes of the letters A-Z and the digits 0-9 (row keys). */
    private static final int[] LETTERS = {0x1e, 0x30, 0x2e, 0x20, 0x12, 0x21, 0x22, 0x23, 0x17, 0x24, 0x25, 0x26, 0x32,
        0x31, 0x18, 0x19, 0x10, 0x13, 0x1f, 0x14, 0x16, 0x2f, 0x11, 0x2d, 0x15, 0x2c};
    private static final int[] DIGITS = {0x0b, 0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0a};
    /** Hardware keys: a keyboard as on the PC (the game's REMAP CONTROLS defaults: WASD/arrows, Shift,
     *  Ctrl, Space, Tab, F, Q/E, X, R, 1-4) and a gamepad (A accept, B back, X use, Y inventory swap). */
    private static int scanCode(int keyCode) {
        if (keyCode >= KeyEvent.KEYCODE_A && keyCode <= KeyEvent.KEYCODE_Z) return LETTERS[keyCode - KeyEvent.KEYCODE_A];
        if (keyCode >= KeyEvent.KEYCODE_0 && keyCode <= KeyEvent.KEYCODE_9) return DIGITS[keyCode - KeyEvent.KEYCODE_0];
        switch (keyCode) {
            case KeyEvent.KEYCODE_ENTER: case KeyEvent.KEYCODE_DPAD_CENTER: case KeyEvent.KEYCODE_BUTTON_A: return 0x1c;
            case KeyEvent.KEYCODE_ESCAPE: case KeyEvent.KEYCODE_BUTTON_B: case KeyEvent.KEYCODE_BUTTON_START: return 0x01;
            case KeyEvent.KEYCODE_DPAD_UP: return 0xc8;
            case KeyEvent.KEYCODE_DPAD_DOWN: return 0xd0;
            case KeyEvent.KEYCODE_DPAD_LEFT: return 0xcb;
            case KeyEvent.KEYCODE_DPAD_RIGHT: return 0xcd;
            case KeyEvent.KEYCODE_SPACE: case KeyEvent.KEYCODE_BUTTON_X: return 0x39;
            case KeyEvent.KEYCODE_TAB: case KeyEvent.KEYCODE_BUTTON_Y: return 0x0f;
            case KeyEvent.KEYCODE_SHIFT_LEFT: return 0x2a;
            case KeyEvent.KEYCODE_SHIFT_RIGHT: return 0x36;
            case KeyEvent.KEYCODE_CTRL_LEFT: return 0x1d;
            case KeyEvent.KEYCODE_CTRL_RIGHT: return 0x9d;
            case KeyEvent.KEYCODE_FORWARD_DEL: return 0xd3;
            case KeyEvent.KEYCODE_INSERT: return 0xd2;
            case KeyEvent.KEYCODE_PAGE_DOWN: return 0xd1;
            case KeyEvent.KEYCODE_MOVE_END: return 0xcf;
            default: return -1;
        }
    }
    @Override public boolean onKeyDown(int keyCode, KeyEvent e) {
        if (started && (keyCode == KeyEvent.KEYCODE_BUTTON_L1 || keyCode == KeyEvent.KEYCODE_BUTTON_R1)) {   // previous / next weapon
            if (e.getRepeatCount() == 0) nativeMouseWheel(keyCode == KeyEvent.KEYCODE_BUTTON_L1 ? 120 : -120);
            return true;
        }
        int k = scanCode(keyCode); if (!started || k < 0) return super.onKeyDown(keyCode, e);
        nativeKey(k, true); return true;
    }
    /** A mouse wheel: the game's INVENTORY UP / DOWN. */
    @Override public boolean onGenericMotionEvent(MotionEvent e) {
        if (started && e.getActionMasked() == MotionEvent.ACTION_SCROLL) {
            float v = e.getAxisValue(MotionEvent.AXIS_VSCROLL);
            if (v != 0) { nativeMouseWheel(Math.round(v * 120)); return true; }
        }
        return super.onGenericMotionEvent(e);
    }
    @Override public boolean onKeyUp(int keyCode, KeyEvent e) {
        if (started && (keyCode == KeyEvent.KEYCODE_BUTTON_L1 || keyCode == KeyEvent.KEYCODE_BUTTON_R1)) return true;
        int k = scanCode(keyCode); if (!started || k < 0) return super.onKeyUp(keyCode, e);
        nativeKey(k, false); return true;
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {}
    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
        if (started || !loaded) return;
        File exe = new File(GAME_DIR, "manhunt.exe");
        if (!exe.canRead()) { Toast.makeText(this, "No se puede leer " + exe, Toast.LENGTH_LONG).show(); return; }
        File saves = new File(getFilesDir(), "saves");   // the game's saves (User Files\\SaveGames), never in the original data
        saves.mkdirs();
        started = nativeStart(holder.getSurface(), exe.getPath(), GAME_DIR, FRAMES, getIntent().getBooleanExtra(EXTRA_REALTIME, false),
                              getIntent().getIntExtra(EXTRA_LANGID, 0x0409),
                              getIntent().getFloatExtra(EXTRA_SCALE, 0f), getIntent().getIntExtra(EXTRA_DISPLAY, 2), saves.getPath());
    }
    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        // The guest cannot be paused or moved to a new surface yet: leaving the game ends its process.
        if (started) { finish(); android.os.Process.killProcess(android.os.Process.myPid()); }
    }
}
