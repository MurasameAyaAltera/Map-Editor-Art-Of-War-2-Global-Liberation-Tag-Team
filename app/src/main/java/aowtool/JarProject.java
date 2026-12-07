package aowtool;

import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Reads an AoW2 GC .jar, lets you edit/add maps, and writes a patched .jar. */
public class JarProject {
    public static class Entry {
        public int slot, id;
        public String name, file;
        public AowMap map;
        /** Campaign mission index 0..6 when this entry is a campaign mission edited in place (not a maps.idx custom map); else -1. */
        public int campaign = -1;
        public int origBase = -1;
    }

    static final String[] STOCK = {"Ford", "Encircled", "Crater", "Survive!", "Six Bridges", "Warpath", "Breakout",
            "Small Cross", "Two Shores", "Enemy Gates", "Op. Delta", "Save Rogers", "Spider Pass", "Skull Island", "Two Paths"};

    public static final int MAX_SLOTS = 100;

    private final LinkedHashMap<String, byte[]> files = new LinkedHashMap<String, byte[]>();
    public final List<Entry> maps = new ArrayList<Entry>();
    public int version = 0;
    private final byte[] helperClass;

    /** @param helperClass compiled crk/Maps.class (shipped with the app) */
    public JarProject(InputStream jar, byte[] helperClass) throws IOException {
        this.helperClass = helperClass;
        ZipInputStream zi = new ZipInputStream(jar);
        ZipEntry e;
        byte[] buf = new byte[8192];
        while ((e = zi.getNextEntry()) != null) {
            if (e.isDirectory()) continue;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            int n;
            while ((n = zi.read(buf)) > 0) bo.write(buf, 0, n);
            files.put(e.getName(), bo.toByteArray());
        }
        if (!files.containsKey("aow2.class") || !files.containsKey("crk/canvas.class"))
            throw new IOException("Not an Art of War 2 GC jar with the crk/canvas loader");
        loadIndex();
    }

    private JarProject(byte[] helperClass, boolean standalone) {
        this.helperClass = helperClass;
    }

    /**
     * A project with one map and no game files, for "edit map langsung" (no JAR needed). It can show and edit the
     * map, but {@link #write} refuses: there is no game to patch.
     */
    public static JarProject single(String name, String file, AowMap map) {
        JarProject p = new JarProject(null, true);
        Entry e = new Entry();
        e.slot = 0; e.id = 1; e.name = name; e.file = file; e.map = map;
        p.maps.add(e);
        return p;
    }

    /** True when no game JAR is behind this project (see {@link #single}). */
    public boolean isStandalone() {
        return !files.containsKey("aow2.class");
    }

    /** Reads the slot/id/name/file rows of a maps.idx (the maps themselves are not loaded). */
    public static List<Entry> readIndex(byte[] idx) throws IOException {
        List<Entry> out = new ArrayList<Entry>();
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(idx));
        in.readInt();
        int n = in.readShort();
        for (int i = 0; i < n; i++) {
            Entry e = new Entry();
            e.slot = in.readShort(); e.id = in.readShort(); e.name = in.readUTF(); e.file = in.readUTF();
            out.add(e);
        }
        return out;
    }

    private void loadIndex() throws IOException {
        byte[] idx = files.get("maps.idx");
        if (idx != null) {
            DataInputStream in = new DataInputStream(new ByteArrayInputStream(idx));
            version = in.readInt();
            int n = in.readShort();
            for (int i = 0; i < n; i++) {
                Entry e = new Entry();
                e.slot = in.readShort(); e.id = in.readShort(); e.name = in.readUTF(); e.file = in.readUTF();
                maps.add(e);
            }
        } else {
            for (int i = 1; i <= 15; i++) {
                if (!files.containsKey("map" + i)) continue;
                Entry e = new Entry();
                e.slot = i - 1; e.id = i; e.file = "map" + i;
                e.name = i <= STOCK.length ? STOCK[i - 1] : "Map " + i;
                maps.add(e);
            }
        }
        for (Entry e : maps) e.map = AowMap.parse(files.get(e.file));
        // campaign missions, edited in place: listed first, written back to mi(n) / m(base) (never into maps.idx)
        List<Entry> camp = new ArrayList<Entry>();
        for (int l = 0; l < CAMPAIGN.length; l++) {
            byte[] f = campaignMapFile(l);
            if (f == null) continue;
            try {
                Entry e = new Entry();
                e.slot = -1; e.id = 0; e.name = CAMPAIGN[l]; e.file = "mi" + l; e.campaign = l;
                e.origBase = files.get("mi" + l)[0] & 255;
                e.map = parseMapFile(f);
                camp.add(e);
            } catch (IOException ex) { /* leave this mission out */ }
        }
        maps.addAll(0, camp);
    }

    /** Raw bytes of any resource inside the opened jar (e.g. "i0", "d0", "ml"), or null. */
    public byte[] resource(String name) {
        return files.get(name);
    }

    /** Names of every resource in the opened jar (read-only copy, in jar order). */
    public List<String> resourceNames() {
        return new ArrayList<String>(files.keySet());
    }

    /**
     * Hook called by {@link #write} after every other resource was put in the output map and before the zip is written.
     * It may add, replace or remove entries of {@code out}. Used by the Custom Campaign patcher (Editor Stage 2);
     * null (the default) = the jar is written exactly as before.
     */
    public interface WriteHook {
        void apply(LinkedHashMap<String, byte[]> out) throws IOException;
    }

    public WriteHook writeHook;

    /** Default slot of the mod's random-map generator (crk.Maps.RSLOT) when the jar's loader does not say otherwise. */
    public static final int RANDOM_SLOT = 15;

    /**
     * Slot owned by the random-map generator: crk.Maps.RSLOT read from the jar's own loader (15 in older mod jars, 0 when the
     * random map is moved to the top of the list). The loader skips a normal map stored there and the game rewrites it at play time.
     */
    public int randomSlot() {
        byte[] m = files.get("crk/Maps.class");
        return m == null ? RANDOM_SLOT : ClassPatcher.constantInt(m, "RSLOT", RANDOM_SLOT);
    }

    /** True when the jar carries the random-map generator, so {@link #RANDOM_SLOT} must stay free for it. */
    public boolean hasRandomGen() {
        return files.containsKey("crk/RGen.class");
    }

    private boolean reserved(int slot) {
        return slot == randomSlot() && hasRandomGen();
    }

    private int freeSlot() {
        boolean[] used = new boolean[MAX_SLOTS];
        for (Entry e : maps) if (e.slot >= 0 && e.slot < MAX_SLOTS) used[e.slot] = true;
        for (int i = 0; i < MAX_SLOTS; i++) if (!used[i] && !reserved(i)) return i;
        throw new IllegalStateException("All 100 map slots are used");
    }

    public Entry add(String name, AowMap map) {
        int slot = freeSlot();
        if (name.length() > 24) name = name.substring(0, 24);
        Entry e = new Entry();
        e.slot = slot; e.id = slot + 1; e.name = name; e.file = "map" + (slot + 1); e.map = map;
        maps.add(e);
        return e;
    }

    private static boolean contains(byte[] h, String n) {
        return h != null && ClassPatcher.indexOf(h, n.getBytes()) >= 0;
    }

    /**
     * True when the jar already has its own crk/Maps loader that the game classes depend on. In the mod jar the map
     * loader class (e) calls crk/Maps.pre / onSave / loadMode / loadDone (random map + save hooks); stock jars never
     * reference crk/Maps from e. Replacing such a loader with the plain helper removes those methods and the game
     * dies with NoSuchMethodError as soon as a map is loaded, so it must be kept as it is (it reads maps.idx too).
     */
    /** Resource files of maps deleted in the editor; dropped from the saved jar. */
    private final List<String> removed = new ArrayList<String>();

    /** Stock maps (ids 1..15, wherever their slot is) cannot be deleted: the game installs them itself from its own map1..map15 files. */
    public boolean canRemove(Entry e) {
        return e.id > 15;
    }

    /** Deletes a custom map: it leaves maps.idx and its mapN file is not written to the saved jar. */
    public void remove(Entry e) {
        if (!canRemove(e)) throw new IllegalStateException("Map bawaan tidak bisa dihapus");
        maps.remove(e);
        for (Entry x : maps) if (x.file.equals(e.file)) return;   // file still used by another entry
        removed.add(e.file);
    }

    // ------------------------------------------------------------------ campaign missions

    /** Names of the 7 campaign missions (mission n = resources "mi(n-1)" + the terrain file "m(base)"). */
    public static final String[] CAMPAIGN = {"Pucallpa", "Ucayali Bank", "Miguel Capture", "Outpost", "Slaughter",
            "Siege in Gorge", "The Last Battle"};

    /**
     * Builds a skirmish-format map file ([u16 length][0xFF][terrain+objects+fog of m(base)][mi(level) without its first byte])
     * from a campaign mission. Campaign data is split in two resources: mi(level) = base byte, building list, zones, script, briefing;
     * m(base) = width, height, tileset, terrain runs, objects, fog. A custom map is the same data in one file with base = 0xFF.
     * Returns null when the opened jar has no such mission.
     */
    public byte[] campaignMapFile(int level) {
        byte[] mi = files.get("mi" + level);
        if (mi == null || mi.length < 3) return null;
        int base = mi[0] & 255;
        byte[] m = files.get("m" + base);
        if (m == null || m.length < 5) return null;
        int len = 1 + m.length + (mi.length - 1);
        byte[] out = new byte[len + 2];
        out[0] = (byte) (len >> 8); out[1] = (byte) len;
        out[2] = (byte) 0xFF;
        System.arraycopy(m, 0, out, 3, m.length);
        System.arraycopy(mi, 1, out, 3 + m.length, mi.length - 1);
        return out;
    }

    /**
     * Writes edited campaign missions back: the merged map is split again into m(base) (terrain, objects, fog) and
     * mi(level) (base byte + buildings, zones, script, briefing). Several missions can share one m file (Outpost and
     * Slaughter both use m3); a mission whose terrain changed while another mission still uses the same m file gets
     * a new m file, so the other mission is not altered.
     */
    private void writeCampaign(Map<String, byte[]> o) {
        int nextM = 0;
        for (String k : files.keySet())
            if (k.matches("m[0-9]+")) nextM = Math.max(nextM, Integer.parseInt(k.substring(1)) + 1);
        for (Entry e : maps) {
            if (e.campaign < 0) continue;
            byte[] f = e.map.toBytes();
            int w = f[3] & 255, h = f[4] & 255;
            int nruns = ((f[6] & 255) << 8) | (f[7] & 255);
            int p = 8 + nruns * 2;
            int nobj = ((f[p] & 255) << 8) | (f[p + 1] & 255);
            p += 2 + nobj * 3;
            int end = p + h * ((w - 1) / 32 + 1) * 4;
            byte[] m = Arrays.copyOfRange(f, 3, end);
            byte[] origM = files.get("m" + e.origBase);
            int base = e.origBase;
            if (origM == null || !Arrays.equals(m, origM)) {
                boolean shared = false;
                for (Entry x : maps) if (x != e && x.campaign >= 0 && x.origBase == e.origBase) shared = true;
                if (shared) base = nextM++;
                o.put("m" + base, m);
            }
            byte[] mi = new byte[1 + f.length - end];
            mi[0] = (byte) base;
            System.arraycopy(f, end, mi, 1, f.length - end);
            o.put("mi" + e.campaign, mi);
        }
    }

    /** True when campaign mission {@code level} (0..6) can be read from the opened jar. */
    public boolean hasCampaign(int level) {
        return !isStandalone() && campaignMapFile(level) != null;
    }

    /** Copies campaign mission {@code level} (0..6) into a new custom map slot; the campaign itself is left untouched. */
    public Entry addCampaign(int level, String name) throws IOException {
        byte[] f = campaignMapFile(level);
        if (f == null) throw new IOException("Misi kampanye " + (level + 1) + " tidak ada di JAR ini");
        AowMap m = parseMapFile(f);
        return add(name, m);
    }

    /** Parses and sanity-checks a raw map file (the \"Ekspor map\" output / a mapN resource: [u16 length][map bytes]). */
    public static AowMap parseMapFile(byte[] file) throws IOException {
        if (file == null || file.length < 12) throw new IOException("File terlalu kecil untuk file map");
        AowMap m;
        try {
            m = AowMap.parse(file);
        } catch (RuntimeException ex) {
            throw new IOException("Bukan file map AoW2 yang valid (" + ex.getClass().getSimpleName() + ")");
        }
        if (!m.structured) throw new IOException("Struktur map tidak dikenali (blok bangunan tidak ditemukan)");
        if (m.width < 1 || m.height < 1) throw new IOException("Ukuran map tidak valid");
        return m;
    }

    private boolean keepOwnMapsLoader() {
        return files.containsKey("crk/Maps.class") && contains(files.get("e.class"), "crk/Maps");
    }

    /** True when any map holds a building with the owner-flip flag (player-owned red-type building). */
    public boolean hasFlippedBuildings() {
        for (Entry e : maps) for (int[] bl : e.map.buildings) if ((bl[3] & AowMap.OWNER_FLIP) != 0 && !AowMap.isWall(bl[0])) return true;
        return false;
    }

    /** True when any map holds an enemy-owned Infantry Center / Vehicle Factory (kind 2 / 3 with the owner-flip flag): needs ClassPatcher.patchEnemyProduction. */
    public boolean hasEnemyProducers() {
        for (Entry e : maps) for (int[] bl : e.map.buildings) if ((bl[3] & AowMap.OWNER_FLIP) != 0 && (bl[0] == 2 || bl[0] == 3)) return true;
        return false;
    }

    /** True when any script has an op 27 spawn event with the unit-list swap flag (group byte bit 7). */
    public boolean hasSwappedSpawns() {
        for (Entry e : maps) for (int[] ev : MapScript.events(e.map.rest)) if (ev[0] == 27 && (ev[5] & MapScript.SPAWN_SWAP) != 0) return true;
        return false;
    }

    public void write(OutputStream out) throws IOException {
        if (isStandalone()) throw new IOException("Tidak ada JAR yang dibuka (mode edit map langsung hanya menyimpan file map)");
        LinkedHashMap<String, byte[]> o = new LinkedHashMap<String, byte[]>(files);
        for (String f : removed) o.remove(f);   // deleted maps (a map added later under the same name is put back below)
        o.put("aow2.class", ClassPatcher.patchAow2(files.get("aow2.class")));
        if (!keepOwnMapsLoader()) o.put("crk/Maps.class", ClassPatcher.asVersion49(helperClass));
        // a map left on the random-map slot (saved by an older editor) would be ignored by the game: move it to a free slot
        for (Entry e : maps) {
            if (e.campaign >= 0 || !reserved(e.slot)) continue;
            String old = e.file;
            e.slot = freeSlot(); e.id = e.slot + 1; e.file = "map" + (e.slot + 1);
            boolean shared = false;
            for (Entry x : maps) if (x != e && x.file.equals(old)) shared = true;
            if (!shared && !old.equals(e.file)) o.remove(old);
        }
        // owner flag (group byte bit 7): lets a map hold player-owned "red" buildings, needs the patched map loader in class e
        byte[] loader = files.get("e.class");
        if (loader != null) {
            try {
                o.put("e.class", ClassPatcher.patchOwnerFlag(loader));
            } catch (IOException ex) {
                if (hasFlippedBuildings())
                    throw new IOException("Peta berisi bangunan ungu versi pemain (tipe 8-14) tetapi pemuat peta game tidak bisa dipatch: " + ex.getMessage());
                // no flipped building anywhere: the stock loader is enough
            }
        }
        // spawn flag (group byte bit 7 of an op 27 event): player-owned units of the enemy (red) types, needs the patched script runner in class h
        byte[] runner = files.get("h.class");
        if (runner != null) {
            byte[] patched = runner;
            try {
                patched = ClassPatcher.patchSpawnFlag(patched);
            } catch (IOException ex) {
                if (hasSwappedSpawns())
                    throw new IOException("Skrip berisi spawn unit merah untuk pemain (grup 128+) tetapi pemuat skrip game tidak bisa dipatch: " + ex.getMessage());
            }
            // AI production for enemy-owned player-type buildings (Infantry Center / Vehicle Factory), same class h
            try {
                patched = ClassPatcher.patchEnemyProduction(patched);
            } catch (IOException ex) {
                if (hasEnemyProducers())
                    throw new IOException("Peta berisi Infantry Center / Vehicle Factory milik musuh (tipe 102 / 103) tetapi kode produksi AI game tidak bisa dipatch: " + ex.getMessage());
            }
            if (patched != runner) o.put("h.class", patched);
        }
        ByteArrayOutputStream ib = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(ib);
        d.writeInt(version + 1);
        int nCustom = 0;
        for (Entry e : maps) if (e.campaign < 0) nCustom++;
        d.writeShort(nCustom);
        Passability pass = null;
        try {
            byte[] d0 = files.get("d0"), ml = files.get("ml");
            if (d0 != null && ml != null) pass = new Passability(d0, ml);
        } catch (IOException ex) { /* leave the walkability bits as they are */ }
        for (Entry e : maps) {
            e.map.syncPassability(pass);   // water -> land (and objects added/removed) must also change the blocked bits
            if (e.campaign >= 0) continue;
            d.writeShort(e.slot); d.writeShort(e.id); d.writeUTF(e.name); d.writeUTF(e.file);
            o.put(e.file, e.map.toBytes());
        }
        writeCampaign(o);
        o.put("maps.idx", ib.toByteArray());
        if (writeHook != null) writeHook.apply(o);   // Custom Campaign (cc/*, patched classes): Editor Stage 2
        ZipOutputStream zo = new ZipOutputStream(out);
        // manifest first, as the spec asks
        if (o.containsKey("META-INF/MANIFEST.MF")) put(zo, "META-INF/MANIFEST.MF", o.remove("META-INF/MANIFEST.MF"));
        for (Map.Entry<String, byte[]> en : o.entrySet()) put(zo, en.getKey(), en.getValue());
        zo.finish();
        zo.flush();
    }

    private static void put(ZipOutputStream z, String n, byte[] b) throws IOException {
        ZipEntry e = new ZipEntry(n);
        z.putNextEntry(e); z.write(b); z.closeEntry();
    }
}
