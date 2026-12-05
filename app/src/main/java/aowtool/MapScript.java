package aowtool;

import java.util.ArrayList;
import java.util.List;

/**
 * Read-only look into the part of a map that follows the building list ("rest").
 * Layout (verified on all 15 stock maps, and mirrored from the game's loader e.a(int)):
 *   hC  2 x 3 lists   { u8 n; n x 4 bytes }          AI zones
 *   hD  3 lists       { u8 n; n x 4 bytes }
 *   hE  3 lists       { u8 n; n x 4 bytes }
 *   3 x               { u8 f; u8 n; n bytes; f+1 bytes }   attack-wave unit tables
 *   iJ  3 lists      { u8 n; n x 2 bytes }
 *   hH  3 lists      { u8 n; n x 4 bytes }
 *   u8 count, count x 6 bytes   mission script {op, x, y, a, b, group}
 * Script op 27 spawns a wave of units at (x,y); a = composition code, b = delay, group >= 3 = player side.
 */
public final class MapScript {
    private MapScript() {}

    /** Spawn commands as {x, y, code, delay, group}; empty when the data does not parse. */
    public static List<int[]> spawns(byte[] r) {
        List<int[]> out = new ArrayList<int[]>();
        try {
            int p = 0;
            for (int i = 0; i < 6; i++) { int c = r[p++] & 255; p += 4 * c; }      // hC
            for (int i = 0; i < 3; i++) { int c = r[p++] & 255; p += 4 * c; }      // hD
            for (int i = 0; i < 3; i++) { int c = r[p++] & 255; p += 4 * c; }      // hE
            for (int i = 0; i < 3; i++) {
                int f = r[p++] & 255, c = r[p++] & 255;
                p += c + f + 1;
            }
            for (int i = 0; i < 3; i++) { int c = r[p++] & 255; p += 2 * c; }      // iJ
            for (int i = 0; i < 3; i++) { int c = r[p++] & 255; p += 4 * c; }      // hH
            int n = r[p++] & 255;
            if (p + 6 * n > r.length) return out;
            for (int i = 0; i < n; i++) {
                if ((r[p] & 255) == 27) {
                    out.add(new int[]{r[p + 1] & 255, r[p + 2] & 255, r[p + 3] & 255, r[p + 4] & 255, r[p + 5] & 255});
                }
                p += 6;
            }
        } catch (RuntimeException e) {
            out.clear();
        }
        return out;
    }

    /**
     * Wall zones (the game's hE lists): rectangles {group, x, y, w, h} that the game fills with enemy walls
     * (cell value 1101 = enemy wall level 0) on cells that are still free. They are NOT in the building list, which
     * is why walls that exist in the game were invisible in the editor. Empty when the data does not parse.
     */
    public static List<int[]> wallRects(byte[] r) {
        List<int[]> out = new ArrayList<int[]>();
        try {
            int p = 0;
            for (int i = 0; i < 6; i++) { int c = r[p++] & 255; p += 4 * c; }      // hC
            for (int i = 0; i < 3; i++) { int c = r[p++] & 255; p += 4 * c; }      // hD
            for (int i = 0; i < 3; i++) {                                          // hE
                int c = r[p++] & 255;
                if (p + 4 * c > r.length) { out.clear(); return out; }
                for (int k = 0; k < c; k++) {
                    out.add(new int[]{i, r[p] & 255, r[p + 1] & 255, r[p + 2] & 255, r[p + 3] & 255});
                    p += 4;
                }
            }
        } catch (RuntimeException e) {
            out.clear();
        }
        return out;
    }

    /** Returns a copy of {@code r} with the first wall zone equal to {group,x,y,w,h} replaced by {@code repl} ({x,y,w,h} each); r itself if not found / unreadable. */
    public static byte[] withReplacedWallRect(byte[] r, int[] z, List<int[]> repl) {
        try {
            int p = 0;
            for (int i = 0; i < 6; i++) { int c = r[p++] & 255; p += 4 * c; }
            for (int i = 0; i < 3; i++) { int c = r[p++] & 255; p += 4 * c; }
            for (int i = 0; i < 3; i++) {
                int cp = p;
                int c = r[p++] & 255;
                if (p + 4 * c > r.length) return r;
                if (i == z[0]) {
                    if (c - 1 + repl.size() > 255) return r;
                    for (int k = 0; k < c; k++) {
                        int q = p + 4 * k;
                        if ((r[q] & 255) == z[1] && (r[q + 1] & 255) == z[2] && (r[q + 2] & 255) == z[3] && (r[q + 3] & 255) == z[4]) {
                            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
                            o.write(r, 0, cp);
                            o.write(c - 1 + repl.size());
                            o.write(r, p, 4 * k);
                            for (int[] n : repl) { o.write(n[0]); o.write(n[1]); o.write(n[2]); o.write(n[3]); }
                            o.write(r, q + 4, r.length - (q + 4));
                            return o.toByteArray();
                        }
                    }
                    return r;
                }
                p += 4 * c;
            }
        } catch (RuntimeException e) {
            // fall through
        }
        return r;
    }

    /**
     * AI base rectangles {group, x, y, w, h}: the first three of the game's hC lists. Empty when the data does not parse.
     */
    public static List<int[]> baseZones(byte[] r) {
        List<int[]> out = new ArrayList<int[]>();
        try {
            int p = 0;
            for (int i = 0; i < 3; i++) {
                int c = r[p++] & 255;
                for (int k = 0; k < c; k++) {
                    out.add(new int[]{i, r[p] & 255, r[p + 1] & 255, r[p + 2] & 255, r[p + 3] & 255});
                    p += 4;
                }
            }
        } catch (RuntimeException e) {
            out.clear();
        }
        return out;
    }

    // ------------------------------------------------------------------ AI zones (hC, read AND write)

    /**
     * Max rectangles per zone list: the game keeps every list in byte[21] (rectangles in 0..19, the count in [20]),
     * so 5 rectangles fit; a sixth would overflow the array while the map loads.
     */
    public static final int MAX_ZONES_PER_LIST = 5;

    /**
     * All AI zones (the game's hC lists, h.F() picks a random cell inside one of them to place or rebuild an AI building)
     * as {set, group, x, y, w, h}: set 0..1 (building category), group 0..2, in file order. Empty when the data does not parse.
     */
    public static List<int[]> zones(byte[] r) {
        List<int[]> out = new ArrayList<int[]>();
        try {
            int p = 0;
            for (int s = 0; s < 2; s++) {
                for (int g = 0; g < 3; g++) {
                    int c = r[p++] & 255;
                    if (p + 4 * c > r.length) { out.clear(); return out; }
                    for (int k = 0; k < c; k++) {
                        out.add(new int[]{s, g, r[p] & 255, r[p + 1] & 255, r[p + 2] & 255, r[p + 3] & 255});
                        p += 4;
                    }
                }
            }
        } catch (RuntimeException e) {
            out.clear();
        }
        return out;
    }

    /**
     * Returns a copy of {@code r} whose six zone lists hold {@code zones} ({set, group, x, y, w, h}, order kept inside a list);
     * everything after the zones (wall zones, paths, routes, script, briefing) is copied unchanged.
     * r itself when the data does not parse or a list would hold more than {@link #MAX_ZONES_PER_LIST} rectangles.
     */
    public static byte[] withZones(byte[] r, List<int[]> zones) {
        if (layout(r) == null) return r;
        int end = 0;
        for (int i = 0; i < 6; i++) { int c = r[end++] & 255; end += 4 * c; }
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        for (int s = 0; s < 2; s++) {
            for (int g = 0; g < 3; g++) {
                int n = 0;
                for (int[] z : zones) if (z[0] == s && z[1] == g) n++;
                if (n > MAX_ZONES_PER_LIST) return r;
                o.write(n);
                for (int[] z : zones) {
                    if (z[0] != s || z[1] != g) continue;
                    o.write(z[2]); o.write(z[3]); o.write(z[4]); o.write(z[5]);
                }
            }
        }
        o.write(r, end, r.length - end);
        return o.toByteArray();
    }

    // ------------------------------------------------------------------ attack paths + script (read AND write)

    /** Max waypoints per group: the game keeps them in byte[3][10] (count at [8]), so only 4 points fit. */
    public static final int MAX_PATH_POINTS = 4;
    /** Max script events: the game keeps them in byte[6][100]. */
    public static final int MAX_EVENTS = 100;

    /**
     * Offsets inside "rest": {start of the iJ lists (attack path), start of the hH lists, position of the script
     * event count, first byte after the script}. Null when the data does not parse.
     */
    static int[] layout(byte[] r) {
        try {
            int p = 0;
            for (int i = 0; i < 6; i++) { int c = r[p++] & 255; p += 4 * c; }      // hC
            for (int i = 0; i < 3; i++) { int c = r[p++] & 255; p += 4 * c; }      // hD
            for (int i = 0; i < 3; i++) { int c = r[p++] & 255; p += 4 * c; }      // hE
            int bO = p;
            for (int i = 0; i < 3; i++) {
                int f = r[p++] & 255, c = r[p++] & 255;
                p += c + f + 1;
            }
            int iJ = p;
            for (int i = 0; i < 3; i++) { int c = r[p++] & 255; p += 2 * c; }      // iJ
            int hH = p;
            for (int i = 0; i < 3; i++) { int c = r[p++] & 255; p += 4 * c; }      // hH
            int sc = p;
            int n = r[p++] & 255;
            p += 6 * n;
            if (p > r.length) return null;
            return new int[]{iJ, hH, sc, p, bO};
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** True when attack paths and script can be read and rewritten. */
    public static boolean editable(byte[] r) { return layout(r) != null; }

    /** The 3 attack-path lists (one per AI group 0..2), each point {x, y}. Empty lists when unreadable. */
    public static List<List<int[]>> attackPaths(byte[] r) {
        List<List<int[]>> out = new ArrayList<List<int[]>>();
        for (int g = 0; g < 3; g++) out.add(new ArrayList<int[]>());
        int[] L = layout(r);
        if (L == null) return out;
        int p = L[0];
        for (int g = 0; g < 3; g++) {
            int c = r[p++] & 255;
            for (int k = 0; k < c; k++) { out.get(g).add(new int[]{r[p] & 255, r[p + 1] & 255}); p += 2; }
        }
        return out;
    }

    /** Returns a copy of {@code r} whose attack paths are {@code paths} (3 lists of {x,y}); r itself if unreadable. */
    public static byte[] withAttackPaths(byte[] r, List<List<int[]>> paths) {
        int[] L = layout(r);
        if (L == null || paths.size() != 3) return r;
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        o.write(r, 0, L[0]);
        for (int g = 0; g < 3; g++) {
            List<int[]> pts = paths.get(g);
            int n = Math.min(pts.size(), MAX_PATH_POINTS);
            o.write(n);
            for (int k = 0; k < n; k++) { o.write(pts.get(k)[0]); o.write(pts.get(k)[1]); }
        }
        o.write(r, L[1], r.length - L[1]);
        return o.toByteArray();
    }

    // ------------------------------------------------------------------ attack routes (bO / bM / bN)

    /** Max routes per group: the game keeps the offsets in byte[3][11] (bN), so 10 routes fit. */
    public static final int MAX_ROUTES = 10;
    /** Max route bytes per group (2 per waypoint): the game keeps them in byte[3][100] (bM), so 50 waypoints. */
    public static final int MAX_ROUTE_BYTES = 100;

    /**
     * The attack-wave routes of AI group 0..2: for each group a list of routes, each a list of waypoints {x, y}.
     * Stored as bO = route count, bM = all (x,y) bytes, bN = start offset of every route in bM (+ the end).
     * Empty lists when the data does not parse.
     */
    public static List<List<List<int[]>>> attackRoutes(byte[] r) {
        List<List<List<int[]>>> out = new ArrayList<List<List<int[]>>>();
        for (int g = 0; g < 3; g++) out.add(new ArrayList<List<int[]>>());
        int[] L = layout(r);
        if (L == null) return out;
        try {
            int p = L[4];
            for (int g = 0; g < 3; g++) {
                int cnt = r[p++] & 255, len = r[p++] & 255;
                int m0 = p;                       // start of bM
                int n0 = p + len;                 // start of bN
                for (int k = 0; k < cnt; k++) {
                    int a = Math.min(r[n0 + k] & 255, len), b = Math.min(r[n0 + k + 1] & 255, len);
                    List<int[]> pts = new ArrayList<int[]>();
                    for (int i = a; i + 1 < b; i += 2) pts.add(new int[]{r[m0 + i] & 255, r[m0 + i + 1] & 255});
                    out.get(g).add(pts);
                }
                p = n0 + cnt + 1;
            }
        } catch (RuntimeException e) {
            for (List<List<int[]>> l : out) l.clear();
        }
        return out;
    }

    /** Returns a copy of {@code r} whose attack routes are {@code routes} (3 groups of routes of {x,y}); r itself if unreadable. */
    public static byte[] withAttackRoutes(byte[] r, List<List<List<int[]>>> routes) {
        int[] L = layout(r);
        if (L == null || routes.size() != 3) return r;
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        o.write(r, 0, L[4]);
        for (int g = 0; g < 3; g++) {
            List<List<int[]>> rs = routes.get(g);
            int cnt = Math.min(rs.size(), MAX_ROUTES);
            java.io.ByteArrayOutputStream bm = new java.io.ByteArrayOutputStream();
            int[] bn = new int[cnt + 1];
            for (int k = 0; k < cnt; k++) {
                bn[k] = bm.size();
                for (int[] q : rs.get(k)) { bm.write(q[0]); bm.write(q[1]); }
            }
            bn[cnt] = bm.size();
            o.write(cnt);
            o.write(bm.size());
            byte[] b = bm.toByteArray();
            o.write(b, 0, b.length);
            for (int k = 0; k <= cnt; k++) o.write(bn[k]);
        }
        o.write(r, L[0], r.length - L[0]);
        return o.toByteArray();
    }

    /** All script events {op, x, y, a, b, group} in execution order. Empty when unreadable. */
    public static List<int[]> events(byte[] r) {
        List<int[]> out = new ArrayList<int[]>();
        int[] L = layout(r);
        if (L == null) return out;
        int p = L[2];
        int n = r[p++] & 255;
        for (int i = 0; i < n; i++) {
            out.add(new int[]{r[p] & 255, r[p + 1] & 255, r[p + 2] & 255, r[p + 3] & 255, r[p + 4] & 255, r[p + 5] & 255});
            p += 6;
        }
        return out;
    }

    /** Returns a copy of {@code r} with the script replaced by {@code ev}; r itself if unreadable. */
    public static byte[] withEvents(byte[] r, List<int[]> ev) {
        int[] L = layout(r);
        if (L == null) return r;
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        o.write(r, 0, L[2]);
        int n = Math.min(ev.size(), MAX_EVENTS);
        o.write(n);
        for (int i = 0; i < n; i++) for (int k = 0; k < 6; k++) o.write(ev.get(i)[k]);
        o.write(r, L[3], r.length - L[3]);
        return o.toByteArray();
    }

    /**
     * Name of a script op for the editor. The game runs the script strictly in order: an event fires once
     * {@code b * 10} ticks have passed since the previous one (see h.A()). Only ops whose behaviour was read from the
     * game code get a description; the others are shown by number.
     */
    public static String opName(int op) {
        switch (op) {
            case 20: return "AI: atur unit produksi grup (A = kelas pabrik*30 + kode unit)";
            case 21: return "AI: mulai serangan berkala grup lewat Route (A = selang x200 tik)";
            case 22: return "Label awal loop (tidak melakukan apa-apa, A tidak dipakai)";
            case 23: return "Ulang ke label (a kali, 255 = terus); setelah selesai izin spawn Op 38 dihapus";
            case 24: return "Awal: parameter skor akhir (x = faktor bonus waktu, y = batas skor/100) + aturan menang a";
            case 25: return "Kredit awal: pemain = x*10, musuh = y*10; a = aturan kalah";
            case 26: return "AI: atur titik kumpul ke-a grup di (x,y)";
            case 27: return "Spawn unit di (x,y): a = kode, grup >= 3 = pemain";
            case 28: return "Tampilkan pesan nomor a (+ dasar misi)";
            case 29: return "Tampilkan pesan baku #50; A disimpan sebagai offset teks layar (dugaan: teks tujuan misi)";
            case 30: return "AI: hapus unit produksi grup (A = 0 semua kelas pabrik)";
            case 31: return "AI: hentikan serangan berkala grup (kebalikan op 21)";
            case 32: return "AI: pilih daftar bangunan yang dipelihara grup (profil a, 0-3)";
            case 33: return "Perintah multi-fungsi (A = sub-perintah; grup hanya dipakai A=0, 1, dan 30+ dan harus 0-2)";
            case 34: return "Teks kemenangan: pesan nomor a (+ dasar misi)";
            case 35: return "Gerakkan semua unit grup ke (x,y)";
            case 36: return "Pindah kursor pemain dan kamera ke (x,y)";
            case 37: return "Buka kabut (x,y), radius a";
            case 38: return "Izin spawn: bila unit pemain + A > 50, Op 27 berikutnya dilewati";
            case 39: return "Pesan tutorial a (+ dasar misi), hanya bila tutorial aktif";
            default: return "Op " + op + " (arti belum dipastikan)";
        }
    }

    // ------------------------------------------------------------------ pick lists for the event dialog

    /** Smallest and largest op the editor accepts. */
    public static final int OP_MIN = 20, OP_MAX = 39;

    /** True when the meaning of this op was read from the game code (see {@link #opName}). */
    public static boolean opKnown(int op) {
        return op >= OP_MIN && op <= OP_MAX;
    }

    /** How many times each op 20..39 occurs in the 15 stock maps (counted with tools/test/ScriptNamesTest). */
    private static final int[] STOCK_OP_COUNT = {
            263, 132, 18, 16, 15, 15, 0, 71, 4, 15,     // 20..29
            0, 0, 1, 77, 1, 8, 2, 0, 0, 0};             // 30..39

    /** One line of the op menu: number, name (or "arti belum dipastikan") and how often the stock maps use it. */
    public static String opMenuLabel(int op) {
        String name = opKnown(op) ? opName(op) : "arti belum dipastikan";
        int i = op - OP_MIN;
        if (i < 0 || i >= STOCK_OP_COUNT.length) return name;
        int n = STOCK_OP_COUNT[i];
        return name + (n == 0 ? "  [tidak dipakai di peta bawaan]" : "  [dipakai " + n + "x di peta bawaan]");
    }

    /** Units per tier in the unit code {@code tier * 30 + unit} (codes seen in the stock maps use unit 0..11, tier 0..2). */
    private static final int UNITS_PER_TIER = 12, TIERS = 3, TIER_STEP = 30;

    /** Op 20: A = class * 30 + code, decoded in {@link #productionLabel} (checked against h.B / h.J of the game). */
    private static boolean aIsTierUnit(int op) { return op == 20; }

    /** Op 27 spawns units chosen by A; the valid codes are those with A % 30 < 12 (and A < 90). */
    private static boolean aIsSpawn(int op) { return op == 27; }

    private static int[] range(int from, int to) {
        int[] r = new int[to - from + 1];
        for (int i = 0; i < r.length; i++) r[i] = from + i;
        return r;
    }

    /**
     * Values offered for field A of an op. Ops 20/27: every code with A % 30 < 12, A < 90 (36 values). Ops whose A is not
     * understood: the values the stock maps use for that op. Any other number can still be typed in the dialog.
     */
    public static int[] aValues(int op) {
        if (aIsTierUnit(op) || aIsSpawn(op)) {
            int[] r = new int[TIERS * UNITS_PER_TIER];
            for (int t = 0; t < TIERS; t++)
                for (int u = 0; u < UNITS_PER_TIER; u++) r[t * UNITS_PER_TIER + u] = t * TIER_STEP + u;
            return r;
        }
        switch (op) {
            case 21: return new int[]{1, 2, 3, 4};
            case 22: return new int[]{0, 2, 255};
            case 23: return new int[]{255, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10};
            case 24: return new int[]{0, 1, 2, 51, 52};
            case 25: return new int[]{0, 1, 51, 52};
            case 26: return range(0, 3);
            case 28: return new int[]{4, 5, 7, 8};
            case 29: return range(0, 3);
            case 30: return range(0, 2);
            case 32: return range(0, 3);
            case 33: return new int[]{0, 1, 8, 9, 15, 17, 18, 19, 20, 21, 22, 23, 29, 80, 100, 150, 200};
            case 34: return new int[]{6};
            case 35: return new int[]{1, 68};
            case 36: return new int[]{4};
            default: return new int[]{0};
        }
    }

    /** Name of value {@code a} in field A of {@code op} (group 0 = enemy side; use the 3-argument form for op 27). */
    public static String aLabel(int op, int a) { return aLabel(op, a, 0); }

    /**
     * Name of value {@code a} in field A of {@code op}; "arti belum dipastikan" where nothing was confirmed. Op 27 needs
     * the event's group because the units a spawn creates depend on the side (group >= 3 = player).
     */
    public static String aLabel(int op, int a, int group) {
        String base = aLabelRaw(op, a, group);
        if (op != 33 && opUsesGroupIndex(op) && (group & 255) > 2)
            base += "  !! GRUP " + (group & 255) + " MEMBUAT GAME CRASH (larik AI hanya 3 grup), pakai grup 0-2";
        return base;
    }

    /**
     * True for ops that use the event group as an index into the game's 3-element AI arrays (iw, ix, iy, iA, hF, hG, iJ), so
     * the group must be 0..2: ops 20, 21, 26, 30, 31, 32 (Op 33: see {@link #op33UsesGroup}).
     */
    public static boolean opUsesGroupIndex(int op) {
        return op == 20 || op == 21 || op == 26 || op == 30 || op == 31 || op == 32;
    }

    private static String aLabelRaw(int op, int a, int group) {
        if (aIsSpawn(op)) return spawnLabel(a, group);
        if (aIsTierUnit(op)) return productionLabel(a);
        switch (op) {
            case 21: return attackIntervalLabel(a);
            case 22: return "diabaikan game (hanya penanda; Op 23 mencari label ini)";
            case 23: return (a == 255 ? "ulang terus-menerus" : "ulang " + a + " kali")
                    + " (satu penghitung global, loop tidak bisa bersarang; setelah selesai izin spawn Op 38 dihapus)";
            case 24: return winRuleLabel(a);
            case 25: return loseRuleLabel(a);
            case 26: return a <= 3 ? "titik Route ke-" + a + " grup (maks 4 titik; hanya dipakai bila data map grup itu punya cukup titik)"
                    : "!! A >= 4 menimpa jumlah titik dan penunjuk Route (iJ[8], iJ[9]): jangan dipakai";
            case 28: case 34: case 39: return "pesan nomor " + a + " + dasar misi (teks belum dipetakan)";
            case 29: return "disimpan sebagai offset teks layar (dugaan: teks tujuan misi); peta bawaan memakai 0-3; pesan #50 tetap tampil";
            case 30: return a > 2 ? "MEMBUAT GAME CRASH (A harus 0-2: hanya 2 kelas pabrik)" : a == 0 ? "kedua kelas pabrik" : a == 1 ? "hanya " + PROD_BLD[0] : "hanya " + PROD_BLD[1];
            case 31: return "diabaikan";
            case 32: return buildListLabel(a);
            case 33: return op33Label(a, group);
            case 35: return "diabaikan game";
            case 36: return "diabaikan game";
            case 37: return "radius " + a + " sel";
            case 38: return "bila unit pemain + " + a + " > 50: Op 27 berikutnya dilewati; bila muat: spawn jalan, "
                    + "event sesudah Op 27 itu dilewati, lalu izin dihapus";
            default: return "arti belum dipastikan";
        }
    }

    // ------------------------------------------------------------------ op 24: x and y are score parameters
    //
    // Read from h.B() (op 24 stores iq = A, e.M = x, e.N = y) and e.m() (the end-of-mission score, mission won). x and y are NOT
    // a map position or the camera (the camera is moved by op 36 through e.c()): e.M and e.N are read only in e.m() and saved in
    // the save game. With x > 0: time bonus T = max(x * 500 - ticks / 20, 0) and the base score is capped at y * 100; with x = 0
    // there is no time bonus and the cap is 100000. The stock maps back this up: x = 2..7 and y = 12..80 whatever the map size
    // (y = 80 on the 40x40 map10, y = 50 on maps 3-8 of different sizes).

    // ------------------------------------------------------------------ op 32: the AI build list
    //
    // Read from h.D() (case 32: hF[group] = A, hG[group] = the building types of profile A) and h.F() (every cycle, for a group
    // with hF >= 0 and a living core building: every type of its list that has no building of that group yet is built at a random
    // cell of the matching AI zone hC). It is NOT an attack wave: attack waves are the Route data and op 21. The profiles live in
    // the game's resource "a": blob 108 = start of each profile {0, 0, 23, 38, 41}, blob 107 = the building types (ff[i] == i
    // for 0..15, so the entries are the building type numbers). Every group starts with profile 0 (empty list, set in h.a()),
    // so an AI group builds nothing until an op 32 gives it profile 1-3. A > 3 reads past the profile table.

    private static String buildListLabel(int a) {
        switch (a) {
            case 0: return "daftar kosong (nilai awal tiap grup): AI tidak membangun apa pun";
            case 1: return "23 bangunan: tipe 8 x2, 9 x6, 10 x2, 11 x2, 13 x5, 14 x6";
            case 2: return "15 bangunan: tipe 8 x1, 9 x4, 10 x2, 11 x1, 13 x3, 14 x4";
            case 3: return "3 bangunan: tipe 8 x2, 9 x1";
            default: return "!! di luar tabel profil (A harus 0-3): game membaca data di luar daftar, hasil tidak terprediksi";
        }
    }

    // ------------------------------------------------------------------ op 24 / 25: win and lose rules
    //
    // Read from h.B() (op 24 stores iq = A, op 25 stores ir = A in h.C()) and h.j(int) (called when a unit dies; gs = 1 win,
    // gs = 2 lose). iq / ir are signed bytes. Win (an enemy unit died): A = 0 -> no enemy units and no buildings left;
    // A = 1 -> every enemy unit of category 0 (r[s[94] + type] % 3 == 0) is dead; A > 50 -> the first A - 50 enemy unit slots
    // are all dead; A = 2..50 -> no unit-based win. Op 24 with A = 2 also sets gs = 1 at once (instant win).
    // Lose (a player unit died): same ladder, except A > 50 loses as soon as ANY of the first A - 50 player slots is dead.

    private static String winRuleLabel(int a) {
        if (a == 0) return "menang bila semua unit dan bangunan musuh habis (aturan normal)";
        if (a == 1) return "menang bila semua unit musuh berkategori 0 mati (nama kategori belum dipastikan)";
        if (a == 2) return "menang langsung";
        if (a > 50 && a < 128) return "menang bila semua dari " + (a - 50) + " unit pertama musuh mati";
        return "tidak ada syarat menang dari kematian unit (menang lewat cara lain)";
    }

    private static String loseRuleLabel(int a) {
        if (a == 0) return "kalah bila semua unit dan bangunan pemain habis";
        if (a == 1) return "kalah bila semua unit pemain berkategori 0 mati (nama kategori belum dipastikan)";
        if (a > 50 && a < 128) return "kalah bila salah satu dari " + (a - 50) + " unit pertama pemain mati"
                + (a == 52 ? " (nilai peta bawaan)" : "");
        return "tidak ada syarat kalah dari kematian unit";
    }

    // ------------------------------------------------------------------ op 20: what the AI produces
    //
    // Read from h.B() (op 20 stores iw[class][group]) and h.J() (the AI production loop) of AoW2_GL, and from the game's
    // resource "a" (blobs 110-115), which holds the tables below. With A = c * 30 + v:
    //   c = 0 sets both classes to v, c = 1 only class 0, c = 2 only class 1 (op 30 removes the same way)
    //   class 0 = Barracks / Infantry Center, class 1 = Factory / Vehicle Factory (h.J picks it from the building type)
    //   v / 3 picks the unit range of the class, v % 3 the batch size (before the difficulty factor / 10)
    // The game picks every unit of a batch at random from the range. The values are the unit's place in the building's
    // own menu (Barracks: Infantry, Grenadier, Sniper; Factory: Coyote, Ironclad, Rhino, Porcupine). An enemy Infantry
    // Center / Vehicle Factory (ClassPatcher.patchEnemyProduction) uses the same places for the player's units.

    private static final String[] PROD_BLD = {"Barak / Infantry Center", "Pabrik / Vehicle Factory"};
    private static final String[][] PROD_RED = {{"Infantry", "Grenadier", "Sniper"},
            {"Coyote", "Ironclad", "Rhino", "Porcupine"}};
    private static final String[][] PROD_BLUE = {{"Assault Ranger", "Heavy Assault", "Flamethrower"},
            {"TM-40 Fortress", "T-21 Hammer", "T-22 Zeus", "Missile Launcher"}};
    /** [class] = menu places (resource "a" blob 110 / 112); the range n of v / 3 is LIST[off[n] .. off[n + 1]). */
    private static final int[][] PROD_LIST = {{0, 1, 2, 0, 1, 2}, {0, 1, 1, 2, 2, 3, 0, 1, 2, 3}};
    private static final int[][] PROD_OFF = {{0, 1, 2, 3, 6}, {0, 2, 4, 6, 10}};      // blobs 111 / 113
    private static final int[][] PROD_COUNT = {{3, 6, 10}, {2, 4, 6}};                // blobs 114 / 115, by v % 3

    private static String productionNames(String[] names, int[] list, int from, int to) {
        java.util.TreeSet<Integer> set = new java.util.TreeSet<Integer>();
        for (int i = from; i < to; i++) set.add(list[i]);
        StringBuilder sb = new StringBuilder();
        for (int p : set) { if (sb.length() > 0) sb.append(", "); sb.append(names[p]); }
        return set.size() > 1 ? "acak {" + sb + "}" : sb.toString();
    }

    /** Name of an op 20 code, e.g. "Barak: Infantry | Infantry Center: Assault Ranger | 10 unit". */
    public static String productionLabel(int a) {
        int c = a / TIER_STEP, v = a % TIER_STEP;
        if (c >= 3) return "MEMBUAT GAME CRASH (A / 30 harus 0-2: hanya 2 kelas pabrik)";
        if (v >= UNITS_PER_TIER) return "di luar pola kode unit: membaca tabel di luar jangkauan, hasil tidak terprediksi";
        int n = v / 3;
        StringBuilder sb = new StringBuilder();
        for (int k = 0; k < 2; k++) {
            if (c == 1 && k == 1) continue;
            if (c == 2 && k == 0) continue;
            if (sb.length() > 0) sb.append("  +  ");
            String[] bld = PROD_BLD[k].split(" / ");
            sb.append(bld[0]).append(": ").append(productionNames(PROD_RED[k], PROD_LIST[k], PROD_OFF[k][n], PROD_OFF[k][n + 1]))
              .append(" | ").append(bld[1]).append(": ")
              .append(productionNames(PROD_BLUE[k], PROD_LIST[k], PROD_OFF[k][n], PROD_OFF[k][n + 1]))
              .append(" | ").append(PROD_COUNT[k][v % 3]).append(" unit");
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ op 21 / 22
    //
    // Read from h.B() (op 21 stores ix[group] = A and iy[group] = now), h.K() (every frame, per group with ix >= 0 and
    // iy <= now: h(group), then iy = now + A * 200 + rand(200)) and h.h(int) (the periodic action). Op 31 sets ix[group] to
    // -1 again. ix is a signed byte, so A >= 128 is negative and never fires.
    // h.h(group) sends the group's idle units (alive, no route yet, not busy) on the attack routes of the Route menu:
    // the units are cut into squads of about 12 and every squad takes one route at random. A group without a Route
    // (iF[group] == 0) never moves, whatever A is. Op 22 does nothing itself (h.B() case 22 returns at once); op 23 walks
    // back through the events until it meets an op 22, so A of op 22 is never read.

    /** Name of op 21 value {@code a}: the attack wave of the group repeats every a * 200 .. a * 200 + 199 ticks. */
    private static String attackIntervalLabel(int a) {
        if (a >= 128) return "negatif di game: tidak pernah menyerang (sama seperti op 31)";
        return "serang tiap " + (a * 200) + "-" + (a * 200 + 199) + " tik (= " + (a * 20) + "-" + (a * 20 + 19)
                + " satuan Jeda), pertama kali langsung; butuh Route";
    }

    /**
     * Op 33 sub-commands, read from h.E() of the EN game jar (A selects the command, tested in this order). The group
     * (hU[5]) indexes boolean[3] hI and byte[3][] hD / hE, so it must be 0..2 for A = 0, 1 and A >= 30 (anything else, including
     * the 0x80 swap flag, throws ArrayIndexOutOfBounds); A = 2..29 change global values and ignore it.
     * A = 21..23 only OR bits into gi, the per-mission mask of LOCKED research items (h.n(i) adds an item to the researchable set gh
     * only when its gi bit is clear, and the AI researches only items whose gi bit is clear). Nothing in Op 33 clears gi bits; the
     * start value of gi comes from the game's own table (resource "a", block 128) by mission stage u: stage 0 locks 44 of 48 items,
     * stage 1 26, stage 2 21, stage 3 five (11, 12, 14, 35, 38), stage 4 two (14, 38), stage 5 and above none.
     * Multipliers (v = gv for A = 2..9, v = gw = A + 1 for A = 10..19): h.C() (op 27 spawns; gw when the spawn owner is the enemy
     * side, else gv) and h.J() (AI production, gw only) scale a batch by zd.gv / zd.gw / 10, only when the difficulty K > 0.
     * K = 1..3: factor = max(1, 10 + (v - 10) * K / 2) / 10, exact "v / 10" at K = 2. K >= 4 (added by the mod): player
     * max(3, v / 2) / 10, enemy v * 4 / 10. Defaults gv = gw = 10.
     */
    private static String op33Label(int a, int group) {
        boolean badGroup = (group & 255) > 2;
        String crash = badGroup ? "  !! GRUP " + (group & 255) + " MEMBUAT GAME CRASH, pakai grup 0-2" : "";
        if (a == 0) return "aktifkan AI grup (hI[grup] = true; AI baru jalan bila diaktifkan)" + crash;
        if (a == 1) return "aktifkan AI grup + bangun tembok musuh level 0 (sel 1101) di zona tembok (hE) grup, hanya pada sel yang masih kosong" + crash;
        if (a < 10) return "pengali pasukan PEMAIN gv = " + a + " (kesulitan 1-3: x" + a / 10.0 + " pada kesulitan 2; kesulitan 4+: x"
                + Math.max(3, a / 2) / 10.0 + "; kesulitan 0: tidak berlaku; global, grup diabaikan; dipakai Op 27 sisi pemain)";
        if (a < 20) return "pengali pasukan MUSUH gw = " + (a + 1) + " (kesulitan 1-3: x" + (a + 1) / 10.0 + " pada kesulitan 2; kesulitan 4+: x"
                + (a + 1) * 4 / 10.0 + "; kesulitan 0: tidak berlaku; global, grup diabaikan; dipakai Op 27 sisi musuh dan produksi AI)";
        if (a == 20) return "reset bm[2] = 0; tidak mengubah daftar riset terkunci (gi); global, grup diabaikan";
        if (a == 21) return "KUNCI riset teknologi no. 13 dan 14 (tambah ke daftar terkunci gi) + bm[2] = 0; tidak ada nilai A yang membuka kunci; global, grup diabaikan";
        if (a == 22) return "KUNCI riset teknologi no. 11-14 (tambah ke gi) + bm[2] = 2; global, grup diabaikan";
        if (a == 23) return "KUNCI riset teknologi no. 7, 9-14, 16, 20 (tambah ke gi) + bm[2] = 4; global, grup diabaikan";
        if (a < 29) return "TIDAK BERPENGARUH: hanya disimpan sebagai tingkat (e.bo) di save game, tidak dibaca gameplay";
        if (a == 29) return "set flag iK = 1 (global, grup diabaikan, direset tiap map baru, ikut tersimpan): unit musuh yang mengikuti Route dan "
                + "macet di waypoint ke-(N-3) menunggu sampai timer serang grup habis, tidak lanjut ke waypoint berikut (dari bytecode, belum diuji in-game)";
        return "tebar objek rintangan acak di zona objek (hD) grup, " + a + " percobaan; titik acak di zona, hanya dipasang bila sel kosong "
                + "dan kurang dari 5 sel berkode 121-123 di area 3x3 sekitarnya (kode 121 + acak % jumlah variasi); butuh zona hD"
                + crash;
    }

    /** True when Op 33 with this A reads the event group (and so needs group 0..2). */
    public static boolean op33UsesGroup(int a) { return a <= 1 || a >= 30; }

    // ------------------------------------------------------------------ op 27: what a spawn event creates
    //
    // Ported from another map editor ("Art of War 2 Map Editor GlobalC 1.7") that decoded the game's spawn routine
    // (g.A(), g.java:2059). Decoding of A for a side (enemy = group 0-2, player = group 3 and up):
    //   n2 = A % 3         picks the base unit count of a tier
    //   n3 = (A % 30) / 3  picks the unit-type range (only 0..3 are valid)
    //   n4 = A / 30        0 = both tiers, 1 = tier 0 only, 2 = tier 1 only, 3 and up = spawns nothing
    // The game picks each unit's type at random from the range, so the label lists every possible type.
    // Unit names are the game's own types 0..13 (the game has no name for types 7 and 11: upgrade variants).

    private static final String[] UNIT_NAME = {"Infantry", "Assault Ranger", "Grenadier", "Heavy Assault", "Sniper",
            "Flamethrower", "Coyote", "TM-40 Fortress", "Ironclad", "T-21 Hammer", "Rhino", "T-22 Zeus", "Porcupine", "Missile Launcher"};
    /** [side 0 player / 1 enemy][tier] -> type list; the unit-type range n3 is OFF[..][n3] until OFF[..][n3 + 1]. */
    private static final int[][][] SPAWN_LIST = {
            {{1, 3, 5, 1, 3, 5}, {9, 7, 11, 11, 13, 9, 7, 11, 13}},
            {{0, 2, 4, 0, 2, 4}, {6, 8, 8, 10, 10, 12, 6, 8, 10, 12}}};
    private static final int[][][] SPAWN_OFF = {
            {{0, 1, 2, 3, 6}, {0, 1, 3, 5, 9}},
            {{0, 1, 2, 3, 6}, {0, 2, 4, 6, 10}}};
    /** [tier][n2] = base unit count (the game multiplies it by the difficulty factor / 10). */
    private static final int[][] SPAWN_COUNT = {{3, 6, 10}, {2, 4, 6}};
    /** [side] = codes (all with n3 > 3) that make the game crash for that side. */
    private static final int[][] SPAWN_CRASH = {{21, 22, 23, 51, 52, 53},
            {12, 13, 14, 18, 19, 20, 24, 25, 26, 42, 43, 44, 48, 49, 50, 54, 55, 56}};

    /** What op 27 with code {@code a} spawns for {@code group}, e.g. "10x {Penyerbu, Flamethrower} + 6x {T-21 Palu}". */
    /** Group-byte flag of an op 27 event: use the unit list of the OTHER side (needs the game patch ClassPatcher.patchSpawnFlag). */
    public static final int SPAWN_SWAP = 0x80;
    /** Spawn group meaning "player-owned units of the enemy (red) types". */
    public static final int GROUP_PLAYER_RED = SPAWN_SWAP | 3;
    /** Spawn groups 128..130 = enemy-owned (AI group 0..2) units of the PLAYER (blue) types. */
    public static final int ENEMY_PLAYER_TYPE_0 = SPAWN_SWAP;

    /** True when an event group is on the player side (bit 7, the unit-list swap, is ignored). */
    public static boolean isPlayerGroup(int g) { return (g & 127) >= 3; }

    public static final int SPAWN_OK = 0, SPAWN_NOTHING = 1, SPAWN_CRASHES = 2, SPAWN_BROKEN = 3;

    /** Whether op 27 with code {@code a} works for {@code group}: one of the SPAWN_ constants above. */
    public static int spawnStatus(int a, int group) {
        int owner = (group & 127) < 3 ? 1 : 0;
        int side = (group & SPAWN_SWAP) != 0 ? 1 - owner : owner;
        if (a >= 90) return SPAWN_NOTHING;
        if ((a % 30) / 3 <= 3) return SPAWN_OK;
        for (int c : SPAWN_CRASH[side]) if (c == a) return SPAWN_CRASHES;
        return SPAWN_BROKEN;
    }

    public static String spawnLabel(int a, int group) {
        int owner = (group & 127) < 3 ? 1 : 0;
        int side = (group & SPAWN_SWAP) != 0 ? 1 - owner : owner;   // which unit list is used
        if (a >= 90) return "tidak men-spawn apa pun (A >= 90 tidak dipakai game)";
        int n2 = a % 3, n3 = (a % 30) / 3, n4 = a / 30;
        if (n3 > 3) {
            for (int c : SPAWN_CRASH[side]) if (c == a) return "MEMBUAT GAME CRASH untuk sisi ini - jangan dipakai";
            return "zona rusak: hasil spawn tidak terprediksi - jangan dipakai";
        }
        StringBuilder sb = new StringBuilder();
        for (int tier = 0; tier < 2; tier++) {
            if (n4 == 1 && tier == 1) continue;
            if (n4 == 2 && tier == 0) continue;
            int[] list = SPAWN_LIST[side][tier], off = SPAWN_OFF[side][tier];
            java.util.TreeSet<Integer> types = new java.util.TreeSet<Integer>();
            for (int i = off[n3]; i < off[n3 + 1]; i++) types.add(list[i]);
            if (sb.length() > 0) sb.append(" + ");
            sb.append(SPAWN_COUNT[tier][n2]).append("x {");
            boolean first = true;
            for (int t : types) { if (!first) sb.append(", "); sb.append(UNIT_NAME[t]); first = false; }
            sb.append("}");
        }
        return sb.toString();
    }

    /** Group numbers offered in the dialog. */
    public static int[] groupValues() {
        return new int[]{0, 1, 2, ENEMY_PLAYER_TYPE_0, ENEMY_PLAYER_TYPE_0 + 1, ENEMY_PLAYER_TYPE_0 + 2, 3, GROUP_PLAYER_RED};
    }

    /** Group choices for a given op / A: Op 33 with A = 0, 1 or >= 30 indexes 3-element arrays, so only 0..2 are safe. */
    public static int[] groupValues(int op, int a) {
        if ((op == 33 && op33UsesGroup(a)) || opUsesGroupIndex(op)) return new int[]{0, 1, 2};
        return groupValues();
    }

    /** Name of an event group: 0-2 = AI group of the enemy, 3 and up = player side (as op 27 uses it). */
    public static String groupLabel(int g) {
        if ((g & SPAWN_SWAP) != 0) {
            if ((g & 127) >= 3) return "pemain, unit MERAH (jenis musuh)" + (g == GROUP_PLAYER_RED ? "" : " grup " + (g & 127));
            return "musuh grup AI " + (g & 127) + ", unit PEMAIN (jenis biru/ungu)";
        }
        if (g <= 2) return "grup AI " + g + " (musuh)";
        return "pemain (grup 3 ke atas)";
    }
}
