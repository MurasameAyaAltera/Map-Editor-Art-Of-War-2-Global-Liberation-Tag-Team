package aowtool;

import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * One Art of War 2 - Global Confederation skirmish map ("mapN" resource / RMS slot record).
 *
 * File layout (all big-endian), verified against the game's loader (e.k()) and all 15 stock maps:
 *   u16  length of the rest of the file
 *   u8   base map selector (0xFF = none)
 *   u8   width, u8 height
 *   u8   tileset
 *   u16  number of terrain runs
 *   runs x { u8 count; u8 tile }      row-major fill, left to right then next row
 *   u16  number of objects
 *   objs x { u8 type; u8 x; u8 y }    decorations / obstacles
 *   fog  height x ceil(width/32) x 4 bytes  (visibility masks, kept as is)
 *   u8   number of buildings
 *   blds x { u8 kind; u8 x; u8 y; u8 group }   placed buildings (kind 0..7 = player, 8..14 = enemy).
 *        MOD: bit 7 of the group byte (0x80) flips the owner (kind 8..14 + flag = a player-owned "red" building, drawn
 *        purple in the mod). The stock loader ignores that bit's meaning (it would read group 128+), so the flag only
 *        works in a jar whose loader was patched by {@link ClassPatcher#patchOwnerFlag}; JarProject.write does it.
 *        kind >= 15 is a 1x1 wall (the loader e.a(int) stores it in the wall grid as 1001 + 100*side + 20*level):
 *        15..19 = player walls (level 0..4), 25..29 = enemy walls (20..24 / 30..34 are accepted as aliases)
 *   ...  rest: AI zones, attack waves, mission script, briefing text. Kept byte-for-byte except the parts the editor
 *        changes: rally points, routes and script (see MapScript) and the briefing text (see Briefing).
 */
public class AowMap {
    public int base = 0xFF;
    public int width, height, tileset;
    public int[] tiles;                       // width*height
    public final List<int[]> objects = new ArrayList<int[]>();   // {type,x,y}
    public byte[] fog = new byte[0];
    /** Placed buildings {kind, x, y, group}. */
    public final List<int[]> buildings = new ArrayList<int[]>();
    public byte[] rest = new byte[0];
    /** False when the building block could not be located (building features are then disabled). */
    public boolean structured = true;
    /** Cells whose walkable bit must be recomputed even if the tile id happens to match (regenerated terrain). */
    public boolean[] forced;
    private byte[] raw;                       // original bytes, returned untouched while the map is unmodified
    /** Terrain and objects as they were when the map was read; used to find which cells the user changed. */
    private int[] baseTiles;
    private List<int[]> baseObjects;
    private byte[] baseFog;

    public static AowMap parse(byte[] file) {
        int len = u16(file, 0);
        if (len + 2 != file.length) throw new IllegalArgumentException("bad length prefix");
        int p = 2;
        AowMap m = new AowMap();
        m.base = file[p++] & 255;
        m.width = file[p++] & 255;
        m.height = file[p++] & 255;
        m.tileset = file[p++] & 255;
        int nruns = u16(file, p); p += 2;
        m.tiles = new int[m.width * m.height];
        int pos = 0;
        for (int i = 0; i < nruns; i++) {
            int c = file[p] & 255, t = file[p + 1] & 255; p += 2;
            for (int k = 0; k < c && pos < m.tiles.length; k++) m.tiles[pos++] = t;
        }
        int nobj = u16(file, p); p += 2;
        for (int i = 0; i < nobj; i++) {
            m.objects.add(new int[]{file[p] & 255, file[p + 1] & 255, file[p + 2] & 255});
            p += 3;
        }
        int fogLen = m.height * ((m.width - 1) / 32 + 1) * 4;
        boolean ok = p + fogLen + 1 <= file.length;
        int q = p + fogLen;
        int nb = 0;
        if (ok) { nb = file[q] & 255; ok = q + 1 + nb * 4 <= file.length; }
        if (ok) {
            m.fog = new byte[fogLen];
            System.arraycopy(file, p, m.fog, 0, fogLen);
            q++;
            for (int i = 0; i < nb; i++) {
                m.buildings.add(new int[]{file[q] & 255, file[q + 1] & 255, file[q + 2] & 255, file[q + 3] & 255});
                q += 4;
            }
            m.rest = new byte[file.length - q];
            System.arraycopy(file, q, m.rest, 0, m.rest.length);
        } else {
            m.structured = false;
            m.fog = new byte[0];
            m.rest = new byte[file.length - p];
            System.arraycopy(file, p, m.rest, 0, m.rest.length);
        }
        m.raw = file.clone();
        m.baseTiles = m.tiles.clone();
        m.baseFog = m.fog.clone();
        m.baseObjects = new ArrayList<int[]>();
        for (int[] o : m.objects) m.baseObjects.add(o.clone());
        return m;
    }

    // ------------------------------------------------------------------ buildings

    /** Footprints {w,h} of building kinds 0..14 (from the game's d0 table gz[18]/gz[19]); walls are 1x1. */
    private static final int[][] FOOT = {{4, 4}, {3, 3}, {3, 3}, {4, 3}, {3, 3}, {2, 2}, {2, 2}, {2, 2},
            {3, 4}, {3, 3}, {3, 3}, {3, 3}, {3, 3}, {2, 2}, {2, 2}};
    public static final int KINDS = FOOT.length;          // 15 real buildings (kind 0..14)
    public static final int WALL_FIRST = 15, WALL_LAST = 34;
    /** Group-byte flag: owner of the building is the opposite of kind/8 (see class comment). */
    public static final int OWNER_FLIP = 0x80;
    /**
     * Palette / UI ids 100..114 = flipped-owner buildings (stored as kind id-100 with group | OWNER_FLIP):
     * 100..107 = player buildings 0..7 owned by the ENEMY (green), 108..114 = red-type 8..14 owned by the PLAYER (purple).
     * They never appear in a map's building list; {@link #displayKind} converts a stored building to this id.
     */
    public static final int VK_FIRST = 100, VK_LAST = 114, VK_SHIFT = 100;

    public static boolean isVirtual(int kind) { return kind >= VK_FIRST && kind <= VK_LAST; }
    /** Real kind byte of a UI kind (virtual 100..114 -> 0..14). */
    public static int realKind(int kind) { return isVirtual(kind) ? kind - VK_SHIFT : kind; }
    /** UI kind of a stored building {kind,x,y,group}: 100..114 when its owner is flipped (enemy 0..7 / player 8..14). */
    public static int displayKind(int[] b) {
        return (b[3] & OWNER_FLIP) != 0 && b[0] >= 0 && b[0] <= 14 ? b[0] + VK_SHIFT : b[0];
    }
    /** AI group (0..2) of a stored building, without the owner flag. */
    public static int groupOf(int[] b) { return b[3] & ~OWNER_FLIP & 255; }
    /** Owner of a stored building {kind,x,y,group}: 0 = player, 1 = enemy; the flag flips it (walls ignore the flag). */
    public static int ownerOf(int[] b) {
        int o = owner(b[0]);
        return isWall(b[0]) || (b[3] & OWNER_FLIP) == 0 ? o : 1 - o;
    }
    public static final int MAX_PER_OWNER = 50;           // the game's slot limit per side (real buildings only)

    /** Kinds offered in the palette: buildings 0..14, player 0..7 as enemy-owned (100..107, green), red-type 8..14 as player-owned (108..114, purple), player walls 15..19, enemy walls 25..29. */
    public static final int[] PALETTE = {0, 1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14,
            100, 101, 102, 103, 104, 105, 106, 107,
            108, 109, 110, 111, 112, 113, 114,
            15, 16, 17, 18, 19, 25, 26, 27, 28, 29};

    public static boolean isWall(int kind) { return kind >= WALL_FIRST && kind <= WALL_LAST; }

    /** True for any kind the game's loader understands (building or wall). */
    public static boolean validKind(int kind) { return (kind >= 0 && kind < KINDS) || isWall(kind) || isVirtual(kind); }

    public static int[] footprint(int kind) {
        kind = realKind(kind);
        return kind >= 0 && kind < FOOT.length ? new int[]{FOOT[kind][0], FOOT[kind][1]} : new int[]{1, 1};
    }

    /** 0 = player, 1 = enemy. */
    public static int owner(int kind) {
        if (isVirtual(kind)) return 1 - realKind(kind) / 8;   // flipped: 100..107 enemy-owned, 108..114 player-owned
        if (kind < KINDS) return kind / 8;
        return (kind - WALL_FIRST) / 10;
    }

    /** Hit points of building kinds 0..14, read from the game's resource "a" (offset 3091). */
    private static final int[] HP = {250, 120, 120, 150, 100, 250, 120, 160, 250, 120, 150, 120, 120, 180, 160};
    private static final String[] NAME_ID = {"Command Center", "Generator", "Infantry Center", "Vehicle Factory",
            "Tech Research", "Battle Bunker", "Spy Satellite", "Missile Turret", "Headquarters", "Power Plant", "Barracks",
            "Factory", "Laboratory", "Bunker", "Tower"};
    /** Russian in-game names; "" where the name was not confirmed. */
    private static final String[] NAME_RU = {"\u041a\u043e\u043c\u0430\u043d\u0434\u043d\u044b\u0439 \u0446\u0435\u043d\u0442\u0440",
            "\u0413\u0435\u043d\u0435\u0440\u0430\u0442\u043e\u0440",
            "\u041f\u0435\u0445\u043e\u0442\u043d\u044b\u0439 \u0446\u0435\u043d\u0442\u0440",
            "\u0417\u0430\u0432\u043e\u0434 \u0442\u0435\u0445\u043d\u0438\u043a\u0438",
            "\u0426\u0435\u043d\u0442\u0440 \u0442\u0435\u0445\u043d\u043e\u043b\u043e\u0433\u0438\u0439",
            "\u0411\u0443\u043d\u043a\u0435\u0440", "\u041b\u043e\u043a\u0430\u0442\u043e\u0440",
            "\u0420\u0430\u043a\u0435\u0442\u043d\u0430\u044f \u0443\u0441\u0442\u0430\u043d\u043e\u0432\u043a\u0430",
            "\u0428\u0442\u0430\u0431",
            "\u042d\u043b\u0435\u043a\u0442\u0440\u043e\u0441\u0442\u0430\u043d\u0446\u0438\u044f",
            "\u041a\u0430\u0437\u0430\u0440\u043c\u0430", "\u0417\u0430\u0432\u043e\u0434", "", "", ""};

    /** Indonesian name of a building kind; "Tembok" for walls. */
    public static String buildingName(int kind) {
        kind = realKind(kind);
        if (kind >= 0 && kind < NAME_ID.length) return NAME_ID[kind];
        return isWall(kind) ? "Wall" : "Tipe " + kind;
    }

    /** Russian in-game name, or "" when unknown / not a building. */
    public static String buildingNameRu(int kind) {
        kind = realKind(kind);
        return kind >= 0 && kind < NAME_RU.length ? NAME_RU[kind] : "";
    }

    /** Hit points of a building kind, or -1 for walls / unknown kinds. */
    public static int buildingHp(int kind) { kind = realKind(kind); return kind >= 0 && kind < HP.length ? HP[kind] : -1; }

    /** Short description of a kind, e.g. "Peluncur Rudal (tipe 7)" or "Tembok tipe 27". */
    public static String kindName(int kind) {
        int real = realKind(kind);
        if (isVirtual(kind)) return buildingName(real) + " (tipe " + real + (owner(kind) == 0 ? ", versi pemain)" : ", versi musuh)");
        if (isWall(kind)) return "Wall tipe " + kind;
        if (kind >= 0 && kind < NAME_ID.length) return NAME_ID[kind] + " (tipe " + kind + ")";
        return "Bangunan tipe " + kind;
    }

    /** One line of the type menu in the building editor, e.g. "Generator \u00b7 pemain \u00b7 3x3 \u00b7 HP 120". */
    public static String kindMenuLabel(int kind) {
        int[] f = footprint(kind);
        int hp = buildingHp(kind);
        String name = isWall(kind) ? "Wall" : buildingName(kind);
        return name + " \u00b7 " + (owner(kind) == 0 ? "pemain" : "musuh") + (isVirtual(kind) ? (owner(kind) == 0 ? " (versi pemain)" : " (versi musuh)") : "")
                + " \u00b7 " + f[0] + "x" + f[1] + (hp > 0 ? " \u00b7 HP " + hp : "");
    }

    /** Number of real buildings (not walls) of a side; walls do not use the game's 50 slots. */
    public int countOwner(int owner) {
        int n = 0;
        for (int[] b : buildings) if (!isWall(b[0]) && ownerOf(b) == owner) n++;
        return n;
    }

    public int countWalls() {
        int n = 0;
        for (int[] b : buildings) if (isWall(b[0])) n++;
        return n;
    }

    /** Index of the building whose footprint covers the cell, or -1 (the one drawn on top wins). */
    public int buildingAt(int x, int y) {
        int best = -1;
        for (int i = 0; i < buildings.size(); i++) {
            int[] b = buildings.get(i);
            int[] f = footprint(b[0]);
            if (x >= b[1] && x < b[1] + f[0] && y >= b[2] && y < b[2] + f[1]) {
                if (best < 0 || b[2] >= buildings.get(best)[2]) best = i;
            }
        }
        return best;
    }

    /**
     * Checks a building could stand at (x,y). {@code ignore} is an index to leave out of the overlap test
     * (the building being moved / retyped) or -1. Returns null when fine, otherwise a reason.
     */
    public String checkBuilding(int kind, int x, int y, int ignore) {
        if (!structured) return "Format bangunan peta ini tidak dikenali";
        if (!validKind(kind)) return "Tipe bangunan tidak valid (0-14 bangunan, 15-29 tembok)";
        int[] f = footprint(kind);
        if (x < 0 || y < 0 || x + f[0] > width || y + f[1] > height) return "Bangunan keluar dari peta";
        for (int i = 0; i < buildings.size(); i++) {
            if (i == ignore) continue;
            int[] b = buildings.get(i);
            int[] g = footprint(b[0]);
            if (x < b[1] + g[0] && b[1] < x + f[0] && y < b[2] + g[1] && b[2] < y + f[1])
                return "Menimpa bangunan lain";
        }
        if (!isWall(kind)) {
            int own = owner(kind);
            int n = 0;
            for (int i = 0; i < buildings.size(); i++) {
                int[] o = buildings.get(i);
                if (i != ignore && !isWall(o[0]) && ownerOf(o) == own) n++;
            }
            if (n >= MAX_PER_OWNER) return "Batas " + MAX_PER_OWNER + " bangunan per pihak tercapai";
        }
        if (buildings.size() - (ignore >= 0 ? 1 : 0) >= 255) return "Terlalu banyak bangunan";
        return null;
    }

    /** Adds a building (after checkBuilding); returns its index or -1 with the reason in err[0]. */
    public int addBuilding(int kind, int x, int y, int group, String[] err) {
        String e = checkBuilding(kind, x, y, -1);
        if (e != null) { if (err != null) err[0] = e; return -1; }
        // a UI kind 108..114 is stored as kind 8..14 with the owner-flip flag in the group byte
        int g = group & ~OWNER_FLIP & 255;
        if (isVirtual(kind)) { buildings.add(new int[]{realKind(kind), x, y, g | OWNER_FLIP}); }
        else buildings.add(new int[]{kind, x, y, g});
        return buildings.size() - 1;
    }

    /** Wall zones {group, x, y, w, h} stored after the building list (read only), see {@link MapScript#wallRects}. */
    public List<int[]> wallZones() {
        return MapScript.wallRects(rest);
    }

    /** Removes the single cell (cx,cy) from wall zone z {group,x,y,w,h}; the rest of the zone is kept as up to 3 smaller rectangles. */
    public boolean removeWallCell(int[] z, int cx, int cy) {
        if (!structured) return false;
        int x = z[1], y = z[2], w = z[3], h = z[4];
        if (cx < x || cx >= x + w || cy < y || cy >= y + h) return false;
        List<int[]> repl = new ArrayList<int[]>();
        if (cy > y) repl.add(new int[]{x, y, w, cy - y});                       // rows above
        if (cy < y + h - 1) repl.add(new int[]{x, cy + 1, w, y + h - cy - 1});  // rows below
        if (cx > x) repl.add(new int[]{x, cy, cx - x, 1});                      // left of the cell
        if (cx < x + w - 1) repl.add(new int[]{cx + 1, cy, x + w - cx - 1, 1}); // right of the cell
        byte[] n = MapScript.withReplacedWallRect(rest, z, repl);
        if (n == rest) return false;
        rest = n;
        return true;
    }

    // ------------------------------------------------------------------ attack paths + script (editable)

    public static final int MAX_PATH_POINTS = MapScript.MAX_PATH_POINTS, MAX_EVENTS = MapScript.MAX_EVENTS;

    /** True when the attack paths and script of this map can be edited. */
    public boolean scriptEditable() { return structured && MapScript.editable(rest); }

    // ------------------------------------------------------------------ AI zones (editable)

    public static final int MAX_ZONES_PER_LIST = MapScript.MAX_ZONES_PER_LIST;

    /** AI zones {set 0..1, group 0..2, x, y, w, h} in file order (a fresh list); empty when this map's data is not recognised. */
    public List<int[]> aiZones() {
        return scriptEditable() ? MapScript.zones(rest) : new ArrayList<int[]>();
    }

    /**
     * Replaces all AI zones. Every zone must lie inside the map, be at least 1x1, and a (set, group) list holds at most
     * {@link #MAX_ZONES_PER_LIST}; the finished map must still fit the game's {@link #MAX_FILE_BYTES}.
     * Returns null when done, otherwise the reason it was refused (the map is then unchanged).
     */
    public String setAiZones(List<int[]> zones) {
        if (!scriptEditable()) return "Data zona AI peta ini tidak dikenali";
        int[][] count = new int[2][3];
        for (int[] z : zones) {
            if (z.length != 6) return "Zona tidak valid";
            if (z[0] < 0 || z[0] > 1) return "Set zona harus 0 atau 1";
            if (z[1] < 0 || z[1] > 2) return "Grup AI harus 0-2";
            if (z[4] < 1 || z[5] < 1) return "Lebar dan tinggi zona minimal 1";
            if (z[2] < 0 || z[3] < 0 || z[2] + z[4] > width || z[3] + z[5] > height) return "Zona keluar dari peta (" + width + "x" + height + ")";
            if (++count[z[0]][z[1]] > MAX_ZONES_PER_LIST)
                return "Maksimal " + MAX_ZONES_PER_LIST + " zona per set dan grup (batas game)";
        }
        byte[] old = rest;
        byte[] n = MapScript.withZones(rest, zones);
        if (n == old) return "Zona tidak bisa disimpan";
        rest = n;
        try {
            int size = toBytes().length;
            if (size > MAX_FILE_BYTES) {
                rest = old;
                return "Ukuran map jadi " + size + " byte, melewati batas game " + MAX_FILE_BYTES + " byte";
            }
        } catch (RuntimeException e) {
            rest = old;
            return "Zona tidak bisa disimpan";
        }
        return null;
    }

    /** Attack path waypoints {x,y} of AI group 0..2 (a fresh list; edit it and pass it to setAttackPath). */
    public List<int[]> attackPath(int group) {
        return MapScript.attackPaths(rest).get(Math.max(0, Math.min(2, group)));
    }

    /** Replaces the attack path of a group. Returns null when done, otherwise the reason it was refused. */
    public String setAttackPath(int group, List<int[]> pts) {
        if (!scriptEditable()) return "Data jalur serang peta ini tidak dikenali";
        if (group < 0 || group > 2) return "Grup harus 0-2";
        if (pts.size() > MAX_PATH_POINTS) return "Maksimal " + MAX_PATH_POINTS + " titik per grup";
        for (int[] q : pts) if (q[0] < 0 || q[1] < 0 || q[0] >= width || q[1] >= height) return "Titik di luar peta";
        List<List<int[]>> all = MapScript.attackPaths(rest);
        all.set(group, new ArrayList<int[]>(pts));
        rest = MapScript.withAttackPaths(rest, all);
        return null;
    }

    public static final int MAX_ROUTES = MapScript.MAX_ROUTES, MAX_ROUTE_BYTES = MapScript.MAX_ROUTE_BYTES;

    /** Attack-wave routes of AI group 0..2: a list of routes, each a list of waypoints {x,y} (fresh lists). */
    public List<List<int[]>> attackRoutes(int group) {
        return MapScript.attackRoutes(rest).get(Math.max(0, Math.min(2, group)));
    }

    /** Replaces all attack-wave routes of a group. Returns null when done, otherwise the reason it was refused. */
    public String setAttackRoutes(int group, List<List<int[]>> routes) {
        if (!scriptEditable()) return "Data route serang peta ini tidak dikenali";
        if (group < 0 || group > 2) return "Grup harus 0-2";
        if (routes.size() > MAX_ROUTES) return "Maksimal " + MAX_ROUTES + " route per grup";
        int bytes = 0;
        for (List<int[]> r : routes) {
            bytes += 2 * r.size();
            for (int[] q : r) if (q[0] < 0 || q[1] < 0 || q[0] >= width || q[1] >= height) return "Titik di luar peta";
        }
        if (bytes > MAX_ROUTE_BYTES) return "Data route grup melebihi " + MAX_ROUTE_BYTES + " byte (maks " + (MAX_ROUTE_BYTES / 2) + " titik per grup)";
        List<List<List<int[]>>> all = MapScript.attackRoutes(rest);
        List<List<int[]>> copy = new ArrayList<List<int[]>>();
        for (List<int[]> r : routes) copy.add(new ArrayList<int[]>(r));
        all.set(group, copy);
        rest = MapScript.withAttackRoutes(rest, all);
        return null;
    }

    /** Script events {op,x,y,a,b,group} in execution order (a fresh list). */
    public List<int[]> script() { return MapScript.events(rest); }

    /** Replaces the whole script. Returns null when done, otherwise the reason it was refused. */
    public String setScript(List<int[]> ev) {
        if (!scriptEditable()) return "Skrip peta ini tidak dikenali";
        if (ev.size() > MAX_EVENTS) return "Maksimal " + MAX_EVENTS + " event skrip";
        for (int[] e : ev) {
            if (e.length != 6) return "Event tidak valid";
            for (int v : e) if (v < 0 || v > 255) return "Nilai event harus 0-255";
        }
        rest = MapScript.withEvents(rest, ev);
        return null;
    }

    // ------------------------------------------------------------------ briefing text

    /** Size of the game's RecordStore buffer: a map file must not grow beyond this. */
    public static final int MAX_FILE_BYTES = 20000;

    /** Briefing strings (a fresh list), or null when this map's text cannot be read. */
    public List<String> briefing() { return structured ? Briefing.strings(rest) : null; }

    /** Replaces the briefing strings (same count). Returns null when done, otherwise the reason it was refused. */
    /** Replaces the message table (dialog lines and speakers); returns null or the reason for refusing. */
    public String setMessages(List<List<Briefing.Line>> msgs) {
        byte[] n = Briefing.withMessages(rest, msgs);
        if (!structured || n == null) return "Ditolak: maks 10 pesan / 20 baris, tiap pesan minimal 1 baris, tanpa karakter |";
        int size = toBytes().length + n.length - rest.length;
        if (size > MAX_FILE_BYTES && n.length > rest.length) return "Ukuran map " + size + " byte, melewati batas game";
        rest = n;
        return null;
    }

    public String setBriefing(List<String> s) {
        List<String> old = briefing();
        if (old == null) return "Teks briefing peta ini tidak dikenali";
        if (s.size() != old.size()) return "Jumlah string harus " + old.size();
        for (int i = 0; i < s.size(); i++)
            if (!s.get(i).equals(old.get(i)) && s.get(i).indexOf('|') >= 0)
                return "String " + i + ": karakter | tidak boleh dipakai (pemisah antar string)";
        if (s.equals(old)) return null;
        byte[] n = Briefing.withStrings(rest, s);
        if (n == rest) return "Teks terlalu panjang";
        int grow = n.length - rest.length;
        if (grow > 0) {
            int size = toBytes().length + grow;
            if (size > MAX_FILE_BYTES)
                return "Ukuran map jadi " + size + " byte, melewati batas game " + MAX_FILE_BYTES
                        + " byte. Pendekkan teks " + (size - MAX_FILE_BYTES) + " byte.";
        }
        rest = n;
        return null;
    }

    /**
     * Result of reading this map and writing it again: 0 = exactly the same bytes, 1 = different bytes but the same
     * content (the game reads both the same; e.g. an unusual run split in the original), 2 = content differs,
     * 3 = a map made in this session (copy of another map, Random): there is no original file to compare with, so
     * it only checks that writing the map and reading it back keeps the same content.
     */
    public int roundTrip() {
        if (raw == null) {
            try {
                return sameContent(parse(encode())) ? 3 : 2;
            } catch (RuntimeException e) {
                return 2;
            }
        }
        try {
            byte[] o = parse(raw).encode();
            if (java.util.Arrays.equals(o, raw)) return 0;
            return parse(raw).sameContent(parse(o)) ? 1 : 2;
        } catch (RuntimeException e) {
            return 2;
        }
    }

    /** False for a map made in this session (copy, Random): there is no original file behind it. */
    public boolean hasOriginal() { return raw != null; }

    /** True when any terrain tile differs from the map as it was read. */
    public boolean terrainEdited() { return baseTiles != null && !java.util.Arrays.equals(baseTiles, tiles); }

    /** Script-driven unit spawns (read only); empty if the script could not be read. */
    public List<int[]> spawns() {
        return MapScript.spawns(rest);
    }

    private static boolean sameObjects(List<int[]> a, List<int[]> b) {
        if (a.size() != b.size()) return false;
        List<String> x = new ArrayList<String>(), y = new ArrayList<String>();
        for (int[] o : a) x.add(o[0] + "," + o[1] + "," + o[2]);
        for (int[] o : b) y.add(o[0] + "," + o[1] + "," + o[2]);
        Collections.sort(x); Collections.sort(y);
        return x.equals(y);
    }

    private static boolean sameBuildings(List<int[]> a, List<int[]> b) {
        if (a.size() != b.size()) return false;
        for (int i = 0; i < a.size(); i++) if (!java.util.Arrays.equals(a.get(i), b.get(i))) return false;
        return true;
    }

    /** True when nothing differs from the bytes this map was parsed from. */
    public boolean isUnmodified() {
        if (raw == null) return false;
        return sameContent(parse(raw));
    }

    private boolean sameContent(AowMap o) {
        return o.base == base && o.width == width && o.height == height && o.tileset == tileset
                && java.util.Arrays.equals(o.tiles, tiles) && java.util.Arrays.equals(o.rest, rest)
                && java.util.Arrays.equals(o.fog, fog) && sameBuildings(o.buildings, buildings)
                && sameObjects(o.objects, objects);
    }

    // ------------------------------------------------------------------ passability

    private int bitAt(byte[] f, int x, int y) {
        int per = (width - 1) / 32 + 1;
        int word = (y * per + x / 32) * 4;
        int v = ((f[word] & 255) << 24) | ((f[word + 1] & 255) << 16) | ((f[word + 2] & 255) << 8) | (f[word + 3] & 255);
        return (v >>> (31 - (x % 32))) & 1;
    }

    /** Bit 1 = blocked for ground units (see {@link Passability}). */
    public boolean isBlocked(int x, int y) {
        if (fog.length == 0 || x < 0 || y < 0 || x >= width || y >= height) return false;
        return bitAt(fog, x, y) != 0;
    }

    public void setBlocked(int x, int y, boolean b) {
        if (fog.length == 0 || x < 0 || y < 0 || x >= width || y >= height) return;
        int per = (width - 1) / 32 + 1;
        int word = (y * per + x / 32) * 4;
        int bit = 31 - (x % 32);
        int v = ((fog[word] & 255) << 24) | ((fog[word + 1] & 255) << 16) | ((fog[word + 2] & 255) << 8) | (fog[word + 3] & 255);
        v = b ? (v | (1 << bit)) : (v & ~(1 << bit));
        fog[word] = (byte) (v >>> 24); fog[word + 1] = (byte) (v >>> 16); fog[word + 2] = (byte) (v >>> 8); fog[word + 3] = (byte) v;
    }

    private boolean[] cover(List<int[]> objs, Passability p) {
        boolean[] c = new boolean[width * height];
        for (int[] o : objs) {
            int[] f = p.footprint(tileset, o[0]);
            for (int yy = o[2]; yy < o[2] + f[1] && yy < height; yy++)
                for (int xx = o[1]; xx < o[1] + f[0] && xx < width; xx++)
                    if (xx >= 0 && yy >= 0) c[yy * width + xx] = true;
        }
        return c;
    }

    /**
     * Brings the walkability bits in line with what the user changed: for every cell whose tile changed, or whose
     * object coverage changed, since the map was read, bit = water/cliff tile OR under an object footprint.
     * Cells the user did not touch keep their original bits (the stock maps have hand-tuned blocks).
     *
     * @return number of cells whose bit was changed
     */
    public int syncPassability(Passability p) {
        if (!structured || fog.length == 0 || baseTiles == null || p == null) return 0;
        boolean[] was = cover(baseObjects, p), now = cover(objects, p);
        int changed = 0;
        for (int i = 0; i < tiles.length; i++) {
            int x = i % width, y = i / width;
            boolean untouched = tiles[i] == baseTiles[i] && was[i] == now[i] && (forced == null || !forced[i]);
            // untouched cells go back to their original (possibly hand-tuned) bit, so reverting an edit is exact
            boolean want = untouched ? bitAt(baseFog, x, y) != 0 : (now[i] || p.tileBlocked(tileset, tiles[i]));
            if (isBlocked(x, y) != want) { setBlocked(x, y, want); changed++; }
        }
        return changed;
    }

    public byte[] toBytes() {
        if (isUnmodified()) return raw.clone();
        return encode();
    }

    private byte[] encode() {
        ByteArrayOutputStream body = new ByteArrayOutputStream();
        body.write(base); body.write(width); body.write(height); body.write(tileset);
        ByteArrayOutputStream runs = new ByteArrayOutputStream();
        int nruns = 0;
        int used = tiles.length;
        while (used > 0 && tiles[used - 1] == 0) used--;   // uncovered cells default to tile 0 in the loader
        for (int i = 0; i < used; ) {
            int t = tiles[i], c = 1;
            while (i + c < used && tiles[i + c] == t && c < 255) c++;
            runs.write(c); runs.write(t);
            nruns++; i += c;
        }
        if (nruns > 0xFFFF) throw new IllegalStateException("too many runs");
        body.write(nruns >> 8); body.write(nruns);
        byte[] r = runs.toByteArray();
        body.write(r, 0, r.length);
        List<int[]> sorted = new ArrayList<int[]>(objects);
        Collections.sort(sorted, new Comparator<int[]>() {
            public int compare(int[] a, int[] b) { return a[2] != b[2] ? a[2] - b[2] : a[1] - b[1]; }
        });
        body.write(sorted.size() >> 8); body.write(sorted.size());
        for (int[] o : sorted) { body.write(o[0]); body.write(o[1]); body.write(o[2]); }
        if (structured) {
            body.write(fog, 0, fog.length);
            body.write(buildings.size());
            for (int[] bd : buildings) { body.write(bd[0]); body.write(bd[1]); body.write(bd[2]); body.write(bd[3]); }
        }
        body.write(rest, 0, rest.length);
        byte[] b = body.toByteArray();
        byte[] out = new byte[b.length + 2];
        out[0] = (byte) (b.length >> 8); out[1] = (byte) b.length;
        System.arraycopy(b, 0, out, 2, b.length);
        return out;
    }

    /** Smallest and largest side (in cells) accepted for a new map. */
    public static final int MIN_NEW_SIDE = 20, MAX_NEW_SIDE = 120;

    /**
     * A new empty map of the given size, made from scratch. Every cell is terrain tile 0 (the loader's own default for
     * cells a file does not cover) and walkable; there are no buildings, objects, AI zones, attack paths, routes,
     * rally points or script events. The briefing keeps the template's number of text lines, all empty, and the
     * tail after it is copied from the template, so the layout is the one the game reads. The template must be a
     * map whose data this editor can read ({@link #briefing()} not null).
     */
    public static AowMap blank(int width, int height, int tileset, AowMap template) {
        if (width < MIN_NEW_SIDE || height < MIN_NEW_SIDE || width > MAX_NEW_SIDE || height > MAX_NEW_SIDE)
            throw new IllegalArgumentException("Ukuran harus " + MIN_NEW_SIDE + "-" + MAX_NEW_SIDE + " sel");
        if (tileset < 0 || tileset > 255) throw new IllegalArgumentException("Tileset tidak valid");
        if (template == null || !template.structured || template.briefing() == null)
            throw new IllegalArgumentException("Tidak ada map contoh dengan format yang dikenali");
        int[] L = MapScript.layout(template.rest);
        if (L == null) throw new IllegalArgumentException("Format data map contoh tidak dikenali");
        // 28 zero bytes = six empty lists of AI zones and wall rects, three attack-wave tables {0,0,x}, three empty
        // rally-point lists, three empty route lists and an empty script (see MapScript.layout).
        byte[] tail = java.util.Arrays.copyOfRange(template.rest, L[3], template.rest.length);
        byte[] rest = new byte[28 + tail.length];
        System.arraycopy(tail, 0, rest, 28, tail.length);
        List<String> empty = new ArrayList<String>();
        for (int i = 0; i < template.briefing().size(); i++) empty.add("");
        byte[] r = Briefing.withStrings(rest, empty);
        if (!empty.equals(Briefing.strings(r))) throw new IllegalArgumentException("Teks briefing contoh tidak bisa dikosongkan");

        AowMap m = new AowMap();
        m.base = 0xFF;
        m.width = width;
        m.height = height;
        m.tileset = tileset;
        m.tiles = new int[width * height];
        m.fog = new byte[height * ((width - 1) / 32 + 1) * 4];   // all bits 0 = walkable
        m.rest = r;
        m.structured = true;
        return m;
    }

    public AowMap copy() {
        AowMap m = new AowMap();
        m.base = base; m.width = width; m.height = height; m.tileset = tileset;
        m.tiles = tiles.clone();
        for (int[] o : objects) m.objects.add(o.clone());
        m.fog = fog.clone();
        for (int[] b : buildings) m.buildings.add(b.clone());
        m.rest = rest.clone();
        m.structured = structured;
        m.forced = forced == null ? null : forced.clone();
        if (baseTiles != null) {
            m.baseTiles = baseTiles.clone();
            m.baseFog = baseFog.clone();
            m.baseObjects = new ArrayList<int[]>();
            for (int[] o : baseObjects) m.baseObjects.add(o.clone());
        }
        return m;
    }

    /**
     * Exact snapshot of this map, including the original bytes and the baseline used for change detection
     * (unlike {@link #copy()}, which makes a "new" map without an original). Pair with {@link #restoreFrom}.
     */
    public AowMap deepCopy() {
        AowMap m = copy();
        m.raw = raw == null ? null : raw.clone();
        return m;
    }

    /** Puts this map back to the state held by a snapshot made with {@link #deepCopy()} (in place, same object). */
    public void restoreFrom(AowMap s) {
        base = s.base; width = s.width; height = s.height; tileset = s.tileset;
        tiles = s.tiles.clone();
        objects.clear();
        for (int[] o : s.objects) objects.add(o.clone());
        fog = s.fog.clone();
        buildings.clear();
        for (int[] b : s.buildings) buildings.add(b.clone());
        rest = s.rest.clone();
        structured = s.structured;
        forced = s.forced == null ? null : s.forced.clone();
        raw = s.raw == null ? null : s.raw.clone();
        if (s.baseTiles != null) {
            baseTiles = s.baseTiles.clone();
            baseFog = s.baseFog.clone();
            baseObjects = new ArrayList<int[]>();
            for (int[] o : s.baseObjects) baseObjects.add(o.clone());
        } else {
            baseTiles = null; baseFog = null; baseObjects = null;
        }
    }

    public int get(int x, int y) { return tiles[y * width + x]; }
    public void set(int x, int y, int t) { tiles[y * width + x] = t & 255; }

    /** Removes objects at a cell; returns how many were removed. */
    public int removeObjectsAt(int x, int y) {
        int n = 0;
        for (int i = objects.size() - 1; i >= 0; i--) {
            int[] o = objects.get(i);
            if (o[1] == x && o[2] == y) { objects.remove(i); n++; }
        }
        return n;
    }

    public void addObject(int type, int x, int y) {
        if (x < 0 || y < 0 || x >= width || y >= height) return;
        objects.add(new int[]{type & 255, x, y});
    }

    static int u16(byte[] b, int o) { return ((b[o] & 255) << 8) | (b[o + 1] & 255); }
}
