package com.manhuntae.android;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.SparseArray;
import android.view.MotionEvent;
import android.view.View;
import java.io.InputStream;

/**
 * On-screen controls over the game view (multi-touch), mapped to the game's default PC controls
 * (its REMAP CONTROLS screen): the arrow keys move (and navigate menus), Shift runs, left Ctrl
 * sneaks, the left mouse button attacks (ACTION), the right one is the second attack (ACTION2), Space uses, F looks back,
 * Tab swaps the inventory, R reloads, Enter accepts and Escape goes back/pauses.
 *
 * Left half: a virtual stick (arrow keys, 8 directions). Right half, outside the buttons: a drag
 * turns the camera (mouse motion) and a tap is a left click (it also skips movies).
 * Keys reach the port as DirectInput scan codes (mouse buttons as 0x100 + n).
 * Buttons are drawn with the project's own icons (assets/touch_hud, see design/touch_hud), normal
 * and pressed; a missing icon falls back to a labelled circle. Each has its action's name under it.
 */
final class TouchControls extends View {
    interface Input {
        void key(int scanCode, boolean down);
        void mouseMove(int dx, int dy);
        /** Mouse wheel: 120 a notch, forward (up) positive. */
        void mouseWheel(int dz);
    }
    private static final int UP = 0xc8, DOWN = 0xd0, LEFT = 0xcb, RIGHT = 0xcd, ENTER = 0x1c, ESCAPE = 0x01,
            SHIFT = 0x2a, LCTRL = 0x1d, SPACE = 0x39, F = 0x21, TAB = 0x0f, R = 0x13, MOUSE_LEFT = 0x100, MOUSE_RIGHT = 0x101,
            Q = 0x10, E = 0x12, X = 0x2d, KEY_1 = 0x02, KEY_2 = 0x03, KEY_3 = 0x04, KEY_4 = 0x05,
            WHEEL_UP = 0x300, WHEEL_DOWN = 0x301;   // not keys: a notch of the mouse wheel when pressed
    /** Mouse units per screen pixel of drag. */
    private static final float MOUSE_GAIN = 0.6f;

    private static final class Button {
        final String label, icon; final int key; final float radius; final boolean toggle; float x, y, scale = 1; int pressed; boolean latched;
        /** Where it shows: GAME (in a level), MENU, or both; menuLabel replaces the caption in menus. */
        int mode = GAME; String menuLabel;
        Bitmap normal, down;
        Button(String icon, int key, float radius, boolean toggle, String label) { this.label = label; this.icon = icon; this.key = key; this.radius = radius; this.toggle = toggle; }
    }
    private final Button[] buttons;
    /** Gameplay or menus (GameActivity polls the game's flag): in menus only the arrows, Accept, Back and the
     *  mouse (drag = cursor, tap = click); in gameplay the stick and the action buttons. */
    private static final int GAME = 1, MENU = 2, BOTH = 3;
    private boolean gameplay;
    private boolean visible(int i) { return (buttons[i].mode & (gameplay ? GAME : MENU)) != 0; }
    private static Button in(int mode, Button b) { b.mode = mode; return b; }
    private final Input input;
    private final float density;
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), ring = new Paint(Paint.ANTI_ALIAS_FLAG), text = new Paint(Paint.ANTI_ALIAS_FLAG);
    /** pointer id -> button index; -1 = camera/click area; -2 = stick */
    private final SparseArray<Integer> owner = new SparseArray<>();
    private final SparseArray<float[]> mouse = new SparseArray<>();   // last x, y, start time, travelled
    private final Handler handler = new Handler(Looper.getMainLooper());
    // virtual stick
    private float stickX, stickY, knobX, knobY, stickRadius; private int stickPointer = -1;
    private final boolean[] arrows = new boolean[4];   // up, down, left, right
    private Bitmap stickBase, knobNormal, knobDown;
    private final Paint bitmapPaint = new Paint(Paint.FILTER_BITMAP_FLAG | Paint.ANTI_ALIAS_FLAG);
    private final RectF dst = new RectF();
    private static Bitmap icon(Context context, String name) {
        try (InputStream in = context.getAssets().open("touch_hud/" + name + ".png")) { return BitmapFactory.decodeStream(in); }
        catch (java.io.IOException e) { return null; }
    }
    private void drawIcon(Canvas canvas, Bitmap bmp, float x, float y, float r) { dst.set(x - r, y - r, x + r, y + r); canvas.drawBitmap(bmp, null, dst, bitmapPaint); }
    private static final int[] ARROW_KEYS = {UP, DOWN, LEFT, RIGHT};

    /* Layout editor: the editor button toggles it; while editing, a drag moves a button or the
     * stick, a two-finger pinch resizes it, the reset button restores the defaults, and nothing
     * reaches the game. Positions (fractions of the view) and scales persist in preferences. */
    private static final String PREFS = "hud_layout";
    private final android.content.SharedPreferences prefs;
    private Bitmap editIcon, editIconOn, resetIcon;
    private float editX, editY, resetX, resetY, stickScale = 1; private int viewW, viewH;
    private boolean editing; private int editSel = NONE, editPointer = -1; private float editDx, editDy, pinchDist, pinchScale;
    private static final int NONE = -3, STICK = -2;
    private float itemRadius(int i) { return i == STICK ? 70 * density * stickScale : buttons[i].radius * density * buttons[i].scale; }

    /** Captions: the name of each action in small letters under its button, in the language chosen in
     *  the launcher; the editor has a switch to show or hide them (kept apart from the layout reset). */
    private static final String CAPTIONS = "captions";
    private static final float CAPTION_SIZE = 9;
    private final int language;   // index in GameActivity.LANGUAGES
    private boolean captions;
    private final Paint caption = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final String moveText, editText, resetText, captionsOn, captionsOff; private final String[] hint;
    /** The text for the chosen language; the arguments follow GameActivity.LANGUAGES (en, es, fr, de, it). */
    private String tr(String... texts) { return texts[language]; }

    TouchControls(Context context, int langid, Input input) {
        super(context);
        this.input = input;
        int index = 0;
        for (int i = 0; i < GameActivity.LANGUAGES.length; i++) if (GameActivity.LANGUAGES[i] == langid) index = i;
        language = index;
        moveText = tr("Move", "Moverse", "Bouger", "Bewegen", "Muovi");
        editText = tr("Edit", "Editar", "Modifier", "Bearbeiten", "Modifica");
        resetText = tr("Reset", "Restablecer", "Réinitialiser", "Zurücksetzen", "Ripristina");
        captionsOn = tr("Labels: on", "Textos: sí", "Textes : oui", "Texte: an", "Testi: sì");
        captionsOff = tr("Labels: off", "Textos: no", "Textes : non", "Texte: aus", "Testi: no");
        hint = tr("Drag to move, pinch to resize\nTap the pencil to finish",
                "Arrastra para mover, pellizca para cambiar el tamaño\nToca el lápiz para terminar",
                "Glisser pour déplacer, pincer pour redimensionner\nToucher le crayon pour terminer",
                "Ziehen zum Verschieben, Finger spreizen für die Größe\nZum Beenden den Stift antippen",
                "Trascina per spostare, pizzica per ridimensionare\nTocca la matita per finire").split("\n");
        density = context.getResources().getDisplayMetrics().density;
        buttons = new Button[]{
            new Button("attack_light", MOUSE_LEFT, 40, false, tr("Attack", "Atacar", "Attaquer", "Angriff", "Attacca")),
            new Button("attack_heavy", MOUSE_RIGHT, 32, false, tr("Attack 2", "Ataque 2", "Attaque 2", "Angriff 2", "Attacco 2")),
            new Button("interact", SPACE, 32, false, tr("Use", "Usar", "Utiliser", "Benutzen", "Usa")),
            new Button("run", SHIFT, 30, false, tr("Run", "Correr", "Courir", "Rennen", "Corri")),
            new Button("sneak_toggle", LCTRL, 30, true, tr("Sneak", "Sigilo", "Discrétion", "Schleichen", "Furtivo")),
            in(BOTH, new Button("pause", ESCAPE, 26, false, tr("Pause", "Pausa", "Pause", "Pause", "Pausa"))),
            in(BOTH, new Button("confirm", ENTER, 26, false, tr("Accept", "Aceptar", "Accepter", "Bestätigen", "Accetta"))),
            new Button("look_back", F, 24, false, tr("Look back", "Mirar atrás", "Regard arr.", "Umsehen", "Guarda dietro")),
            new Button("inventory", TAB, 24, false, tr("Inventory", "Inventario", "Inventaire", "Inventar", "Inventario")),
            new Button("reload", R, 24, false, tr("Reload", "Recargar", "Recharger", "Nachladen", "Ricarica")),
            // the game's INVENTORY UP / DOWN are the wheel only: previous / next weapon
            new Button("weapon_previous", WHEEL_UP, 24, false, tr("Prev. weapon", "Arma anterior", "Arme préc.", "Waffe zurück", "Arma prec.")),
            new Button("weapon_next", WHEEL_DOWN, 24, false, tr("Next weapon", "Arma siguiente", "Arme suiv.", "Waffe vor", "Arma succ.")),
            new Button("weapon_slot_1", KEY_1, 18, false, tr("Item 1", "Objeto 1", "Objet 1", "Objekt 1", "Oggetto 1")),
            new Button("weapon_slot_2", KEY_2, 18, false, tr("Item 2", "Objeto 2", "Objet 2", "Objekt 2", "Oggetto 2")),
            new Button("weapon_slot_3", KEY_3, 18, false, tr("Item 3", "Objeto 3", "Objet 3", "Objekt 3", "Oggetto 3")),
            new Button("weapon_slot_4", KEY_4, 18, false, tr("Item 4", "Objeto 4", "Objet 4", "Objekt 4", "Oggetto 4")),
            new Button("peek_left", Q, 22, false, tr("Peek left", "Asomar izq.", "Pencher g.", "Links lugen", "Sporgi sin.")),
            new Button("peek_right", E, 22, false, tr("Peek right", "Asomar der.", "Pencher d.", "Rechts lugen", "Sporgi des.")),
            new Button("first_person", X, 22, false, tr("First person", "1.ª persona", "1re personne", "Ego-Sicht", "1ª persona")),
            // menus: the arrow keys
            in(MENU, new Button("nav_up", UP, 30, false, tr("Up", "Arriba", "Haut", "Hoch", "Su"))),
            in(MENU, new Button("nav_down", DOWN, 30, false, tr("Down", "Abajo", "Bas", "Runter", "Giù"))),
            in(MENU, new Button("nav_left", LEFT, 30, false, tr("Left", "Izquierda", "Gauche", "Links", "Sinistra"))),
            in(MENU, new Button("nav_right", RIGHT, 30, false, tr("Right", "Derecha", "Droite", "Rechts", "Destra"))),
        };
        buttons[5].menuLabel = tr("Back", "Atrás", "Retour", "Zurück", "Indietro");
        for (Button b : buttons) { b.normal = icon(context, b.icon + "_normal"); b.down = icon(context, b.icon + "_pressed"); }
        stickBase = icon(context, "joystick_base_normal"); knobNormal = icon(context, "joystick_knob_normal"); knobDown = icon(context, "joystick_knob_pressed");
        bitmapPaint.setAlpha(200);   /* the HUD under the buttons stays visible */
        editIcon = icon(context, "hud_editor_normal"); editIconOn = icon(context, "hud_editor_pressed"); resetIcon = icon(context, "reset_layout_normal");
        prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
        captions = prefs.getBoolean(CAPTIONS, true);
        caption.setTextAlign(Paint.Align.CENTER); caption.setTextSize(CAPTION_SIZE * density); caption.setColor(Color.argb(215, 240, 240, 230));
        caption.setShadowLayer(2 * density, 0, 0, Color.BLACK);   // legible over bright scenes
        fill.setStyle(Paint.Style.FILL);
        ring.setStyle(Paint.Style.STROKE); ring.setStrokeWidth(2 * density); ring.setColor(Color.argb(95, 230, 230, 220));   // light: the HUD (bottom right) shows through
        text.setColor(Color.argb(150, 240, 240, 230)); text.setTextAlign(Paint.Align.CENTER); text.setFakeBoldText(true);
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        viewW = w; viewH = h;
        defaults(w, h);
        loadLayout();
    }
    private void defaults(int w, int h) {
        float d = density;
        stickScale = 1; for (Button b : buttons) b.scale = 1;
        editX = w / 2f - 90 * d; editY = 34 * d; resetX = w / 2f + 90 * d; resetY = 34 * d;
        stickRadius = 70 * d; stickX = 40 * d + stickRadius; stickY = h - 30 * d - stickRadius; knobX = stickX; knobY = stickY;
        float bx = w - 60 * d, by = h - 60 * d;
        place(0, bx - 30 * d, by - 20 * d);            // Attack: big, bottom right
        place(1, bx - 120 * d, by + 5 * d);            // Second attack
        place(2, bx - 20 * d, by - 115 * d);           // Use
        place(3, bx - 105 * d, by - 90 * d);           // Run
        place(4, stickX + stickRadius + 55 * d, h - 50 * d);   // Sneak (toggle), next to the stick
        place(5, w - 46 * d, 46 * d);                  // Back / pause (Escape), top right
        place(6, w - 120 * d, 46 * d);                 // OK (Enter)
        place(7, bx - 200 * d, by + 12 * d);           // Look back
        place(8, 46 * d, 46 * d);                      // Inventory swap, top left
        place(9, 116 * d, 46 * d);                     // Reload
        place(10, w - 270 * d, 46 * d);                // Previous weapon (wheel up), top row left of OK
        place(11, w - 200 * d, 46 * d);                // Next weapon (wheel down)
        for (int k = 0; k < 4; k++) place(12 + k, (40 + 52 * k) * d, 118 * d);   // Items 1-4, under Inventory / Reload
        place(16, 40 * d, h - 215 * d);                // Peek left, above the stick
        place(17, 104 * d, h - 215 * d);               // Peek right
        place(18, 186 * d, 46 * d);                    // First person, next to Reload
        float cy = stickY - 14 * d, arm = 72 * d;      // menu arrows: a cross where the stick is, wide enough for the captions
        place(19, stickX, cy - arm); place(20, stickX, cy + arm);
        place(21, stickX - arm, cy); place(22, stickX + arm, cy);
    }
    private void place(int i, float x, float y) { buttons[i].x = x; buttons[i].y = y; }
    /** The name a button is saved under: its icon's, except the second attack, first drawn as target_lock. */
    private static String key(Button b) { return b.key == MOUSE_RIGHT ? "target_lock" : b.icon; }
    private void loadLayout() {
        if (viewW <= 0 || viewH <= 0 || !prefs.contains("stick_x")) return;
        stickX = prefs.getFloat("stick_x", stickX / viewW) * viewW; stickY = prefs.getFloat("stick_y", stickY / viewH) * viewH;
        stickScale = prefs.getFloat("stick_s", 1); stickRadius = itemRadius(STICK); knobX = stickX; knobY = stickY;
        for (Button b : buttons) {
            String k = key(b);
            b.x = prefs.getFloat(k + "_x", b.x / viewW) * viewW; b.y = prefs.getFloat(k + "_y", b.y / viewH) * viewH; b.scale = prefs.getFloat(k + "_s", 1);
        }
    }
    private void saveLayout() {
        android.content.SharedPreferences.Editor e = prefs.edit();
        e.putFloat("stick_x", stickX / viewW).putFloat("stick_y", stickY / viewH).putFloat("stick_s", stickScale);
        for (Button b : buttons) { String k = key(b); e.putFloat(k + "_x", b.x / viewW).putFloat(k + "_y", b.y / viewH).putFloat(k + "_s", b.scale); }
        e.apply();
    }
    private void moveItem(int i, float x, float y) {
        float r = itemRadius(i); x = Math.max(r, Math.min(viewW - r, x)); y = Math.max(r, Math.min(viewH - r, y));
        if (i == STICK) { stickX = x; stickY = y; knobX = x; knobY = y; } else { buttons[i].x = x; buttons[i].y = y; }
    }
    private boolean near(float x, float y, float cx, float cy, float r) { return (x - cx) * (x - cx) + (y - cy) * (y - cy) <= r * r; }
    /** Touches while editing the layout. */
    private void editTouch(MotionEvent e) {
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            int i = e.getActionIndex(); float x = e.getX(i), y = e.getY(i);
            if (editSel != NONE && editPointer >= 0 && e.getPointerCount() >= 2) {   // second finger: pinch the selected item
                pinchDist = (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1)); pinchScale = editSel == STICK ? stickScale : buttons[editSel].scale;
                return;
            }
            if (near(x, y, editX, editY, 30 * density)) { editing = false; editSel = NONE; saveLayout(); invalidate(); return; }
            if (near(x, y, resetX, resetY, 30 * density)) { prefs.edit().clear().putBoolean(CAPTIONS, captions).apply(); defaults(viewW, viewH); invalidate(); return; }
            if (Math.abs(x - captionsX()) <= SWITCH_W * density && Math.abs(y - editY) <= 24 * density) {
                captions = !captions; prefs.edit().putBoolean(CAPTIONS, captions).apply(); invalidate(); return;
            }
            int b = hit(x, y);
            if (b >= 0) editSel = b; else if (gameplay && near(x, y, stickX, stickY, stickRadius)) editSel = STICK; else editSel = NONE;
            if (editSel != NONE) {
                editPointer = e.getPointerId(i);
                editDx = (editSel == STICK ? stickX : buttons[editSel].x) - x; editDy = (editSel == STICK ? stickY : buttons[editSel].y) - y;
            }
        } else if (action == MotionEvent.ACTION_MOVE && editSel != NONE) {
            if (e.getPointerCount() >= 2 && pinchDist > 0) {
                float dnow = (float) Math.hypot(e.getX(0) - e.getX(1), e.getY(0) - e.getY(1));
                float s = Math.max(0.5f, Math.min(2.0f, pinchScale * dnow / pinchDist));
                if (editSel == STICK) { stickScale = s; stickRadius = itemRadius(STICK); } else buttons[editSel].scale = s;
            } else {
                int i = e.findPointerIndex(editPointer);
                if (i >= 0) moveItem(editSel, e.getX(i) + editDx, e.getY(i) + editDy);
            }
            invalidate();
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            editSel = NONE; editPointer = -1; pinchDist = 0;
        } else if (action == MotionEvent.ACTION_POINTER_UP) {
            pinchDist = 0;
        }
    }
    /** The captions switch sits between the pencil and the reset button; half its width, in dp. */
    private static final float SWITCH_W = 50;
    private float captionsX() { return (editX + resetX) / 2; }
    /** A caption under a round control, kept inside the view (above the control if there is no room). */
    private void drawCaption(Canvas canvas, String s, float x, float y, float r) {
        float size = caption.getTextSize(), half = caption.measureText(s) / 2 + 2 * density, base = y + r + size;
        if (base > viewH - 2 * density) base = y - r - 3 * density;
        canvas.drawText(s, Math.max(half, Math.min(viewW - half, x)), base, caption);
    }
    /** Releases everything held, so the game sees no stuck key when editing starts. */
    private void releaseAll() {
        for (int k = 0; k < buttons.length; k++) while (buttons[k].pressed > 0) press(k, false);
        if (stickPointer >= 0) { stickPointer = -1; stick(stickX, stickY, false); }
        owner.clear(); mouse.clear();
    }

    /** Switches between gameplay and menu controls; whatever is held is released first. UI thread. */
    void setGameplay(boolean on) {
        if (on == gameplay) return;
        releaseAll();
        for (Button b : buttons) if (b.latched) { b.latched = false; input.key(b.key, false); }
        gameplay = on; editSel = NONE;
        invalidate();
    }

    /** The window lost the focus (a dialog, the notification shade): nothing may stay held, Sneak included. */
    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) return;
        releaseAll();
        for (Button b : buttons) if (b.latched) { b.latched = false; input.key(b.key, false); }
        invalidate();
    }

    @Override protected void onDraw(Canvas canvas) {
        // stick (gameplay only)
        if (!gameplay) { /* menus: no stick */ }
        else if (stickBase != null) drawIcon(canvas, stickBase, stickX, stickY, stickRadius);
        else { fill.setColor(Color.argb(55, 20, 20, 20)); canvas.drawCircle(stickX, stickY, stickRadius, fill); canvas.drawCircle(stickX, stickY, stickRadius, ring); }
        Bitmap knob = stickPointer >= 0 ? knobDown : knobNormal;
        if (!gameplay) { }
        else if (knob != null) drawIcon(canvas, knob, knobX, knobY, 34 * density * stickScale);
        else { fill.setColor(stickPointer >= 0 ? Color.argb(150, 200, 60, 50) : Color.argb(90, 200, 200, 190)); canvas.drawCircle(knobX, knobY, 28 * density, fill); }
        for (int i = 0; i < buttons.length; i++) {
            if (!visible(i)) continue;
            Button b = buttons[i];
            boolean on = b.pressed > 0 || b.latched;
            Bitmap bmp = on && b.down != null ? b.down : b.normal;
            if (bmp != null) { drawIcon(canvas, bmp, b.x, b.y, b.radius * density * b.scale); continue; }
            fill.setColor(on ? Color.argb(120, 200, 60, 50) : Color.argb(25, 20, 20, 20));
            float r = b.radius * density * b.scale;
            canvas.drawCircle(b.x, b.y, r, fill); canvas.drawCircle(b.x, b.y, r, ring);
            if (captions) continue;   // the name goes under it
            text.setTextSize((b.label.length() > 4 ? 12 : 14) * density);
            canvas.drawText(b.label, b.x, b.y + text.getTextSize() / 3, text);
        }
        if (captions) {
            if (gameplay) drawCaption(canvas, moveText, stickX, stickY, stickRadius);
            for (int i = 0; i < buttons.length; i++) {
                if (!visible(i)) continue;
                Button b = buttons[i];
                drawCaption(canvas, !gameplay && b.menuLabel != null ? b.menuLabel : b.label, b.x, b.y, b.radius * density * b.scale);
            }
            drawCaption(canvas, editText, editX, editY, 22 * density);
            if (editing) drawCaption(canvas, resetText, resetX, resetY, 22 * density);
        }
        Bitmap ed = editing && editIconOn != null ? editIconOn : editIcon;
        if (ed != null) drawIcon(canvas, ed, editX, editY, 22 * density);
        if (editing) {
            if (resetIcon != null) drawIcon(canvas, resetIcon, resetX, resetY, 22 * density);
            ring.setColor(Color.argb(200, 220, 70, 60));
            if (gameplay) canvas.drawCircle(stickX, stickY, stickRadius, ring);
            for (int i = 0; i < buttons.length; i++) if (visible(i)) canvas.drawCircle(buttons[i].x, buttons[i].y, buttons[i].radius * density * buttons[i].scale, ring);
            ring.setColor(Color.argb(95, 230, 230, 220));
            text.setTextSize(14 * density); text.setColor(Color.argb(230, 240, 240, 230));
            for (int i = 0; i < hint.length; i++) canvas.drawText(hint[i], viewW / 2f, (100 + 18 * i) * density, text);
            float cx = captionsX(), w = SWITCH_W * density, h = 16 * density;
            dst.set(cx - w, editY - h, cx + w, editY + h);
            fill.setColor(captions ? Color.argb(190, 150, 45, 38) : Color.argb(170, 30, 30, 30));
            canvas.drawRoundRect(dst, h, h, fill); canvas.drawRoundRect(dst, h, h, ring);
            text.setTextSize(12 * density);
            canvas.drawText(captions ? captionsOn : captionsOff, cx, editY + text.getTextSize() / 3, text);
            text.setColor(Color.argb(150, 240, 240, 230));
        }
    }

    /** The button under a touch: among those whose (slightly enlarged) circle contains it, the one
     *  touched closest to its centre for its size, so neighbours that overlap do not steal taps. */
    private int hit(float x, float y) {
        int best = -1; float bestD = 1.2f * 1.2f;
        for (int i = 0; i < buttons.length; i++) {
            if (!visible(i)) continue;
            Button b = buttons[i]; float r = b.radius * density * b.scale;
            float d = ((x - b.x) * (x - b.x) + (y - b.y) * (y - b.y)) / (r * r);
            if (d <= bestD) { bestD = d; best = i; }
        }
        return best;
    }
    private void press(int index, boolean down) {
        Button w = buttons[index];
        if (w.key == WHEEL_UP || w.key == WHEEL_DOWN) {   // one notch per tap
            w.pressed += down ? 1 : -1; if (w.pressed < 0) w.pressed = 0;
            if (down && w.pressed == 1) input.mouseWheel(w.key == WHEEL_UP ? 120 : -120);
            invalidate(); return;
        }
        Button b = buttons[index];
        if (b.toggle) {   // Sneak: a tap toggles it held
            if (down) { b.latched = !b.latched; input.key(b.key, b.latched); }
            invalidate(); return;
        }
        b.pressed += down ? 1 : -1;
        if (down && b.pressed == 1) input.key(b.key, true);
        if (!down && b.pressed == 0) input.key(b.key, false);
        invalidate();
    }
    /** The stick's arrows: 8 directions with a dead zone. */
    private void stick(float x, float y, boolean active) {
        float dx = x - stickX, dy = y - stickY, len = (float) Math.hypot(dx, dy);
        if (len > stickRadius) { dx *= stickRadius / len; dy *= stickRadius / len; }
        knobX = active ? stickX + dx : stickX; knobY = active ? stickY + dy : stickY;
        float dead = stickRadius * 0.3f;
        boolean[] want = new boolean[4];
        if (active && len > dead) {
            double a = Math.atan2(-dy, dx);   // 0 = right, counter-clockwise
            double s = Math.sin(a), c = Math.cos(a), t = Math.sin(Math.toRadians(22.5));
            want[0] = s > t; want[1] = s < -t; want[2] = c < -t; want[3] = c > t;
        }
        for (int i = 0; i < 4; i++) if (want[i] != arrows[i]) { arrows[i] = want[i]; input.key(ARROW_KEYS[i], want[i]); }
        invalidate();
    }

    @Override public boolean onTouchEvent(MotionEvent e) {
        int action = e.getActionMasked();
        if (editing) { editTouch(e); return true; }
        if ((action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN)
                && near(e.getX(e.getActionIndex()), e.getY(e.getActionIndex()), editX, editY, 30 * density)) {
            releaseAll(); editing = true; editSel = NONE; invalidate(); return true;
        }
        if (action == MotionEvent.ACTION_DOWN || action == MotionEvent.ACTION_POINTER_DOWN) {
            int i = e.getActionIndex(), id = e.getPointerId(i); float x = e.getX(i), y = e.getY(i);
            int b = hit(x, y);
            if (b >= 0) { owner.put(id, b); press(b, true); }
            else if (gameplay && x < getWidth() * 0.45f && stickPointer < 0) { owner.put(id, -2); stickPointer = id; stick(x, y, true); }
            else { owner.put(id, -1); mouse.put(id, new float[]{x, y, SystemClock.uptimeMillis(), 0}); }
        } else if (action == MotionEvent.ACTION_MOVE) {
            for (int i = 0; i < e.getPointerCount(); i++) {
                int id = e.getPointerId(i);
                if (id == stickPointer) { stick(e.getX(i), e.getY(i), true); continue; }
                float[] m = mouse.get(id);
                if (m == null) continue;
                float dx = e.getX(i) - m[0], dy = e.getY(i) - m[1];
                int mx = Math.round(dx * MOUSE_GAIN), my = Math.round(dy * MOUSE_GAIN);
                if (mx != 0 || my != 0) {
                    input.mouseMove(mx, my);
                    m[0] += mx / MOUSE_GAIN; m[1] += my / MOUSE_GAIN; m[3] += Math.abs(dx) + Math.abs(dy);
                }
            }
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP || action == MotionEvent.ACTION_CANCEL) {
            int i = e.getActionIndex(), id = e.getPointerId(i);
            Integer b = owner.get(id); owner.remove(id);
            if (b != null && b >= 0) press(b, false);
            if (id == stickPointer) { stickPointer = -1; stick(stickX, stickY, false); }
            float[] m = mouse.get(id); mouse.remove(id);
            if (m != null && action != MotionEvent.ACTION_CANCEL && m[3] < 24 * density && SystemClock.uptimeMillis() - m[2] < 350) click();
            if (action == MotionEvent.ACTION_CANCEL) {
                for (int k = 0; k < buttons.length; k++) while (buttons[k].pressed > 0) press(k, false);
                stickPointer = -1; stick(stickX, stickY, false); owner.clear(); mouse.clear();
            }
        }
        return true;
    }
    /** A tap: the left button held for 120 ms, long enough for the game to read it on a frame. */
    private void click() {
        input.key(MOUSE_LEFT, true);
        handler.postDelayed(() -> input.key(MOUSE_LEFT, false), 120);
    }
}
