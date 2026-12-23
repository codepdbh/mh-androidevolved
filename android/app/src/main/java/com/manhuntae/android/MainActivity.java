package com.manhuntae.android;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Environment;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Launcher in the style of the other Android Evolved ports: the game files and JUGAR on the left,
 * options on the right (languages, image, controls, updates, problem reports, diagnostics).
 * The game reads the player's own copy from /sdcard/mh-androidevolved; nothing of it is bundled.
 */
public final class MainActivity extends Activity {
    // Manhunt: CCTV black and blood red.
    private static final int ACCENT = 0xFFE0352B, TEXT_DIM = 0x99FFFFFF;
    private static final String KNOWN_SHA256 = "5001b64f77690316330575fcfe6acd5c5115c5476c183ffec0d86779b0686b52";
    private static final int KNOWN_EXE_SIZE = 6304256;
    /** The folders of the game that it reads at start (next to manhunt.exe). */
    private static final String[] FOLDERS = {"levels", "audio", "pictures", "scripts", "initscripts"};
    static final String CHANNEL = "https://www.youtube.com/@daniel54bhp";
    private static native String nativeGetRuntimeDiagnostic();
    private static native String nativeInspectKnownPe(byte[] executable);
    private static native String nativeRunSelfTest();
    private static native String nativeReadDescriptor(int fd, byte[] expected);
    /** Optional private build artifacts: translated tests are only in builds made from the owner's copy. */
    private static final String TRANSLATED_HARNESS = "libmhae_time_test.so";
    private static final String TRANSLATED_EXPECTED = "translated/time_expected.json";

    /** Internal resolution choices: the screen's (default), or a multiple of the game's 640x480. */
    /** Index 0, the default, picks one for the phone (autoScale); stored under "resolution". */
    private static final String[] SCALE_NAMES = {"Automática", "Pantalla", "640×480", "960×720", "1280×960", "1920×1440"};
    private static final float[] SCALES = {-1f, 0f, 1f, 1.5f, 2f, 3f};
    /** The automatic resolution. The GPU is what limits weaker phones: a Redmi Note 8 (Adreno 610, 4 GB)
     *  spent ~24 ms a frame waiting for the GPU at its screen's 2340x1080. Memory size is the simple
     *  proxy for the phone's class that every Android version reports. */
    static float autoScale(Context context) {
        android.app.ActivityManager manager = (android.app.ActivityManager) context.getSystemService(ACTIVITY_SERVICE);
        android.app.ActivityManager.MemoryInfo info = new android.app.ActivityManager.MemoryInfo();
        if (manager != null) manager.getMemoryInfo(info);
        double gb = info.totalMem / 1073741824.0;
        return gb >= 7 ? 0f : gb >= 5 ? 2f : AUTO_LOW;
    }
    private static final float AUTO_LOW = 1.5f;
    /** The chosen resolution index; the old "scale" choice (Pantalla, 640, 1280, 1920) carried over. */
    private static int resolution(SharedPreferences p) {
        if (p.contains("resolution")) return Math.min(p.getInt("resolution", 0), SCALE_NAMES.length - 1);
        if (p.contains("scale")) return new int[] {1, 2, 4, 5}[Math.min(p.getInt("scale", 0), 3)];
        return 0;
    }
    private static float scale(Context context, SharedPreferences p) { float s = SCALES[resolution(p)]; return s < 0 ? autoScale(context) : s; }
    private static String scaleName(float s) { return s == 0 ? "Pantalla" : Math.round(640 * s) + "×" + Math.round(480 * s); }
    private String resolutionLabel() {
        int i = resolution(preferences);
        return i == 0 ? tr("Automática") + " · " + tr(scaleName(autoScale(this))) : tr(SCALE_NAMES[i]);
    }
    /** Display modes, as GameActivity.EXTRA_DISPLAY: 4:3 with bars, stretched, widescreen (default). */
    private static final String[] DISPLAY_NAMES = {"4:3 con bandas", "Estirada", "Panorámica"};

    private SharedPreferences preferences;
    private LinearLayout checksList, optionsList;
    private TextView status;
    private Button play, access;
    private boolean checkingUpdates, exeKnown;
    private String exeState = "";
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        preferences = getSharedPreferences("launcher", MODE_PRIVATE);
        immersive();
        setContentView(buildScreen());
        if (!Lang.chosen(this)) showLanguagePicker();
        checkUpdates(false);
        String updated = ReleaseUpdates.pendingWhatsNew(this);
        if (updated != null) showWhatsNew(updated);
    }
    @Override protected void onResume() {
        super.onResume();
        refresh();
        worker.execute(() -> {
            String problem = Diagnostics.unreportedProblem(this);
            if (problem == null) return;
            Diagnostics.acknowledge(this);
            main.post(() -> {
                if (isFinishing() || isDestroyed()) return;
                dialog().setTitle(tr("La última partida terminó mal"))
                        .setMessage(tr("%s.\n\n¿Quieres contarlo en GitHub? El registro técnico ya irá escrito.", problem))
                        .setPositiveButton(tr("Reportar"), (d, w) -> showReportForm(problem))
                        .setNegativeButton(tr("Ahora no"), null).show();
            });
        });
    }
    @Override public void onWindowFocusChanged(boolean focus) { super.onWindowFocusChanged(focus); if (focus) immersive(); }
    @Override protected void onDestroy() { worker.shutdownNow(); super.onDestroy(); }
    private void immersive() {
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                | View.SYSTEM_UI_FLAG_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN);
    }
    private String tr(String spanish, Object... args) { return Lang.t(this, spanish, args); }
    private AlertDialog.Builder dialog() { return new AlertDialog.Builder(this, android.R.style.Theme_DeviceDefault_Dialog_Alert); }

    // ---- Screen ------------------------------------------------------------------------------------------

    private View buildScreen() {
        FrameLayout screen = new FrameLayout(this);
        screen.setBackground(new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[] {0xFF050505, 0xFF2A0705, 0xFF050505}));
        LinearLayout columns = new LinearLayout(this);
        columns.setPadding(dp(24), dp(10), dp(24), dp(10));
        screen.addView(columns, new FrameLayout.LayoutParams(-1, -1));

        // Left: logo, game files and JUGAR.
        LinearLayout left = new LinearLayout(this);
        left.setOrientation(LinearLayout.VERTICAL);
        ScrollView leftScroll = new ScrollView(this);
        leftScroll.setFillViewport(true);
        leftScroll.addView(left);
        columns.addView(leftScroll, new LinearLayout.LayoutParams(0, -1, 1.1f));

        LinearLayout header = new LinearLayout(this);
        header.setGravity(Gravity.CENTER_VERTICAL);
        ImageView logo = new ImageView(this);
        logo.setImageDrawable(getApplicationInfo().loadIcon(getPackageManager()));
        header.addView(logo, new LinearLayout.LayoutParams(dp(68), dp(68)));
        LinearLayout titles = new LinearLayout(this);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.setPadding(dp(14), 0, 0, 0);
        TextView name = label("MANHUNT", 24, Color.WHITE, true);
        name.setLetterSpacing(.18f);
        titles.addView(name);
        titles.addView(label(tr("PC · recompilado de forma nativa para Android"), 12, TEXT_DIM, false));
        titles.addView(label(tr("Versión %s · en desarrollo", ReleaseUpdates.installed(this)), 11, ACCENT, true));
        header.addView(titles);
        left.addView(header, new LinearLayout.LayoutParams(-1, -2));

        LinearLayout card = card();
        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(-1, -2);
        cardParams.topMargin = dp(8);
        left.addView(card, cardParams);
        card.addView(label(tr("ARCHIVOS DEL JUEGO"), 12, ACCENT, true));
        status = label("", 13, 0xDDFFFFFF, false);
        status.setPadding(0, dp(4), 0, dp(6));
        card.addView(status);
        checksList = new LinearLayout(this);
        checksList.setOrientation(LinearLayout.VERTICAL);
        card.addView(checksList);

        play = actionButton(tr("JUGAR"), true);
        play.setOnClickListener(view -> play());
        left.addView(play, margins(-1, dp(54), 8));
        access = actionButton(tr("Permitir acceso a los archivos"), false);
        access.setOnClickListener(view -> requestAccess());
        left.addView(access, margins(-1, dp(46), 10));

        LinearLayout links = new LinearLayout(this);
        Button report = actionButton(tr("Reportar un problema"), false);
        report.setOnClickListener(view -> showReportForm(null));
        links.addView(report, new LinearLayout.LayoutParams(0, dp(46), 1f));
        Button channel = actionButton(tr("Canal oficial"), false);
        channel.setOnClickListener(view -> openUrl(Uri.parse(CHANNEL)));
        LinearLayout.LayoutParams channelParams = new LinearLayout.LayoutParams(0, dp(46), 1f);
        channelParams.leftMargin = dp(10);
        links.addView(channel, channelParams);
        left.addView(links, margins(-1, -2, 10));
        TextView legal = label(tr("No incluye archivos del juego: usa tu propia copia de Manhunt para PC."), 11, 0x66FFFFFF, false);
        legal.setPadding(0, dp(10), 0, 0);
        left.addView(legal);

        // Right: options.
        LinearLayout right = card();
        LinearLayout.LayoutParams rightParams = new LinearLayout.LayoutParams(0, -1, 1f);
        rightParams.leftMargin = dp(24);
        columns.addView(right, rightParams);
        right.addView(label(tr("OPCIONES"), 12, ACCENT, true));
        TextView note = label(tr("Se aplican al pulsar JUGAR."), 12, 0x88FFFFFF, false);
        note.setPadding(0, dp(2), 0, dp(4));
        right.addView(note);
        ScrollView scroll = new ScrollView(this);
        optionsList = new LinearLayout(this);
        optionsList.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(optionsList);
        right.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1f));
        return screen;
    }

    private void refresh() {
        boolean allowed = allowed();
        File root = gameRoot();
        checksList.removeAllViews();
        File exe = new File(root, "manhunt.exe");
        boolean hasExe = allowed && exe.isFile();
        addCheck(hasExe ? "manhunt.exe" + (exeState.isEmpty() ? "" : " · " + exeState) : tr("Falta manhunt.exe"), hasExe && !exeState.equals(tr("versión desconocida")), !hasExe);
        StringBuilder missing = new StringBuilder();
        for (String folder : FOLDERS)
            if (!(allowed && new File(root, folder).isDirectory())) missing.append(missing.length() == 0 ? "" : ", ").append(folder);
        addCheck(missing.length() == 0 ? tr("Carpetas del juego") : tr("Faltan carpetas: %s", missing), missing.length() == 0, true);
        boolean bundled = GameActivity.bundled(this);
        if (!bundled) addCheck(tr("Esta compilación no incluye el juego traducido"), false, true);
        boolean ready = hasExe && missing.length() == 0 && bundled;
        String nested = allowed && !hasExe ? nestedGameFolder(root) : null;
        status.setText(!allowed ? tr("Permite el acceso a archivos para leer la carpeta %s.", GameActivity.GAME_DIR)
                : ready ? tr("Memoria interna/mh-androidevolved")
                : nested != null ? tr("Los archivos están en «%s»: mueve su contenido directamente a %s.", nested, GameActivity.GAME_DIR)
                : tr("Copia la carpeta de tu juego (manhunt.exe y sus carpetas) dentro de:\n%s", GameActivity.GAME_DIR));
        if (allowed && !root.isDirectory()) root.mkdirs();   // show the player where the files go
        play.setEnabled(ready);
        play.setAlpha(ready ? 1f : .45f);
        access.setVisibility(allowed ? View.GONE : View.VISIBLE);
        refreshOptions();
        if (hasExe && exeState.isEmpty()) checkExecutable(exe);
    }
    /** Identifies the executable by its SHA-256, once per size and date (off the UI thread). */
    private void checkExecutable(File exe) {
        String stamp = exe.length() + ":" + exe.lastModified();
        if (stamp.equals(preferences.getString("exe_stamp", ""))) { exeKnown = preferences.getBoolean("exe_known", false); exeState = exeKnown ? tr("versión compatible") : tr("versión desconocida"); refresh(); return; }
        exeState = tr("comprobando…");
        worker.execute(() -> {
            boolean known;
            try { known = exe.length() == KNOWN_EXE_SIZE && KNOWN_SHA256.equals(sha256(readFile(exe))); }
            catch (IOException e) { known = false; }
            boolean value = known;
            preferences.edit().putString("exe_stamp", stamp).putBoolean("exe_known", value).apply();
            main.post(() -> { exeKnown = value; exeState = value ? tr("versión compatible") : tr("versión desconocida"); if (!isDestroyed()) refresh(); });
        });
    }
    private static String nestedGameFolder(File root) {
        File[] children = root.listFiles();
        if (children == null) return null;
        for (File child : children)
            if (child.isDirectory() && (new File(child, "manhunt.exe").isFile() || new File(child, "Manhunt/manhunt.exe").isFile()))
                return "mh-androidevolved/" + child.getName();
        return null;
    }

    private void refreshOptions() {
        optionsList.removeAllViews();
        optionsList.addView(optionRow(tr("Idioma del launcher"), Lang.name(this), this::showLanguagePicker));
        optionsList.addView(optionRow(tr("Idioma del juego"), GameActivity.LANGUAGE_NAMES[languageIndex(selectedLanguage())], this::chooseGameLanguage));
        optionsList.addView(optionRow(tr("Resolución interna"), resolutionLabel(), () -> {
            preferences.edit().putInt("resolution", resolution(preferences)).apply();
            choose(tr("Resolución interna"), SCALE_NAMES, "resolution", 0);
        }));
        optionsList.addView(optionRow(tr("Imagen"), tr(DISPLAY_NAMES[Math.min(preferences.getInt("display", 2), DISPLAY_NAMES.length - 1)]),
                () -> choose(tr("Imagen"), DISPLAY_NAMES, "display", 2)));
        optionsList.addView(toggleRow(tr("Controles táctiles"), "controls", true));
        optionsList.addView(toggleRow(tr("Reloj en tiempo real (experimental)"), "realtime", false));
        optionsList.addView(optionRow(tr("Buscar actualizaciones"),
                checkingUpdates ? tr("Comprobando GitHub…") : tr("Versión %s", ReleaseUpdates.installed(this)), () -> checkUpdates(true)));
        optionsList.addView(optionRow(tr("Reportar un problema"), tr("Issue en GitHub"), () -> showReportForm(null)));
        optionsList.addView(optionRow(tr("Problemas reportados"), "GitHub", () -> openUrl(Uri.parse(ReleaseUpdates.REPO + "issues"))));
        optionsList.addView(optionRow(tr("Diagnóstico técnico"), tr("Pruebas del port"), this::showDiagnostics));
        optionsList.addView(optionRow(tr("Código fuente"), "GitHub", () -> openUrl(Uri.parse(ReleaseUpdates.REPO))));
    }
    private void choose(String title, String[] names, String key, int fallback) {
        String[] shown = new String[names.length];
        for (int i = 0; i < names.length; i++) shown[i] = tr(names[i]);
        dialog().setTitle(title).setSingleChoiceItems(shown, Math.min(preferences.getInt(key, fallback), names.length - 1), (d, which) -> {
            preferences.edit().putInt(key, which).apply(); d.dismiss(); refreshOptions();
        }).setNegativeButton(tr("Cancelar"), null).show();
    }
    private void chooseGameLanguage() {
        dialog().setTitle(tr("Idioma del juego")).setSingleChoiceItems(GameActivity.LANGUAGE_NAMES, languageIndex(selectedLanguage()), (d, which) -> {
            preferences.edit().putInt("langid", GameActivity.LANGUAGES[which]).apply(); d.dismiss(); refreshOptions();
        }).setNegativeButton(tr("Cancelar"), null).show();
    }
    /** The chosen game language; by default the phone's, if the game has it, else English. */
    private int selectedLanguage() { return selectedLanguage(preferences); }
    private static int selectedLanguage(SharedPreferences preferences) {
        if (preferences.contains("langid")) return preferences.getInt("langid", 0x0409);
        String phone = java.util.Locale.getDefault().getLanguage();
        for (int i = 0; i < GameActivity.LANGUAGE_CODES.length; i++) if (GameActivity.LANGUAGE_CODES[i].equals(phone)) return GameActivity.LANGUAGES[i];
        return 0x0409;
    }
    private static int languageIndex(int langid) {
        for (int i = 0; i < GameActivity.LANGUAGES.length; i++) if (GameActivity.LANGUAGES[i] == langid) return i;
        return 0;
    }
    /** The options in one line, for problem reports. */
    static String describeOptions(Context context) {
        SharedPreferences p = context.getSharedPreferences("launcher", MODE_PRIVATE);
        return "idioma=" + GameActivity.LANGUAGE_CODES[languageIndex(selectedLanguage(p))]
                + ", resolución=" + SCALE_NAMES[resolution(p)] + " (" + scaleName(scale(context, p)) + ")"
                + ", imagen=" + DISPLAY_NAMES[Math.min(p.getInt("display", 2), DISPLAY_NAMES.length - 1)]
                + ", controles=" + (p.getBoolean("controls", true) ? "sí" : "no")
                + ", reloj real=" + (p.getBoolean("realtime", false) ? "sí" : "no")
                + ", exe=" + (p.getBoolean("exe_known", false) ? "conocido" : "desconocido");
    }

    /** Three flags on the first launch; the launcher texts follow the choice. */
    private void showLanguagePicker() {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setGravity(Gravity.CENTER_HORIZONTAL);
        box.setPadding(dp(20), dp(16), dp(20), dp(12));
        box.addView(label("Elige tu idioma · Choose your language · Escolha seu idioma", 15, Color.WHITE, true));
        LinearLayout flags = new LinearLayout(this);
        flags.setGravity(Gravity.CENTER);
        box.addView(flags, margins(-1, -2, 14));
        TextView hint = label(tr("Puedes cambiarlo después en Opciones."), 12, TEXT_DIM, false);
        hint.setGravity(Gravity.CENTER);
        hint.setPadding(0, dp(12), 0, 0);
        box.addView(hint, new LinearLayout.LayoutParams(-1, -2));
        AlertDialog picker = dialog().setView(box).setCancelable(Lang.chosen(this)).create();
        for (String[] choice : Lang.CHOICES) {
            LinearLayout flag = new LinearLayout(this);
            flag.setOrientation(LinearLayout.VERTICAL);
            flag.setGravity(Gravity.CENTER);
            flag.setPadding(dp(10), dp(10), dp(10), dp(10));
            boolean current = Lang.chosen(this) && Lang.code(this).equals(choice[0]);
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(current ? 0x44E0352B : 0x16FFFFFF);
            bg.setStroke(dp(current ? 2 : 1), current ? ACCENT : 0x44FFFFFF);
            bg.setCornerRadius(dp(14));
            flag.setBackground(bg);
            TextView emoji = label(choice[1], 46, Color.WHITE, false);
            emoji.setGravity(Gravity.CENTER);
            flag.addView(emoji);
            TextView title = label(choice[2], 15, Color.WHITE, true);
            title.setGravity(Gravity.CENTER);
            flag.addView(title);
            flag.setClickable(true);
            flag.setContentDescription(choice[2]);
            flag.setOnClickListener(v -> {
                Lang.set(this, choice[0]);
                picker.dismiss();
                exeState = "";
                setContentView(buildScreen());
                refresh();
            });
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1f);
            params.leftMargin = params.rightMargin = dp(6);
            flags.addView(flag, params);
        }
        picker.show();
    }

    // ---- Updates ---------------------------------------------------------------------------------------

    private void checkUpdates(boolean manual) {
        if (checkingUpdates) return;
        checkingUpdates = true;
        if (optionsList != null) refreshOptions();
        ReleaseUpdates.check(this, manual, result -> {
            checkingUpdates = false;
            if (isFinishing() || isDestroyed()) return;
            refreshOptions();
            if (result.error != null) { if (manual) message(tr("Actualizaciones"), result.error); return; }
            if (!ReleaseVersion.newer(result.tag, ReleaseUpdates.installed(this))) {
                if (manual) message(tr("Actualizaciones"), tr("Tienes la versión %s. No hay una versión más reciente en GitHub.", ReleaseUpdates.installed(this)));
                return;
            }
            SharedPreferences updates = ReleaseUpdates.prefs(this);
            if (!manual && result.tag.equals(updates.getString("notified_tag", ""))) return;
            updates.edit().putString("notified_tag", result.tag).apply();
            dialog().setTitle(tr("Nueva versión disponible: %s", result.tag))
                    .setMessage(tr("Puedes descargarla desde GitHub o seguir jugando con esta versión. Instala el APK encima del actual para conservar tus partidas y ajustes."))
                    .setPositiveButton(tr("Actualizar"), (d, w) -> openUrl(Uri.parse(result.url)))
                    .setNegativeButton(tr("Más tarde"), null).show();
        });
    }
    private void showWhatsNew(String version) {
        AlertDialog notes = dialog().setTitle(tr("¡Actualizado a la versión %s!", version)).setMessage(tr("Cargando las novedades…"))
                .setPositiveButton(tr("Aceptar"), (d, w) -> ReleaseUpdates.whatsNewSeen(this))
                .setNeutralButton(tr("Ver en GitHub"), (d, w) -> {
                    ReleaseUpdates.whatsNewSeen(this);
                    openUrl(Uri.parse(ReleaseUpdates.REPO + "releases/tag/v" + Uri.encode(version)));
                })
                .setOnCancelListener(d -> ReleaseUpdates.whatsNewSeen(this)).show();
        ReleaseUpdates.releaseNotes(this, version, text -> {
            if (!notes.isShowing()) return;
            int start = text == null ? -1 : text.indexOf("Novedades");
            if (start > 0) text = text.substring(start);
            notes.setMessage(text != null ? text : tr("No se pudieron cargar las novedades (sin conexión o aún no publicadas). Puedes verlas en GitHub."));
        });
    }

    // ---- Problem reports ---------------------------------------------------------------------------------

    /** Issue kinds: {label shown, title prefix}. */
    private static final String[][] KINDS = {{"Error o fallo", "error"}, {"Cierre o bloqueo", "cierre"}, {"Controles", "controles"},
            {"Gráficos o sonido", "gráficos"}, {"Rendimiento", "rendimiento"}, {"Sugerencia", "idea"}};

    /** A short form (kind, title, what happened); then GitHub opens with it and the technical log written. */
    private void showReportForm(String problem) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(22), dp(8), dp(22), 0);
        android.widget.RadioGroup kinds = new android.widget.RadioGroup(this);
        kinds.setOrientation(LinearLayout.HORIZONTAL);
        android.widget.HorizontalScrollView kindScroll = new android.widget.HorizontalScrollView(this);
        kindScroll.addView(kinds);
        for (int i = 0; i < KINDS.length; i++) {
            android.widget.RadioButton option = new android.widget.RadioButton(this);
            option.setText(tr(KINDS[i][0])); option.setTextColor(Color.WHITE); option.setId(4000 + i);
            kinds.addView(option);
        }
        kinds.check(4000 + (problem != null ? 1 : 0));
        box.addView(kindScroll);
        EditText title = field(tr("Título corto (por ejemplo: no puedo cambiar de arma)"), false);
        box.addView(title, margins(-1, -2, 8));
        EditText what = field(tr("Qué pasó y en qué parte del juego"), true);
        box.addView(what, margins(-1, -2, 8));
        TextView privacy = label(tr("Se abrirá GitHub con tu texto, el modelo del móvil, las opciones y las líneas de error del juego ya escritos. Solo tienes que revisar y pulsar el botón para enviar (necesitas una cuenta de GitHub). El reporte es público. No incluye archivos del juego ni partidas."), 12, TEXT_DIM, false);
        privacy.setPadding(0, dp(8), 0, 0);
        box.addView(privacy);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(box);
        dialog().setTitle(tr("Reportar un problema")).setView(scroll)
                .setPositiveButton(tr("Abrir GitHub"), (d, w) -> {
                    String[] kind = KINDS[Math.max(0, kinds.getCheckedRadioButtonId() - 4000)];
                    openIssue(kind[1], title.getText().toString().trim(), what.getText().toString().trim(), problem);
                })
                .setNeutralButton(tr("Guardar ZIP"), (d, w) -> saveReportZip())
                .setNegativeButton(tr("Cancelar"), null).show();
    }
    private EditText field(String hint, boolean multiline) {
        EditText input = new EditText(this);
        input.setHint(hint);
        input.setTextColor(Color.WHITE);
        input.setHintTextColor(0x77FFFFFF);
        input.setTextSize(14);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES | (multiline ? InputType.TYPE_TEXT_FLAG_MULTI_LINE : 0));
        if (multiline) { input.setMinLines(3); input.setMaxLines(6); input.setGravity(Gravity.TOP); }
        return input;
    }
    private void openIssue(String kind, String title, String description, String problem) {
        status.setText(tr("Preparando el registro…"));
        worker.execute(() -> {
            try {
                Diagnostics.Issue issue = Diagnostics.issue(this, kind, title, description, problem);
                main.post(() -> {
                    refresh();
                    if (issue.log != null) try {
                        ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("log", issue.log));
                    } catch (RuntimeException ignored) { }   // only a convenience: a longer log, if a developer asks for it
                    openUrl(issue.uri);
                });
            } catch (Exception error) {
                main.post(() -> { refresh(); message(tr("Reportar un problema"), tr("No se pudo preparar el registro: ") + error.getMessage()); });
            }
        });
    }
    private void saveReportZip() {
        worker.execute(() -> {
            try {
                String location = Diagnostics.saveToDownloads(this, Diagnostics.createReport(this));
                main.post(() -> message(tr("Guardar ZIP"), tr("Guardado en: ") + location));
            } catch (Exception error) {
                main.post(() -> message(tr("Reportar un problema"), tr("No se pudo preparar el registro: ") + error.getMessage()));
            }
        });
    }
    private void openUrl(Uri uri) {
        try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); }
        catch (android.content.ActivityNotFoundException error) { message("GitHub", tr("No hay un navegador para abrir %s", uri)); }
    }

    // ---- Technical diagnostics -----------------------------------------------------------------------------

    /** The port's own checks: native runtime self-test, the executable through the port's read layer, translated tests. */
    private void showDiagnostics() {
        AlertDialog shown = dialog().setTitle(tr("Diagnóstico técnico")).setMessage(tr("Ejecutando las pruebas…"))
                .setPositiveButton(tr("Cerrar"), null).setNeutralButton(tr("Copiar"), null).show();
        TextView text = shown.findViewById(android.R.id.message);
        if (text != null) { text.setTextSize(12); text.setTextIsSelectable(true); }
        worker.execute(() -> {
            StringBuilder out = new StringBuilder();
            try { System.loadLibrary("mh_runtime"); out.append(nativeGetRuntimeDiagnostic()).append("\n\n").append(nativeRunSelfTest()); }
            catch (LinkageError | SecurityException e) { out.append(tr("Diagnóstico nativo no disponible.")); }
            out.append("\n\n").append(inspectExecutable());
            try { out.append("\n\n").append(translatedHarnessReport()); }
            catch (Exception e) { out.append("\n\n").append(e.getClass().getSimpleName()).append(": ").append(e.getMessage()); }
            String report = out.toString();
            main.post(() -> {
                if (!shown.isShowing()) return;
                shown.setMessage(report);
                shown.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                    ((android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE)).setPrimaryClip(android.content.ClipData.newPlainText("diagnostico", report));
                    android.widget.Toast.makeText(this, tr("Copiado"), android.widget.Toast.LENGTH_SHORT).show();
                });
            });
        });
    }
    /** The known executable read again through a read-only descriptor and the port's native read layer. */
    private String inspectExecutable() {
        File exe = new File(gameRoot(), "manhunt.exe");
        if (!allowed() || !exe.isFile()) return tr("manhunt.exe no encontrado en %s.", GameActivity.GAME_DIR);
        try {
            byte[] data = readFile(exe);
            if (data.length != KNOWN_EXE_SIZE || !KNOWN_SHA256.equals(sha256(data))) return tr("manhunt.exe: versión desconocida (no es la versión comprobada).");
            String inspected = nativeInspectKnownPe(data);
            try (android.os.ParcelFileDescriptor fd = android.os.ParcelFileDescriptor.open(exe, android.os.ParcelFileDescriptor.MODE_READ_ONLY)) {
                return inspected + "\n\n" + nativeReadDescriptor(fd.getFd(), data);
            }
        } catch (IOException | LinkageError e) {
            return "manhunt.exe: " + e.getClass().getSimpleName() + ": " + e.getMessage();
        }
    }

    // ---- Launch ------------------------------------------------------------------------------------------

    private void play() {
        startActivity(new Intent(this, GameActivity.class).putExtra(GameActivity.EXTRA_LANGID, selectedLanguage())
                .putExtra(GameActivity.EXTRA_SCALE, scale(this, preferences))
                .putExtra(GameActivity.EXTRA_DISPLAY, preferences.getInt("display", 2))
                .putExtra(GameActivity.EXTRA_CONTROLS, preferences.getBoolean("controls", true))
                .putExtra(GameActivity.EXTRA_REALTIME, preferences.getBoolean("realtime", false)));
    }
    private static File gameRoot() { return new File(GameActivity.GAME_DIR); }
    private boolean allowed() {
        return Build.VERSION.SDK_INT >= 30 ? Environment.isExternalStorageManager()
                : checkSelfPermission(android.Manifest.permission.READ_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED;
    }
    private void requestAccess() {
        if (Build.VERSION.SDK_INT >= 30) {
            try { startActivity(new Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:" + getPackageName()))); }
            catch (android.content.ActivityNotFoundException e) { startActivity(new Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)); }
        } else requestPermissions(new String[] {android.Manifest.permission.READ_EXTERNAL_STORAGE}, 1);
    }
    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(code, permissions, results);
        refresh();
    }

    // ---- Widgets -----------------------------------------------------------------------------------------

    private void message(String title, String text) { dialog().setTitle(title).setMessage(text).setPositiveButton(tr("Aceptar"), null).show(); }
    private void addCheck(String name, boolean ok, boolean required) {
        TextView row = label((ok ? "✓  " : required ? "✗  " : "!  ") + name, 13, ok ? 0xFF7CD992 : required ? 0xFFFF6B6B : 0xFFFFC857, false);
        row.setPadding(0, dp(2), 0, dp(2));
        checksList.addView(row);
    }
    private View toggleRow(String title, String key, boolean fallback) {
        boolean on = preferences.getBoolean(key, fallback);
        return optionRow(title, on ? tr("Sí") : tr("No"), () -> { preferences.edit().putBoolean(key, !on).apply(); refreshOptions(); });
    }
    private View optionRow(String title, String value, Runnable onClick) {
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(9), dp(12), dp(9));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0x18E0352B);
        bg.setCornerRadius(dp(10));
        row.setBackground(bg);
        row.setClickable(true);
        row.setOnClickListener(v -> onClick.run());
        row.addView(label(title, 14, Color.WHITE, false), new LinearLayout.LayoutParams(0, -2, 1.2f));
        TextView current = label(value + "  ›", 13, ACCENT, true);
        current.setGravity(Gravity.END);
        row.addView(current, new LinearLayout.LayoutParams(0, -2, 1f));
        row.setLayoutParams(margins(-1, -2, 5));
        return row;
    }
    private LinearLayout card() {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(12), dp(16), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xCC120707);
        bg.setCornerRadius(dp(16));
        bg.setStroke(dp(1), 0x55E0352B);
        card.setBackground(bg);
        return card;
    }
    private Button actionButton(String text, boolean primary) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, primary ? 22 : 14);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setLetterSpacing(primary ? .2f : 0f);
        b.setStateListAnimator(null);
        GradientDrawable bg = primary ? new GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT, new int[] {0xFF8E120C, 0xFFE0352B})
                : new GradientDrawable();
        if (!primary) { bg.setColor(0x22FFFFFF); bg.setStroke(dp(1), 0x55FFFFFF); }
        bg.setCornerRadius(dp(primary ? 14 : 12));
        b.setBackground(bg);
        return b;
    }
    private TextView label(String text, int sp, int color, boolean bold) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        view.setTextColor(color);
        if (bold) view.setTypeface(Typeface.DEFAULT_BOLD);
        return view;
    }
    private LinearLayout.LayoutParams margins(int width, int height, int topDp) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(width, height);
        params.topMargin = dp(topDp);
        return params;
    }
    private int dp(int n) { return Math.round(n * getResources().getDisplayMetrics().density); }

    // ---- Private translated tests (only in builds made from the owner's copy) ------------------------------

    private String translatedHarnessReport() throws IOException, InterruptedException, org.json.JSONException {
        java.io.File binary = new java.io.File(getApplicationInfo().nativeLibraryDir, TRANSLATED_HARNESS);
        String expectedText;
        try (InputStream in = getAssets().open(TRANSLATED_EXPECTED)) { expectedText = new String(readAll(in), java.nio.charset.StandardCharsets.UTF_8); }
        catch (IOException e) { expectedText = null; }
        if (!binary.isFile() || expectedText == null)
            return "Esta compilación no incluye código traducido: se genera solo en el PC del propietario a partir de su copia del juego y no se distribuye.";
        org.json.JSONObject expected = new org.json.JSONObject(expectedText);
        if (!expected.getString("binary_sha256").equals(sha256(readFile(binary))))
            return "El binario traducido no coincide con el validado; no se ejecuta.";
        long started = android.os.SystemClock.elapsedRealtime();
        RunResult main = runHarness(binary, null), zero = runHarness(binary, "--virtual-zero"), x87 = runHarness(binary, "--x87-semantics");
        String[][] faults = {{"--null-object", "70"}, {"--missing-timer", "74"}, {"--missing-virtual", "75"}, {"--null-virtual-object", "71"}};
        int faultsOk = 0;
        for (String[] f : faults) if (runHarness(binary, f[0]).exit == Integer.parseInt(f[1])) faultsOk++;
        long elapsed = android.os.SystemClock.elapsedRealtime() - started;
        boolean mainOk = main.exit == 0 && expected.getString("main_output_sha256").equals(main.sha256);
        boolean zeroOk = zero.exit == 0 && expected.getString("zero_output_sha256").equals(zero.sha256);
        String loader = loaderReport() + "\n" + validatedReport("libmhae_allocator_test.so", "translated/allocator_expected.json",
            "Asignador de memoria del juego (constructor, reservar y liberar; 16 casos, 960 operaciones)")
            + "\n" + validatedReport("libmhae_heap_test.so", "translated/heap_expected.json",
            "Heap del juego sobre GlobalAlloc y secciones críticas del port (16 casos, 640 malloc)");
        elapsed = android.os.SystemClock.elapsedRealtime() - started;
        boolean all = mainOk && zeroOk && x87.exit == 0 && faultsOk == faults.length && !loader.contains("distinto") && !loader.contains("no se");
        return (all ? "CORRECTO" : "FALLO") + " · código traducido del juego ejecutado en ARM64 dentro de la app (" + elapsed + " ms)\n"
            + "· Candidata de tiempo 0x6081a0 con 13 dependencias traducidas, 256 casos: " + (mainOk ? "salida idéntica a la validada frente a x86" : "salida distinta (código " + main.exit + ")") + "\n"
            + "· Rama de argumento cero, 12 casos: " + (zeroOk ? "idéntica" : "distinta (código " + zero.exit + ")") + "\n"
            + "· Semántica x87 en el proceso traducido: " + (x87.exit == 0 ? "correcta" : "fallo " + x87.exit) + "\n"
            + "· Fallos controlados esperados: " + faultsOk + " de " + faults.length + "\n"
            + loader + "\n"
            + "Datos sintéticos y funciones restantes simuladas: no es el arranque del juego.";
    }
    private static final class RunResult { int exit; String sha256; }
    /** Runs the translated slot loader 0x605750 over synthetic slot files in a private cache directory. */
    private String loaderReport() throws IOException, InterruptedException, org.json.JSONException {
        java.io.File binary = new java.io.File(getApplicationInfo().nativeLibraryDir, "libmhae_loader_test.so");
        String expectedText;
        try (InputStream in = getAssets().open("translated/loader_expected.json")) { expectedText = new String(readAll(in), java.nio.charset.StandardCharsets.UTF_8); }
        catch (IOException e) { expectedText = null; }
        if (!binary.isFile() || expectedText == null) return "· Cargador de archivos 0x605750: no incluido en esta compilación.";
        org.json.JSONObject expected = new org.json.JSONObject(expectedText);
        if (!expected.getString("binary_sha256").equals(sha256(readFile(binary)))) return "· Cargador de archivos: binario distinto del validado; no se ejecuta.";
        java.io.File work = new java.io.File(getCacheDir(), "loader-" + System.nanoTime());
        if (!work.mkdir()) return "· Cargador de archivos: no se pudo crear el directorio temporal.";
        try {
            RunResult r = runHarness(binary, work.getAbsolutePath());
            boolean ok = r.exit == 0 && expected.getString("output_sha256").equals(r.sha256);
            return "· Cargador de archivos 0x605750 sobre asignador, heap y Win32 del port (52 funciones traducidas, 16 casos): "
                + (ok ? "idéntico a x86" : "distinto (código " + r.exit + ")");
        } finally {
            if (!work.delete()) work.deleteOnExit();
        }
    }
    /** Runs one private validated binary without arguments and checks the SHA-256 of its output. */
    private String validatedReport(String library, String asset, String label) throws IOException, InterruptedException, org.json.JSONException {
        java.io.File binary = new java.io.File(getApplicationInfo().nativeLibraryDir, library);
        String expectedText;
        try (InputStream in = getAssets().open(asset)) { expectedText = new String(readAll(in), java.nio.charset.StandardCharsets.UTF_8); }
        catch (IOException e) { expectedText = null; }
        if (!binary.isFile() || expectedText == null) return "· " + label + ": no incluido en esta compilación.";
        org.json.JSONObject expected = new org.json.JSONObject(expectedText);
        if (!expected.getString("binary_sha256").equals(sha256(readFile(binary)))) return "· " + label + ": binario distinto del validado; no se ejecuta.";
        RunResult r = runHarness(binary, null);
        return "· " + label + ": " + (r.exit == 0 && expected.getString("output_sha256").equals(r.sha256) ? "idéntico a x86" : "distinto (código " + r.exit + ")");
    }
    private RunResult runHarness(java.io.File binary, String argument) throws IOException, InterruptedException {
        ProcessBuilder builder = argument == null ? new ProcessBuilder(binary.getAbsolutePath()) : new ProcessBuilder(binary.getAbsolutePath(), argument);
        builder.redirectError(ProcessBuilder.Redirect.to(new java.io.File("/dev/null")));
        Process process = builder.start();
        MessageDigest digest;
        try { digest = MessageDigest.getInstance("SHA-256"); } catch (NoSuchAlgorithmException e) { process.destroy(); throw new IOException(e); }
        long total = 0;
        try (InputStream in = process.getInputStream()) {
            byte[] buffer = new byte[65536]; int count;
            while ((count = in.read(buffer)) != -1) {
                total += count;
                if (total > 64L * 1024 * 1024) { process.destroyForcibly(); throw new IOException("salida demasiado grande"); }
                digest.update(buffer, 0, count);
            }
        }
        if (!process.waitFor(30, java.util.concurrent.TimeUnit.SECONDS)) { process.destroyForcibly(); throw new IOException("tiempo agotado"); }
        RunResult r = new RunResult(); r.exit = process.exitValue(); r.sha256 = hex(digest.digest()); return r;
    }
    private static byte[] readAll(InputStream in) throws IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[8192]; int count;
        while ((count = in.read(buffer)) != -1) { out.write(buffer, 0, count); if (out.size() > 16 * 1024 * 1024) throw new IOException("archivo demasiado grande"); }
        return out.toByteArray();
    }
    private static byte[] readFile(java.io.File file) throws IOException {
        try (InputStream in = new java.io.FileInputStream(file)) { return readAll(in); }
    }
    private static String sha256(byte[] data) throws IOException {
        try { return hex(MessageDigest.getInstance("SHA-256").digest(data)); }
        catch (NoSuchAlgorithmException e) { throw new IOException(e); }
    }
    private static String hex(byte[] bytes) {
        StringBuilder out = new StringBuilder();
        for (byte b : bytes) out.append(String.format(java.util.Locale.ROOT, "%02x", b & 255));
        return out.toString();
    }
}
