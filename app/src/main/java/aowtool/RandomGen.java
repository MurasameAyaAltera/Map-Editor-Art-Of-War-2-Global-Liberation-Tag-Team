package aowtool;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;

/**
 * Random generator for the editable parts of a map: terrain, decoration objects, buildings and the AI rally points
 * (the editor's "jalur serang", the game's iJ lists).
 *
 * Rules every stage follows:
 *   - cells the mission needs (unit spawns, script positions, wall zones, buildings that stay) are kept free;
 *   - key points that could reach each other on foot before generating can still reach each other afterwards;
 *   - the map object is only changed when the whole generation succeeded.
 *
 * Pure Java (no Android classes) so it can be tested on the desktop, see tools/test/RandomGenTest.
 */
public final class RandomGen {

    /** What to generate and how. The same options + seed on the same map give the same result. */
    public static final class Options {
        public boolean terrain, objects, buildings, paths;
        public long seed;
        /**
         * true = plan the layout like a hand made map (river with fords, roads between the bases, forest clumps between
         * the lanes, rock ridges, rows of buildings); false = the old way, independent noise fields.
         */
        public boolean designed = true;
        /** Layout of the designed generator: {@link #RIVER} (river with fords), {@link #MOUNTAIN} (ridges and valleys) {@link #FOREST} (thick woods, coast and clearings) or {@link #DESERT} (brown sand, rock mesas, dead trees, a few oases). */
        public static final int RIVER = 0, MOUNTAIN = 1, FOREST = 2, DESERT = 3;
        public int layout = RIVER;
        /** Desert only: switch the map to tileset 1 (the only one with big brown soil). Needs terrain + objects with the old objects replaced (object ids differ per tileset); otherwise ignored. generate() writes the new tileset back to the map, so the caller must refresh anything that depends on it (the editor does, and keeps it in its undo steps). */
        public boolean switchTileset = false;
        /** Merge neighbouring look-alike fill tiles (same family, same passability) into runs, so the saved map is much smaller. Used when a map would not fit the game's 20000 byte buffer; the look of the ground barely changes. */
        public boolean compactTiles = false;
        /** Terrain: share of water and bare soil, in percent of the map. */
        public int water = 12, dirt = 15;
        /** Objects: share of the free ground covered by forest and rock, in percent. */
        public int forest = 55, rock = 10;
        /** Objects: true = remove the old ones first, false = only add. */
        public boolean replaceObjects = true;
        /** Buildings: 0 = player, 1 = enemy. */
        public int side = 1;
        public int buildingCount = 25;
        public boolean replaceBuildings = true;
        /**
         * Enemy buildings: also mix in player-type buildings owned by the enemy (UI ids 101, 102, 103, 105, 107: Generator, Infantry
         * Center, Vehicle Factory, Battle Bunker, Missile Turret). Infantry Center / Vehicle Factory only produce units for the enemy
         * AI in a jar that carries {@link ClassPatcher#patchEnemyProduction} (the editor adds it when the jar is saved).
         */
        public boolean enemyPlayerTypes = false;
        /** Buildings: {x, y, w, h} to build in, or null = around the existing base(s). */
        public int[] area;
        /** Rally points per AI group (1..4) and how far from the base (0 near, 1 middle, 2 forward). */
        public int pathPoints = 2, pathDistance = 1;
        /**
         * Buildings and rally points of the enemy must stay at least this many cells (straight line) away from the
         * player's buildings and unit spawns; 0 = no limit. When the map leaves too little room the generator lowers
         * it step by step, but never below min(safeGap, {@link #MIN_SAFE_GAP}). Buildings of the player side keep the
         * same distance from the enemy.
         */
        public int safeGap = 20;
        /** Result: the distance that was really kept (can be lower than safeGap), -1 when no limit was applied. */
        public int usedGap = -1;
    }

    /** The distance the generator never gives up (when the requested one is smaller, that one is used). */
    public static final int MIN_SAFE_GAP = 8;

    // ------------------------------------------------------------------ tileset tables

    private static final int WATER = 0, DARK = 1, LIGHT = 2, SOIL = 3;

    /** Tile ids of one tileset. Transition tables are indexed by the corner mask (TL=1, TR=2, BL=4, BR=8). */
    private static final class Theme {
        int[] light, dark, water, forestFill, rockFill;
        int[][] soil;              // one or two kinds of soil
        int[][][] soilEdge;        // light <-> soil[k], mask = corners that are soil
        int[][] darkEdge;          // light <-> dark, mask = corners that are dark grass
        int[][] coast;             // dark <-> water, mask = corners that are water
    }

    private static final Theme[] THEMES = {theme0(), theme1()};

    private static int[] range(int a, int b) {
        int[] r = new int[b - a + 1];
        for (int i = 0; i < r.length; i++) r[i] = a + i;
        return r;
    }

    /** Builds a 16 entry table from the 12 mixed masks in the order 1,2,3,4,5,7,8,10,11,12,13,14. */
    private static int[][] edges(int[]... t) {
        int[] masks = {1, 2, 3, 4, 5, 7, 8, 10, 11, 12, 13, 14};
        int[][] out = new int[16][];
        for (int i = 0; i < masks.length; i++) out[masks[i]] = t[i];
        return out;
    }

    private static int[] a(int... v) { return v; }

    private static Theme theme0() {
        Theme t = new Theme();
        t.light = range(0, 9); t.dark = range(10, 17); t.water = range(26, 33);
        t.soil = new int[][]{range(19, 25)};
        t.darkEdge = edges(a(67), a(68), a(60, 61, 62), a(70), a(54, 55, 56), a(63), a(69), a(52, 53), a(64),
                a(57, 58, 59), a(66), a(65));
        t.soilEdge = new int[][][]{edges(a(91), a(92), a(79, 80, 81), a(90), a(74, 75, 76), a(85), a(89), a(77, 78),
                a(86), a(82, 83, 84), a(87), a(88))};
        t.coast = edges(a(108), a(109), a(99, 100, 101), a(107), a(93, 94), a(104), a(106), a(95, 96), a(105),
                a(97, 98), a(103), a(102));
        t.forestFill = a(236, 237, 240);
        t.rockFill = a(242, 243, 244);
        return t;
    }

    private static Theme theme1() {
        Theme t = new Theme();
        t.light = range(0, 9); t.dark = range(10, 17); t.water = range(33, 35);
        t.soil = new int[][]{range(26, 32), range(18, 21)};
        t.darkEdge = edges(a(64), a(65), a(57, 58, 59), a(67), a(51, 52, 53), a(60), a(66), a(49, 50), a(61),
                a(54, 55, 56), a(63), a(62));
        t.soilEdge = new int[][][]{
                edges(a(89), a(90), a(77, 78, 79), a(88), a(71, 72, 73), a(83), a(87), a(74, 75, 76), a(84),
                        a(80, 81, 82), a(85), a(86)),
                edges(a(112), a(113), a(100, 101, 102), a(111), a(94, 95, 96), a(106), a(110), a(97, 98, 99), a(107),
                        a(103, 104, 105), a(108), a(109))};
        t.coast = edges(a(130), a(131), a(121, 122, 123), a(129), a(114, 115), a(126), a(128), a(116, 117), a(127),
                a(118, 119, 120), a(125), a(124));
        t.forestFill = a(238, 239, 240, 242);
        t.rockFill = a(232, 233, 234, 235);
        return t;
    }

    // object types (identical numbering in both tilesets)
    private static final int[] TREE3 = {61, 62};
    private static final int[] TREE2 = {50, 51, 52, 53, 54, 55, 56, 57, 63, 64, 65, 66};
    private static final int[] TREE1 = {67, 68, 69, 70, 71, 72, 73, 74, 77, 78, 79, 81, 82, 83, 84, 85};
    private static final int[] ROCKS = {22, 37, 36, 18, 19, 20, 21, 34, 35, 15, 16, 17, 23, 24, 25, 1, 12, 13, 2, 29, 32};

    /** Dead trees (1 x 1): object types 87..94 in tileset 1, 88..95 in tileset 0. */
    private static final int DEAD_COUNT = 8;
    private int deadTree() { return (m.tileset == 0 ? 88 : 87) + rnd.nextInt(DEAD_COUNT); }

    // ------------------------------------------------------------------ working state

    private final AowMap m;
    private final Passability pass;
    private final Options o;
    private final Random rnd;
    private final int w, h;
    private final Theme theme;
    private final List<String> report = new ArrayList<String>();
    /** Unit spawn cells and other script positions {x, y}. */
    private final List<int[]> scriptCells = new ArrayList<int[]>();
    /** Key points whose connections must survive: {x, y, component before generating}. */
    private final List<int[]> keys = new ArrayList<int[]>();

    private RandomGen(AowMap work, Passability p, Options opt) {
        m = work; pass = p; o = opt;
        rnd = new Random(opt.seed);
        w = work.width; h = work.height;
        theme = work.tileset >= 0 && work.tileset < THEMES.length ? THEMES[work.tileset] : null;
    }

    /**
     * Applies the generator to {@code map}.
     *
     * @return a short report (Indonesian) of what was done
     * @throws IllegalStateException with a readable reason when nothing was changed
     */
    public static String generate(AowMap map, Passability p, Options opt) {
        if (p == null) throw new IllegalStateException("Data d0/ml dari JAR tidak tersedia");
        if (!map.structured || map.fog.length == 0) throw new IllegalStateException("Format peta ini tidak dikenali");
        if (!opt.terrain && !opt.objects && !opt.buildings && !opt.paths)
            throw new IllegalStateException("Pilih minimal satu yang mau diacak");
        AowMap work = map.copy();
        // desert and forest: only tileset 1 has the big brown (olive / orange) soil with its grass transitions
        if (opt.designed && (opt.layout == Options.DESERT || opt.layout == Options.FOREST) && opt.switchTileset && opt.terrain && opt.objects && opt.replaceObjects && work.tileset != 1 && THEMES.length > 1) work.tileset = 1;
        RandomGen g = new RandomGen(work, p, opt);
        if ((opt.terrain || opt.objects) && g.theme == null)
            throw new IllegalStateException("Tileset " + map.tileset + " belum didukung untuk terrain/objek");
        g.run();
        if (opt.compactTiles && opt.terrain) mergeVariants(work, p, COMPACT_PERCENT);
        System.arraycopy(work.tiles, 0, map.tiles, 0, map.tiles.length);
        map.tileset = work.tileset;
        map.objects.clear();
        map.objects.addAll(work.objects);
        map.buildings.clear();
        map.buildings.addAll(work.buildings);
        map.rest = work.rest;
        map.forced = work.forced;
        StringBuilder sb = new StringBuilder();
        for (String s : g.report) sb.append(sb.length() == 0 ? "" : "\n").append(s);
        return sb.toString();
    }

    /** Chance (percent) that a fill tile takes the tile before it when both are variants of the same kind of ground. */
    private static final int COMPACT_PERCENT = 85;

    /**
     * The terrain painter picks one of 8-10 look-alike variants for every single cell, so almost every cell becomes its
     * own run in the saved file (about 2 bytes per cell) and a big map no longer fits the game's 20000 byte buffer.
     * This lets a cell copy the tile before it (row by row) when both are variants of the same family (light grass,
     * dark grass, water, soil, forest or rock fill) and are equally passable. Transition tiles are never touched, and
     * which cells are blocked does not change. {@code percent} = how often a copy happens (deterministic per map).
     * Returns the number of cells changed.
     */
    public static int mergeVariants(AowMap map, Passability p, int percent) {
        if (map.tileset < 0 || map.tileset >= THEMES.length) return 0;
        Theme t = THEMES[map.tileset];
        List<int[]> fams = new ArrayList<int[]>();
        fams.add(t.light); fams.add(t.dark); fams.add(t.water); fams.add(t.forestFill); fams.add(t.rockFill);
        for (int[] s : t.soil) fams.add(s);
        int[] famOf = new int[256];
        Arrays.fill(famOf, -1);
        for (int f = 0; f < fams.size(); f++)
            for (int id : fams.get(f)) if (id >= 0 && id < 256) famOf[id] = f;
        boolean[] blocked = new boolean[256];
        for (int id = 0; id < 256; id++) blocked[id] = p.tileBlocked(map.tileset, id);
        int[] tl = map.tiles;
        int changed = 0;
        for (int i = 1; i < tl.length; i++) {
            int a = tl[i - 1], b = tl[i];
            if (a == b || a < 0 || b < 0 || a > 255 || b > 255) continue;
            if (famOf[a] < 0 || famOf[a] != famOf[b] || blocked[a] != blocked[b]) continue;
            int hv = i * 0x9E3779B1 + map.width * 31 + map.height;
            hv ^= hv >>> 15; hv *= 0x2C1B3C6D; hv ^= hv >>> 12;
            if ((hv & 0x7fffffff) % 100 < percent) { tl[i] = a; changed++; }
        }
        return changed;
    }

    private void run() {
        o.usedGap = -1;
        collectKeys();
        if (o.terrain) terrain();
        if (o.terrain || o.objects) objects();
        if (o.buildings) buildings();
        if (o.paths) { rallyPoints(); attackRoutes(); }
    }

    // ------------------------------------------------------------------ grids and helpers

    private boolean in(int x, int y) { return x >= 0 && y >= 0 && x < w && y < h; }

    /** Waypoints of the existing attack routes, or nothing when the routes are regenerated anyway. */
    private List<int[]> keptRoutePoints() {
        List<int[]> out = new ArrayList<int[]>();
        if (o.paths) return out;
        for (int g = 0; g < 3; g++) for (List<int[]> r : m.attackRoutes(g)) out.addAll(r);
        return out;
    }

    /** Cells ground units cannot enter, exactly as they will be saved (buildings not included). */
    private boolean[] blocked() {
        AowMap c = m.copy();
        c.syncPassability(pass);
        boolean[] b = new boolean[w * h];
        for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) b[y * w + x] = c.isBlocked(x, y);
        return b;
    }

    private void addBuildingCells(boolean[] grid) {
        for (int[] b : m.buildings) {
            int[] f = AowMap.footprint(b[0]);
            mark(grid, b[1], b[2], f[0], f[1], 0);
        }
    }

    private void mark(boolean[] grid, int x, int y, int rw, int rh, int margin) {
        for (int yy = y - margin; yy < y + rh + margin; yy++)
            for (int xx = x - margin; xx < x + rw + margin; xx++)
                if (in(xx, yy)) grid[yy * w + xx] = true;
    }

    private boolean[] dilate(boolean[] g, int r) {
        boolean[] out = new boolean[w * h];
        for (int i = 0; i < g.length; i++) if (g[i]) mark(out, i % w, i / w, 1, 1, r);
        return out;
    }

    private static final int[][] N4 = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    /** 4-connected components of the open cells (-1 = blocked). */
    private int[] components(boolean[] blk) {
        int[] c = new int[w * h];
        Arrays.fill(c, -1);
        int[] q = new int[w * h];
        int id = 0;
        for (int s = 0; s < c.length; s++) {
            if (blk[s] || c[s] >= 0) continue;
            int head = 0, tail = 0;
            q[tail++] = s; c[s] = id;
            while (head < tail) {
                int i = q[head++];
                for (int[] d : N4) {
                    int x = i % w + d[0], y = i / w + d[1];
                    if (!in(x, y)) continue;
                    int j = y * w + x;
                    if (!blk[j] && c[j] < 0) { c[j] = id; q[tail++] = j; }
                }
            }
            id++;
        }
        return c;
    }

    /** Walking distance from any source cell over open cells; -1 = unreachable. */
    private int[] distances(boolean[] blk, List<Integer> sources) {
        int[] dist = new int[w * h];
        Arrays.fill(dist, -1);
        int[] q = new int[w * h];
        int head = 0, tail = 0;
        for (int s : sources) if (!blk[s] && dist[s] < 0) { dist[s] = 0; q[tail++] = s; }
        while (head < tail) {
            int i = q[head++];
            for (int[] d : N4) {
                int x = i % w + d[0], y = i / w + d[1];
                if (!in(x, y)) continue;
                int j = y * w + x;
                if (!blk[j] && dist[j] < 0) { dist[j] = dist[i] + 1; q[tail++] = j; }
            }
        }
        return dist;
    }

    /** Nearest open cell within {@code r} of (x,y), or -1. */
    private int snap(boolean[] blk, int x, int y, int r) {
        int best = -1, bd = Integer.MAX_VALUE;
        for (int yy = y - r; yy <= y + r; yy++)
            for (int xx = x - r; xx <= x + r; xx++) {
                if (!in(xx, yy) || blk[yy * w + xx]) continue;
                int d = (xx - x) * (xx - x) + (yy - y) * (yy - y);
                if (d < bd) { bd = d; best = yy * w + xx; }
            }
        return best;
    }

    private void collectKeys() {
        for (int[] e : m.script()) {
            int op = e[0];
            if ((op == 27 || op == 24 || ((op == 35 || op == 36) && (e[1] != 0 || e[2] != 0))) && in(e[1], e[2]))
                scriptCells.add(new int[]{e[1], e[2]});
        }
        List<int[]> pts = new ArrayList<int[]>();
        for (int[] e : m.script()) if (e[0] == 27 && in(e[1], e[2])) pts.add(new int[]{e[1], e[2]});
        for (int[] b : m.buildings) {
            if (AowMap.isWall(b[0])) continue;
            int[] f = AowMap.footprint(b[0]);
            pts.add(new int[]{b[1] + f[0] / 2, b[2] + f[1]});
        }
        if (!o.paths) for (int g = 0; g < 3; g++) pts.addAll(m.attackPath(g));
        pts.addAll(keptRoutePoints());
        boolean[] blk = blocked();
        int[] comp = components(blk);
        for (int[] p : pts) {
            int c = snap(blk, p[0], p[1], 4);
            if (c >= 0) keys.add(new int[]{p[0], p[1], comp[c]});
        }
    }

    /** Takes the current state (buildings included) as the connections that must survive from now on. */
    private void rebaseKeys() {
        boolean[] blk = blocked();
        addBuildingCells(blk);
        int[] comp = components(blk);
        for (int i = keys.size() - 1; i >= 0; i--) {
            int c = snap(blk, keys.get(i)[0], keys.get(i)[1], 6);
            if (c < 0) keys.remove(i);
            else keys.get(i)[2] = comp[c];
        }
    }

    /** First pair of key points (indices) that were connected before but are not now, or null. */
    private int[] brokenLink(boolean[] blk) {
        int[] comp = components(blk);
        List<int[]> seen = new ArrayList<int[]>();      // {old component, new component, key index}
        for (int i = 0; i < keys.size(); i++) {
            int[] k = keys.get(i);
            int c = snap(blk, k[0], k[1], 6);
            int now = c < 0 ? -2 - i : comp[c];
            int[] first = null;
            for (int[] s : seen) if (s[0] == k[2]) { first = s; break; }
            if (first == null) seen.add(new int[]{k[2], now, i});
            else if (first[1] != now) return new int[]{first[2], i};
        }
        return null;
    }

    /** Cheapest 4-connected route between two cells; cost[i] < 0 = impassable. Null when there is none. */
    private List<Integer> route(int[] cost, int from, int to) {
        final int[] dist = new int[w * h];
        int[] prev = new int[w * h];
        Arrays.fill(dist, Integer.MAX_VALUE);
        Arrays.fill(prev, -1);
        PriorityQueue<int[]> q = new PriorityQueue<int[]>(64, new Comparator<int[]>() {
            public int compare(int[] p, int[] r) { return p[0] != r[0] ? (p[0] < r[0] ? -1 : 1) : p[1] - r[1]; }
        });
        dist[from] = 0;
        q.add(new int[]{0, from});
        while (!q.isEmpty()) {
            int[] t = q.poll();
            int i = t[1];
            if (t[0] > dist[i]) continue;
            if (i == to) break;
            for (int[] d : N4) {
                int x = i % w + d[0], y = i / w + d[1];
                if (!in(x, y)) continue;
                int j = y * w + x;
                if (cost[j] < 0) continue;
                int nd = dist[i] + cost[j];
                if (nd < dist[j]) { dist[j] = nd; prev[j] = i; q.add(new int[]{nd, j}); }
            }
        }
        if (dist[to] == Integer.MAX_VALUE) return null;
        List<Integer> path = new ArrayList<Integer>();
        for (int i = to; i >= 0; i = prev[i]) path.add(i);
        return path;
    }

    private int pick(int[] ids) { return ids[rnd.nextInt(ids.length)]; }

    /** Smooth random field in 0..1 on a gw x gh grid; {@code scale} is the feature size in cells. */
    private double[] noise(int gw, int gh, double scale) {
        double[] out = new double[gw * gh];
        double amp = 1;
        for (int oct = 0; oct < 3; oct++) {
            double s = Math.max(1.5, scale / (1 << oct));
            int lw = (int) (gw / s) + 3, lh = (int) (gh / s) + 3;
            double[] lat = new double[lw * lh];
            for (int i = 0; i < lat.length; i++) lat[i] = rnd.nextDouble();
            double ox = rnd.nextDouble(), oy = rnd.nextDouble();
            for (int y = 0; y < gh; y++) {
                for (int x = 0; x < gw; x++) {
                    double fx = x / s + ox, fy = y / s + oy;
                    int ix = (int) fx, iy = (int) fy;
                    double tx = fx - ix, ty = fy - iy;
                    tx = tx * tx * (3 - 2 * tx);
                    ty = ty * ty * (3 - 2 * ty);
                    double top = lat[iy * lw + ix] * (1 - tx) + lat[iy * lw + ix + 1] * tx;
                    double bot = lat[(iy + 1) * lw + ix] * (1 - tx) + lat[(iy + 1) * lw + ix + 1] * tx;
                    out[y * gw + x] += amp * (top * (1 - ty) + bot * ty);
                }
            }
            amp *= 0.45;
        }
        return out;
    }

    /** Value above which {@code percent} % of the selected entries lie. */
    private static double threshold(double[] v, boolean[] select, int percent) {
        double[] s = new double[v.length];
        int n = 0;
        for (int i = 0; i < v.length; i++) if (select == null || select[i]) s[n++] = v[i];
        int take = n * Math.max(0, Math.min(100, percent)) / 100;
        if (take <= 0) return Double.MAX_VALUE;
        Arrays.sort(s, 0, n);
        return s[n - take] - 1e-12;
    }

    // ------------------------------------------------------------------ terrain

    private void terrain() {
        if (o.designed) { terrainDesigned(); return; }
        int vw = w + 1, vh = h + 1;
        int[] lv = new int[vw * vh];
        double[] nd = noise(vw, vh, 7), ns = noise(vw, vh, 8), nw = noise(vw, vh, 13);
        double td = threshold(nd, null, 35), ts = threshold(ns, null, o.dirt), tw = threshold(nw, null, o.water);
        for (int i = 0; i < lv.length; i++) {
            lv[i] = LIGHT;
            if (nd[i] > td) lv[i] = DARK;
            else if (ns[i] > ts) lv[i] = SOIL;
            if (nw[i] > tw) lv[i] = WATER;
        }

        boolean[] flat = new boolean[w * h];       // plain land: buildings, spawns, wall zones
        boolean[] dry = new boolean[w * h];        // no water: AI base zones, chosen building area
        for (int[] b : m.buildings) {
            int[] f = AowMap.footprint(b[0]);
            mark(flat, b[1], b[2], f[0], f[1], 2);
        }
        for (int[] z : m.wallZones()) mark(flat, z[1], z[2], z[3], z[4], 1);
        for (int[] c : scriptCells) mark(flat, c[0], c[1], 1, 1, 3);
        for (int g = 0; g < 3; g++) for (int[] p : m.attackPath(g)) mark(flat, p[0], p[1], 1, 1, 1);
        for (int[] p : keptRoutePoints()) mark(flat, p[0], p[1], 1, 1, 1);
        for (int[] z : MapScript.baseZones(m.rest)) mark(dry, z[1], z[2], z[3], z[4], 0);
        if (o.buildings && o.area != null) mark(dry, o.area[0], o.area[1], o.area[2], o.area[3], 1);

        for (int i = 0; i < w * h; i++) {
            if (flat[i]) setCorners(lv, i, LIGHT, true);
        }
        boolean[] land = new boolean[w * h];
        for (int i = 0; i < w * h; i++) land[i] = flat[i] || dry[i];
        for (int i = 0; i < w * h; i++) if (land[i]) forceLand(lv, i);

        int carved = 0;
        smooth(lv, vw, vh);
        // water must not cut apart places that were connected before
        for (int round = 0; round < keys.size() + 1; round++) {
            boolean[] wet = new boolean[w * h];
            for (int i = 0; i < w * h; i++) wet[i] = hasWater(lv, i);
            int[] link = brokenLink(wet);
            if (link == null) break;
            int[] cost = new int[w * h];
            for (int i = 0; i < w * h; i++) cost[i] = wet[i] ? 12 : 2;
            int from = keyCell(keys.get(link[0])), to = keyCell(keys.get(link[1]));
            List<Integer> path = route(cost, from, to);
            if (path == null) break;
            boolean[] road = new boolean[w * h];
            for (int i : path) road[i] = true;
            road = dilate(road, 1);
            for (int i = 0; i < w * h; i++) if (road[i]) forceLand(lv, i);
            smooth(lv, vw, vh);
            carved++;
        }

        paintTiles(lv, vw, vh);
        m.forced = new boolean[w * h];
        Arrays.fill(m.forced, true);       // every cell is new, so its walkable bit must be recomputed
        int water = 0;
        for (int i = 0; i < w * h; i++) if (hasWater(lv, i)) water++;
        report.add("Terrain baru: air/pantai " + (100 * water / (w * h)) + "% sel"
                + (carved > 0 ? ", " + carved + " jalur darat dibuat agar area tetap tersambung" : ""));
    }

    private int keyCell(int[] k) { return Math.max(0, Math.min(h - 1, k[1])) * w + Math.max(0, Math.min(w - 1, k[0])); }

    private void setCorners(int[] lv, int cell, int level, boolean overwrite) {
        int x = cell % w, y = cell / w, vw = w + 1;
        int[] v = {y * vw + x, y * vw + x + 1, (y + 1) * vw + x, (y + 1) * vw + x + 1};
        for (int i : v) if (overwrite || lv[i] < level) lv[i] = level;
    }

    /** Raises the corners of a cell and of its neighbours to at least dark grass, so no coast can reach it. */
    private void forceLand(int[] lv, int cell) {
        for (int dy = -1; dy <= 1; dy++)
            for (int dx = -1; dx <= 1; dx++) {
                int x = cell % w + dx, y = cell / w + dy;
                if (in(x, y)) setCorners(lv, y * w + x, DARK, false);
            }
    }

    private boolean hasWater(int[] lv, int cell) {
        int x = cell % w, y = cell / w, vw = w + 1;
        return lv[y * vw + x] == WATER || lv[y * vw + x + 1] == WATER || lv[(y + 1) * vw + x] == WATER
                || lv[(y + 1) * vw + x + 1] == WATER;
    }

    /**
     * Makes the corner levels paintable: neighbours differ by at most one step (water - dark - light - soil) and no
     * cell has a diagonal pattern (the tilesets have no tile for it).
     */
    private void smooth(int[] lv, int vw, int vh) {
        boolean changed = true;
        while (changed) {
            changed = false;
            for (int y = 0; y < vh; y++) {
                for (int x = 0; x < vw; x++) {
                    int min = 3;
                    for (int yy = Math.max(0, y - 1); yy <= Math.min(vh - 1, y + 1); yy++)
                        for (int xx = Math.max(0, x - 1); xx <= Math.min(vw - 1, x + 1); xx++)
                            min = Math.min(min, lv[yy * vw + xx]);
                    if (lv[y * vw + x] > min + 1) { lv[y * vw + x] = min + 1; changed = true; }
                }
            }
            if (changed) continue;
            for (int y = 0; y < vh - 1; y++) {
                for (int x = 0; x < vw - 1; x++) {
                    int tl = y * vw + x, tr = tl + 1, bl = tl + vw, br = bl + 1;
                    if (lv[tl] != lv[br] || lv[tr] != lv[bl] || lv[tl] == lv[tr]) continue;
                    int lo = Math.min(lv[tl], lv[tr]);
                    int[] c = {tl, tr, bl, br};
                    if (lo == WATER) {
                        for (int i : c) lv[i] = DARK;      // fill the water diagonal with land
                    } else {
                        for (int i : c) lv[i] = lo;
                    }
                    changed = true;
                }
            }
        }
    }

    private void paintTiles(int[] lv, int vw, int vh) {
        // one soil kind per connected soil patch
        int[] kind = new int[vw * vh];
        Arrays.fill(kind, -1);
        int[] q = new int[vw * vh];
        for (int s = 0; s < lv.length; s++) {
            if (lv[s] != SOIL || kind[s] >= 0) continue;
            int k = desert() ? theme.soil.length - 1 : rnd.nextInt(theme.soil.length);
            int head = 0, tail = 0;
            q[tail++] = s; kind[s] = k;
            while (head < tail) {
                int i = q[head++];
                for (int dy = -1; dy <= 1; dy++)
                    for (int dx = -1; dx <= 1; dx++) {
                        int x = i % vw + dx, y = i / vw + dy;
                        if (x < 0 || y < 0 || x >= vw || y >= vh) continue;
                        int j = y * vw + x;
                        if (lv[j] == SOIL && kind[j] < 0) { kind[j] = k; q[tail++] = j; }
                    }
            }
        }
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                int tl = y * vw + x;
                int[] c = {tl, tl + 1, tl + vw, tl + vw + 1};
                int lo = 3, hi = 0, soil = 0;
                for (int i : c) {
                    lo = Math.min(lo, lv[i]);
                    hi = Math.max(hi, lv[i]);
                    if (lv[i] == SOIL) soil = kind[i];
                }
                int id;
                if (lo == hi) {
                    id = pick(lo == WATER ? theme.water : lo == DARK ? theme.dark : lo == LIGHT ? theme.light : theme.soil[soil]);
                } else {
                    // mask = corners of the "other" terrain of the pair
                    int other = lo == WATER ? WATER : lo == DARK ? DARK : SOIL;
                    int mask = 0;
                    for (int i = 0; i < 4; i++) if (lv[c[i]] == other) mask |= 1 << i;
                    int[][] table = lo == WATER ? theme.coast : lo == DARK ? theme.darkEdge : theme.soilEdge[soil];
                    id = pick(table[mask]);
                }
                m.set(x, y, id);
            }
        }
    }

    // ------------------------------------------------------------------ objects

    private static boolean has(int[] a, int v) {
        for (int x : a) if (x == v) return true;
        return false;
    }

    private void objects() {
        int removed = 0;
        if (o.objects && o.replaceObjects) {
            removed = m.objects.size();
            boolean[] hidden = new boolean[w * h];
            for (int[] ob : m.objects) {
                int[] f = pass.footprint(m.tileset, ob[0]);
                mark(hidden, ob[1], ob[2], f[0], f[1], 0);
            }
            boolean[] was = blocked();
            m.objects.clear();
            if (!o.terrain) clearFillTiles(hidden, was);
        } else if (o.terrain) {
            // new terrain, old objects kept: drop those that would now stand in water or on a needed cell
            boolean[] bad = new boolean[w * h];
            for (int i = 0; i < w * h; i++) bad[i] = has(theme.water, m.tiles[i]) || isCoast(m.tiles[i]);
            for (int[] c : scriptCells) mark(bad, c[0], c[1], 1, 1, 1);
            addBuildingCells(bad);
            for (int[] z : m.wallZones()) mark(bad, z[1], z[2], z[3], z[4], 0);
            for (int i = m.objects.size() - 1; i >= 0; i--) {
                int[] ob = m.objects.get(i);
                if (overlaps(bad, ob)) { m.objects.remove(i); removed++; }
            }
        }
        if (!o.objects) {
            reconnectByRemovingObjects(0, null);
            if (removed > 0) report.add(removed + " objek lama yang jatuh di air / titik penting dihapus");
            return;
        }

        boolean[] keep = new boolean[w * h];      // never place anything here
        for (int[] b : m.buildings) {
            int[] f = AowMap.footprint(b[0]);
            mark(keep, b[1], b[2], f[0], f[1], 2);
        }
        for (int[] z : m.wallZones()) mark(keep, z[1], z[2], z[3], z[4], 1);
        for (int[] c : scriptCells) mark(keep, c[0], c[1], 1, 1, 3);
        for (int g = 0; g < 3; g++) for (int[] p : m.attackPath(g)) mark(keep, p[0], p[1], 1, 1, 2);
        for (int[] p : keptRoutePoints()) mark(keep, p[0], p[1], 1, 1, 2);
        boolean[] base = new boolean[w * h];
        for (int[] z : MapScript.baseZones(m.rest)) mark(base, z[1], z[2], z[3], z[4], 0);
        if (o.buildings && o.area != null) mark(base, o.area[0], o.area[1], o.area[2], o.area[3], 0);

        boolean[] blk = blocked();
        boolean[] free = new boolean[w * h];
        double[] nf = null, nr = null;
        if (!o.designed) { nf = noise(w, h, 7); nr = noise(w, h, 9); }
        for (int i = 0; i < w * h; i++) {
            free[i] = !blk[i] && !keep[i];
            if (!o.designed && base[i]) { nf[i] -= 0.35; nr[i] -= 0.6; }      // keep room inside the bases
        }
        int firstNew = m.objects.size();
        boolean[] rock = new boolean[w * h], wood = new boolean[w * h];
        if (o.designed) {
            // the layout was planned already (terrain stage) or is planned now from the existing ground
            if (!planReady) planObjectsOnly(blk);
            for (int i = 0; i < w * h; i++) {
                rock[i] = free[i] && planRock[i];
                wood[i] = free[i] && planForest[i] && !rock[i];
            }
        } else {
            double tr = threshold(nr, free, o.rock), tf = threshold(nf, free, o.forest);
            for (int i = 0; i < w * h; i++) {
                if (!free[i]) continue;
                if (nr[i] > tr) rock[i] = true;
                else if (nf[i] > tf) wood[i] = true;
            }
        }
        boolean[] used = new boolean[w * h];
        boolean[] rockUsed = fill(rock, used, ROCKS);
        int[] trees = concat(TREE3, TREE2, TREE2, TREE1);
        boolean[] woodUsed;
        if (desert()) {
            woodUsed = new boolean[w * h];                     // dead trees stand alone: no forest ground, no thick clumps
            for (int i = 0; i < w * h; i++) {
                if (!wood[i] || used[i] || rnd.nextInt(100) >= DEAD_DENSITY) continue;
                m.addObject(deadTree(), i % w, i / w);
                used[i] = true;
            }
        } else woodUsed = fill(wood, used, trees);
        // a few lonely trees on the open ground
        if (o.forest > 0) {
            double[] nearWood = null, nearRoad = null;
            if (o.designed) { nearWood = distField(wood, 4); nearRoad = distField(planRoad, 3); }
            for (int i = 0; i < w * h; i++) {
                if (!free[i] || used[i] || base[i]) continue;
                if (o.designed) {
                    if (nearRoad[i] < 2.5) continue;                  // lanes stay clear
                    // lone trees gather at the forest edge (per mille)
                    int chance = (nearWood[i] <= 3 ? 40 : 6) * Math.max(5, o.forest) / (forestLayout() ? 90 : 30);   // forest layout: clumps, few loners
                    if (rnd.nextInt(1000) >= chance) continue;
                } else if (rnd.nextInt(100) >= 1 + o.forest / 20) continue;
                m.addObject(desert() ? deadTree() : pick(TREE1), i % w, i / w);
                used[i] = true;
            }
        }
        if (o.designed) {
            // open pockets that nobody can reach look like holes in the forest: plant them
            boolean[] more = fill(unreachablePockets(free, used), used, desert() ? ROCKS : trees);
            for (int i = 0; i < w * h; i++) if (more[i]) { if (desert()) rockUsed[i] = true; else woodUsed[i] = true; }
        }
        int[] under = m.tiles.clone();
        if (o.terrain || o.replaceObjects) {
            ground(rockUsed, theme.rockFill);
            if (!desert()) ground(woodUsed, theme.forestFill);
        }
        int opened = reconnectByRemovingObjects(o.terrain || o.replaceObjects ? 0 : firstNew, under);
        report.add("Objek: " + (removed > 0 ? removed + " dihapus, " : "") + (m.objects.size() - firstNew) + " ditaruh"
                + (opened > 0 ? " (" + opened + " dibuang lagi untuk membuka jalan)" : ""));
    }

    private boolean isCoast(int tile) {
        for (int[] t : theme.coast) if (t != null && has(t, tile)) return true;
        return false;
    }

    private boolean overlaps(boolean[] grid, int[] ob) {
        int[] f = pass.footprint(m.tileset, ob[0]);
        for (int y = ob[2]; y < ob[2] + f[1]; y++)
            for (int x = ob[1]; x < ob[1] + f[0]; x++)
                if (in(x, y) && grid[y * w + x]) return true;
        return false;
    }

    /**
     * Forest / rock ground tiles are blocked on their own; turn them back into land when their objects go. Plain
     * land that was {@code hidden} under an old object is repainted too, so hard edges there get transition tiles.
     */
    private void clearFillTiles(boolean[] hidden, boolean[] was) {
        // all fill-like ids of the tileset, including the ones the generator itself does not paint
        int from = m.tileset == 0 ? 235 : 228, to = m.tileset == 0 ? 244 : 243;
        // read the corner levels of the surrounding tiles so that coasts and grass edges join up
        int vw = w + 1;
        int[] lv = new int[vw * (h + 1)], kind = new int[vw * (h + 1)];
        Arrays.fill(lv, -1);
        for (int i = 0; i < w * h; i++) {
            int[] c = cornersOf(m.tiles[i]);
            if (c == null) continue;
            int tl = i / w * vw + i % w;
            int[] v = {tl, tl + 1, tl + vw, tl + vw + 1};
            for (int k = 0; k < 4; k++) {
                if (lv[v[k]] < 0 || c[k] < lv[v[k]]) lv[v[k]] = c[k];
                if (c[k] == SOIL) kind[v[k]] = c[4];
            }
        }
        for (int i = 0; i < w * h; i++) {
            if (m.tiles[i] < from || m.tiles[i] > to) {
                int[] own = cornersOf(m.tiles[i]);
                boolean plainLand = own != null && own[0] != WATER && own[0] == own[1] && own[0] == own[2]
                        && own[0] == own[3];
                // only cells that were already blocked may change (they could turn into coast)
                if (!hidden[i] || !was[i] || !plainLand) continue;
            }
            int tl = i / w * vw + i % w;
            int[] v = {tl, tl + 1, tl + vw, tl + vw + 1};
            int[] c = new int[4];
            int lo = SOIL, soil = 0;
            for (int k = 0; k < 4; k++) {
                c[k] = lv[v[k]] < 0 ? DARK : lv[v[k]];
                lo = Math.min(lo, c[k]);
                if (c[k] == SOIL) soil = kind[v[k]];
            }
            // the pair this cell shows: the lowest level and the one above it (soil only borders light grass)
            int other = lo == WATER ? WATER : lo == DARK ? DARK : SOIL;
            int mask = 0;
            for (int k = 0; k < 4; k++) if (c[k] == other) mask |= 1 << k;
            int[][] table = lo == WATER ? theme.coast : lo == DARK ? theme.darkEdge : theme.soilEdge[soil];
            int id;
            if (mask == 15) id = pick(other == WATER ? theme.water : other == DARK ? theme.dark : theme.soil[soil]);
            else if (table[mask] != null) id = pick(table[mask]);
            else id = pick(lo == LIGHT ? theme.light : theme.dark);      // no matching corner or a diagonal
            m.tiles[i] = id;
        }
    }

    /** Corner levels {TL, TR, BL, BR, soil kind} of a terrain tile, or null for tiles without a known pattern. */
    private int[] cornersOf(int tile) {
        if (has(theme.water, tile)) return new int[]{WATER, WATER, WATER, WATER, 0};
        if (has(theme.dark, tile)) return new int[]{DARK, DARK, DARK, DARK, 0};
        if (has(theme.light, tile)) return new int[]{LIGHT, LIGHT, LIGHT, LIGHT, 0};
        for (int k = 0; k < theme.soil.length; k++)
            if (has(theme.soil[k], tile)) return new int[]{SOIL, SOIL, SOIL, SOIL, k};
        for (int mask = 1; mask < 15; mask++) {
            if (theme.coast[mask] != null && has(theme.coast[mask], tile)) return corners(mask, WATER, DARK, 0);
            if (theme.darkEdge[mask] != null && has(theme.darkEdge[mask], tile)) return corners(mask, DARK, LIGHT, 0);
            for (int k = 0; k < theme.soil.length; k++)
                if (theme.soilEdge[k][mask] != null && has(theme.soilEdge[k][mask], tile))
                    return corners(mask, SOIL, LIGHT, k);
        }
        return null;
    }

    private static int[] corners(int mask, int inside, int outside, int soil) {
        int[] c = {outside, outside, outside, outside, soil};
        for (int k = 0; k < 4; k++) if ((mask & (1 << k)) != 0) c[k] = inside;
        return c;
    }

    private static int[] concat(int[]... parts) {
        int n = 0;
        for (int[] p : parts) n += p.length;
        int[] out = new int[n];
        int k = 0;
        for (int[] p : parts) { System.arraycopy(p, 0, out, k, p.length); k += p.length; }
        return out;
    }

    /** Covers the masked cells with non-overlapping objects, larger ones first; returns the covered cells. */
    private boolean[] fill(boolean[] mask, boolean[] used, int[] types) {
        boolean[] done = new boolean[w * h];
        for (int minArea = 6; minArea >= 1; minArea = minArea == 6 ? 4 : minArea == 4 ? 2 : minArea == 2 ? 1 : 0) {
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    if (!mask[y * w + x] || used[y * w + x]) continue;
                    List<Integer> fits = new ArrayList<Integer>();
                    for (int t : types) {
                        int[] f = pass.footprint(m.tileset, t);
                        if (f[0] * f[1] < minArea || x + f[0] > w || y + f[1] > h) continue;
                        boolean ok = true;
                        for (int yy = y; ok && yy < y + f[1]; yy++)
                            for (int xx = x; ok && xx < x + f[0]; xx++)
                                ok = mask[yy * w + xx] && !used[yy * w + xx];
                        if (ok) fits.add(t);
                    }
                    if (fits.isEmpty()) continue;
                    int t = fits.get(rnd.nextInt(fits.size()));
                    int[] f = pass.footprint(m.tileset, t);
                    m.addObject(t, x, y);
                    mark(used, x, y, f[0], f[1], 0);
                    mark(done, x, y, f[0], f[1], 0);
                }
            }
        }
        return done;
    }

    /** Paints forest / rock ground under cells that are surrounded by covered cells on all sides. */
    private void ground(boolean[] covered, int[] ids) {
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                boolean inner = true;
                for (int dy = -1; inner && dy <= 1; dy++)
                    for (int dx = -1; inner && dx <= 1; dx++)
                        inner = !in(x + dx, y + dy) || covered[(y + dy) * w + x + dx];
                if (inner) m.set(x, y, pick(ids));
            }
        }
    }

    /**
     * Removes objects (index {@code firstRemovable} and later) until every previous connection exists again.
     * {@code under} holds the tiles from before the forest / rock ground was painted.
     */
    private int reconnectByRemovingObjects(int firstRemovable, int[] under) {
        int opened = 0;
        for (int round = 0; round < keys.size() + 1; round++) {
            boolean[] blk = blocked();
            int[] link = brokenLink(blk);
            if (link == null) break;
            boolean[] removable = new boolean[w * h];
            for (int i = firstRemovable; i < m.objects.size(); i++) {
                int[] ob = m.objects.get(i);
                int[] f = pass.footprint(m.tileset, ob[0]);
                mark(removable, ob[1], ob[2], f[0], f[1], 0);
            }
            int[] cost = new int[w * h];
            for (int i = 0; i < w * h; i++) cost[i] = !blk[i] ? 1 : removable[i] ? 8 : -1;
            int from = snap(blk, keys.get(link[0])[0], keys.get(link[0])[1], 6);
            int to = snap(blk, keys.get(link[1])[0], keys.get(link[1])[1], 6);
            if (from < 0) from = keyCell(keys.get(link[0]));
            if (to < 0) to = keyCell(keys.get(link[1]));
            cost[from] = Math.max(cost[from], 1);
            cost[to] = Math.max(cost[to], 1);
            List<Integer> path = route(cost, from, to);
            if (path == null) break;
            boolean[] road = new boolean[w * h];
            for (int i : path) road[i] = true;
            road = dilate(road, 1);
            for (int i = m.objects.size() - 1; i >= firstRemovable; i--) {
                if (overlaps(road, m.objects.get(i))) { m.objects.remove(i); opened++; }
            }
            if (under != null)
                for (int i = 0; i < w * h; i++) if (road[i]) m.tiles[i] = under[i];
        }
        return opened;
    }

    // ------------------------------------------------------------------ buildings

    /** {kind, weight, max per base (0 = no limit)} */
    private static final int[][] ENEMY_MIX = {{8, 3, 1}, {9, 14, 0}, {10, 9, 4}, {11, 12, 6}, {12, 4, 1}, {13, 22, 0},
            {14, 26, 0}};
    private static final int[][] PLAYER_MIX = {{0, 3, 1}, {1, 30, 0}, {2, 10, 3}, {3, 10, 3}, {4, 4, 1}, {5, 22, 0},
            {6, 4, 1}, {7, 17, 0}};
    /** Extra enemy mix entries: player-type buildings owned by the enemy (virtual kinds 101..107, see AowMap.OWNER_FLIP). */
    private static final int[][] ENEMY_FLIPPED_MIX = {{101, 5, 0}, {102, 8, 3}, {103, 8, 3}, {105, 8, 0}, {107, 6, 0},
            {100, 2, 1}, {104, 3, 1}, {106, 3, 1}};
    private static final int[] ENEMY_MUST = {10, 11, 9, 8, 14, 13};
    private static final int[] PLAYER_MUST = {0, 1, 2, 3};

    // ------------------------------------------------------------------ power
    /** Power one Generator (kind 1) / Power Plant (kind 9) makes: the game's start value (8 after the research). */
    private static final int POWER_PER_PLANT = Power.PER_PLANT;
    /**
     * Power a building of kind 0..14 uses, from the game's resource table: Infantry Center / Barracks 2, Vehicle Factory /
     * Factory 3, Tech Research / Laboratory 2, Battle Bunker / Bunker 1, Spy Satellite / Tower 1, Missile Turret 2.
     * A building that does not fit into the power of its side shows the lightning icon and does not work.
     */
    private static final int[] POWER_USE = Power.USE;

    private static boolean isPlant(int kind) { kind = AowMap.realKind(kind); return kind == 1 || kind == 9; }

    private static int plantKind(int side) { return side == 1 ? 9 : 1; }

    private static int powerUse(int kind) { kind = AowMap.realKind(kind); return kind >= 0 && kind < POWER_USE.length ? POWER_USE[kind] : 0; }

    private static boolean inList(int[] list, int kind) {
        for (int k : list) if (k == kind) return true;
        return false;
    }

    /** {power made, power used} by every building of a side on the map (walls left out). */
    private int[] powerBalance(int side) {
        return Power.balance(m, side);
    }

    /**
     * Turns buildings of a planned list into Power Plants / Generators until the list makes at least as much power as it
     * uses (the stock maps are built the same way). Single essential buildings (one of each type in {@code must}) stay.
     */
    private void balancePower(List<Integer> kinds, int[] must) {
        while (true) {
            int plants = 0, use = 0;
            for (int k : kinds) { if (isPlant(k)) plants++; else use += powerUse(k); }
            if (plants * POWER_PER_PLANT >= use) return;
            List<Integer> pick = new ArrayList<Integer>();
            for (int i = 0; i < kinds.size(); i++) {
                int k = kinds.get(i);
                if (isPlant(k) || powerUse(k) == 0) continue;
                int same = 0;
                for (int q : kinds) if (q == k) same++;
                if (inList(must, k) && same < 2) continue;
                pick.add(i);
            }
            if (pick.isEmpty()) {               // only single essential buildings left: give up the one that uses most
                int best = -1;
                for (int i = 0; i < kinds.size(); i++) {
                    int k = kinds.get(i);
                    if (isPlant(k) || powerUse(k) == 0) continue;
                    if (best < 0 || powerUse(k) > powerUse(kinds.get(best))) best = i;
                }
                if (best < 0) return;
                pick.add(best);
            }
            kinds.set(pick.get(rnd.nextInt(pick.size())), plantKind(o.side));
        }
    }

    /** A base to fill: AI group, area {x, y, w, h}, number of buildings wanted. */
    private static final class Base {
        int group, count, share;
        int[] area;
        /** Enemy kinds planned for this base (player-type rules); null = use the normal composition. */
        List<Integer> planned;
    }

    private int[] clip(int x0, int y0, int x1, int y1) {
        x0 = Math.max(0, x0); y0 = Math.max(0, y0);
        x1 = Math.min(w, x1); y1 = Math.min(h, y1);
        return new int[]{x0, y0, Math.max(1, x1 - x0), Math.max(1, y1 - y0)};
    }

    /** Bounding box {x0, y0, x1, y1} of the buildings of a side (and group, -1 = any); null if none. */
    private int[] bounds(List<int[]> list, int side, int group) {
        int[] r = null;
        for (int[] b : list) {
            if (AowMap.isWall(b[0]) || AowMap.ownerOf(b) != side || (group >= 0 && AowMap.groupOf(b) != group)) continue;
            int[] f = AowMap.footprint(b[0]);
            if (r == null) r = new int[]{b[1], b[2], b[1] + f[0], b[2] + f[1]};
            r[0] = Math.min(r[0], b[1]); r[1] = Math.min(r[1], b[2]);
            r[2] = Math.max(r[2], b[1] + f[0]); r[3] = Math.max(r[3], b[2] + f[1]);
        }
        return r;
    }

    /** Cells where a side's opponent is: its buildings, else its scripted unit spawns. */
    private List<int[]> presence(List<int[]> list, int side) {
        List<int[]> out = new ArrayList<int[]>();
        for (int[] b : list) if (!AowMap.isWall(b[0]) && AowMap.ownerOf(b) == side) out.add(new int[]{b[1], b[2]});
        if (out.isEmpty())
            for (int[] e : m.script())
                if (e[0] == 27 && MapScript.isPlayerGroup(e[5]) == (side == 0) && in(e[1], e[2])) out.add(new int[]{e[1], e[2]});
        return out;
    }

    /** Every cell a side occupies: all cells of its buildings (walls left out) and its scripted unit spawns. */
    private List<int[]> presenceCells(int side) {
        List<int[]> out = new ArrayList<int[]>();
        for (int[] b : m.buildings) {
            if (AowMap.isWall(b[0]) || AowMap.ownerOf(b) != side) continue;
            int[] f = AowMap.footprint(b[0]);
            for (int y = b[2]; y < b[2] + f[1]; y++)
                for (int x = b[1]; x < b[1] + f[0]; x++) if (in(x, y)) out.add(new int[]{x, y});
        }
        for (int[] e : m.script())
            if (e[0] == 27 && MapScript.isPlayerGroup(e[5]) == (side == 0) && in(e[1], e[2])) out.add(new int[]{e[1], e[2]});
        return out;
    }

    /** Straight-line distance (cells) from every cell to the nearest of {@code cells}; null when there are none. */
    private double[] distanceField(List<int[]> cells) {
        if (cells.isEmpty()) return null;
        double[] f = new double[w * h];
        for (int i = 0; i < f.length; i++) {
            int x = i % w, y = i / w, best = Integer.MAX_VALUE;
            for (int[] c : cells) best = Math.min(best, (c[0] - x) * (c[0] - x) + (c[1] - y) * (c[1] - y));
            f[i] = Math.sqrt(best);
        }
        return f;
    }

    /** Distance a rectangle keeps from the field's cells (its closest cell); infinity without a field. */
    private double rectGap(double[] field, int x, int y, int rw, int rh) {
        if (field == null) return Double.MAX_VALUE;
        double best = Double.MAX_VALUE;
        for (int yy = y; yy < y + rh; yy++)
            for (int xx = x; xx < x + rw; xx++) if (in(xx, yy)) best = Math.min(best, field[yy * w + xx]);
        return best;
    }

    /** The gaps to try, from the requested one down to the floor, in steps of 4 (e.g. 20, 16, 12, 8). */
    private int[] gapSteps() {
        int want = Math.max(0, o.safeGap);
        int floor = Math.min(want, MIN_SAFE_GAP);
        List<Integer> l = new ArrayList<Integer>();
        for (int g = want; g > floor; g -= 4) l.add(g);
        l.add(floor);
        int[] out = new int[l.size()];
        for (int i = 0; i < out.length; i++) out[i] = l.get(i);
        return out;
    }

    private void noteGap(int gap) {
        if (gap > 0) o.usedGap = o.usedGap < 0 ? gap : Math.min(o.usedGap, gap);
    }

    private static int[] centre(List<int[]> pts, int dx, int dy) {
        if (pts.isEmpty()) return new int[]{dx, dy};
        long x = 0, y = 0;
        for (int[] p : pts) { x += p[0]; y += p[1]; }
        return new int[]{(int) (x / pts.size()), (int) (y / pts.size())};
    }

    private List<Base> planBases(List<int[]> old) {
        List<Base> out = new ArrayList<Base>();
        int side = o.side;
        if (o.area != null) {
            Base b = new Base();
            b.area = clip(o.area[0], o.area[1], o.area[0] + o.area[2], o.area[1] + o.area[3]);
            int cx = b.area[0] + b.area[2] / 2, cy = b.area[1] + b.area[3] / 2, bd = Integer.MAX_VALUE;
            for (int[] x : old) {
                if (AowMap.isWall(x[0]) || AowMap.ownerOf(x) != side) continue;
                int d = (x[1] - cx) * (x[1] - cx) + (x[2] - cy) * (x[2] - cy);
                if (d < bd) { bd = d; b.group = AowMap.groupOf(x); }
            }
            b.share = 1;
            out.add(b);
            return out;
        }
        if (side == 1) {
            List<int[]> zones = MapScript.baseZones(m.rest);
            for (int g = 0; g < 3; g++) {
                int[] bb = bounds(old, 1, g);
                int[] zone = null;
                for (int[] z : zones) if (z[0] == g) { zone = z; break; }
                if (bb == null && (zone == null || bounds(old, 1, -1) != null)) continue;
                Base b = new Base();
                b.group = g;
                if (bb == null) bb = new int[]{zone[1], zone[2], zone[1] + zone[3], zone[2] + zone[4]};
                else if (zone != null) bb = new int[]{Math.min(bb[0], zone[1]), Math.min(bb[1], zone[2]),
                        Math.max(bb[2], zone[1] + zone[3]), Math.max(bb[3], zone[2] + zone[4])};
                b.area = clip(bb[0] - 2, bb[1] - 2, bb[2] + 2, bb[3] + 2);
                for (int[] x : old) if (!AowMap.isWall(x[0]) && AowMap.ownerOf(x) == 1 && AowMap.groupOf(x) == g) b.share++;
                if (b.share == 0) b.share = 1;
                out.add(b);
            }
        } else {
            int[] bb = bounds(old, 0, -1);
            Base b = new Base();
            if (bb == null) {
                int[] c = centre(presence(old, 0), w / 2, h / 2);
                bb = new int[]{c[0] - 6, c[1] - 6, c[0] + 6, c[1] + 6};
            }
            b.area = clip(bb[0] - 6, bb[1] - 6, bb[2] + 6, bb[3] + 6);
            b.share = 1;
            out.add(b);
        }
        if (out.isEmpty()) {
            // no hint at all: take the corner of the map that is farthest from the opponent
            int[] foe = centre(presence(old, 1 - side), w / 2, h / 2);
            int aw = Math.min(w, 22), ah = Math.min(h, 22);
            Base b = new Base();
            b.area = new int[]{foe[0] < w / 2 ? w - aw : 0, foe[1] < h / 2 ? h - ah : 0, aw, ah};
            b.share = 1;
            out.add(b);
        }
        return out;
    }

    /** @param hqLeft one element: how many more headquarters (kind 0 / 8) may be built on the whole side */
    private List<Integer> composition(Base base, int[][] mix, int[] must, int[] hqLeft) {
        List<Integer> kinds = new ArrayList<Integer>();
        int[] have = new int[AowMap.VK_LAST + 1];       // by UI kind (flipped buildings count under 100..114)
        for (int[] b : m.buildings) if (!AowMap.isWall(b[0]) && AowMap.groupOf(b) == base.group) have[AowMap.displayKind(b)]++;
        for (int k : must) {
            if (kinds.size() >= base.count) break;
            if (isHq(k) && hqLeft[0] <= 0) continue;
            if (have[k] == 0) { kinds.add(k); have[k]++; if (isHq(k)) hqLeft[0]--; }
        }
        while (kinds.size() < base.count) {
            int total = 0;
            for (int[] e : mix) if (allowed(e, have, hqLeft)) total += e[1];
            int r = rnd.nextInt(total);
            for (int[] e : mix) {
                if (!allowed(e, have, hqLeft)) continue;
                r -= e[1];
                if (r < 0) { kinds.add(e[0]); have[e[0]]++; if (isHq(e[0])) hqLeft[0]--; break; }
            }
        }
        balancePower(kinds, must);
        return kinds;
    }

    /** The enemy's building mix: the red types, plus (option) player types owned by the enemy. */
    private int[][] enemyMix() {
        if (!o.enemyPlayerTypes) return ENEMY_MIX;
        int[][] r = new int[ENEMY_MIX.length + ENEMY_FLIPPED_MIX.length][];
        System.arraycopy(ENEMY_MIX, 0, r, 0, ENEMY_MIX.length);
        System.arraycopy(ENEMY_FLIPPED_MIX, 0, r, ENEMY_MIX.length, ENEMY_FLIPPED_MIX.length);
        return r;
    }

    /** True for a building of the enemy that makes units for the AI: red Barracks / Factory, or an enemy-owned Infantry Center / Vehicle Factory. */
    private static boolean isEnemyProducer(int[] b) {
        int k = b[0];
        if (k == 10 || k == 11) return AowMap.ownerOf(b) == 1;
        return (k == 2 || k == 3) && AowMap.ownerOf(b) == 1;
    }

    private static boolean isHq(int kind) { return kind == 0 || kind == 8; }

    private static boolean allowed(int[] entry, int[] have, int[] hqLeft) {
        return (entry[2] == 0 || have[entry[0]] < entry[2]) && (!isHq(entry[0]) || hqLeft[0] > 0);
    }

    private void buildings() {
        List<int[]> old = new ArrayList<int[]>();
        for (int[] b : m.buildings) old.add(b.clone());
        int side = o.side;
        int removed = 0;
        if (o.replaceBuildings) {
            for (int i = m.buildings.size() - 1; i >= 0; i--) {
                int[] b = m.buildings.get(i);
                if (!AowMap.isWall(b[0]) && AowMap.ownerOf(b) == side) { m.buildings.remove(i); removed++; }
            }
        }
        rebaseKeys();
        int room = Math.min(AowMap.MAX_PER_OWNER - m.countOwner(side), 255 - m.buildings.size());
        int total = Math.max(0, Math.min(o.buildingCount, room));
        if (total == 0) {
            if (o.replaceBuildings) throw new IllegalStateException("Jumlah bangunan harus minimal 1");
            report.add("Bangunan: sudah mencapai batas " + AowMap.MAX_PER_OWNER + " per pihak, tidak ada yang ditambah");
            return;
        }
        List<Base> bases = planBases(old);
        int shares = 0;
        for (Base b : bases) shares += b.share;
        int given = 0;
        for (Base b : bases) { b.count = total * b.share / shares; given += b.count; }
        for (int i = 0; given < total; i = (i + 1) % bases.size()) { bases.get(i).count++; given++; }

        int[] foe = centre(presence(old, 1 - side), w / 2, h / 2);
        int hqBefore = 0, hqKept = 0;
        for (int[] b : old) if (isHq(b[0]) && AowMap.ownerOf(b) == side) hqBefore++;
        for (int[] b : m.buildings) if (isHq(b[0]) && AowMap.ownerOf(b) == side) hqKept++;
        int hqFree = Math.max(1, hqBefore) - hqKept;
        boolean planEnemy = side == 1 && o.enemyPlayerTypes && total >= ENEMY_PLAN_MIN;
        if (planEnemy) planEnemyBases(bases, total, hqFree);

        // Keep away from the other side: first try the requested distance; if too few buildings fit, lower it step by
        // step (never below the floor) and take the first distance where at least 90 % fit, else the best result.
        double[] far = distanceField(presenceCells(1 - side));
        int[] steps = far == null ? new int[]{0} : gapSteps();
        int enough = (total * 9 + 9) / 10;
        List<int[]> b0 = new ArrayList<int[]>(m.buildings), o0 = new ArrayList<int[]>(m.objects);
        List<int[]> bestB = null, bestO = null;
        int bestPlaced = -1, bestCleared = 0, bestGap = 0;
        for (int gap : steps) {
            m.buildings.clear(); m.buildings.addAll(b0);
            m.objects.clear(); m.objects.addAll(o0);
            int[] res = placeAll(bases, foe, far, gap, new int[]{hqFree});
            if (res[0] > bestPlaced) {
                bestPlaced = res[0]; bestCleared = res[1]; bestGap = gap;
                bestB = new ArrayList<int[]>(m.buildings);
                bestO = new ArrayList<int[]>(m.objects);
            }
            if (res[0] >= enough) break;
        }
        m.buildings.clear(); m.buildings.addAll(bestB);
        m.objects.clear(); m.objects.addAll(bestO);
        int placed = bestPlaced, cleared = bestCleared;
        if (placed == 0) {
            throw new IllegalStateException(far != null && o.safeGap > 0
                    ? "Tidak ada tempat kosong untuk bangunan di area itu yang berjarak minimal "
                    + Math.min(o.safeGap, MIN_SAFE_GAP) + " sel dari "
                    + (side == 1 ? "pemain" : "musuh") + " (kecilkan jarak aman atau pilih area lain)"
                    : "Tidak ada tempat kosong untuk bangunan di area itu");
        }
        // placing can fail for some buildings (no room): make up for missing power, and as a last resort drop consumers
        if (planEnemy) placed -= reconcileEnemy(bases, b0, foe, far, bestGap);   // before the power fix: it may add buildings
        int[] fix = fixPower(bases, foe, far, bestGap, b0);
        placed += fix[0] - fix[1];
        cleared += fix[2];
        int[] pw = powerBalance(side);
        noteGap(bestGap);
        String gapNote = "";
        if (far != null && o.safeGap > 0) {
            double closest = Double.MAX_VALUE;
            for (int[] b : m.buildings) {
                if (AowMap.isWall(b[0]) || AowMap.ownerOf(b) != side || contains(b0, b)) continue;
                int[] f = AowMap.footprint(b[0]);
                closest = Math.min(closest, rectGap(far, b[1], b[2], f[0], f[1]));
            }
            if (closest < Double.MAX_VALUE)
                gapNote = ", terdekat " + (int) closest + " sel dari " + (side == 1 ? "pemain" : "musuh")
                        + (bestGap < o.safeGap ? " (jarak aman diturunkan dari " + o.safeGap + " ke " + bestGap
                        + " karena areanya sempit)" : "");
        }
        report.add("Bangunan " + (side == 1 ? "musuh" : "pemain") + ": " + (removed > 0 ? removed + " dihapus, " : "")
                + placed + " ditaruh" + (placed < total ? " dari " + total + " (area penuh atau terlalu dekat)" : "")
                + (cleared > 0 ? ", " + cleared + " objek penghalang dibuang" : "") + gapNote
                + ", listrik " + pw[0] + " untuk " + pw[1] + (pw[0] < pw[1] ? " (masih kurang)" : ""));
        if (side == 1 && o.enemyPlayerTypes) {
            int prod = 0, other = 0;
            for (int[] b : m.buildings) {
                if (AowMap.isWall(b[0]) || (b[3] & AowMap.OWNER_FLIP) == 0 || AowMap.ownerOf(b) != 1 || contains(b0, b)) continue;
                if (b[0] == 2 || b[0] == 3) prod++; else other++;
            }
            report.add("Bangunan musuh tipe pemain: " + prod + " Infantry Center / Vehicle Factory dan " + other
                    + " lainnya. Produksi unit dari Infantry Center / Vehicle Factory musuh memakai patch 'produksi AI' (dipasang otomatis saat Simpan JAR)");
        }
    }

    // ------------------------------------------------------------------ enemy plan with player types (Tahap 6)
    /** Fewer buildings than this: the normal random mix is used (the rules need room for the pairs). */
    private static final int ENEMY_PLAN_MIN = 8;
    /** Pairs that stay equal in number: enemy-owned Infantry Center -> Barracks, Vehicle Factory -> Factory, Battle Bunker -> Bunker, Missile Turret -> Tower. */
    private static final int[][] ENEMY_PAIRS = {{102, 10}, {103, 11}, {105, 13}, {107, 14}};
    private static final int[] ENEMY_PAIR_WEIGHT = {8, 8, 8, 6};
    /** Single optional buildings: red HQ (8), red Tech Research (12), enemy-owned type 6 (106, random). */
    private static final int[] ENEMY_FREE = {8, 12, 106};
    private static final int[] ENEMY_FREE_WEIGHT = {3, 4, 3};
    /** Enemy-owned Generator (101) : Power Plant (9) = 40 : 60. */
    private static final int ENEMY_GEN = 101, ENEMY_PP = 9, GEN_PERCENT = 40;

    /**
     * Plans the whole enemy side in one go (instead of base by base): the rules on counts are kept across all bases.
     * Type 0 (100) and type 4 (104) are always there once; type 6 (106) is random; pairs and the Generator ratio are
     * exact. The buildings are then handed to the bases by their share.
     */
    private void planEnemyBases(List<Base> bases, int total, int hqFree) {
        List<List<Integer>> chosen = new ArrayList<List<Integer>>();
        List<List<Integer>> fixed = new ArrayList<List<Integer>>();
        fixed.add(new ArrayList<Integer>(Arrays.asList(100)));  // type 0: always
        fixed.add(new ArrayList<Integer>(Arrays.asList(104)));  // type 4: always
        int size = 2;
        int target = total * (60 + rnd.nextInt(16)) / 100;       // 60..75 % consumers, the rest plants
        boolean[] freeUsed = new boolean[ENEMY_FREE.length];
        while (size < target) {
            int[] w = new int[ENEMY_PAIRS.length + ENEMY_FREE.length];
            int sum = 0;
            for (int i = 0; i < ENEMY_PAIRS.length; i++) {
                w[i] = size + 2 <= target ? ENEMY_PAIR_WEIGHT[i] : 0;
                sum += w[i];
            }
            for (int j = 0; j < ENEMY_FREE.length; j++) {
                boolean ok = !freeUsed[j] && size + 1 <= target && (ENEMY_FREE[j] != 8 || hqFree > 0);
                w[ENEMY_PAIRS.length + j] = ok ? ENEMY_FREE_WEIGHT[j] : 0;
                sum += w[ENEMY_PAIRS.length + j];
            }
            if (sum == 0) break;
            int r = rnd.nextInt(sum), pick = 0;
            for (int i = 0; i < w.length; i++) { r -= w[i]; if (r < 0) { pick = i; break; } }
            if (pick < ENEMY_PAIRS.length) {
                chosen.add(new ArrayList<Integer>(Arrays.asList(ENEMY_PAIRS[pick][0], ENEMY_PAIRS[pick][1])));
                size += 2;
            } else {
                int j = pick - ENEMY_PAIRS.length;
                freeUsed[j] = true;
                chosen.add(new ArrayList<Integer>(Arrays.asList(ENEMY_FREE[j])));
                size += 1;
            }
        }
        // power: the consumers must not use more than the plants make; remove random units until they fit
        while (true) {
            int use = 0;
            for (List<Integer> u : fixed) for (int k : u) use += powerUse(k);
            for (List<Integer> u : chosen) for (int k : u) use += powerUse(k);
            int plants = total - size;
            if (plants * POWER_PER_PLANT >= use || chosen.isEmpty()) break;
            List<Integer> gone = chosen.remove(rnd.nextInt(chosen.size()));
            size -= gone.size();
        }
        int plants = total - size;
        int gens = (plants * GEN_PERCENT + 50) / 100, pps = plants - gens;
        List<List<Integer>> units = new ArrayList<List<Integer>>();
        units.addAll(fixed);
        units.addAll(chosen);
        for (int i = 0; i < gens; i++) units.add(new ArrayList<Integer>(Arrays.asList(ENEMY_GEN)));
        for (int i = 0; i < pps; i++) units.add(new ArrayList<Integer>(Arrays.asList(ENEMY_PP)));
        Collections.shuffle(units, rnd);
        Collections.sort(units, new Comparator<List<Integer>>() {
            public int compare(List<Integer> p, List<Integer> q) { return q.size() - p.size(); }   // pairs first
        });
        for (Base b : bases) b.planned = new ArrayList<Integer>();
        for (List<Integer> u : units) {
            Base best = null;
            for (Base b : bases) {
                int free = b.count - b.planned.size();
                if (free >= u.size() && (best == null || free > best.count - best.planned.size())) best = b;
            }
            if (best != null) { best.planned.addAll(u); continue; }
            for (int k : u) {                             // no base has room for the whole unit: spread it
                Base b = null;
                for (Base x : bases)
                    if (x.count - x.planned.size() > 0 && (b == null || x.count - x.planned.size() > b.count - b.planned.size())) b = x;
                if (b != null) b.planned.add(k);
            }
        }
        report.add("Rencana musuh tipe pemain: " + plants + " pembangkit (" + gens + " Generator : " + pps
                + " Power Plant), " + size + " bangunan konsumen");
    }

    /** Kind for one extra plant: on the enemy side the Generator : Power Plant ratio (40 : 60) is kept. */
    private int plantPick(int side) {
        if (side != 1 || !o.enemyPlayerTypes) return plantKind(side);
        int gens = 0, pps = 0;
        for (int[] b : m.buildings) {
            if (AowMap.isWall(b[0]) || AowMap.ownerOf(b) != 1) continue;
            int k = AowMap.realKind(b[0]);
            if (k == 1) gens++; else if (k == 9) pps++;
        }
        return gens * (100 - GEN_PERCENT) < pps * GEN_PERCENT ? ENEMY_GEN : ENEMY_PP;
    }

    /**
     * Makes the enemy pairs equal (the extra buildings of the bigger one that were placed now are removed) and tries
     * again to place a missing type 0 / type 4. Returns the number of buildings removed.
     */
    private int reconcileEnemy(List<Base> bases, List<int[]> before, int[] foe, double[] far, int gap) {
        int removed = 0;
        for (int[] pair : ENEMY_PAIRS) {
            int na = countNew(before, pair[0]), nb = countNew(before, pair[1]);
            while (na != nb) {
                int big = na > nb ? pair[0] : pair[1];
                if (!removeNew(before, big)) break;
                if (na > nb) na--; else nb--;
                removed++;
            }
        }
        for (int kind : new int[]{100, 104}) {
            if (countNew(before, kind) > 0 || countAll(kind) > 0) continue;
            boolean done = false;
            for (int gp : far == null ? new int[]{0} : gapSteps()) {          // a smaller safe gap is tried last
                for (Base base : bases) {
                    for (int grow = 0; grow <= 12 && !done; grow += 4) {
                        if (grow > 0 && o.area != null) break;      // stay inside a hand-picked area
                        int[] ar = clip(base.area[0] - grow, base.area[1] - grow, base.area[0] + base.area[2] + grow,
                                base.area[1] + base.area[3] + grow);
                        int r = place(kind, base.group, ar, foe, reference(ar), far, gp);
                        if (r >= 0) { report.add("Tipe pemain " + (kind - 100) + " dipasang ulang di area yang tersisa"); done = true; }
                    }
                    if (done) break;
                }
                if (done) break;
            }
        }
        if (removed > 0) report.add("Pasangan bangunan musuh disamakan: " + removed + " dibuang");
        return removed;
    }

    private int countAll(int displayKind) {
        int n = 0;
        for (int[] b : m.buildings)
            if (!AowMap.isWall(b[0]) && AowMap.ownerOf(b) == 1 && AowMap.displayKind(b) == displayKind) n++;
        return n;
    }

    private int countNew(List<int[]> before, int displayKind) {
        int n = 0;
        for (int[] b : m.buildings)
            if (!AowMap.isWall(b[0]) && AowMap.ownerOf(b) == 1 && AowMap.displayKind(b) == displayKind && !contains(before, b)) n++;
        return n;
    }

    private boolean removeNew(List<int[]> before, int displayKind) {
        for (int i = m.buildings.size() - 1; i >= 0; i--) {
            int[] b = m.buildings.get(i);
            if (!AowMap.isWall(b[0]) && AowMap.ownerOf(b) == 1 && AowMap.displayKind(b) == displayKind && !contains(before, b)) {
                m.buildings.remove(i);
                return true;
            }
        }
        return false;
    }

    /**
     * Keeps the power of the side in balance after the placing: while the buildings use more than the plants make, put
     * more Power Plants / Generators in the bases; when no spot is left, remove the newly placed buildings that use the
     * most power (a second building of a type first). Returns {plants added, buildings removed, objects cleared}.
     */
    private int[] fixPower(List<Base> bases, int[] foe, double[] far, int gap, List<int[]> keep) {
        int side = o.side, added = 0, removed = 0, cleared = 0;
        for (int round = 0; round < 16; round++) {
            int[] pb = powerBalance(side);
            if (pb[0] >= pb[1]) break;
            if (AowMap.MAX_PER_OWNER - m.countOwner(side) <= 0 || m.buildings.size() >= 255) break;
            int r = -1;
            for (int i = 0; i < bases.size() && r < 0; i++) {
                Base base = bases.get((round + i) % bases.size());
                int ref = reference(base.area);
                for (int grow = 0; r < 0 && grow <= 12; grow += 4) {
                    if (grow > 0 && o.area != null) break;
                    int[] ar = clip(base.area[0] - grow, base.area[1] - grow, base.area[0] + base.area[2] + grow,
                            base.area[1] + base.area[3] + grow);
                    r = place(plantPick(side), base.group, ar, foe, ref, far, gap);
                }
            }
            if (r < 0) break;
            added++;
            cleared += r;
        }
        while (true) {
            int[] pb = powerBalance(side);
            if (pb[0] >= pb[1]) break;
            int[] have = new int[AowMap.KINDS];
            for (int[] b : m.buildings) if (!AowMap.isWall(b[0]) && AowMap.ownerOf(b) == side) have[AowMap.realKind(b[0])]++;
            int drop = -1;
            for (int pass = 0; pass < 2 && drop < 0; pass++) {
                for (int i = m.buildings.size() - 1; i >= 0; i--) {
                    int[] b = m.buildings.get(i);
                    if (AowMap.isWall(b[0]) || AowMap.ownerOf(b) != side || contains(keep, b)) continue;
                    int k = AowMap.realKind(b[0]);
                    if (isPlant(k) || powerUse(k) == 0 || (pass == 0 && have[k] < 2)) continue;
                    if (drop < 0 || powerUse(k) > powerUse(AowMap.realKind(m.buildings.get(drop)[0]))) drop = i;
                }
            }
            if (drop < 0) break;
            m.buildings.remove(drop);
            removed++;
        }
        return new int[]{added, removed, cleared};
    }

    private static boolean contains(List<int[]> list, int[] b) {
        for (int[] x : list) if (x == b) return true;
        return false;
    }

    /** One pass over all bases with a fixed distance; returns {buildings placed, objects cleared}. */
    private int[] placeAll(List<Base> bases, int[] foe, double[] far, int gap, int[] hqLeft) {
        int side = o.side, placed = 0, cleared = 0;
        for (Base base : bases) {
            List<Integer> kinds = base.planned != null ? new ArrayList<Integer>(base.planned)
                    : composition(base, side == 1 ? enemyMix() : PLAYER_MIX,
                    side == 1 ? ENEMY_MUST : PLAYER_MUST, hqLeft);
            // big buildings first while there is still room, but never drop the essential ones
            Collections.sort(kinds, new Comparator<Integer>() {
                public int compare(Integer p, Integer q) {
                    int[] a = AowMap.footprint(p), b = AowMap.footprint(q);
                    int d = b[0] * b[1] - a[0] * a[1];
                    if (d != 0) return d;
                    return (isPlant(q) ? 1 : 0) - (isPlant(p) ? 1 : 0);      // same size: power first, it is what the rest needs
                }
            });
            int ref = reference(base.area);
            for (int kind : kinds) {
                int r = -1;
                for (int grow = 0; r < 0 && grow <= 12; grow += 4) {
                    int[] ar = clip(base.area[0] - grow, base.area[1] - grow, base.area[0] + base.area[2] + grow,
                            base.area[1] + base.area[3] + grow);
                    if (grow > 0 && o.area != null) break;      // stay inside a hand-picked area
                    r = place(kind, base.group, ar, foe, ref, far, gap);
                }
                if (r >= 0) { placed++; cleared += r; }
            }
        }
        return new int[]{placed, cleared};
    }

    /** An open cell of the largest walkable region inside the area; new buildings must stay reachable from it. */
    private int reference(int[] ar) {
        boolean[] blk = blocked();
        addBuildingCells(blk);
        int[] comp = components(blk);
        int[] size = new int[w * h];
        for (int c : comp) if (c >= 0) size[c]++;
        int best = -1;
        long score = Long.MIN_VALUE;
        int cx = ar[0] + ar[2] / 2, cy = ar[1] + ar[3] / 2;
        for (int y = ar[1]; y < ar[1] + ar[3]; y++)
            for (int x = ar[0]; x < ar[0] + ar[2]; x++) {
                int c = comp[y * w + x];
                if (c < 0) continue;
                long s = size[c] * 100000L - ((x - cx) * (x - cx) + (y - cy) * (y - cy));
                if (s > score) { score = s; best = y * w + x; }
            }
        return best;
    }

    private static boolean isDefence(int kind) { kind = AowMap.realKind(kind); return kind == 13 || kind == 14 || kind == 5 || kind == 7; }

    /** Places one building; returns how many objects had to be removed for it, or -1 when there is no spot. */
    private int place(final int kind, int group, int[] ar, int[] foe, int ref, double[] far, int gap) {
        int[] f = AowMap.footprint(kind);
        boolean[] blk = blocked();
        boolean[] taken = new boolean[w * h];        // buildings with a one cell gap, zones, script cells
        for (int[] b : m.buildings) {
            int[] g = AowMap.footprint(b[0]);
            mark(taken, b[1], b[2], g[0], g[1], AowMap.isWall(b[0]) ? 0 : 1);
        }
        boolean[] never = new boolean[w * h];
        for (int[] z : m.wallZones()) mark(never, z[1], z[2], z[3], z[4], 0);
        for (int[] c : scriptCells) mark(never, c[0], c[1], 1, 1, 1);
        if (!o.paths) for (int g = 0; g < 3; g++) for (int[] p : m.attackPath(g)) mark(never, p[0], p[1], 1, 1, 0);
        for (int[] p : keptRoutePoints()) mark(never, p[0], p[1], 1, 1, 0);
        if (ref >= 0) never[ref] = true;
        boolean[] object = new boolean[w * h];
        for (int[] ob : m.objects) {
            int[] g = pass.footprint(m.tileset, ob[0]);
            mark(object, ob[1], ob[2], g[0], g[1], 0);
        }

        List<double[]> spots = new ArrayList<double[]>();
        for (int y = ar[1]; y + f[1] <= ar[1] + ar[3]; y++) {
            for (int x = ar[0]; x + f[0] <= ar[0] + ar[2]; x++) {
                boolean ok = true;
                int onObject = 0;
                for (int yy = y; ok && yy < y + f[1]; yy++) {
                    for (int xx = x; ok && xx < x + f[0]; xx++) {
                        int i = yy * w + xx;
                        // blocked ground is only acceptable when an object (which can be removed) causes it
                        ok = !taken[i] && !never[i] && (!blk[i] || (object[i] && !pass.tileBlocked(m.tileset, m.tiles[i])));
                        if (object[i]) onObject++;
                    }
                }
                // factories need a free exit cell below their right corner (the default rally point)
                int rk = AowMap.realKind(kind);
                if (ok && (rk == 10 || rk == 11 || rk == 2 || rk == 3)) {
                    int ex = x + f[0] - 1, ey = y + f[1];
                    ok = in(ex, ey) && !blk[ey * w + ex] && !taken[ey * w + ex];
                    // ... and that exit must keep its distance too, otherwise the units stand there
                    if (ok && gap > 0) ok = far[ey * w + ex] >= gap;
                }
                // stay away from the other side
                if (ok && gap > 0 && rectGap(far, x, y, f[0], f[1]) < gap) ok = false;
                if (!ok) continue;
                double toFoe = Math.sqrt((x - foe[0]) * (x - foe[0]) + (y - foe[1]) * (y - foe[1]));
                int near = 40;
                for (int[] b : m.buildings) {
                    if (AowMap.ownerOf(b) != AowMap.owner(kind)) continue;
                    near = Math.min(near, Math.max(Math.abs(b[1] - x), Math.abs(b[2] - y)));
                }
                double align = 0;
                if (o.designed) {
                    // hand made bases stand in rows: favour cells on a regular grid anchored at the area's corner
                    int ax = (x - ar[0]) % 5, ay = (y - ar[1]) % 4;
                    align = -(Math.min(ax, 5 - ax) + Math.min(ay, 4 - ay)) * 0.9;
                }
                double score = rnd.nextDouble() * (o.designed ? 3.5 : 9) + align
                        + (isDefence(kind) ? -toFoe * 0.7 : toFoe * 0.3)     // turrets in front, the rest behind
                        - Math.max(0, near - 5) * 0.4 - onObject * 1.5;
                spots.add(new double[]{score, x, y});
            }
        }
        Collections.sort(spots, new Comparator<double[]>() {
            public int compare(double[] p, double[] q) { return Double.compare(q[0], p[0]); }
        });
        for (int n = 0; n < Math.min(spots.size(), 40); n++) {
            int x = (int) spots.get(n)[1], y = (int) spots.get(n)[2];
            if (m.checkBuilding(kind, x, y, -1) != null) continue;
            List<int[]> before = new ArrayList<int[]>(m.objects);
            boolean[] foot = new boolean[w * h];
            mark(foot, x, y, f[0], f[1], 0);
            for (int i = m.objects.size() - 1; i >= 0; i--) if (overlaps(foot, m.objects.get(i))) m.objects.remove(i);
            if (AowMap.isVirtual(kind)) m.buildings.add(new int[]{AowMap.realKind(kind), x, y, (group & ~AowMap.OWNER_FLIP & 255) | AowMap.OWNER_FLIP});
            else m.buildings.add(new int[]{kind, x, y, group});
            boolean[] now = blocked();
            boolean groundOk = true;
            for (int i = 0; i < w * h; i++) if (foot[i] && now[i]) groundOk = false;
            addBuildingCells(now);
            if (groundOk && brokenLink(now) == null && allReachable(now, ref, o.side)) return before.size() - m.objects.size();
            m.buildings.remove(m.buildings.size() - 1);
            m.objects.clear();
            m.objects.addAll(before);
        }
        return -1;
    }

    /** True when each building of the side that is near the reference cell's base can be approached from it. */
    private boolean allReachable(boolean[] blk, int ref, int side) {
        if (ref < 0) return true;
        int[] comp = components(blk);
        int c = comp[ref];
        if (c < 0) return false;
        int[] b = m.buildings.get(m.buildings.size() - 1);     // the newest one; earlier ones were checked already
        int[] f = AowMap.footprint(b[0]);
        boolean touches = false;
        for (int y = b[2] - 1; y <= b[2] + f[1]; y++)
            for (int x = b[1] - 1; x <= b[1] + f[0]; x++)
                if (in(x, y) && comp[y * w + x] == c) touches = true;
        if (!touches) return false;
        // the newest building must not wall in an older one of the same base
        for (int k = 0; k < m.buildings.size() - 1; k++) {
            int[] a = m.buildings.get(k);
            if (AowMap.isWall(a[0]) || AowMap.ownerOf(a) != side || AowMap.groupOf(a) != AowMap.groupOf(b)) continue;
            if (Math.abs(a[1] - b[1]) > 8 || Math.abs(a[2] - b[2]) > 8) continue;
            int[] g = AowMap.footprint(a[0]);
            boolean ok = false;
            for (int y = a[2] - 1; y <= a[2] + g[1]; y++)
                for (int x = a[1] - 1; x <= a[1] + g[0]; x++)
                    if (in(x, y) && comp[y * w + x] == c) ok = true;
            if (!ok) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ rally points ("jalur serang")

    private void rallyPoints() {
        if (!m.scriptEditable()) throw new IllegalStateException("Data jalur serang peta ini tidak dikenali");
        boolean[] blk = blocked();
        addBuildingCells(blk);
        List<Integer> targets = new ArrayList<Integer>();
        for (int[] t : presence(m.buildings, 0)) {
            int c = snap(blk, t[0], t[1], 5);
            if (c >= 0) targets.add(c);
        }
        int[] toPlayer = distances(blk, targets);
        double[] far = distanceField(presenceCells(0));
        int[] steps = far == null ? new int[]{0} : gapSteps();
        double closest = Double.MAX_VALUE;
        StringBuilder skipped = new StringBuilder();
        int want = Math.max(1, Math.min(AowMap.MAX_PATH_POINTS, o.pathPoints));
        int[][] bands = {{2, 7}, {6, 15}, {14, 30}};
        int[] band = bands[Math.max(0, Math.min(2, o.pathDistance))];
        boolean[] used = new boolean[w * h];
        StringBuilder sb = new StringBuilder();
        for (int g = 0; g < 3; g++) {
            List<Integer> exits = new ArrayList<Integer>();
            for (int[] b : m.buildings) {
                if (!isEnemyProducer(b) || AowMap.groupOf(b) != g) continue;
                int[] f = AowMap.footprint(b[0]);
                int c = snap(blk, b[1] + f[0] - 1, b[2] + f[1], 3);
                if (c >= 0) exits.add(c);
            }
            if (exits.isEmpty()) continue;
            int[] fromBase = distances(blk, exits);
            int baseToPlayer = Integer.MAX_VALUE;
            for (int c : exits) if (toPlayer[c] >= 0) baseToPlayer = Math.min(baseToPlayer, toPlayer[c]);
            // Keep the points away from the player: first the requested distance, then lower step by step (never
            // below the floor); the first distance that gives all wanted points wins, else the one with most points.
            List<int[]> pts = new ArrayList<int[]>();
            int gapHere = 0;
            for (int gap : steps) {
                List<double[]> spots = new ArrayList<double[]>();
                for (int pass2 = 0; spots.size() < want && pass2 < 3; pass2++) {
                    spots.clear();
                    for (int i = 0; i < w * h; i++) {
                        int d = fromBase[i];
                        if (d < 0 || used[i]) continue;
                        if (gap > 0 && far[i] < gap) continue;
                        if (pass2 == 0 && (d < band[0] || d > band[1])) continue;
                        if (pass2 == 1 && d > band[1] + 10) continue;
                        int x = i % w, y = i / w, open = 0;
                        for (int dy = -1; dy <= 1; dy++)
                            for (int dx = -1; dx <= 1; dx++)
                                if (in(x + dx, y + dy) && !blk[(y + dy) * w + x + dx]) open++;
                        if (pass2 < 2 && open < 8) continue;       // units need some room to gather
                        double score = rnd.nextDouble() * (o.designed ? 2.5 : 6);
                        if (toPlayer[i] >= 0 && baseToPlayer != Integer.MAX_VALUE)
                            score += (baseToPlayer - toPlayer[i]) * 0.8;
                        spots.add(new double[]{score, i});
                    }
                }
                Collections.sort(spots, new Comparator<double[]>() {
                    public int compare(double[] p, double[] q) { return Double.compare(q[0], p[0]); }
                });
                List<int[]> got = new ArrayList<int[]>();
                for (int spread = 5; got.size() < want && spread >= 1; spread -= 2) {
                    for (double[] s : spots) {
                        if (got.size() >= want) break;
                        int x = (int) s[1] % w, y = (int) s[1] / w;
                        boolean apart = true;
                        for (int[] p : got) if (Math.max(Math.abs(p[0] - x), Math.abs(p[1] - y)) < spread) apart = false;
                        if (apart) got.add(new int[]{x, y});
                    }
                }
                if (got.size() > pts.size()) { pts = got; gapHere = gap; }
                if (pts.size() >= want) break;
            }
            if (pts.isEmpty()) {
                skipped.append(skipped.length() == 0 ? "" : ", ").append(g);
                continue;
            }
            for (int[] p : pts) {
                used[p[1] * w + p[0]] = true;
                if (far != null) closest = Math.min(closest, far[p[1] * w + p[0]]);
            }
            noteGap(gapHere);
            String err = m.setAttackPath(g, pts);
            if (err != null) throw new IllegalStateException(err);
            sb.append(sb.length() == 0 ? "" : ", ").append("grup ").append(g).append(": ").append(pts.size()).append(" titik");
        }
        String note = "";
        if (far != null && o.safeGap > 0 && closest < Double.MAX_VALUE) {
            note = ", terdekat " + (int) closest + " sel dari pemain";
            if (o.usedGap >= 0 && o.usedGap < o.safeGap)
                note += " (jarak aman diturunkan dari " + o.safeGap + " ke " + o.usedGap + " karena areanya sempit)";
        }
        if (skipped.length() > 0)
            note += "; grup " + skipped + " tidak diubah karena tidak ada tempat yang berjarak minimal "
                    + Math.min(o.safeGap, MIN_SAFE_GAP) + " sel dari pemain";
        report.add(sb.length() > 0 ? "Jalur serang (titik kumpul): " + sb + note
                : skipped.length() > 0 ? "Jalur serang: tidak diubah" + note
                : "Jalur serang: tidak diubah, tidak ada Barracks/Factory musuh yang punya jalan keluar");
    }

    // ------------------------------------------------------------------ attack routes ("route serang")

    /** Picks up to {@code want} cells from spots ({score, cell}, best first), at least {@code spread0} cells apart (relaxed if needed). */
    private List<Integer> pickSpread(List<double[]> spots, int want, int spread0) {
        List<Integer> got = new ArrayList<Integer>();
        for (int spread = spread0; got.size() < want && spread >= 1; spread -= 2) {
            for (double[] sp : spots) {
                if (got.size() >= want) break;
                int c = (int) sp[1], x = c % w, y = c / w;
                boolean apart = true;
                for (int q : got) if (Math.max(Math.abs(q % w - x), Math.abs(q / w - y)) < spread) apart = false;
                if (apart) got.add(c);
            }
        }
        return got;
    }

    /** Number of open cells in the 3x3 block around a cell (9 = completely free). */
    private int openAround(boolean[] blk, int i) {
        int x = i % w, y = i / w, open = 0;
        for (int dy = -1; dy <= 1; dy++)
            for (int dx = -1; dx <= 1; dx++)
                if (in(x + dx, y + dy) && !blk[(y + dy) * w + x + dx]) open++;
        return open;
    }

    private static void byScore(List<double[]> spots) {
        Collections.sort(spots, new Comparator<double[]>() {
            public int compare(double[] p, double[] q) { return Double.compare(q[0], p[0]); }
        });
    }

    /**
     * The routes the AI waves walk: every group that has a Barracks/Factory gets new routes that start a bit out from its
     * base and end near the player's buildings, over ground units can really walk (after the new terrain, objects
     * and buildings). Each route has a start, one or two middle points and an end, like the stock maps. The number of
     * routes of a group is kept (2 for a group that had none); a group that cannot get a route keeps its old ones.
     */
    private void attackRoutes() {
        if (!m.scriptEditable()) return;
        boolean[] blk = blocked();
        addBuildingCells(blk);
        List<Integer> targets = new ArrayList<Integer>();
        for (int[] t : presence(m.buildings, 0)) {
            int c = snap(blk, t[0], t[1], 5);
            if (c >= 0) targets.add(c);
        }
        if (targets.isEmpty()) { report.add("Route serang: tidak diubah, pemain tidak punya bangunan"); return; }
        int[] toPlayer = distances(blk, targets);
        int minDim = Math.min(w, h);
        int lo = Math.max(8, minDim / 5), hi = Math.max(14, minDim * 2 / 5);
        boolean[] lane = new boolean[w * h];          // cells already used by a route: later routes prefer other lanes
        StringBuilder done = new StringBuilder(), skipped = new StringBuilder();
        for (int g = 0; g < 3; g++) {
            List<Integer> exits = new ArrayList<Integer>();
            for (int[] b : m.buildings) {
                if (!isEnemyProducer(b) || AowMap.groupOf(b) != g) continue;
                int[] f = AowMap.footprint(b[0]);
                int c = snap(blk, b[1] + f[0] - 1, b[2] + f[1], 3);
                if (c >= 0) exits.add(c);
            }
            if (exits.isEmpty()) continue;
            int existing = m.attackRoutes(g).size();
            int want = existing > 0 ? Math.min(4, existing) : 2;
            int[] fromBase = distances(blk, exits);

            // starts: out of the base, still on the enemy's half; ends: close to the player but not on top of it.
            // Each side relaxes its own limits step by step until it finds enough spread out cells.
            int spread = Math.max(4, minDim / 8);
            List<Integer> S = new ArrayList<Integer>(), E = new ArrayList<Integer>();
            for (int pass2 = 0; pass2 < 3 && S.size() < want; pass2++) {
                List<double[]> starts = new ArrayList<double[]>();
                for (int i = 0; i < w * h; i++) {
                    if (blk[i] || toPlayer[i] <= 10 || fromBase[i] < 0 || openAround(blk, i) < (pass2 == 0 ? 8 : 5)) continue;
                    int d = fromBase[i];
                    if (d >= (pass2 == 2 ? 4 : pass2 == 1 ? lo / 2 : lo) && d <= hi + pass2 * 8)
                        starts.add(new double[]{rnd.nextDouble(), i});
                }
                byScore(starts);
                List<Integer> got = pickSpread(starts, want, spread);
                if (got.size() > S.size()) S = got;
            }
            for (int pass2 = 0; pass2 < 3 && E.size() < want; pass2++) {
                List<double[]> ends = new ArrayList<double[]>();
                for (int i = 0; i < w * h; i++) {
                    if (blk[i] || toPlayer[i] < 0 || openAround(blk, i) < (pass2 == 0 ? 8 : 5)) continue;
                    if (toPlayer[i] >= (pass2 == 2 ? 2 : 3) && toPlayer[i] <= 10 + pass2 * 4)
                        ends.add(new double[]{rnd.nextDouble() - toPlayer[i] * 0.04, i});   // slight bias to the nearer cells
                }
                byScore(ends);
                List<Integer> got = pickSpread(ends, want, spread);
                if (got.size() > E.size()) E = got;
            }
            if (S.isEmpty() || E.isEmpty()) { skipped.append(skipped.length() == 0 ? "" : ", ").append(g); continue; }

            List<List<int[]>> routes = new ArrayList<List<int[]>>();
            for (int k = 0; k < want; k++) {
                int from = S.get(k % S.size()), to = E.get((k + k / S.size()) % E.size());
                int[] cost = new int[w * h];
                for (int i = 0; i < cost.length; i++) cost[i] = blk[i] ? -1 : 1 + rnd.nextInt(5) + (lane[i] ? 8 : 0);
                List<Integer> path = route(cost, from, to);
                if (path == null || path.size() < 4) continue;
                Collections.reverse(path);                  // start -> end
                int n = path.size(), mids = n >= 45 ? 2 : 1;
                List<int[]> pts = new ArrayList<int[]>();
                pts.add(new int[]{from % w, from / w});
                for (int j = 1; j <= mids; j++) {
                    int at = n * j / (mids + 1) + rnd.nextInt(Math.max(1, n / 6)) - n / 12;
                    at = Math.max(1, Math.min(n - 2, at));
                    int c = path.get(at);
                    int[] last = pts.get(pts.size() - 1);
                    if (Math.max(Math.abs(c % w - last[0]), Math.abs(c / w - last[1])) >= 2) pts.add(new int[]{c % w, c / w});
                }
                pts.add(new int[]{to % w, to / w});
                if (pts.size() < 3 && n >= 8) continue;
                routes.add(pts);
                for (int c : path) lane[c] = true;
            }
            if (routes.isEmpty()) { skipped.append(skipped.length() == 0 ? "" : ", ").append(g); continue; }
            String err = m.setAttackRoutes(g, routes);
            if (err != null) { skipped.append(skipped.length() == 0 ? "" : ", ").append(g); continue; }
            done.append(done.length() == 0 ? "" : ", ").append("grup ").append(g).append(": ").append(routes.size()).append(" route");
        }
        if (done.length() > 0)
            report.add("Route serang (jalur gelombang): " + done
                    + (skipped.length() > 0 ? "; grup " + skipped + " tidak diubah karena tidak ada jalan yang cocok" : ""));
        else if (skipped.length() > 0)
            report.add("Route serang: tidak diubah, tidak ada jalan yang cocok untuk grup " + skipped);
    }

    // ------------------------------------------------------------------ designed layout
    //
    // The plain generator thresholds independent noise fields, so blobs end up scattered everywhere. The hand made
    // maps are laid out instead: a river between the two sides with a few fords, roads that join the bases, forest
    // clumps in the space between the lanes (with ponds inside), rock ridges flanking a lane, cliffs on the river
    // banks, a forest frame along the map edge and bare soil under the bases. The code below plans those features
    // on cell grids first; the terrain and object stages then only paint what was planned.

    private boolean[] planForest, planRock, planRoad, fordZone;
    private double[] roadR;
    private List<Integer> mainRoute;
    private boolean planReady;
    /** Extra cost per cell for the roads of the mountain layout (keeps them in the middle of the valley), or null. */
    private int[] roadBias;

    /** {@link #noise} scaled to 0..1. */
    private double[] noise01(int gw, int gh, double scale) {
        double[] n = noise(gw, gh, scale);
        for (int i = 0; i < n.length; i++) n[i] /= 1.65;
        return n;
    }

    /** Smooth 1-D noise in -1..1. */
    private double[] noise1(int n, double scale) {
        double[] out = new double[n];
        double amp = 1, total = 0;
        for (int oct = 0; oct < 2; oct++) {
            double s = Math.max(2, scale / (1 << oct));
            int l = (int) (n / s) + 3;
            double[] lat = new double[l];
            for (int i = 0; i < l; i++) lat[i] = rnd.nextDouble() * 2 - 1;
            double off = rnd.nextDouble();
            for (int i = 0; i < n; i++) {
                double f = i / s + off;
                int k = (int) f;
                double t = f - k;
                t = t * t * (3 - 2 * t);
                out[i] += amp * (lat[k] * (1 - t) + lat[k + 1] * t);
            }
            total += amp;
            amp *= 0.4;
        }
        for (int i = 0; i < n; i++) out[i] /= total;
        return out;
    }

    /** Straight-line distance (cells) to the nearest marked cell, exact up to {@code max}; farther cells get max + 1. */
    private double[] distField(boolean[] src, int max) {
        int[] best = new int[w * h];
        Arrays.fill(best, (max + 1) * (max + 1));
        for (int i = 0; i < src.length; i++) {
            if (!src[i]) continue;
            int x0 = i % w, y0 = i / w;
            for (int y = Math.max(0, y0 - max); y <= Math.min(h - 1, y0 + max); y++)
                for (int x = Math.max(0, x0 - max); x <= Math.min(w - 1, x0 + max); x++) {
                    int d = (x - x0) * (x - x0) + (y - y0) * (y - y0);
                    if (d < best[y * w + x]) best[y * w + x] = d;
                }
        }
        double[] out = new double[w * h];
        for (int i = 0; i < out.length; i++) out[i] = Math.min(max + 1, Math.sqrt(best[i]));
        return out;
    }

    /** 4-connected components of the marked cells; -1 elsewhere. */
    private int[] label(boolean[] mask) {
        int[] c = new int[w * h];
        Arrays.fill(c, -1);
        int[] q = new int[w * h];
        int id = 0;
        for (int s = 0; s < c.length; s++) {
            if (!mask[s] || c[s] >= 0) continue;
            int head = 0, tail = 0;
            q[tail++] = s; c[s] = id;
            while (head < tail) {
                int i = q[head++];
                for (int[] d : N4) {
                    int x = i % w + d[0], y = i / w + d[1];
                    if (!in(x, y)) continue;
                    int j = y * w + x;
                    if (mask[j] && c[j] < 0) { c[j] = id; q[tail++] = j; }
                }
            }
            id++;
        }
        return c;
    }

    private int[] sizes(int[] ids) {
        int n = 0;
        for (int c : ids) n = Math.max(n, c + 1);
        int[] s = new int[n];
        for (int c : ids) if (c >= 0) s[c]++;
        return s;
    }

    private int cellOf(int x, int y) { return Math.max(0, Math.min(h - 1, y)) * w + Math.max(0, Math.min(w - 1, x)); }

    /** {flat, dry}: flat = plain land for buildings, spawns, wall zones; dry = no water (AI base zones, chosen area). */
    private boolean[][] zones() {
        boolean[] flat = new boolean[w * h], dry = new boolean[w * h];
        for (int[] b : m.buildings) {
            int[] f = AowMap.footprint(b[0]);
            mark(flat, b[1], b[2], f[0], f[1], 2);
        }
        for (int[] z : m.wallZones()) mark(flat, z[1], z[2], z[3], z[4], 1);
        for (int[] c : scriptCells) mark(flat, c[0], c[1], 1, 1, 3);
        for (int g = 0; g < 3; g++) for (int[] p : m.attackPath(g)) mark(flat, p[0], p[1], 1, 1, 1);
        for (int[] p : keptRoutePoints()) mark(flat, p[0], p[1], 1, 1, 1);
        for (int[] z : MapScript.baseZones(m.rest)) mark(dry, z[1], z[2], z[3], z[4], 0);
        if (o.buildings && o.area != null) mark(dry, o.area[0], o.area[1], o.area[2], o.area[3], 1);
        return new boolean[][]{flat, dry};
    }

    /** Rectangles that stand close together are merged when their gap is at most {@code gap}; groups never mix. */
    private List<int[]> merge(List<int[]> items, int gap, boolean byGroup) {
        int n = items.size();
        int[] root = new int[n];
        for (int i = 0; i < n; i++) root[i] = i;
        for (int i = 0; i < n; i++)
            for (int j = i + 1; j < n; j++) {
                int[] a = items.get(i), b = items.get(j);
                if (byGroup && a[4] != b[4]) continue;
                int dx = Math.max(Math.max(a[0] - b[2], b[0] - a[2]), 0), dy = Math.max(Math.max(a[1] - b[3], b[1] - a[3]), 0);
                if (Math.max(dx, dy) > gap) continue;
                int ri = i, rj = j;
                while (root[ri] != ri) ri = root[ri];
                while (root[rj] != rj) rj = root[rj];
                if (ri != rj) root[rj] = ri;
            }
        List<int[]> out = new ArrayList<int[]>();
        for (int i = 0; i < n; i++) {
            int r = i;
            while (root[r] != r) r = root[r];
            if (r != i) continue;
            int[] box = items.get(i).clone();
            for (int j = 0; j < n; j++) {
                int q = j;
                while (root[q] != q) q = root[q];
                if (q != r) continue;
                int[] b = items.get(j);
                box[0] = Math.min(box[0], b[0]); box[1] = Math.min(box[1], b[1]);
                box[2] = Math.max(box[2], b[2]); box[3] = Math.max(box[3], b[3]);
            }
            out.add(box);
        }
        return out;
    }

    /**
     * The bases {x0, y0, x1, y1, side}: buildings (the enemy per AI group) that stand close together; for a side
     * without buildings its AI zones or scripted unit spawns. At most four per side.
     */
    private List<int[]> clusters() {
        List<int[]> out = new ArrayList<int[]>();
        List<int[]> zones = MapScript.baseZones(m.rest);
        for (int side = 0; side < 2; side++) {
            List<int[]> items = new ArrayList<int[]>();
            boolean[] hasGroup = new boolean[128];
            for (int[] b : m.buildings) {
                if (AowMap.isWall(b[0]) || AowMap.ownerOf(b) != side) continue;
                int[] f = AowMap.footprint(b[0]);
                int g = side == 1 ? b[3] & 127 : 0;
                hasGroup[g] = true;
                items.add(new int[]{b[1], b[2], b[1] + f[0], b[2] + f[1], g});
            }
            if (side == 1)
                for (int[] z : zones) if (z[0] < 128 && !hasGroup[z[0]]) items.add(new int[]{z[1], z[2], z[1] + z[3], z[2] + z[4], z[0]});
            if (items.isEmpty())
                for (int[] e : m.script())
                    if (e[0] == 27 && MapScript.isPlayerGroup(e[5]) == (side == 0) && in(e[1], e[2]))
                        items.add(new int[]{e[1] - 1, e[2] - 1, e[1] + 2, e[2] + 2, 0});
            for (int gap = 9; ; gap += 7) {
                List<int[]> merged = merge(items, gap, side == 1);
                if (merged.size() <= 4 || gap > 40) {
                    for (int[] r : merged) out.add(new int[]{r[0], r[1], r[2], r[3], side});
                    break;
                }
            }
        }
        if (o.buildings && o.area != null)
            out.add(new int[]{o.area[0], o.area[1], o.area[0] + o.area[2], o.area[1] + o.area[3], o.side});
        return out;
    }

    /** Centres of the bases: {x, y, side}. */
    private List<int[]> anchors() {
        List<int[]> out = new ArrayList<int[]>();
        for (int[] c : clusters()) out.add(new int[]{(c[0] + c[2]) / 2, (c[1] + c[3]) / 2, c[4]});
        return out;
    }

    private List<int[]> baseRects() { return clusters(); }

    // ---- water

    /**
     * A river that crosses the whole map between the two sides, with a few fords where it stays land. Returns the
     * water vertices ((w+1) x (h+1)), or null when there is no room for one.
     */
    private boolean[] makeRiver(List<int[]> anc, int budget) {
        final int vw = w + 1, vh = h + 1;
        double px = -1, py = -1, ex = 0, ey = 0;
        int ne = 0;
        for (int[] a : anc) {
            if (a[2] == 0 && px < 0) { px = a[0]; py = a[1]; }
            else if (a[2] == 1) { ex += a[0]; ey += a[1]; ne++; }
        }
        if (ne > 0) { ex /= ne; ey /= ne; }
        if (px < 0 && ne > 0) { px = w - ex; py = h - ey; }
        if (ne == 0 && px >= 0) { ex = w - px; ey = h - py; }
        if (px < 0 && ne == 0) { px = w * 0.2; py = h * 0.8; ex = w * 0.8; ey = h * 0.2; }
        double dx = ex - px, dy = ey - py, len = Math.sqrt(dx * dx + dy * dy);
        if (len < 6) { px = w / 2.0 - 3; py = h / 2.0 - 1; dx = 6; dy = 2; len = Math.sqrt(40); }
        double t = 0.4 + rnd.nextDouble() * 0.2;
        double cx = px + dx * t, cy = py + dy * t;
        double ux = -dy / len, uy = dx / len;                       // across the axis between the bases
        double th = (rnd.nextDouble() - 0.5) * 1.0;                 // tilt, +- 0.5 rad
        double rx = ux * Math.cos(th) - uy * Math.sin(th), ry = ux * Math.sin(th) + uy * Math.cos(th);
        double nx = -ry, ny = rx;
        int span = w + h, n = 2 * span + 1;
        double[] off = noise1(n, 12 + rnd.nextInt(10));
        double amp = 2.0 + rnd.nextDouble() * 3.0 + Math.min(w, h) / 25.0;
        double[] sx = new double[n], sy = new double[n];
        int first = -1, last = -1;
        for (int i = 0; i < n; i++) {
            double s = i - span, side = (off[i] - off[span]) * amp;
            sx[i] = cx + rx * s + nx * side;
            sy[i] = cy + ry * s + ny * side;
            if (sx[i] >= -1 && sx[i] <= w + 1 && sy[i] >= -1 && sy[i] <= h + 1) {
                if (first < 0) first = i;
                last = i;
            }
        }
        if (first < 0 || last - first < 8) return null;
        int cnt = last - first + 1;
        double hw0 = Math.max(1.0, Math.min(3.4, budget * 0.65 / (2.0 * cnt)));
        double[] wn = noise1(n, 9);
        int nf = 1 + (cnt > 80 ? 1 : 0) + (rnd.nextInt(4) == 0 ? 1 : 0);
        double[] ford = new double[nf];
        for (int k = 0; k < nf; k++) ford[k] = first + cnt * ((k + 0.5 + (rnd.nextDouble() - 0.5) * 0.5) / nf);
        double fh = 1.6 + hw0 * 0.3;
        boolean[] wetV = new boolean[vw * vh];
        fordZone = new boolean[w * h];
        for (int y = 0; y < vh; y++) {
            for (int x = 0; x < vw; x++) {
                double best = 1e18;
                int bi = first;
                for (int i = first; i <= last; i++) {
                    double ddx = sx[i] - x, ddy = sy[i] - y, dd = ddx * ddx + ddy * ddy;
                    if (dd < best) { best = dd; bi = i; }
                }
                double d = Math.sqrt(best), half = hw0 * (1 + 0.35 * wn[bi]);
                boolean atFord = false, nearFord = false;
                for (double f : ford) {
                    if (Math.abs(bi - f) <= fh) atFord = true;
                    if (Math.abs(bi - f) <= fh + 4) nearFord = true;
                }
                if (d < half && !atFord) wetV[y * vw + x] = true;
                if (nearFord && d < half + 4 && x < w && y < h) fordZone[y * w + x] = true;
            }
        }
        return wetV;
    }

    private boolean waterNear(boolean[] wetV, double x, double y, double r) {
        int vw = w + 1, vh = h + 1;
        for (int yy = Math.max(0, (int) (y - r)); yy <= Math.min(vh - 1, (int) (y + r)); yy++)
            for (int xx = Math.max(0, (int) (x - r)); xx <= Math.min(vw - 1, (int) (x + r)); xx++)
                if (wetV[yy * vw + xx] && (xx - x) * (xx - x) + (yy - y) * (yy - y) <= r * r) return true;
        return false;
    }

    private boolean cellsNear(boolean[] cells, double x, double y, double r) {
        for (int yy = Math.max(0, (int) (y - r)); yy <= Math.min(h - 1, (int) (y + r)); yy++)
            for (int xx = Math.max(0, (int) (x - r)); xx <= Math.min(w - 1, (int) (x + r)); xx++)
                if (cells[yy * w + xx] && (xx - x) * (xx - x) + (yy - y) * (yy - y) <= r * r) return true;
        return false;
    }

    /** Lakes with irregular shores, away from the bases and from other water. */
    private void makeLakes(boolean[] wetV, int budget, boolean[] avoid) {
        final int vw = w + 1, vh = h + 1;
        double[] bn = noise01(vw, vh, 4);
        double sizeF = Math.max(0.8, Math.min(1.4, Math.sqrt(w * h) / 60.0));
        int most = w * h > 3000 ? 3 : 2;
        for (int lake = 0; lake < most && budget > 10; lake++) {
            double r = (1.8 + rnd.nextDouble() * 1.6) * sizeF;
            if (w - 2 * r - 6 <= 0 || h - 2 * r - 6 <= 0) break;
            double bx = -1, by = -1;
            for (int tries = 0; tries < 60 && bx < 0; tries++) {
                double x = r + 3 + rnd.nextDouble() * (w - 2 * r - 6), y = r + 3 + rnd.nextDouble() * (h - 2 * r - 6);
                if (cellsNear(avoid, x, y, r + 2) || waterNear(wetV, x, y, r + 3)) continue;
                bx = x; by = y;
            }
            if (bx < 0) continue;
            for (int y = Math.max(0, (int) (by - r * 1.4)); y <= Math.min(vh - 1, (int) (by + r * 1.4)); y++)
                for (int x = Math.max(0, (int) (bx - r * 1.4)); x <= Math.min(vw - 1, (int) (bx + r * 1.4)); x++) {
                    double d = Math.sqrt((x - bx) * (x - bx) + (y - by) * (y - by));
                    if (d < r * (0.75 + 0.5 * bn[y * vw + x])) wetV[y * vw + x] = true;
                }
            budget -= (int) (Math.PI * r * r);
        }
    }

    /** Small ponds in the middle of large forest clumps, as in the hand made maps. */
    private int makePonds(boolean[] wetV, boolean[] forest) {
        final int vw = w + 1;
        int[] id = label(forest), size = sizes(id);
        int made = 0, limit = 1 + w * h / 2500;
        double[] bn = noise01(vw, h + 1, 3);
        for (int c = 0; c < size.length && made < limit; c++) {
            if (size[c] < 70 || rnd.nextInt(100) >= 60) continue;
            int[] dist = new int[w * h];
            Arrays.fill(dist, -1);
            int[] q = new int[w * h];
            int head = 0, tail = 0;
            for (int i = 0; i < w * h; i++) {
                if (id[i] != c) continue;
                int x = i % w, y = i / w;
                boolean edge = false;
                for (int[] d : N4) if (!in(x + d[0], y + d[1]) || id[(y + d[1]) * w + x + d[0]] != c) edge = true;
                if (edge) { dist[i] = 0; q[tail++] = i; }
            }
            int deepest = -1;
            while (head < tail) {
                int i = q[head++];
                if (deepest < 0 || dist[i] > dist[deepest]) deepest = i;
                for (int[] d : N4) {
                    int x = i % w + d[0], y = i / w + d[1];
                    if (!in(x, y)) continue;
                    int j = y * w + x;
                    if (id[j] == c && dist[j] < 0) { dist[j] = dist[i] + 1; q[tail++] = j; }
                }
            }
            if (deepest < 0 || dist[deepest] < 4) continue;
            double r = Math.min(3.2, 0.55 * dist[deepest]);
            double bx = deepest % w + 0.5, by = deepest / w + 0.5;
            for (int y = Math.max(0, (int) (by - r * 1.5)); y <= Math.min(h, (int) (by + r * 1.5)); y++)
                for (int x = Math.max(0, (int) (bx - r * 1.5)); x <= Math.min(w, (int) (bx + r * 1.5)); x++) {
                    double d = Math.sqrt((x - bx) * (x - bx) + (y - by) * (y - by));
                    if (d < r * (0.8 + 0.4 * bn[y * vw + x])) wetV[y * vw + x] = true;
                }
            made++;
        }
        return made;
    }

    // ---- roads

    /**
     * Roads that join the bases (a minimum spanning tree). Each is the cheapest route over a noisy cost field, so it
     * bends, then it is smoothed; it is drawn through the fords (cheap) and only crosses water where there is no
     * other way. Fills planRoad / roadR / mainRoute. {@code blk} (may be null) = cells a lane must not use.
     */
    private void planRoads(List<int[]> anc, boolean[] wet, boolean[] blk) {
        planRoad = new boolean[w * h];
        roadR = new double[w * h];
        mainRoute = null;
        int n = anc.size();
        if (n < 2) return;
        double[] nz = noise01(w, h, 10);
        int[] cost = new int[w * h];
        for (int i = 0; i < w * h; i++) {
            int x = i % w, y = i / w;
            int c = 2 + (int) (nz[i] * nz[i] * (mountain() ? 12 : forestLayout() ? 14 : 18));
            if (Math.min(Math.min(x, y), Math.min(w - 1 - x, h - 1 - y)) < 3) c += 6;
            if (fordZone != null && fordZone[i]) c = 1;
            if (roadBias != null) c += roadBias[i];
            if (wet != null && wet[i]) c = 90;
            if (blk != null && blk[i]) c = -1;
            cost[i] = c;
        }
        boolean[] done = new boolean[n];
        done[0] = true;
        for (int step = 1; step < n; step++) {
            int bi = -1, bj = -1;
            double bd = 1e18;
            for (int i = 0; i < n; i++) {
                if (!done[i]) continue;
                for (int j = 0; j < n; j++) {
                    if (done[j]) continue;
                    double d = Math.hypot(anc.get(i)[0] - anc.get(j)[0], anc.get(i)[1] - anc.get(j)[1]);
                    if (d < bd) { bd = d; bi = i; bj = j; }
                }
            }
            done[bj] = true;
            int from = cellOf(anc.get(bi)[0], anc.get(bi)[1]), to = cellOf(anc.get(bj)[0], anc.get(bj)[1]);
            if (from == to) continue;
            int[] c2 = cost.clone();
            c2[from] = Math.max(c2[from], 3);
            c2[to] = Math.max(c2[to], 3);
            List<Integer> path = route(c2, from, to);
            if (path == null) continue;
            boolean cross = anc.get(bi)[2] != anc.get(bj)[2];
            List<Integer> cells = addRoad(path, cross);
            if (cross && mainRoute == null) mainRoute = cells;
        }
        // one side road off the main one
        if (mainRoute != null && mainRoute.size() > 30 && (w * h >= 2000 || rnd.nextBoolean())) {
            int at = mainRoute.get(mainRoute.size() / 4 + rnd.nextInt(mainRoute.size() / 2));
            double ang = rnd.nextDouble() * Math.PI * 2, dist = 14 + rnd.nextDouble() * 12;
            int tx = (int) Math.max(3, Math.min(w - 4, at % w + Math.cos(ang) * dist));
            int ty = (int) Math.max(3, Math.min(h - 4, at / w + Math.sin(ang) * dist));
            int to = ty * w + tx;
            if ((wet == null || !wet[to]) && (blk == null || !blk[to])) {
                int[] c2 = cost.clone();
                c2[at] = Math.max(c2[at], 3);
                List<Integer> path = route(c2, at, to);
                if (path != null) addRoad(path, false);
            }
        }
    }

    /** Smooths a route into a gentle curve and marks it; returns the cells in order. */
    private List<Integer> addRoad(List<Integer> path, boolean main) {
        int n = path.size();
        double[] px = new double[n], py = new double[n];
        for (int k = 0; k < n; k++) { px[k] = path.get(k) % w + 0.5; py[k] = path.get(k) / w + 0.5; }
        for (int it = 0; it < (mountain() ? 8 : forestLayout() ? 6 : 4); it++) {
            double[] nx = px.clone(), ny = py.clone();
            for (int k = 2; k < n - 2; k++) {
                nx[k] = (px[k - 2] + px[k - 1] + px[k] + px[k + 1] + px[k + 2]) / 5;
                ny[k] = (py[k - 2] + py[k - 1] + py[k] + py[k + 1] + py[k + 2]) / 5;
            }
            px = nx; py = ny;
        }
        double[] wv = noise1(n, 8);
        List<Integer> cells = new ArrayList<Integer>();
        for (int k = 0; k < n; k++) {
            int i = cellOf((int) px[k], (int) py[k]);
            double r = forestLayout() ? (main ? 0.55 : 0.45) + 0.2 * wv[k]     // trails: narrow, about 3 cells once the ground is smoothed
                    : (main ? 1.7 : 1.4) + 0.4 * wv[k];      // 3 to 5 cells wide
            planRoad[i] = true;
            if (r > roadR[i]) roadR[i] = r;
            if (cells.isEmpty() || cells.get(cells.size() - 1) != i) cells.add(i);
        }
        return cells;
    }

    // ---- forest and rock

    /**
     * Plans forest clumps and rock. Forest = smooth noise plus a frame along the map edge, kept off the lanes and the
     * bases, then rounded off and cleaned of specks. Rock = ridges that flank the main road (with a pass), cliffs along
     * river and lake banks and a few outcrops on the edge of forest clumps.
     *
     * @param wet     water cells; @param road lane cells; @param keepOff cells nothing may stand on
     * @param soft    cells where trees are allowed but less likely (AI base zones), may be null
     * @param ford    cells near a ford (no cliffs there), may be null
     * @param blk     cells that are blocked already (objects-only mode), may be null
     */
    private void planForestRock(boolean[] wet, boolean[] road, boolean[] keepOff, boolean[] soft, boolean[] ford, boolean[] blk) {
        boolean[] cand = new boolean[w * h];
        for (int i = 0; i < w * h; i++) cand[i] = !wet[i] && !keepOff[i] && (blk == null || !blk[i]);
        double[] dRoad = distField(road, 8), dBase = distField(keepOff, 8), dWet = distField(wet, 8);
        boolean[] forest = new boolean[w * h];
        if (o.forest > 0) {
            double[] f1 = noise01(w, h, 8 + rnd.nextInt(4)), f2 = noise01(w, h, 3.5);
            double[] v = new double[w * h];
            for (int i = 0; i < w * h; i++) {
                int x = i % w, y = i / w, edge = Math.min(Math.min(x, y), Math.min(w - 1 - x, h - 1 - y));
                v[i] = 0.72 * f1[i] + 0.28 * f2[i];
                v[i] += Math.max(0, 1 - edge / 6.0) * 0.5;                          // forest frame along the map edge
                if (dRoad[i] < 4) v[i] -= (1 - dRoad[i] / 4) * 1.6;                 // lanes stay open
                if (dBase[i] < 4) v[i] -= (1 - dBase[i] / 4) * 1.6;                 // bases stay open
                if (dWet[i] < 2.5) v[i] -= 0.5; else if (dWet[i] < 7) v[i] += 0.25; // bare banks, forest a bit further out
                if (soft != null && soft[i]) v[i] -= 0.15;
            }
            double tf = threshold(v, cand, o.forest);
            for (int i = 0; i < w * h; i++) forest[i] = cand[i] && v[i] > tf;
            boolean frame = o.forest >= 10;
            for (int pass = 0; pass < 2; pass++) {       // round the outlines off
                boolean[] nx = new boolean[w * h];
                for (int y = 0; y < h; y++)
                    for (int x = 0; x < w; x++) {
                        int c = 0;
                        for (int dy = -1; dy <= 1; dy++)
                            for (int dx = -1; dx <= 1; dx++) {
                                if (dx == 0 && dy == 0) continue;
                                if (in(x + dx, y + dy) ? forest[(y + dy) * w + x + dx] : frame) c++;
                            }
                        nx[y * w + x] = cand[y * w + x] && (c >= 5 || (forest[y * w + x] && c >= 4));
                    }
                forest = nx;
            }
            for (int i = 0; i < w * h; i++) if (dRoad[i] < 2.2) forest[i] = false;
            int[] id = label(forest), size = sizes(id);
            for (int i = 0; i < w * h; i++) if (id[i] >= 0 && size[id[i]] < 10) forest[i] = false;
        }
        boolean[] rock = new boolean[w * h];
        if (o.rock > 0) {
            int ridges = Math.min(5, Math.max(1, (int) Math.round(o.rock / 5.0 * Math.sqrt(w * h) / 45.0)));
            for (int r = 0; r < ridges; r++) ridge(rock, cand, dRoad, dWet);
            double[] bn = noise01(w, h, 7);                      // long stretches of cliff along the shore
            double thr = Math.max(0.35, 0.62 - o.rock / 50.0);
            for (int i = 0; i < w * h; i++)
                if (cand[i] && dWet[i] >= 1 && dWet[i] <= 2.3 && dRoad[i] >= 3 && (ford == null || !ford[i]) && bn[i] > thr)
                    rock[i] = true;
            int[] id = label(forest), size = sizes(id);
            for (int c = 0; c < size.length; c++) {
                if (size[c] < 30 || rnd.nextInt(100) >= 35) continue;
                for (int tries = 0; tries < 30; tries++) {
                    int i = rnd.nextInt(w * h);
                    if (id[i] != c) continue;
                    int x = i % w, y = i / w;
                    boolean edge = false;
                    for (int[] d : N4) if (in(x + d[0], y + d[1]) && !forest[(y + d[1]) * w + x + d[0]]) edge = true;
                    if (!edge) continue;
                    double r = 1.6 + rnd.nextDouble();
                    for (int yy = y - 3; yy <= y + 3; yy++)
                        for (int xx = x - 3; xx <= x + 3; xx++)
                            if (in(xx, yy) && cand[yy * w + xx] && dRoad[yy * w + xx] >= 3
                                    && (xx - x) * (xx - x) + (yy - y) * (yy - y) <= r * r) rock[yy * w + xx] = true;
                    break;
                }
            }
        }
        for (int i = 0; i < w * h; i++) {
            if (rock[i]) forest[i] = false;
        }
        planForest = forest;
        planRock = rock;
    }

    /** Desert: chance (percent) that a planned wood cell gets a dead tree. */
    private static final int DEAD_DENSITY = 7;

    /**
     * Desert plan: lanes between the bases, ridges / bank rock and sparse tree areas from the river plan, plus rock
     * mesas (rounded blobs of mountain rock) kept off the lanes, the bases and the oases.
     */
    private void planDesert(List<int[]> anc, boolean[] wet, boolean[] keepOff, boolean[] soft, boolean[] blk) {
        planRoads(anc, wet, blk);
        if (mainRoute == null && blk != null) planRoads(anc, wet, null);
        planForestRock(wet, planRoad, keepOff, soft, null, blk);
        if (o.rock <= 0) return;
        boolean[] cand = new boolean[w * h];
        for (int i = 0; i < w * h; i++) cand[i] = !wet[i] && !keepOff[i] && (blk == null || !blk[i]);
        double[] dRoad = distField(planRoad, 8), dBase = distField(keepOff, 8), dWet = distField(wet, 8);
        double[] n1 = noise01(w, h, 6 + rnd.nextInt(3)), n2 = noise01(w, h, 3);
        double[] v = new double[w * h];
        for (int i = 0; i < w * h; i++) {
            v[i] = 0.75 * n1[i] + 0.25 * n2[i];
            if (dRoad[i] < 4.5 || dBase[i] < 4.5 || dWet[i] < 2.5) v[i] -= 1.5;
        }
        double t = threshold(v, cand, (int) Math.round(o.rock * 1.4));
        boolean[] mesa = new boolean[w * h];
        for (int i = 0; i < w * h; i++) mesa[i] = cand[i] && v[i] > t;
        for (int pass = 0; pass < 2; pass++) {
            boolean[] nx = new boolean[w * h];
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    int c = 0;
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dx = -1; dx <= 1; dx++)
                            if ((dx != 0 || dy != 0) && in(x + dx, y + dy) && mesa[(y + dy) * w + x + dx]) c++;
                    nx[y * w + x] = cand[y * w + x] && (c >= 5 || (mesa[y * w + x] && c >= 4));
                }
            mesa = nx;
        }
        int[] id = label(mesa), size = sizes(id);
        for (int i = 0; i < w * h; i++) {
            if (id[i] >= 0 && size[id[i]] >= 8) { planRock[i] = true; planForest[i] = false; }
        }
    }

    /** One rock ridge, beside the main road when there is one, with a pass through it. */
    private void ridge(boolean[] rock, boolean[] cand, double[] dRoad, double[] dWet) {
        for (int attempt = 0; attempt < 12; attempt++) {
            double ang = rnd.nextDouble() * Math.PI, cx, cy;
            if (mainRoute != null && mainRoute.size() > 16) {
                int k = 6 + rnd.nextInt(mainRoute.size() - 12);
                int a = mainRoute.get(k - 5), b = mainRoute.get(k + 5), c = mainRoute.get(k);
                double tx = (b % w) - (a % w), ty = (b / w) - (a / w), tl = Math.sqrt(tx * tx + ty * ty);
                if (tl < 1) continue;
                tx /= tl; ty /= tl;
                double side = rnd.nextBoolean() ? 1 : -1, dist = 5.5 + rnd.nextDouble() * 3;
                cx = c % w - ty * side * dist;
                cy = c / w + tx * side * dist;
                ang = Math.atan2(ty, tx) + (rnd.nextDouble() - 0.5) * 0.6;
            } else {
                if (w < 14 || h < 14) return;
                cx = 6 + rnd.nextDouble() * (w - 12);
                cy = 6 + rnd.nextDouble() * (h - 12);
            }
            double len = 9 + rnd.nextDouble() * 12, dx = Math.cos(ang), dy = Math.sin(ang);
            double[] wob = noise1(32, 6);
            int gapAt = len > 14 ? (int) (len * (0.3 + rnd.nextDouble() * 0.4)) : -10;
            List<Integer> cells = new ArrayList<Integer>();
            int good = 0;
            for (int s = 0; s <= (int) len; s++) {
                if (Math.abs(s - gapAt) <= 1) continue;          // a pass through the ridge
                double px = cx + dx * (s - len / 2) - dy * wob[Math.min(31, s)] * 1.6;
                double py = cy + dy * (s - len / 2) + dx * wob[Math.min(31, s)] * 1.6;
                for (int oy = 0; oy <= 1; oy++)
                    for (int ox = 0; ox <= 1; ox++) {
                        int x = (int) Math.floor(px) + ox, y = (int) Math.floor(py) + oy;
                        if (!in(x, y)) continue;
                        int i = y * w + x;
                        if (cand[i] && dRoad[i] >= 3.2 && dWet[i] >= 2) { cells.add(i); good++; }
                        else cells.add(-1);
                    }
            }
            if (cells.size() < 8 || good < 0.75 * cells.size()) continue;
            for (int i : cells) if (i >= 0) rock[i] = true;
            return;
        }
    }

    // ---- mountain layout

    // The "Mountain" layout copies the look of the hand made mountain map: a thick frame of mountains and forest along
    // the edge, a few long ridges (some curled around a lake) standing in one big open valley, the bases in open
    // pockets, and tidy roads that run through the middle of the valley between the ridges. Like the river layout it
    // is planned on cell grids first and painted afterwards.

    private boolean mountain() { return o.designed && o.layout == Options.MOUNTAIN; }

    /** Lakes of the mountain layout {x, y, rx, ry, angle}. */
    private final List<double[]> lakeSites = new ArrayList<double[]>();
    /** Most lakes {@link #makeMountainLakes} makes and the biggest one as a share of the map (the forest layout wants one or two big lakes). */
    private int lakeMax = 4;
    private double lakeAreaF = 0.022;
    private int massifs;

    private double sizeScale() { return Math.max(0.7, Math.min(1.4, Math.sqrt(w * h) / 70.0)); }

    private static double segDist(double px, double py, double ax, double ay, double bx, double by) {
        double dx = bx - ax, dy = by - ay, l2 = dx * dx + dy * dy;
        double t = l2 < 1e-9 ? 0 : Math.max(0, Math.min(1, ((px - ax) * dx + (py - ay) * dy) / l2));
        return Math.hypot(px - (ax + t * dx), py - (ay + t * dy));
    }

    /** Cells within {@code r} of the straight lines of a minimum spanning tree between the bases: the lanes that stay open. */
    private boolean[] laneMask(List<int[]> anc, double r) {
        boolean[] out = new boolean[w * h];
        int n = anc.size();
        if (n < 2) return out;
        boolean[] done = new boolean[n];
        done[0] = true;
        List<double[]> segs = new ArrayList<double[]>();
        for (int step = 1; step < n; step++) {
            int bi = -1, bj = -1;
            double bd = 1e18;
            for (int i = 0; i < n; i++) {
                if (!done[i]) continue;
                for (int j = 0; j < n; j++) {
                    if (done[j]) continue;
                    double d = Math.hypot(anc.get(i)[0] - anc.get(j)[0], anc.get(i)[1] - anc.get(j)[1]);
                    if (d < bd) { bd = d; bi = i; bj = j; }
                }
            }
            done[bj] = true;
            segs.add(new double[]{anc.get(bi)[0] + 0.5, anc.get(bi)[1] + 0.5, anc.get(bj)[0] + 0.5, anc.get(bj)[1] + 0.5});
        }
        for (int i = 0; i < w * h; i++) {
            double x = i % w + 0.5, y = i / w + 0.5;
            for (double[] sg : segs) if (segDist(x, y, sg[0], sg[1], sg[2], sg[3]) < r) { out[i] = true; break; }
        }
        return out;
    }

    /** Lakes with irregular shores (some long), away from the bases, the lanes and each other. Returns the water vertices. */
    private boolean[] makeMountainLakes(int budget, boolean[] avoid, boolean[] lane) {
        final int vw = w + 1, vh = h + 1;
        boolean[] wetV = new boolean[vw * vh];
        lakeSites.clear();
        if (budget < 12) return wetV;
        double[] bn = noise01(vw, vh, 4);
        double[] dAvoid = distField(avoid, 16), dLane = distField(lane, 16);
        int count = Math.max(1, Math.min(lakeMax, (int) Math.round(budget / (w * h * 0.025))));
        if (w * h < 1600) count = Math.min(count, 2);
        double area = Math.min(budget / (double) count, w * h * lakeAreaF);
        for (int k = 0; k < count; k++) {
            double ratio = 1.0 + rnd.nextDouble() * 1.2, ang = rnd.nextDouble() * Math.PI;
            double ca0 = Math.cos(ang), sa0 = Math.sin(ang);
            double bx = -1, by = -1, rx = 0, ry = 0, rm = 0;
            for (int shrink = 0; shrink < 4 && bx < 0; shrink++) {       // too crowded: try a smaller lake
                double a = area * Math.pow(0.65, shrink);
                ry = Math.sqrt(a / (Math.PI * ratio)); rx = ry * ratio; rm = Math.max(rx, ry);
                if (rm < 2.5 || w - 2 * rm - 8 <= 0 || h - 2 * rm - 8 <= 0) break;
                for (int tries = 0; tries < 70 && bx < 0; tries++) {
                    double x = rm + 4 + rnd.nextDouble() * (w - 2 * rm - 8), y = rm + 4 + rnd.nextDouble() * (h - 2 * rm - 8);
                    boolean bad = false;
                    for (int t = 0; t < 16 && !bad; t++) {      // the whole outline (a little wider) must clear the bases and lanes
                        double ex = rx * 1.2 * Math.cos(t * Math.PI / 8), ey = ry * 1.2 * Math.sin(t * Math.PI / 8);
                        int c = cellOf((int) (x + ex * ca0 - ey * sa0), (int) (y + ex * sa0 + ey * ca0));
                        if (dAvoid[c] < 3 || dLane[c] < 2) bad = true;
                    }
                    int c0 = cellOf((int) x, (int) y);
                    if (bad || dAvoid[c0] < 3 || dLane[c0] < 2) continue;
                    for (double[] l : lakeSites)
                        if (Math.hypot(l[0] - x, l[1] - y) < rm + Math.max(l[2], l[3]) + 6) bad = true;
                    if (bad) continue;
                    bx = x; by = y;
                }
            }
            if (bx < 0) continue;
            double ca = ca0, sa = sa0;
            for (int y = Math.max(0, (int) (by - rm * 1.5)); y <= Math.min(vh - 1, (int) (by + rm * 1.5)); y++)
                for (int x = Math.max(0, (int) (bx - rm * 1.5)); x <= Math.min(vw - 1, (int) (bx + rm * 1.5)); x++) {
                    double dx = x - bx, dy = y - by;
                    double u = (dx * ca + dy * sa) / rx, v = (-dx * sa + dy * ca) / ry;
                    if (Math.sqrt(u * u + v * v) < 0.82 + 0.36 * bn[y * vw + x]) wetV[y * vw + x] = true;
                }
            lakeSites.add(new double[]{bx, by, rx, ry, ang});
        }
        return wetV;
    }

    /** Raises {@code f} to at most {@code val} inside a soft disc: 0.5 * val at the rim, val in the middle. */
    private void stamp(double[] f, double cx, double cy, double r, double val) {
        for (int y = Math.max(0, (int) (cy - r)); y <= Math.min(h - 1, (int) (cy + r)); y++)
            for (int x = Math.max(0, (int) (cx - r)); x <= Math.min(w - 1, (int) (cx + r)); x++) {
                double d = Math.hypot(x + 0.5 - cx, y + 0.5 - cy);
                if (d >= r) continue;
                double t = 1 - (d / r) * (d / r);
                int i = y * w + x;
                f[i] = Math.max(f[i], val * (0.5 + 0.5 * t));
            }
    }

    /**
     * Plans the mountain layout: ridges and the frame become mountain (rock inside, forest on the skirt), the lanes and
     * the bases stay open, roads run through the valley. Fills planRoad / roadR / mainRoute / planForest / planRock.
     *
     * @param wet     water cells; @param keepOff cells nothing may stand on; @param soft AI base zones (may be null)
     * @param blk     cells that are blocked already (objects-only mode), may be null
     */
    private void planMountain(List<int[]> anc, boolean[] wet, boolean[] keepOff, boolean[] soft, boolean[] blk) {
        final double s = sizeScale();
        boolean[] cand = new boolean[w * h];
        for (int i = 0; i < w * h; i++) cand[i] = !wet[i] && !keepOff[i] && (blk == null || !blk[i]);
        boolean[] lane3 = laneMask(anc, 2.5), lane5 = laneMask(anc, 5.0);
        double[] dBase = distField(keepOff, 8);
        boolean[] keepNear = dilate(keepOff, 3);

        // ridges and the arcs that curl around some lakes
        double[] ridgeV = new double[w * h], rockBoost = new double[w * h];
        massifs = 0;
        List<double[]> rings = new ArrayList<double[]>(lakeSites);
        Collections.sort(rings, new Comparator<double[]>() {
            public int compare(double[] p, double[] q) { return Double.compare(q[2] * q[3], p[2] * p[3]); }
        });
        for (int r = 0; r < rings.size() && r < 2; r++) {
            if (r == 1 && rnd.nextInt(100) >= 65) break;
            double[] l = rings.get(r);
            double gap = rnd.nextDouble() * Math.PI * 2, best = 1e18;
            for (int[] a : anc) {            // the opening faces the nearest base
                double d = Math.hypot(a[0] - l[0], a[1] - l[1]);
                if (d < best) { best = d; gap = Math.atan2(a[1] - l[1], a[0] - l[0]) - l[4]; }
            }
            double off = 3.2 * s, half = 0.45 + rnd.nextDouble() * 0.2, ca = Math.cos(l[4]), sa = Math.sin(l[4]);
            double rm = Math.max(l[2], l[3]) + off;
            int steps = (int) ((2 * Math.PI - 2 * half) * rm * 2) + 1;
            for (int k = 0; k <= steps; k++) {
                double t = gap + half + (2 * Math.PI - 2 * half) * k / steps;
                double ex = (l[2] + off) * Math.cos(t), ey = (l[3] + off) * Math.sin(t);
                double px = l[0] + ex * ca - ey * sa, py = l[1] + ex * sa + ey * ca;
                double taper = Math.min(1.0, Math.min(k, steps - k) / 5.0) * 0.45 + 0.55;
                stamp(ridgeV, px, py, 3.4 * s * taper, 1.0);
                stamp(rockBoost, px, py, 3.0 * s * taper, 1.0);
            }
            massifs++;
        }
        int nSpine = Math.min(w, h) < 30 ? 0 : Math.max(1, Math.min(8, (int) Math.round(w * h / 1300.0)));
        for (int sp = 0; sp < nSpine; sp++) {
            for (int attempt = 0; attempt < 60; attempt++) {
                double x = 7 + rnd.nextDouble() * (w - 14), y = 7 + rnd.nextDouble() * (h - 14);
                int c0 = cellOf((int) x, (int) y);
                boolean nearBase = false;
                for (int[] a : anc) if (Math.hypot(a[0] - x, a[1] - y) < 9 * s) nearBase = true;
                if (nearBase || lane3[c0] || cellsNear(wet, x, y, 5)) continue;
                double ang = rnd.nextDouble() * Math.PI * 2, len = (18 + rnd.nextDouble() * 18) * s, R = (4.2 + rnd.nextDouble() * 2.8) * s;
                double[] drift = noise1(64, 10);
                int steps = (int) (len * 2);
                List<double[]> st = new ArrayList<double[]>();
                double px = x, py = y;
                for (int k = 0; k < steps; k++) {
                    ang += drift[Math.min(63, k)] * 0.10;
                    px += Math.cos(ang) * 0.5; py += Math.sin(ang) * 0.5;
                    if (!in((int) px, (int) py)) break;
                    int ci = (int) py * w + (int) px;
                    if (keepNear[ci] || wet[ci]) break;
                    double taper = Math.min(1.0, Math.min(k, steps - k) / 6.0) * 0.5 + 0.5;
                    st.add(new double[]{px, py, R * (1 + 0.3 * drift[(k + 20) % 64]) * taper});
                }
                if (st.size() <= 14) continue;
                for (double[] p : st) stamp(ridgeV, p[0], p[1], p[2], 1.0);
                massifs++;
                break;
            }
        }

        // mountain strength: frame along the edge + ridges, minus the lanes and the base pockets
        double[] frameN = noise01(w, h, 14), fine = noise01(w, h, 3.5);
        double[] v = new double[w * h];
        boolean[] elig = new boolean[w * h], struct = new boolean[w * h];
        // the slider trims the structure (frame + ridges) from its outskirts inwards; noise alone never makes a mountain.
        // When the ridges alone are too few for the wanted share (small maps, crowded bases) the frame is made thicker.
        int pct = Math.max(0, Math.min(92, (int) Math.round((o.forest + o.rock) * 1.15)));
        int nElig = 0, nStruct = 0;
        for (double frameK = 1.0; ; frameK += 0.3) {
            nElig = 0; nStruct = 0;
            for (int i = 0; i < w * h; i++) {
                int x = i % w, y = i / w, edge = Math.min(Math.min(x, y), Math.min(w - 1 - x, h - 1 - y));
                double e = (6 + 11 * frameN[i]) * Math.min(s, 1.25) * frameK;
                double fr = edge < e ? 0.15 + (e - edge) / e : 0;
                v[i] = Math.max(fr, ridgeV[i]) + 0.22 * (fine[i] - 0.5);
                if (dBase[i] < 2) v[i] = -5;
                else if (dBase[i] < 6) v[i] -= (6 - dBase[i]) * 0.2;
                if (lane3[i]) v[i] = -5;
                else if (lane5[i]) v[i] -= 0.5;
                if (soft != null && soft[i]) v[i] -= 0.3;
                elig[i] = cand[i] && v[i] > -2;
                struct[i] = elig[i] && Math.max(fr, ridgeV[i]) > 0;
                if (elig[i]) nElig++;
                if (struct[i]) nStruct++;
            }
            if (frameK >= 2.5 || 100L * nStruct >= 1.1 * pct * nElig) break;
        }
        int keepPct = nStruct == 0 ? 0 : Math.min(100, (int) Math.ceil(100.0 * pct * nElig / (100.0 * nStruct)));
        double thr = threshold(v, struct, keepPct);
        boolean[] mass = new boolean[w * h];
        for (int i = 0; i < w * h; i++) mass[i] = struct[i] && v[i] > thr;

        // roads through the middle of the valley, around the mountains
        double[] dMass = distField(mass, 6);
        roadBias = new int[w * h];
        for (int i = 0; i < w * h; i++) roadBias[i] = dMass[i] < 3 ? (int) ((3 - dMass[i]) * 3) : 0;
        boolean[] stop = mass.clone();
        if (blk != null) for (int i = 0; i < w * h; i++) if (blk[i]) stop[i] = true;
        planRoads(anc, wet, stop);
        if (mainRoute == null && anc.size() > 1) planRoads(anc, wet, blk);
        roadBias = null;
        double[] dRoad = distField(planRoad, 6);

        // round the outlines off, keep the roads clear, drop specks
        boolean frame = o.forest + o.rock >= 10;
        for (int pass = 0; pass < 2; pass++) {
            boolean[] nx = new boolean[w * h];
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    int c = 0, i = y * w + x;
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dx = -1; dx <= 1; dx++) {
                            if (dx == 0 && dy == 0) continue;
                            if (in(x + dx, y + dy) ? mass[(y + dy) * w + x + dx] : frame) c++;
                        }
                    nx[i] = elig[i] && dRoad[i] >= 2.6 && (c >= 5 || (mass[i] && c >= 4));
                }
            mass = nx;
        }
        int[] id = label(mass), size = sizes(id);
        for (int i = 0; i < w * h; i++) if (id[i] >= 0 && size[id[i]] < 12) mass[i] = false;

        // rock in the deep part and around the lakes, forest on the skirt
        boolean[] rock = new boolean[w * h], forest = new boolean[w * h];
        double[] rn = noise01(w, h, 3.5);
        double[] score = new double[w * h];
        for (int i = 0; i < w * h; i++) score[i] = 0.55 * Math.max(0, Math.min(v[i], 1.15)) / 1.15 + 0.4 * rn[i] + 0.35 * rockBoost[i];
        int rockPct = o.rock <= 0 ? 0 : o.forest <= 0 ? 100 : (int) Math.min(85, 30 + 2.5 * o.rock);
        double rt = threshold(score, mass, rockPct);
        for (int i = 0; i < w * h; i++) {
            if (!mass[i]) continue;
            if (score[i] > rt) rock[i] = true; else forest[i] = true;
        }

        // a few small woods in the valley, away from the lanes and the bases
        if (o.forest > 0) {
            double[] vn = noise01(w, h, 4.5);
            boolean[] valley = new boolean[w * h];
            for (int i = 0; i < w * h; i++) valley[i] = cand[i] && !mass[i] && dRoad[i] >= 4 && dBase[i] >= 6;
            double wt = threshold(vn, valley, 4 + o.forest / 20);
            boolean[] wood = new boolean[w * h];
            for (int i = 0; i < w * h; i++) wood[i] = valley[i] && vn[i] > wt;
            int[] wid = label(wood), wsize = sizes(wid);
            for (int i = 0; i < w * h; i++) if (wid[i] >= 0 && wsize[wid[i]] >= 6) forest[i] = true;
        }
        for (int i = 0; i < w * h; i++) {
            if (wet[i] || !cand[i]) { forest[i] = false; rock[i] = false; }
            if (rock[i]) forest[i] = false;
        }
        planForest = forest;
        planRock = rock;
    }

    // ---- canyon variant of the mountain layout
    //
    // Copies the look of the hand made "Save Roger" map: instead of one wide valley inside a thick frame of mountains, a
    // narrow winding pass (about 5 to 8 cells wide) runs from base to base, some passes loop round a mountain, a few
    // dead ends and lake bays branch off, and the mountain (forest on the skirt, rock deeper in) only fills what is
    // left between the passes. The passes are planned as smooth curves first; the mountain is everything else.

    /** Share (percent) of mountain maps that use the winding passes; the rest keep the old wide valley. */
    public static final int CANYON_PERCENT = 100;

    private boolean canyonOn;
    /** Samples of all passes {x, y, radius, pass}, in order along each pass. */
    private final List<double[]> canyonPts = new ArrayList<double[]>();
    /** Passes {first sample, last sample, kind (0 tree, 1 loop, 2 dead end), anchor a, anchor b}. */
    private final List<int[]> canyonPaths = new ArrayList<int[]>();
    /** Wide bays {x, y, radius}: round the lakes and at the end of dead ends. */
    private final List<double[]> canyonRooms = new ArrayList<double[]>();

    private static double clampD(double v, double lo, double hi) { return v < lo ? lo : v > hi ? hi : v; }

    /** Adds one pass from (ax, ay) to (bx, by): a smooth wandering curve, bowed sideways by {@code bulge} cells. */
    private void addPass(double ax, double ay, double bx, double by, double bulge, int kind, int ia, int ib, double widthK) {
        double dx = bx - ax, dy = by - ay, len = Math.hypot(dx, dy);
        if (len < 4) return;
        final double s = Math.min(1.25, sizeScale());
        double nx = -dy / len, ny = dx / len;
        int steps = (int) (len * 1.5) + 2;
        double[] nz = noise1(steps + 1, clampD(len * 0.45, 14, 40));
        double[] wn = noise1(steps + 1, 14);
        double amp = clampD(0.17 * len, 3, 12 * s), r0 = 2.9 * Math.min(s, 1.2) * widthK;
        int first = canyonPts.size();
        for (int k = 0; k <= steps; k++) {
            double t = k / (double) steps, taper = Math.pow(Math.sin(Math.PI * t), 0.6);
            double off = bulge * Math.sin(Math.PI * t) + amp * taper * nz[k];
            double px = ax + dx * t + nx * off, py = ay + dy * t + ny * off;
            double r = r0 * (1 + 0.28 * wn[k]);
            if (k > 0 && k < steps) {                    // stay inside the map and leave a frame of mountain at the edge
                double mg = r + 4;
                px = clampD(px, mg, w - 1 - mg); py = clampD(py, mg, h - 1 - mg);
            }
            canyonPts.add(new double[]{px, py, r, canyonPaths.size()});
        }
        canyonPaths.add(new int[]{first, canyonPts.size() - 1, kind, ia, ib});
    }

    /** Distance from (x, y) to the nearest pass sample that does not belong to pass {@code skip} (or lies far along it from {@code at}). */
    private double passGap(double x, double y, int skip, int at) {
        double best = 1e9;
        for (int k = 0; k < canyonPts.size(); k++) {
            double[] p = canyonPts.get(k);
            if ((int) p[3] == skip && Math.abs(k - at) < 45) continue;
            best = Math.min(best, Math.hypot(p[0] - x, p[1] - y));
        }
        return best;
    }

    /** A dead end from sample {@code from} to (ex, ey) with a round bay at its end. */
    private void addDeadEnd(int from, double ex, double ey) {
        double[] p = canyonPts.get(from);
        addPass(p[0], p[1], ex, ey, (rnd.nextDouble() - 0.5) * 4, 2, -1, -1, 0.85);
        canyonRooms.add(new double[]{ex, ey, 3.8 + rnd.nextDouble() * 1.4});
    }

    /** Plans the passes between the bases. Returns false when the map is too small or has no two bases. */
    private boolean buildCanyon(List<int[]> anc) {
        canyonPts.clear(); canyonPaths.clear(); canyonRooms.clear();
        int n = anc.size();
        if (n < 2 || Math.min(w, h) < 28) return false;
        final double s = Math.min(1.25, sizeScale());
        // minimum spanning tree between the bases
        boolean[] done = new boolean[n];
        done[0] = true;
        List<int[]> edges = new ArrayList<int[]>();
        for (int step = 1; step < n; step++) {
            int bi = -1, bj = -1;
            double bd = 1e18;
            for (int i = 0; i < n; i++) {
                if (!done[i]) continue;
                for (int j = 0; j < n; j++) {
                    if (done[j]) continue;
                    double d = Math.hypot(anc.get(i)[0] - anc.get(j)[0], anc.get(i)[1] - anc.get(j)[1]);
                    if (d < bd) { bd = d; bi = i; bj = j; }
                }
            }
            done[bj] = true;
            edges.add(new int[]{bi, bj});
        }
        // the longest edges also get a second arc on the other side: a loop round a mountain
        final List<int[]> byLen = new ArrayList<int[]>(edges);
        final List<int[]> a0 = anc;
        Collections.sort(byLen, new Comparator<int[]>() {
            public int compare(int[] p, int[] q) {
                return Double.compare(Math.hypot(a0.get(q[0])[0] - a0.get(q[1])[0], a0.get(q[0])[1] - a0.get(q[1])[1]),
                        Math.hypot(a0.get(p[0])[0] - a0.get(p[1])[0], a0.get(p[0])[1] - a0.get(p[1])[1]));
            }
        });
        int loops = 0;
        for (int[] e : byLen) {
            double ax = anc.get(e[0])[0] + 0.5, ay = anc.get(e[0])[1] + 0.5, bx = anc.get(e[1])[0] + 0.5, by = anc.get(e[1])[1] + 0.5;
            double len = Math.hypot(bx - ax, by - ay);
            boolean loop = Math.min(w, h) >= 50 && len >= 34 && loops < 2 && (loops == 0 || rnd.nextInt(100) < 55);
            double sign = rnd.nextBoolean() ? 1 : -1;
            if (loop) {
                double b = clampD(0.12 * len, 6, 13 * s);
                addPass(ax, ay, bx, by, sign * b, 0, e[0], e[1], 1.0);
                addPass(ax, ay, bx, by, -sign * b, 1, e[0], e[1], 0.9);
                loops++;
            } else {
                addPass(ax, ay, bx, by, sign * len * 0.05, 0, e[0], e[1], 1.0);
            }
        }
        if (canyonPaths.isEmpty()) return false;
        // dead ends with a bay, a few cells from the passes
        int bulk = canyonPaths.size();
        int want = w * h >= 2500 ? 1 + rnd.nextInt(2) : (rnd.nextBoolean() ? 1 : 0);
        for (int sp = 0; sp < want; sp++) {
            for (int attempt = 0; attempt < 16; attempt++) {
                int[] pp = canyonPaths.get(rnd.nextInt(bulk));
                int cnt = pp[1] - pp[0];
                int k = pp[0] + cnt / 4 + rnd.nextInt(Math.max(1, cnt / 2));
                double[] a = canyonPts.get(Math.max(pp[0], k - 4)), b = canyonPts.get(Math.min(pp[1], k + 4)), p = canyonPts.get(k);
                double tx = b[0] - a[0], ty = b[1] - a[1], tl = Math.max(1e-6, Math.hypot(tx, ty));
                double ang = Math.atan2(tx / tl, -ty / tl) + (rnd.nextBoolean() ? 0 : Math.PI) + (rnd.nextDouble() - 0.5) * 0.7;
                double len = (10 + rnd.nextDouble() * 8) * s;
                double ex = p[0] + Math.sin(ang) * len, ey = p[1] + Math.cos(ang) * len;
                if (ex < 9 || ey < 9 || ex > w - 10 || ey > h - 10) continue;
                if (passGap(ex, ey, (int) p[3], k) < 10 * Math.min(s, 1.1) + 2) continue;
                addDeadEnd(k, ex, ey);
                break;
            }
        }
        // the thickest lumps of mountain get a dead end too, so no part of the map is one big block
        int fills = 2 + w * h / 3000;
        for (int f = 0; f < fills; f++) {
            boolean[] mark = new boolean[w * h];
            for (double[] p : canyonPts) mark[cellOf((int) p[0], (int) p[1])] = true;
            for (double[] rm : canyonRooms) mark[cellOf((int) rm[0], (int) rm[1])] = true;
            double[] d = distField(mark, 18);
            int best = -1;
            double bd = 11.5 * Math.min(s, 1.2);
            for (int i = 0; i < w * h; i++) {
                int x = i % w, y = i / w;
                if (Math.min(Math.min(x, y), Math.min(w - 1 - x, h - 1 - y)) < 9) continue;
                if (d[i] > bd) { bd = d[i]; best = i; }
            }
            if (best < 0) break;
            double ex = best % w + 0.5, ey = best / w + 0.5, nd = 1e9;
            int from = -1;
            for (int k = 0; k < canyonPts.size(); k++) {
                double[] p = canyonPts.get(k);
                double dd = Math.hypot(p[0] - ex, p[1] - ey);
                if (dd < nd) { nd = dd; from = k; }
            }
            if (from < 0) break;
            double[] p = canyonPts.get(from);
            double k2 = Math.max(0.35, 1 - 5.0 / Math.max(1, nd));      // stop a little short of the middle of the lump
            addDeadEnd(from, p[0] + (ex - p[0]) * k2, p[1] + (ey - p[1]) * k2);
        }
        massifs = canyonPaths.size();
        return true;
    }

    /** Lakes in bays beside the passes (the pass itself stays dry). Returns the water vertices. */
    private boolean[] canyonLakes(int budget, boolean[] avoid) {
        final int vw = w + 1, vh = h + 1;
        boolean[] wetV = new boolean[vw * vh];
        lakeSites.clear();
        if (budget < 12 || canyonPts.isEmpty()) return wetV;
        double[] bn = noise01(vw, vh, 4);
        double[] dAvoid = distField(avoid, 16);
        int count = Math.max(1, Math.min(5, (int) Math.round(budget / (w * h * 0.02))));
        count = Math.min(count, Math.max(1, w * h / 1200));
        double area = Math.min(budget / (double) count, w * h * 0.009);
        for (int k = 0; k < count; k++) {
            double ratio = 1.0 + rnd.nextDouble() * 1.2;
            boolean placed = false;
            for (int shrink = 0; shrink < 4 && !placed; shrink++) {
                double a = area * Math.pow(0.65, shrink);
                double ry = Math.sqrt(a / (Math.PI * ratio)), rx = ry * ratio, rm = Math.max(rx, ry);
                if (rm < 2.0) break;
                double off = rm * 1.25 + 2.5, room = rm * 1.18 + 3;
                for (int tries = 0; tries < 120 && !placed; tries++) {
                    int idx = rnd.nextInt(canyonPts.size());
                    double[] p = canyonPts.get(idx);
                    int[] pp = canyonPaths.get((int) p[3]);
                    double frac = (idx - pp[0]) / (double) Math.max(1, pp[1] - pp[0]);
                    if (pp[2] != 2 && (frac < 0.2 || frac > 0.8)) continue;       // not next to a base
                    double[] pa = canyonPts.get(Math.max(pp[0], idx - 4)), pb = canyonPts.get(Math.min(pp[1], idx + 4));
                    double tx = pb[0] - pa[0], ty = pb[1] - pa[1], tl = Math.max(1e-6, Math.hypot(tx, ty));
                    double side = rnd.nextBoolean() ? 1 : -1;
                    double qx = p[0] - ty / tl * off * side, qy = p[1] + tx / tl * off * side;
                    if (qx < room + 4 || qy < room + 4 || qx > w - room - 4 || qy > h - room - 4) continue;
                    if (dAvoid[cellOf((int) qx, (int) qy)] < room + 1) continue;
                    // clear of the other passes, so a strip of mountain stays between them and the bay
                    if (passGap(qx, qy, (int) p[3], idx) < room + 3.5) continue;
                    boolean bad = false;
                    for (double[] l : lakeSites) if (Math.hypot(l[0] - qx, l[1] - qy) < room + Math.max(l[2], l[3]) * 1.2 + 6) bad = true;
                    for (double[] rm2 : canyonRooms) if (Math.hypot(rm2[0] - qx, rm2[1] - qy) < room + rm2[2] + 1) bad = true;
                    if (bad) continue;
                    double ang = Math.atan2(ty, tx) + (rnd.nextDouble() - 0.5) * 0.5;
                    double ca = Math.cos(ang), sa = Math.sin(ang);
                    for (int y = Math.max(0, (int) (qy - rm * 1.5)); y <= Math.min(vh - 1, (int) (qy + rm * 1.5)); y++)
                        for (int x = Math.max(0, (int) (qx - rm * 1.5)); x <= Math.min(vw - 1, (int) (qx + rm * 1.5)); x++) {
                            double ddx = x - qx, ddy = y - qy;
                            double u = (ddx * ca + ddy * sa) / rx, v = (-ddx * sa + ddy * ca) / ry;
                            if (Math.sqrt(u * u + v * v) < 0.82 + 0.36 * bn[y * vw + x]) wetV[y * vw + x] = true;
                        }
                    lakeSites.add(new double[]{qx, qy, rx, ry, ang});
                    canyonRooms.add(new double[]{qx, qy, room});
                    placed = true;
                }
            }
        }
        return wetV;
    }

    /** Opens the planned passes, bays and base pockets, makes everything else mountain. Fills the same plan as planMountain. */
    private void planCanyon(List<int[]> anc, boolean[] wet, boolean[] keepOff, boolean[] soft) {
        final double s = Math.min(1.25, sizeScale());
        boolean[] cand = new boolean[w * h];
        for (int i = 0; i < w * h; i++) cand[i] = !wet[i] && !keepOff[i];
        double[] en = noise01(w, h, 3.5);
        // the slider: fewer mountains = wider passes
        int pct = Math.max(0, Math.min(92, (int) Math.round((o.forest + o.rock) * 1.15)));
        double extra = clampD((80 - pct) / 8.0, 0, 6);

        boolean[] open = new boolean[w * h], centre = new boolean[w * h];
        for (double[] p : canyonPts) {
            double r = p[2] + extra * 0.5, reach = r + 1;
            centre[cellOf((int) p[0], (int) p[1])] = true;
            for (int y = Math.max(0, (int) (p[1] - reach)); y <= Math.min(h - 1, (int) (p[1] + reach)); y++)
                for (int x = Math.max(0, (int) (p[0] - reach)); x <= Math.min(w - 1, (int) (p[0] + reach)); x++) {
                    int i = y * w + x;
                    if (Math.hypot(x + 0.5 - p[0], y + 0.5 - p[1]) < r + (en[i] - 0.5) * 1.8) open[i] = true;
                }
        }
        for (double[] rm : canyonRooms) {
            double r = rm[2] + extra * 0.4, reach = r + 1;
            for (int y = Math.max(0, (int) (rm[1] - reach)); y <= Math.min(h - 1, (int) (rm[1] + reach)); y++)
                for (int x = Math.max(0, (int) (rm[0] - reach)); x <= Math.min(w - 1, (int) (rm[0] + reach)); x++) {
                    int i = y * w + x;
                    if (Math.hypot(x + 0.5 - rm[0], y + 0.5 - rm[1]) < r + (en[i] - 0.5) * 1.5) open[i] = true;
                }
        }
        List<int[]> pockets = new ArrayList<int[]>();      // each base sits in an open pocket that hugs its buildings
        for (int[] b : m.buildings) {
            int[] f = AowMap.footprint(b[0]);
            pockets.add(new int[]{b[1], b[2], b[1] + f[0], b[2] + f[1]});
        }
        for (int[] r : baseRects()) pockets.add(new int[]{r[0] + (r[2] - r[0]) / 2 - 2, r[1] + (r[3] - r[1]) / 2 - 2, r[0] + (r[2] - r[0]) / 2 + 2, r[1] + (r[3] - r[1]) / 2 + 2});
        for (int[] r : pockets) {
            for (int y = Math.max(0, r[1] - 8); y < Math.min(h, r[3] + 8); y++)
                for (int x = Math.max(0, r[0] - 8); x < Math.min(w, r[2] + 8); x++) {
                    double dx = Math.max(Math.max(r[0] - x, 0), x - r[2] + 1), dy = Math.max(Math.max(r[1] - y, 0), y - r[3] + 1);
                    if (Math.hypot(dx, dy) < 3.4 + 3.2 * en[y * w + x]) open[y * w + x] = true;
                }
        }
        boolean[] pad = dilate(keepOff, 1);
        for (int i = 0; i < w * h; i++) if (pad[i]) open[i] = true;

        // roads along the passes (dirt), the main route joins the first two sides
        planRoad = new boolean[w * h];
        roadR = new double[w * h];
        mainRoute = null;
        for (int[] pp : canyonPaths) {
            if (pp[2] == 2) continue;
            List<Integer> cells = new ArrayList<Integer>();
            double[] wv = noise1(pp[1] - pp[0] + 1, 8);
            for (int k = pp[0]; k <= pp[1]; k++) {
                double[] p = canyonPts.get(k);
                int i = cellOf((int) p[0], (int) p[1]);
                double r = (pp[2] == 0 ? 1.5 : 1.2) + 0.4 * wv[k - pp[0]];
                planRoad[i] = true;
                if (r > roadR[i]) roadR[i] = r;
                if (cells.isEmpty() || cells.get(cells.size() - 1) != i) cells.add(i);
            }
            if (pp[2] == 0 && mainRoute == null && pp[3] >= 0 && anc.get(pp[3])[2] != anc.get(pp[4])[2]) mainRoute = cells;
        }
        double[] dCen = distField(centre, 6);

        boolean[] mass = new boolean[w * h];
        for (int i = 0; i < w * h; i++) mass[i] = cand[i] && !open[i] && dCen[i] >= 1.8;

        // round the outlines off, drop thin walls and specks
        boolean frame = o.forest + o.rock >= 10;
        for (int pass = 0; pass < 3; pass++) {
            boolean[] nx = new boolean[w * h];
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    int c = 0, i = y * w + x;
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dx = -1; dx <= 1; dx++) {
                            if (dx == 0 && dy == 0) continue;
                            if (in(x + dx, y + dy) ? mass[(y + dy) * w + x + dx] : frame) c++;
                        }
                    nx[i] = cand[i] && dCen[i] >= 1.8 && (c >= 5 || (mass[i] && c >= 4));
                }
            mass = nx;
        }
        boolean[] core = new boolean[w * h];
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                boolean all = mass[y * w + x];
                for (int dy = -1; dy <= 1 && all; dy++)
                    for (int dx = -1; dx <= 1 && all; dx++)
                        if (in(x + dx, y + dy) ? !mass[(y + dy) * w + x + dx] : !frame) all = false;
                core[y * w + x] = all;
            }
        for (int y = 0; y < h; y++)
            for (int x = 0; x < w; x++) {
                int i = y * w + x;
                if (!mass[i] || core[i]) continue;
                boolean kept = false;
                for (int dy = -1; dy <= 1 && !kept; dy++)
                    for (int dx = -1; dx <= 1 && !kept; dx++) if (in(x + dx, y + dy) && core[(y + dy) * w + x + dx]) kept = true;
                if (!kept) mass[i] = false;
            }
        int[] id = label(mass), size = sizes(id);
        for (int i = 0; i < w * h; i++) if (id[i] >= 0 && size[id[i]] < 14) mass[i] = false;

        // rock deep inside, forest on the skirt
        boolean[] free = new boolean[w * h];
        for (int i = 0; i < w * h; i++) free[i] = !mass[i];
        double[] dOpen = distField(free, 12);
        boolean[] rock = new boolean[w * h], forest = new boolean[w * h];
        double[] rn = noise01(w, h, 3.5), score = new double[w * h];
        for (int i = 0; i < w * h; i++) score[i] = 0.6 * Math.min(1.15, dOpen[i] / 9.0) / 1.15 + 0.4 * rn[i];
        int rockPct = o.rock <= 0 ? 0 : o.forest <= 0 ? 100 : (int) Math.min(85, 30 + 2.5 * o.rock);
        double rt = threshold(score, mass, rockPct);
        for (int i = 0; i < w * h; i++) {
            if (!mass[i]) continue;
            if (score[i] > rt) rock[i] = true; else forest[i] = true;
        }
        // small woods in the open ground, off the road and the bases
        if (o.forest > 0) {
            double[] vn = noise01(w, h, 4.5);
            double[] dRoad = distField(planRoad, 6), dBase = distField(keepOff, 8);
            boolean[] meadow = new boolean[w * h];
            for (int i = 0; i < w * h; i++) meadow[i] = cand[i] && !mass[i] && dRoad[i] >= 3.5 && dBase[i] >= 6 && dOpen[i] >= 2;
            double wt = threshold(vn, meadow, 3 + o.forest / 25);
            boolean[] wood = new boolean[w * h];
            for (int i = 0; i < w * h; i++) wood[i] = meadow[i] && vn[i] > wt;
            int[] wid = label(wood), wsize = sizes(wid);
            for (int i = 0; i < w * h; i++) if (wid[i] >= 0 && wsize[wid[i]] >= 6) forest[i] = true;
        }
        for (int i = 0; i < w * h; i++) {
            if (wet[i] || !cand[i]) { forest[i] = false; rock[i] = false; }
            if (rock[i]) forest[i] = false;
        }
        planForest = forest;
        planRock = rock;
    }

    // ---- forest layout

    // The "Forest" layout copies the look of the hand made forest map: an island-like land with sea and bays along some
    // edges and a few lakes, thick woods made of many clumps with winding gaps between them, a big clearing around each
    // base, one or two small meadows with bare soil, and narrow trails that join the bases.

    private boolean forestLayout() { return o.designed && o.layout == Options.FOREST; }
    private boolean desert() { return o.designed && o.layout == Options.DESERT; }

    /** Share of the land the trees cover per point of the forest slider (60 -> about 40% in practice). */
    private static final double FOREST_COVER = 0.0085;

    /** Small meadows (no trees, patches of soil) of the forest layout, or null. */
    private boolean[] planMeadow;

    /** Sea along two or three edges (ragged coast with bays) plus a few lakes. Returns the water vertices. */
    private boolean[] makeCoast(int budget, boolean[] avoid, boolean[] lane3, boolean[] lane5) {
        final int vw = w + 1, vh = h + 1;
        boolean[] wetV = new boolean[vw * vh];
        lakeSites.clear();
        if (budget < 12) return wetV;
        double s = Math.max(0.6, Math.min(1.3, Math.min(w, h) / 50.0));
        int seaBudget = (int) (budget * 0.65);
        double[] en = noise01(vw, vh, 9), en2 = noise01(vw, vh, 4);
        List<Integer> edges = new ArrayList<Integer>(Arrays.asList(0, 1, 2, 3));
        Collections.shuffle(edges, rnd);
        boolean[] sea = new boolean[4];
        int nSea = 3 + (rnd.nextInt(100) < 35 ? 1 : 0);                 // surrounded by water: three edges, sometimes all four
        for (int k = 0; k < nSea; k++) sea[edges.get(k)] = true;
        double[] seaV = new double[vw * vh];
        boolean[] sel = new boolean[vw * vh];
        int nPos = 0;
        for (int y = 0; y < vh; y++)
            for (int x = 0; x < vw; x++) {
                int i = y * vw + x;
                double[] dist = {y, vh - 1 - y, x, vw - 1 - x};
                double e = (3 + 7 * en[i] + 2 * en2[i]) * s, best = 0;
                for (int k = 0; k < 4; k++) if (sea[k]) best = Math.max(best, (e - dist[k]) / e);
                seaV[i] = best + 0.8 * (en[i] - 0.5) + 0.3 * (en2[i] - 0.5);
                boolean ok = true;                                    // not next to a base, a key point or a lane
                for (int cy = y - 1; cy <= y; cy++)
                    for (int cx = x - 1; cx <= x; cx++)
                        if (in(cx, cy) && (avoid[cy * w + cx] || lane3[cy * w + cx])) ok = false;
                sel[i] = ok && best > 0.02;
                if (sel[i]) nPos++;
            }
        if (nPos > 0) {
            int pct = Math.min(100, (int) Math.ceil(100.0 * seaBudget / nPos));
            double thr = threshold(seaV, sel, pct);
            int cnt = 0;
            for (int i = 0; i < vw * vh; i++) if (sel[i] && seaV[i] > thr) { wetV[i] = true; cnt++; }
            budget -= cnt;
        }
        if (budget >= 12) {
            lakeMax = 2; lakeAreaF = 0.034;                       // forest layout: one or two big lakes, the sea does the rest
            boolean[] lakes = makeMountainLakes(budget, avoid, lane5);
            lakeMax = 4; lakeAreaF = 0.022;
            for (int i = 0; i < lakes.length; i++) if (lakes[i]) wetV[i] = true;
        }
        return wetV;
    }

    /** Land that the water cut off from every base and is small becomes water too (nothing can reach it). */
    private void dropIslands(boolean[] wetV, List<int[]> anc) {
        boolean[] land = new boolean[w * h];
        for (int i = 0; i < w * h; i++) {
            boolean wc = false;
            for (int v : cornerIdx(i)) if (wetV[v]) wc = true;
            land[i] = !wc;
        }
        int[] id = label(land), sz = sizes(id);
        boolean[] keep = new boolean[sz.length];
        for (int[] a : anc) {
            int c = cellOf(a[0], a[1]);
            if (id[c] >= 0) keep[id[c]] = true;
        }
        for (int i = 0; i < w * h; i++)
            if (id[i] >= 0 && !keep[id[i]] && sz[id[i]] < 80) for (int v : cornerIdx(i)) wetV[v] = true;
    }

    /**
     * Plans the forest layout (after the hand made forest map): wide open clearings round the bases and a meadow or two,
     * big masses of trees (each a few ten cells across, ragged, with now and then a glade) separated by narrow winding
     * trails, the trails between the bases kept clear, a few game trails through the woods and some rock outcrops.
     * Fills planRoad / roadR / mainRoute / planMeadow / planForest / planRock.
     */
    private void planWoods(List<int[]> anc, boolean[] wet, boolean[] keepOff, boolean[] soft, boolean[] blk) {
        final double s = sizeScale();
        boolean[] cand = new boolean[w * h];
        for (int i = 0; i < w * h; i++) cand[i] = !wet[i] && !keepOff[i] && (blk == null || !blk[i]);
        double[] dKeep = distField(keepOff, 8), dWet = distField(wet, 4);
        // the buildings themselves (not the scattered rally points): the clearing round a base is wide
        boolean[] bld = new boolean[w * h];
        for (int[] b : m.buildings) {
            if (o.buildings && o.replaceBuildings && !AowMap.isWall(b[0]) && AowMap.ownerOf(b) == o.side) continue;     // replaced anyway
            int[] f = AowMap.footprint(b[0]);
            mark(bld, b[1], b[2], f[0], f[1], 0);
        }
        double[] dBld = distField(bld, 12);

        // open meadows (soil patches in the middle are painted by the terrain stage)
        planMeadow = new boolean[w * h];
        double[] mn = noise01(w, h, 4);
        int nM = Math.max(1, Math.min(2, (int) Math.round(w * h / 2400.0)));
        for (int k = 0; k < nM; k++) {
            double rx = (4 + 2.5 * rnd.nextDouble()) * Math.min(s, 1.25), ry = rx * (0.7 + 0.5 * rnd.nextDouble());
            if (w - 2 * rx - 4 <= 0 || h - 2 * ry - 4 <= 0) continue;
            for (int attempt = 0; attempt < 40; attempt++) {
                double x = rx + 2 + rnd.nextDouble() * (w - 2 * rx - 4), y = ry + 2 + rnd.nextDouble() * (h - 2 * ry - 4);
                int c0 = cellOf((int) x, (int) y);
                if (!cand[c0] || dBld[c0] < 9 || dWet[c0] < 3 || cellsNear(planMeadow, x, y, Math.max(rx, ry) + 3)) continue;
                for (int cy = Math.max(0, (int) (y - ry - 2)); cy <= Math.min(h - 1, (int) (y + ry + 2)); cy++)
                    for (int cx = Math.max(0, (int) (x - rx - 2)); cx <= Math.min(w - 1, (int) (x + rx + 2)); cx++) {
                        double d = Math.hypot((cx + 0.5 - x) / rx, (cy + 0.5 - y) / ry);
                        if (d < 0.85 + 0.3 * mn[cy * w + cx] && cand[cy * w + cx]) planMeadow[cy * w + cx] = true;
                    }
                break;
            }
        }

        // narrow trails between the bases
        planRoads(anc, wet, blk);
        double[] dRoad = distField(planRoad, 4);

        // Trees go in many medium clumps spread over the whole map (not a frame along the edge), with winding gaps of 2-4
        // cells between them. Only the buildings (a few cells round them), the kept points and the roads are cleared.
        double[] cl = noise01(w, h, 5), ragged = noise01(w, h, 3.2);
        // The ground of the old enemy bases is not off limits: those buildings are replaced anyway, and a new building may
        // stand on trees (they are removed). Only what stays is kept clear: player buildings, wall zones, script cells, lanes.
        boolean[] stay = keepOff;
        boolean[] thin = new boolean[w * h];
        if (o.buildings && o.replaceBuildings) {
            stay = new boolean[w * h];
            for (int[] b : m.buildings) {
                if (!AowMap.isWall(b[0]) && AowMap.ownerOf(b) == o.side) continue;
                int[] f = AowMap.footprint(b[0]);
                mark(stay, b[1], b[2], f[0], f[1], 2);
            }
            for (int[] z : m.wallZones()) mark(stay, z[1], z[2], z[3], z[4], 1);
            for (int[] c : scriptCells) mark(stay, c[0], c[1], 1, 1, 3);
            for (int g = 0; g < 3; g++) for (int[] p : m.attackPath(g)) mark(stay, p[0], p[1], 1, 1, 1);
            for (int[] p : keptRoutePoints()) mark(stay, p[0], p[1], 1, 1, 1);
            for (int[] r : baseRects()) if (r[4] == o.side) mark(thin, r[0], r[1], r[2] - r[0], r[3] - r[1], 3);
            dKeep = distField(stay, 8);
        }
        boolean[] elig = new boolean[w * h];
        int landCells = 0, eligN = 0;
        List<Integer> pool = new ArrayList<Integer>();
        for (int i = 0; i < w * h; i++) {
            // 2-4 cells from a building, 1-2 cells from other kept points and from a trail
            elig[i] = !wet[i] && !stay[i] && (blk == null || !blk[i]) && !planMeadow[i] && dBld[i] >= 2 + 2 * cl[i] && dKeep[i] >= 1.2 + 0.6 * cl[i] && dRoad[i] >= 1.4;
            if (!wet[i]) landCells++;
            if (elig[i]) { eligN++; pool.add(i); }
        }
        boolean[] forest = new boolean[w * h];
        // share of the free ground that gets trees: slider 45 -> 46%, 60 -> 57%, 75 -> 68% (trails and glades take some back)
        double want = Math.max(0.08, Math.min(0.78, 0.18 + o.forest * 0.0072));
        if (eligN > 0 && o.forest > 0) {
            List<double[]> cs = new ArrayList<double[]>();
            final double rBase = 4.1 * Math.min(1.3, Math.max(0.85, s));
            double minScore = 1.08;                                         // clumps start well apart (gaps of 2-3 cells) and crowd in only when more is wanted
            int covered = 0, miss = 0;
            // best-candidate sampling: every new clump goes to the spot farthest from the clumps so far (even spread over
            // the whole map, no empty stretches), until the wanted share of the free ground is planted
            for (int tries = 0; tries < 12000 && covered < want * eligN && !pool.isEmpty(); tries++) {
                double bx = 0, by = 0, brx = 0, bry = 0, best = -1;
                for (int k = 0, nCand = minScore > 0.95 ? 16 : 40; k < nCand; k++) {
                    int c = pool.get(rnd.nextInt(pool.size()));
                    double x = c % w + rnd.nextDouble(), y = c / w + rnd.nextDouble();
                    double rx = rBase * (0.75 + 0.55 * rnd.nextDouble()), ry = rx * (1.25 + 0.4 * rnd.nextDouble());
                    double sc = 9;
                    for (double[] q : cs) sc = Math.min(sc, Math.hypot((x - q[0]) / (rx + q[2]), (y - q[1]) / (ry + q[3])));
                    if ((soft != null && soft[c]) || thin[c]) sc *= 0.88;             // round the enemy bases the woods are thinner
                    if (sc > best) { best = sc; bx = x; by = y; brx = rx; bry = ry; }
                }
                if (best < minScore) { if (++miss >= 8) { miss = 0; minScore -= 0.04; if (minScore < 0.6) break; } continue; }
                miss = 0;      // no room left at this spacing: allow closer clumps
                cs.add(new double[]{bx, by, brx, bry});
                for (int cy = Math.max(0, (int) (by - bry - 1)); cy <= Math.min(h - 1, (int) (by + bry + 1)); cy++)
                    for (int cx = Math.max(0, (int) (bx - brx - 1)); cx <= Math.min(w - 1, (int) (bx + brx + 1)); cx++) {
                        int i = cy * w + cx;
                        if (!elig[i] || forest[i]) continue;
                        double d = Math.hypot((cx + 0.5 - bx) / brx, (cy + 0.5 - by) / bry);
                        if (d < 0.86 + 0.6 * (ragged[i] - 0.5)) { forest[i] = true; covered++; }
                    }
            }
            // round the edges once (drops single cells and fills single holes)
            boolean[] nx = new boolean[w * h];
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    int i = y * w + x, c = 0;
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dx = -1; dx <= 1; dx++) {
                            if (dx == 0 && dy == 0) continue;
                            if (in(x + dx, y + dy) ? forest[(y + dy) * w + x + dx] : forest[i]) c++;
                        }
                    nx[i] = elig[i] && (c >= 5 || (forest[i] && c >= 4));
                }
            forest = nx;
            int[] id = label(forest), size = sizes(id);
            for (int i = 0; i < w * h; i++) if (id[i] >= 0 && size[id[i]] < 10) forest[i] = false;

            // a glade here and there inside the big masses
            double[] dOut = null;
            boolean[] notForest = new boolean[w * h];
            for (int i = 0; i < w * h; i++) notForest[i] = !forest[i];
            dOut = distField(notForest, 5);
            id = label(forest); size = sizes(id);
            for (int c = 0; c < size.length; c++) {
                if (size[c] < 120) continue;
                int nG = 1 + size[c] / 260;
                List<Integer> inner = new ArrayList<Integer>();
                for (int i = 0; i < w * h; i++) if (id[i] == c && dOut[i] >= 3.2) inner.add(i);
                for (int k = 0; k < nG && !inner.isEmpty(); k++) {
                    int at = inner.get(rnd.nextInt(inner.size()));
                    double r = 1.5 + 1.1 * rnd.nextDouble();
                    for (int yy = Math.max(0, (int) (at / w - r - 1)); yy <= Math.min(h - 1, (int) (at / w + r + 1)); yy++)
                        for (int xx = Math.max(0, (int) (at % w - r - 1)); xx <= Math.min(w - 1, (int) (at % w + r + 1)); xx++)
                            if (Math.hypot(xx - at % w, yy - at / w) < r) forest[yy * w + xx] = false;
                }
            }
        }

        // no solid blocks: a mass is at most about 5 cells thick (the deep inside becomes open ground, ragged)
        {
            boolean[] nf = new boolean[w * h];
            for (int i = 0; i < w * h; i++) nf[i] = !forest[i];
            double[] dIn = distField(nf, 4);
            double[] rg = noise01(w, h, 3);
            for (int i = 0; i < w * h; i++) if (forest[i] && dIn[i] >= 2.4 + 1.2 * rg[i]) forest[i] = false;
        }
        // game trails: cheap through the open, dear through the trees, so they wind between the masses (3 cells wide)
        int nTrail = Math.max(3, Math.min(7, w * h / 900));
        List<Integer> land = new ArrayList<Integer>();
        for (int i = 0; i < w * h; i++) if (cand[i] && dWet[i] >= 2) land.add(i);
        if (land.size() > 2) {
            int[] cost = new int[w * h];
            for (int i = 0; i < w * h; i++) cost[i] = (wet[i] || (blk != null && blk[i])) ? -1 : forest[i] ? 6 : 1;
            boolean[] trail = new boolean[w * h];
            for (int t = 0; t < nTrail; t++) {
                int a = land.get(rnd.nextInt(land.size())), b = land.get(rnd.nextInt(land.size()));
                if (Math.hypot(a % w - b % w, a / w - b / w) < 12 * s) continue;
                List<Integer> path = route(cost, a, b);
                if (path != null) for (int c : path) trail[c] = true;
            }
            // about 2-3 cells wide: the trail, its east and its south neighbour
            boolean[] wide = trail.clone();
            for (int i = 0; i < w * h; i++) {
                if (!trail[i]) continue;
                if (i % w + 1 < w) wide[i + 1] = true;
                if (i / w + 1 < h) wide[i + w] = true;
            }
            for (int i = 0; i < w * h; i++) if (wide[i]) forest[i] = false;
        }
        // very big solid masses get extra winding channels (2-3 cells wide) so units can cut through
        {
            int[] bid = label(forest), bsz = sizes(bid);
            double[] wn = noise01(w, h, 4);
            for (int c = 0; c < bsz.length; c++) {
                if (bsz[c] < 300) continue;
                List<Integer> cells = new ArrayList<Integer>();
                for (int i = 0; i < w * h; i++) if (bid[i] == c) cells.add(i);
                int[] cost = new int[w * h];
                for (int i = 0; i < w * h; i++) cost[i] = (wet[i] || (blk != null && blk[i])) ? -1 : 1 + (int) (wn[i] * 8);
                for (int k = 0, tries = 0; k < 1 + bsz[c] / 280 && tries < 30; tries++) {
                    int a = cells.get(rnd.nextInt(cells.size())), b = cells.get(rnd.nextInt(cells.size()));
                    if (Math.hypot(a % w - b % w, a / w - b / w) < 12) continue;
                    List<Integer> path = route(cost, a, b);
                    if (path == null) continue;
                    k++;
                    for (int q : path) {
                        forest[q] = false;
                        if (q % w + 1 < w) forest[q + 1] = false;
                        if (q / w + 1 < h) forest[q + w] = false;
                    }
                }
            }
        }
        int[] fid = label(forest), fsz = sizes(fid);
        for (int i = 0; i < w * h; i++) if (fid[i] >= 0 && fsz[fid[i]] < 10) forest[i] = false;

        // a few rock outcrops where the woods meet open ground
        boolean[] rock = new boolean[w * h];
        int nRock = o.rock <= 0 ? 0 : Math.max(1, o.rock / 4);
        for (int k = 0, tries = 0; k < nRock && tries < 200; tries++) {
            int c = rnd.nextInt(w * h);
            if (!cand[c] || forest[c] || dRoad[c] < 4 || dBld[c] < 6 || dWet[c] < 2 || !cellsNear(forest, c % w, c / w, 3)) continue;
            double r = 1.2 + 1.3 * rnd.nextDouble();
            for (int cy = Math.max(0, (int) (c / w - r - 1)); cy <= Math.min(h - 1, (int) (c / w + r + 1)); cy++)
                for (int cx = Math.max(0, (int) (c % w - r - 1)); cx <= Math.min(w - 1, (int) (c % w + r + 1)); cx++) {
                    int i = cy * w + cx;
                    if (cand[i] && dRoad[i] >= 2.5 && Math.hypot(cx - c % w, cy - c / w) < r) { rock[i] = true; forest[i] = false; }
                }
            k++;
        }
        for (int i = 0; i < w * h; i++) if (wet[i] || (!cand[i] && !elig[i])) { forest[i] = false; rock[i] = false; }
        // no closed ways: every stretch of open ground that is 3 cells wide must join the biggest one (carve a trail if not)
        for (int round = 0; round < 6; round++) {
            boolean[] core = new boolean[w * h];
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++) {
                    boolean ok = true;
                    for (int dy = -1; dy <= 1 && ok; dy++)
                        for (int dx = -1; dx <= 1 && ok; dx++) {
                            int xx = x + dx, yy = y + dy;
                            if (!in(xx, yy)) continue;
                            int j = yy * w + xx;
                            if (forest[j] || rock[j] || wet[j] || (blk != null && blk[j])) ok = false;
                        }
                    core[y * w + x] = ok;
                }
            int[] cid = label(core), csz = sizes(cid);
            if (csz.length < 2) break;
            int big = 0;
            for (int c = 1; c < csz.length; c++) if (csz[c] > csz[big]) big = c;
            boolean[] inBig = new boolean[w * h];
            for (int i = 0; i < w * h; i++) inBig[i] = cid[i] == big;
            int[] cost = new int[w * h];
            for (int i = 0; i < w * h; i++) cost[i] = (wet[i] || (blk != null && blk[i])) ? -1 : (forest[i] || rock[i]) ? 5 : 1;
            boolean any = false;
            for (int c = 0; c < csz.length; c++) {
                if (c == big || csz[c] < 6) continue;
                int from = -1, best = -1;
                for (int i = 0; i < w * h; i++) if (cid[i] == c) { from = i; break; }
                // nearest cell of the big area
                double bd = 1e18;
                for (int i = 0; i < w * h; i++) {
                    if (!inBig[i]) continue;
                    double d = Math.hypot(i % w - from % w, i / w - from / w);
                    if (d < bd) { bd = d; best = i; }
                }
                if (from < 0 || best < 0) continue;
                List<Integer> path = route(cost, from, best);
                if (path == null) continue;
                any = true;
                for (int q : path)
                    for (int dy = -1; dy <= 1; dy++)
                        for (int dx = -1; dx <= 1; dx++) {
                            int xx = q % w + dx, yy = q / w + dy;
                            if (in(xx, yy) && !wet[yy * w + xx]) { forest[yy * w + xx] = false; rock[yy * w + xx] = false; }
                        }
            }
            if (!any) break;
        }
        planForest = forest;
        planRock = rock;
    }

    /** Terrain + plan for the designed generator. */
    private void terrainDesigned() {
        final int vw = w + 1, vh = h + 1;
        boolean[][] z = zones();
        boolean[] protect = new boolean[w * h];
        for (int i = 0; i < w * h; i++) protect[i] = z[0][i] || z[1][i];
        List<int[]> anc = anchors();

        // water: a river across the map, then lakes with what is left of the budget
        boolean[] wetV = new boolean[vw * vh];
        int budget = w * h * o.water / 100, river = 0;
        if (forestLayout()) budget = budget * 125 / 100;        // forest layout: the map is ringed by water, give it more
        fordZone = null;
        final boolean mt = mountain(), fo = forestLayout(), de = desert();
        planMeadow = null;
        canyonOn = false;
        if (mt && (CANYON_PERCENT >= 100 || rnd.nextInt(100) < CANYON_PERCENT)) canyonOn = buildCanyon(anc);
        if (o.water > 0) {
            if (mt) {
                wetV = canyonOn ? canyonLakes(budget, dilate(protect, 3)) : makeMountainLakes(budget, dilate(protect, 3), laneMask(anc, 5.0));
            } else if (fo) {
                wetV = makeCoast(budget, dilate(protect, 1), laneMask(anc, 3.0), laneMask(anc, 3.5));
                dropIslands(wetV, anc);
            } else if (de) {
                makeLakes(wetV, Math.max(12, budget / 3), dilate(protect, 3));      // a few oases only
            } else {
                boolean[] r = makeRiver(anc, budget);
                if (r != null) for (int i = 0; i < r.length; i++) if (r[i]) { wetV[i] = true; river++; }
                makeLakes(wetV, budget - river, dilate(protect, 3));
            }
        }
        boolean[] pd = dilate(protect, 1);
        for (int i = 0; i < w * h; i++) if (pd[i]) for (int v : cornerIdx(i)) wetV[v] = false;
        boolean[] wet = new boolean[w * h];
        for (int i = 0; i < w * h; i++) for (int v : cornerIdx(i)) if (wetV[v]) wet[i] = true;

        // roads, forest and rock; ponds go into the biggest clumps
        int ponds = 0;
        if (mt) {
            if (canyonOn) planCanyon(anc, wet, z[0], z[1]); else planMountain(anc, wet, z[0], z[1], null);
        } else if (fo) {
            planWoods(anc, wet, z[0], z[1], null);
        } else if (de) {
            planDesert(anc, wet, z[0], z[1], null);
        } else {
            planRoads(anc, wet, null);
            planForestRock(wet, planRoad, z[0], z[1], fordZone, null);
            ponds = o.water > 0 ? makePonds(wetV, planForest) : 0;
        }
        if (ponds > 0) {
            for (int i = 0; i < w * h; i++) for (int v : cornerIdx(i)) if (wetV[v]) wet[i] = true;
            for (int i = 0; i < w * h; i++) if (wet[i]) { planForest[i] = false; planRock[i] = false; }
        }
        planReady = true;

        // corner levels
        int[] lv = new int[vw * vh];
        if (de) {
            // brown sand everywhere, a few scrub-grass patches; smooth() puts a green rim around the oases
            Arrays.fill(lv, SOIL);
            double[] gn = noise(vw, vh, 11);
            double tg = threshold(gn, null, Math.max(3, Math.min(30, 32 - o.dirt)));
            for (int i = 0; i < lv.length; i++) if (gn[i] > tg) lv[i] = LIGHT;
            for (int i = 0; i < w * h; i++) if (planRoad[i] || protect[i]) for (int v : cornerIdx(i)) lv[v] = SOIL;
        } else {
        Arrays.fill(lv, LIGHT);
        double[] nd = noise(vw, vh, 11), ns = noise(vw, vh, 8), bn = noise01(vw, vh, 5);
        double td = threshold(nd, null, fo ? 82 : 30);          // forest layout: mostly deep green grass, light grass only in the clearings
        boolean[] under = new boolean[vw * vh];                 // vertices of forest and rock cells (dark grass beneath)
        for (int i = 0; i < w * h; i++)
            if (planForest[i] || planRock[i]) for (int v : cornerIdx(i)) under[v] = true;
        for (int i = 0; i < lv.length; i++) if (nd[i] > td || under[i]) lv[i] = DARK;
        double[] soilNoise = ns.clone();
        double ts = threshold(soilNoise, null, fo ? (int) Math.round(o.dirt * 0.3) : o.dirt);   // forest layout: mostly green, only a little bare soil
        for (int i = 0; i < lv.length; i++) if (lv[i] == LIGHT && ns[i] > ts) lv[i] = SOIL;

        // bare soil under the bases and along the roads, with a light ring so no dark grass touches it
        boolean[] soilV = new boolean[vw * vh], ring = new boolean[vw * vh];
        for (int[] r : baseRects()) {
            for (int y = Math.max(0, r[1] - 8); y < Math.min(vh, r[3] + 9); y++)
                for (int x = Math.max(0, r[0] - 8); x < Math.min(vw, r[2] + 9); x++) {
                    double dx = Math.max(Math.max(r[0] - x, 0), x - r[2]), dy = Math.max(Math.max(r[1] - y, 0), y - r[3]);
                    double d = Math.sqrt(dx * dx + dy * dy), n = bn[y * vw + x];
                    if (fo ? (d == 0 ? n > 0.56 : d < 0.3 + 2.4 * n * n) : (d == 0 ? n > 0.45 : d < 0.4 + 1.8 * n)) soilV[y * vw + x] = true;
                    if (d < (fo ? 6 : 5)) ring[y * vw + x] = true;
                }
        }
        for (int i = 0; i < w * h; i++) {
            if (fo || !planRoad[i]) continue;                      // forest layout: trails are plain grass gaps, not dirt roads
            double r = roadR[i];
            int cx = i % w, cy = i / w;
            for (int y = Math.max(0, cy - 5); y <= Math.min(vh - 1, cy + 6); y++)
                for (int x = Math.max(0, cx - 5); x <= Math.min(vw - 1, cx + 6); x++) {
                    double d = Math.sqrt((x - cx - 0.5) * (x - cx - 0.5) + (y - cy - 0.5) * (y - cy - 0.5));
                    if (d <= r + 0.35) soilV[y * vw + x] = true;
                    else if (d <= r + 2.2) ring[y * vw + x] = true;
                }
        }
        if (planMeadow != null)
            for (int i = 0; i < w * h; i++) {
                if (!planMeadow[i]) continue;
                for (int v : cornerIdx(i)) { ring[v] = true; if (bn[v] > (fo ? 0.52 : 0.42)) soilV[v] = true; }
            }
        for (int i = 0; i < lv.length; i++) {
            if (ring[i] && lv[i] == DARK) lv[i] = LIGHT;
            if (soilV[i]) lv[i] = SOIL;
        }
        }
        for (int i = 0; i < lv.length; i++) if (wetV[i]) lv[i] = WATER;

        // land where the mission needs it, then make the levels paintable and keep every old connection
        for (int i = 0; i < w * h; i++) if (z[0][i]) setCorners(lv, i, LIGHT, false);
        for (int i = 0; i < w * h; i++) if (protect[i]) forceLand(lv, i);
        smooth(lv, vw, vh);
        int carved = carveLinks(lv, vw, vh);

        paintTiles(lv, vw, vh);
        m.forced = new boolean[w * h];
        Arrays.fill(m.forced, true);
        int water = 0, soil = 0;
        for (int i = 0; i < w * h; i++) {
            if (hasWater(lv, i)) water++;
        }
        report.add("Terrain terencana: " + (mt ? (canyonOn ? "pegunungan, jalan sempit berkelok (" + massifs + " jalur, " + lakeSites.size() + " danau)"
                : "pegunungan (" + massifs + " punggung gunung, " + lakeSites.size() + " danau)")
                : fo ? "hutan lebat dengan pesisir (" + lakeSites.size() + " danau)"
                : de ? "gurun: pasir coklat, batu gunung, pohon mati, oasis"
                : river > 0 ? "sungai dengan vadum" : "tanpa sungai")
                + (ponds > 0 ? ", " + ponds + " kolam di hutan" : "") + ", jalan antar basis, air/pantai "
                + (100 * water / (w * h)) + "% sel"
                + (carved > 0 ? ", " + carved + " jalur darat dibuat agar area tetap tersambung" : ""));
    }

    private int[] cornerIdx(int cell) {
        int x = cell % w, y = cell / w, vw = w + 1;
        return new int[]{y * vw + x, y * vw + x + 1, (y + 1) * vw + x, (y + 1) * vw + x + 1};
    }

    /** Land routes through water between key points that were connected before; returns how many were cut. */
    private int carveLinks(int[] lv, int vw, int vh) {
        int carved = 0;
        for (int round = 0; round < keys.size() + 1; round++) {
            boolean[] wet = new boolean[w * h];
            for (int i = 0; i < w * h; i++) wet[i] = hasWater(lv, i);
            int[] link = brokenLink(wet);
            if (link == null) break;
            int[] cost = new int[w * h];
            for (int i = 0; i < w * h; i++) cost[i] = wet[i] ? 12 : 2;
            int from = keyCell(keys.get(link[0])), to = keyCell(keys.get(link[1]));
            List<Integer> path = route(cost, from, to);
            if (path == null) break;
            boolean[] road = new boolean[w * h];
            for (int i : path) road[i] = true;
            road = dilate(road, 1);
            for (int i = 0; i < w * h; i++) if (road[i]) forceLand(lv, i);
            smooth(lv, vw, vh);
            carved++;
        }
        return carved;
    }


    /** Small open pockets with no key point inside (cut off from the main open ground): their free cells. */
    private boolean[] unreachablePockets(boolean[] free, boolean[] used) {
        boolean[] blk = blocked();
        int[] comp = components(blk), size = sizes(comp);
        int biggest = -1;
        for (int c = 0; c < size.length; c++) if (biggest < 0 || size[c] > size[biggest]) biggest = c;
        boolean[] key = new boolean[size.length];
        for (int[] k : keys) {
            int c = snap(blk, k[0], k[1], 6);
            if (c >= 0 && comp[c] >= 0) key[comp[c]] = true;
        }
        boolean[] mask = new boolean[w * h];
        for (int i = 0; i < w * h; i++) {
            int c = comp[i];
            if (c >= 0 && c != biggest && !key[c] && size[c] <= 250 && free[i] && !used[i]) mask[i] = true;
        }
        return mask;
    }

    /** Plan for objects when the terrain is not generated in this run: lanes follow the existing open ground. */
    private void planObjectsOnly(boolean[] blk) {
        boolean[] wet = new boolean[w * h];
        for (int i = 0; i < w * h; i++) wet[i] = has(theme.water, m.tiles[i]) || isCoast(m.tiles[i]);
        boolean[][] z = zones();
        List<int[]> anc = anchors();
        canyonOn = false;
        if (mountain()) { planMountain(anc, wet, z[0], z[1], blk); planReady = true; return; }
        if (forestLayout()) { planWoods(anc, wet, z[0], z[1], blk); planReady = true; return; }
        if (desert()) { planDesert(anc, wet, z[0], z[1], blk); planReady = true; return; }
        planRoads(anc, wet, blk);
        if (mainRoute == null) planRoads(anc, wet, null);
        planForestRock(wet, planRoad, z[0], z[1], null, blk);
        planReady = true;
    }
}
