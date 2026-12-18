/* Control check: the translated game on the PC with live input, as the Android app sends it
 * (mh_port_set_key / mh_port_mouse_move / mh_port_mouse_wheel after each Present), to see whether
 * the game reacts to each control. Not compared with x86: the run is deterministic, so it is
 * compared with the same run without the control (private/tools/check_controls.py).
 * argv[1] = the user's manhunt.exe; argv[2] = the game folder (read only). Environment:
 * MH_KEYS the recorded script that reaches the level; MH_FRAMES last frame;
 * MH_LIVE "code:from:to,..." live input by frame (hex DIK code; 0x100+n mouse button; 0x200..0x203
 * mouse +X -X +Y -Y, 8 units a frame; 0x300 / 0x301 one wheel notch up / down at `from`);
 * MH_PEEK frames whose inventory is printed (MH_SCAN=1: and candidate positions); MH_OUT output prefix; MH_SHOTS frames to draw; MH_DUMPS frames whose .data/.bss is written. */
#include "../runtime/game_runner.c"
#include "../runtime/d3d_common.c"
#include "../runtime/sw_renderer.c"
typedef struct { unsigned code, from, to; } span;
static span live[64]; static unsigned nlive, shots[64], nshots, dumps[64], ndumps;
static mh_port_renderer sw; static mh_sw_renderer *swr; static const char *out_prefix;
static unsigned numbers(const char *t, unsigned *o, unsigned max) {
    unsigned n = 0; while (t && *t && n < max) { char *e; o[n++] = (unsigned)strtoul(t, &e, 10); t = *e == ',' ? e + 1 : NULL; } return n;
}
static int has(const unsigned *v, unsigned n, unsigned x) { for (unsigned i = 0; i < n; i++) if (v[i] == x) return 1; return 0; }
/* a frame is drawn when it or the next one is wanted (render targets may carry over one frame) */
static int drawing(mh_port *p) { unsigned f = mh_port_frames(p) + 1; return has(shots, nshots, f) || has(shots, nshots, f + 1); }
static void c_clear(void *u, mh_port *p, uint32_t n, uint32_t r, uint32_t f, uint32_t c, float z, uint32_t s) { if (drawing(p)) sw.clear(u, p, n, r, f, c, z, s); }
static void c_draw(void *u, mh_port *p, const mh_port_draw_call *c) { if (drawing(p)) sw.draw(u, p, c); }
/* The player's inventory, from the game's own data (its "next item" function, 0x5ddce0, reads the
 * same): player = [0x715b9c], held slot = player+0x154, slots = [[player+0x150]+8][0..3]. */
static uint32_t g32(uint32_t a) { uint8_t *b = mh_mem_span(&mh_recomp_region, a, 4); uint32_t v = 0; if (b) memcpy(&v, b, 4); return v; }
static float gf(uint32_t a) { uint32_t v = g32(a); float f; memcpy(&f, &v, 4); return f; }
static unsigned peeks[64], npeeks; static int scan_pos;
static void show_inventory(unsigned frame) {
    uint32_t pl = g32(0x715b9c), inv = pl ? g32(pl + 0x150) : 0, sl = inv ? g32(inv + 8) : 0;
    printf("frame %u player %08x held %d slots", frame, pl, pl ? (int)g32(pl + 0x154) : -1);
    for (int i = 0; i < 5; i++) printf(" %08x", sl ? g32(sl + 4 * i) : 0);
    printf(" order %u,%u,%u,%u wanted %u pending %u\n", g32(0x7c9b54), g32(0x7c9b58), g32(0x7c9b5c), g32(0x7c9b60), g32(0x7c9b64), g32(0x7c9b68));
    if (getenv("MH_FULLDUMP") && frame == (unsigned)strtoul(getenv("MH_FULLDUMP"), NULL, 10)) {   /* all guest memory, zero pages left out: (address, 4096 bytes) */
        char path[700]; snprintf(path, sizeof path, "%s_full.bin", out_prefix); FILE *d = fopen(path, "wb"); static const uint8_t zero_page[4096];
        for (size_t o = 0; d && o + 4096 <= mh_recomp_region.size; o += 4096) if (memcmp(mh_recomp_region.bytes + o, zero_page, 4096)) {
            uint32_t va = mh_recomp_region.guest_base + (uint32_t)o; fwrite(&va, 4, 1, d); fwrite(mh_recomp_region.bytes + o, 1, 4096, d); }
        if (d) fclose(d);
    }
    if (scan_pos && pl) {   /* the player's structure and what it points to, as records (offset or -1, 0x400 bytes) */
        char path[700]; snprintf(path, sizeof path, "%s_player_%u.bin", out_prefix, frame); FILE *d = fopen(path, "wb");
        for (uint32_t o = 0; d && o <= 0x600; o += 4) {
            uint32_t a = o == 0x600 ? pl : g32(pl + o), id = o == 0x600 ? 0xffffffffu : o; uint8_t *b = a < 0x829000 || (a & 3) ? NULL : mh_mem_span(&mh_recomp_region, a, 0x400);
            if (b) { fwrite(&id, 4, 1, d); fwrite(&a, 4, 1, d); fwrite(b, 1, 0x400, d); }
        }
        if (d) fclose(d);
    }
    fflush(stdout);
}
/* Test set-up only: entities are placed by name to reach a situation quickly. Every entity has its
 * name at [+0x70] and its position at +0x1c (both as the level loader leaves them).
 * MH_GIVE "frame:slot:item,..." creates an item of that kind in the player's inventory with the
 * game's own script command (0x49a5c0), after giving the kind that inventory slot (type data +0x168,
 * kind +0x164): the first level only has one-use weapons, which share a slot, and switching needs
 * several slots in use. */
static uint32_t find_entity(const char *name) {
    for (uint32_t a = 0x1800000; a + 0x100 <= mh_recomp_region.guest_base + mh_recomp_region.size; a += 4) {
        if (g32(a) != 0x73857cu) continue;   /* the inventory items' class */
        uint32_t q = g32(a + 0x70); const char *n = q ? (const char *)mh_mem_span(&mh_recomp_region, q, 32) : NULL;
        if (n && !strncmp(n, name, 32)) return a;
    }
    return 0;
}
static void give_items(unsigned frame) {
    const char *t = getenv("MH_GIVE");
    while (t && *t) {
        unsigned f, slot; char name[33]; int used = 0;
        if (sscanf(t, "%u:%u:%32[^:,]%n", &f, &slot, name, &used) != 3 || slot > 4) return;
        t += used; if (*t == ',') t++;
        if (f != frame) continue;
        uint32_t it = find_entity(name), pl = g32(0x715b9c), type = it ? g32(it + 0x7c) : 0;
        if (!it || !pl || !type) { printf("give: no %s\n", name); continue; }
        memcpy(mh_mem_span(&mh_recomp_region, type + 0x168, 4), &slot, 4);
        const uint32_t r[8] = {g_eax, g_ecx, g_edx, g_ebx, g_esp, g_ebp, g_esi, g_edi}, args[2] = {g32(type + 0x164), 0};
        g_ecx = pl; uint32_t ok = host_call_guest(NULL, r[4] - 0x100u, 0x49a5c0u, args, 2);
        g_eax = r[0]; g_ecx = r[1]; g_edx = r[2]; g_ebx = r[3]; g_esp = r[4]; g_ebp = r[5]; g_esi = r[6]; g_edi = r[7];
        printf("frame %u: create %s (slot %u): %x\n", frame, name, slot, ok); fflush(stdout);
    }
}
static void c_present(void *u, mh_port *p, unsigned frame) {
    if (getenv("MH_GIVE")) give_items(frame);
    if (has(peeks, npeeks, frame)) show_inventory(frame);
    if (has(shots, nshots, frame)) sw.present(u, p, frame);
    if (has(dumps, ndumps, frame)) {
        char path[700]; snprintf(path, sizeof path, "%s_%u.bin", out_prefix, frame); FILE *d = fopen(path, "wb");
        if (d) { fwrite(mh_game_guest() + 0x67d000, 1, 0x8296d4 - 0x67d000, d); fclose(d); }
    }
    for (unsigned i = 0; i < nlive; i++) {
        span *s = &live[i]; int on = frame >= s->from && frame < s->to;
        if (s->code < 0x108) { if (frame == s->from || frame == s->to) mh_port_set_key(p, s->code, on); }
        else if (s->code >= 0x200 && s->code <= 0x203 && on) mh_port_mouse_move(p, s->code == 0x200 ? 8 : s->code == 0x201 ? -8 : 0, s->code == 0x202 ? 8 : s->code == 0x203 ? -8 : 0);
        else if ((s->code == 0x300 || s->code == 0x301) && frame == s->from) mh_port_mouse_wheel(p, s->code == 0x300 ? 120 : -120);
    }
}
int main(int argc, char **argv) {
    if (argc != 3 || !getenv("MH_OUT") || !getenv("MH_FRAMES")) return 76;
    mh_game_config c; memset(&c, 0, sizeof c); out_prefix = getenv("MH_OUT");
    c.exe_path = argv[1]; c.game_dir = argv[2]; c.frame_limit = (unsigned)strtoul(getenv("MH_FRAMES"), NULL, 10); c.key_script = getenv("MH_KEYS");
    for (const char *t = getenv("MH_LIVE"); t && *t && nlive < 64; ) {
        int used = 0; if (sscanf(t, "%x:%u:%u%n", &live[nlive].code, &live[nlive].from, &live[nlive].to, &used) != 3) return 77;
        nlive++; t += used; if (*t == ',') t++;
    }
    nshots = numbers(getenv("MH_SHOTS"), shots, 64); ndumps = numbers(getenv("MH_DUMPS"), dumps, 64);
    npeeks = numbers(getenv("MH_PEEK"), peeks, 64); scan_pos = getenv("MH_SCAN") != NULL;
    static char pattern[600]; snprintf(pattern, sizeof pattern, "%s_%%04u.png", out_prefix);
    swr = mh_sw_renderer_create(&mh_recomp_region, NULL, pattern); mh_sw_renderer_bind(swr, &sw);
    mh_port_renderer r = sw; r.clear = c_clear; r.draw = c_draw; r.present = c_present; c.renderer = &r;
    int rc = mh_game_run(&c); if (rc) return rc;
    printf("frames %u\n", mh_port_frames(mh_game_port())); return 0;
}
