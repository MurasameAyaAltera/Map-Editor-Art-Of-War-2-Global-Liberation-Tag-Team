package aowtool;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Summary table and loader validation of one map (the "Info" menu), following the Info tab of
 * "Art of War 2 Map Editor GlobalC 1.7". Read only: the map is not changed.
 */
public final class MapInfo {
    public static final int OK = 0, WARN = 1, ERROR = 2;
    /** Size above which a warning is shown, before the hard limit {@link AowMap#MAX_FILE_BYTES}. */
    private static final int NEAR_LIMIT = 19000;

    public static final class Item {
        public final int level;
        public final String text;
        Item(int level, String text) { this.level = level; this.text = text; }
    }

    /** {label, value} */
    public final List<String[]> rows = new ArrayList<String[]>();
    public final List<Item> items = new ArrayList<Item>();

    private MapInfo() {}

    public int count(int level) {
        int n = 0;
        for (Item i : items) if (i.level == level) n++;
        return n;
    }

    private void row(String label, Object value) { rows.add(new String[]{label, String.valueOf(value)}); }
    private void add(int level, String text) { items.add(new Item(level, text)); }
    private static String num(int n) { return String.format(new Locale("id", "ID"), "%,d", n); }

    public static MapInfo of(String file, AowMap m) {
        MapInfo in = new MapInfo();
        int cells = m.width * m.height;

        byte[] bytes = null;
        try { bytes = m.toBytes(); } catch (RuntimeException e) { /* reported below */ }
        int runs = 0, covered = 0;
        if (bytes != null) {
            runs = AowMap.u16(bytes, 6);
            for (int i = 0; i < runs; i++) covered += bytes[8 + 2 * i] & 255;
        }

        int player = 0, enemy = 0, walls = 0, outB = 0, outO = 0;
        for (int[] b : m.buildings) {
            if (AowMap.isWall(b[0])) walls++;
            else if (AowMap.ownerOf(b) == 0) player++;
            else enemy++;
            if (b[1] >= m.width || b[2] >= m.height) outB++;
        }
        for (int[] o : m.objects) if (o[1] >= m.width || o[2] >= m.height) outO++;

        boolean scriptOk = m.scriptEditable();
        List<int[]> script = m.script();
        int spawns = 0;
        for (int[] e : script) if (e[0] == 27) spawns++;
        int[] routes = new int[3];
        int outPoints = 0, shortRoutes = 0;
        for (int g = 0; g < 3; g++) {
            List<List<int[]>> rs = m.attackRoutes(g);
            routes[g] = rs.size();
            for (List<int[]> r : rs) {
                if (r.size() < 2) shortRoutes++;
                for (int[] q : r) if (q[0] >= m.width || q[1] >= m.height) outPoints++;
            }
        }
        List<String> text = m.briefing();
        int roundTrip = m.roundTrip();
        // AI zones (hC): where the AI places and rebuilds its buildings
        int[][] zc = new int[2][3];
        int zoneOut = 0, zoneEmpty = 0, zoneFull = 0;
        List<int[]> zones = m.aiZones();
        for (int[] z : zones) {
            zc[z[0]][z[1]]++;
            if (z[4] == 0 || z[5] == 0) zoneEmpty++;
            else if (z[2] + z[4] > m.width || z[3] + z[5] > m.height) zoneOut++;
        }
        for (int s = 0; s < 2; s++) for (int g = 0; g < 3; g++) if (zc[s][g] > MapScript.MAX_ZONES_PER_LIST) zoneFull++;

        in.row("File", file);
        in.row("Dimensi", m.width + " × " + m.height + " tile");
        in.row("Set terrain", m.tileset == 0 ? "0 (ambang blok 211)" : m.tileset == 1 ? "1 (ambang blok 191)" : String.valueOf(m.tileset));
        in.row("Run RLE", bytes == null ? "-" : runs + " tersimpan · cakupan " + covered + "/" + cells);
        in.row("Objek", m.objects.size());
        in.row("Bangunan", m.buildings.size() + " (pemain: " + player + " · musuh: " + enemy + " · tembok: " + walls + ")");
        in.row("Event skrip", scriptOk ? script.size() + " / " + AowMap.MAX_EVENTS : "tidak dikenali");
        in.row("Titik spawn (op 27)", scriptOk ? String.valueOf(spawns) : "tidak dikenali");
        in.row("Jalur serang (bO)", scriptOk ? routes[0] + " · " + routes[1] + " · " + routes[2] + " jalur (grup 0/1/2)" : "tidak dikenali");
        in.row("Zona AI (hC)", scriptOk ? "set 0: " + zc[0][0] + " · " + zc[0][1] + " · " + zc[0][2]
                + "  set 1: " + zc[1][0] + " · " + zc[1][1] + " · " + zc[1][2] + " (grup 0/1/2)" : "tidak dikenali");
        in.row("String briefing", text == null ? "tidak dikenali" : String.valueOf(text.size()));
        in.row("Ukuran encode", bytes == null ? "gagal" : num(bytes.length) + " / " + num(AowMap.MAX_FILE_BYTES) + " byte");
        in.row("Round-trip", roundTrip == 0 ? "byte-identik" : roundTrip == 1 ? "isi sama (byte berbeda)"
                : roundTrip == 3 ? "map baru/salinan, tulis ulang sama" : "BERBEDA");
        in.row("Status", roundTrip == 3 || (roundTrip == 2 && !m.hasOriginal()) ? "map baru/salinan"
                : m.isUnmodified() ? "belum diedit" : "sudah diedit");

        if (bytes == null) in.add(ERROR, "Encode gagal: ada daftar yang melewati batas format map.");
        else if (bytes.length > AowMap.MAX_FILE_BYTES) in.add(ERROR, "Ukuran " + num(bytes.length) + " byte melewati buffer RecordStore "
                + num(AowMap.MAX_FILE_BYTES) + " byte: game tidak bisa memuat map ini.");
        else if (bytes.length > NEAR_LIMIT) in.add(WARN, "Ukuran " + num(bytes.length) + " byte, dekat batas " + num(AowMap.MAX_FILE_BYTES) + " byte.");
        else in.add(OK, "Ukuran encode " + num(bytes.length) + " byte, aman di bawah " + num(AowMap.MAX_FILE_BYTES) + ".");
        if (roundTrip == 2) in.add(ERROR, "Round-trip BERBEDA: isi map berubah saat ditulis lalu dibaca ulang.");
        if (!m.structured) in.add(ERROR, "Struktur map tidak dikenali (blok bangunan tidak ditemukan).");
        else if (!scriptOk) in.add(ERROR, "Data skrip dan jalur serang tidak dikenali.");
        else if (text == null) in.add(WARN, "Teks briefing tidak dikenali.");
        if (player > AowMap.MAX_PER_OWNER) in.add(ERROR, "Bangunan pemain = " + player + ": game maksimal "
                + AowMap.MAX_PER_OWNER + " per pihak, sisanya tidak muncul.");
        if (enemy > AowMap.MAX_PER_OWNER) in.add(ERROR, "Bangunan musuh = " + enemy + ": game maksimal "
                + AowMap.MAX_PER_OWNER + " per pihak, sisanya tidak muncul.");
        if (m.buildings.size() > 255) in.add(ERROR, "Daftar bangunan " + m.buildings.size() + " > 255 (batas format map).");
        if (script.size() > AowMap.MAX_EVENTS) in.add(ERROR, "Event skrip " + script.size() + " > " + AowMap.MAX_EVENTS + " (batas game).");

        for (int i = 0; i < script.size(); i++) {
            int[] e = script.get(i);
            if (e[0] != 27) continue;
            String who = "Event spawn #" + (i + 1) + " (A " + e[3] + ", grup " + e[5] + ")";
            switch (MapScript.spawnStatus(e[3], e[5])) {
                case MapScript.SPAWN_CRASHES:
                    in.add(ERROR, who + " membuat game CRASH. Ganti A ke nilai valid (0-11, 30-41, 60-71)."); break;
                case MapScript.SPAWN_BROKEN:
                    in.add(WARN, who + " ada di zona rusak: jenis dan jumlah unit tidak terprediksi. Nilai valid: 0-11, 30-41, 60-71."); break;
                case MapScript.SPAWN_NOTHING:
                    in.add(WARN, who + " tidak men-spawn apa pun (A >= 90 tidak dipakai game)."); break;
                default: break;
            }
        }
        // enemy-owned Infantry Center (2) / Vehicle Factory (3): produced by the AI only with the "produksi AI" game patch,
        // and (like Barracks / Factory) only for groups that have an op 20 event ("AI: atur jenis unit produksi grup")
        int[] prod = new int[3];
        int prodTotal = 0;
        for (int[] bl : m.buildings) {
            if (AowMap.isWall(bl[0]) || (bl[3] & AowMap.OWNER_FLIP) == 0 || (bl[0] != 2 && bl[0] != 3)) continue;
            prodTotal++;
            int g = AowMap.groupOf(bl);
            if (g >= 0 && g < 3) prod[g]++;
        }
        if (prodTotal > 0) {
            in.add(WARN, prodTotal + " Infantry Center / Vehicle Factory milik musuh (tipe 102 / 103): hanya memproduksi unit di JAR yang"
                    + " memuat patch 'produksi AI' (dipasang otomatis saat Simpan JAR). Butuh listrik musuh cukup.");
            for (int g = 0; g < 3; g++) {
                if (prod[g] == 0) continue;
                boolean spawn = false;
                for (int[] e : script) if (e[0] == 20 && (e[5] & 127) == g) spawn = true;
                if (scriptOk && !spawn)
                    in.add(WARN, "Grup " + g + " punya " + prod[g] + " bangunan produksi musuh tipe pemain tetapi tidak ada event op 20 (atur jenis unit produksi grup) untuk grup itu: produksinya tidak aktif.");
            }
        }
        if (outB > 0) in.add(WARN, outB + " bangunan di luar batas peta: dilewati game.");
        if (outO > 0) in.add(WARN, outO + " objek di luar batas peta: dilewati game.");
        if (scriptOk && enemy > 0) {
            if (routes[0] + routes[1] + routes[2] == 0)
                in.add(WARN, "Tidak ada jalur serang sama sekali (bO grup 0-2 semua 0): AI musuh tidak akan mengirim gelombang serangan. Tambahkan lewat menu Route.");
            else for (int g = 0; g < 3; g++)
                if (routes[g] == 0) in.add(WARN, "Grup musuh " + g + " tidak punya jalur serang (bO=0): grup itu tidak akan menyerang; grup lain tetap bisa.");
        }
        if (zoneFull > 0) in.add(ERROR, zoneFull + " daftar zona AI berisi lebih dari " + MapScript.MAX_ZONES_PER_LIST
                + " persegi: game memuatnya ke array 5 persegi, jadi map gagal dimuat. Hapus lewat mode Zone.");
        if (zoneEmpty > 0) in.add(WARN, zoneEmpty + " zona AI berlebar atau bertinggi 0: bila AI memilihnya, game membagi dengan nol dan bisa crash. Hapus atau perbesar lewat mode Zone.");
        if (zoneOut > 0) in.add(WARN, zoneOut + " zona AI keluar dari batas peta: AI bisa menaruh bangunan di luar peta.");
        if (outPoints > 0) in.add(WARN, outPoints + " titik jalur serang di luar batas peta: perilakunya di game belum terverifikasi.");
        if (shortRoutes > 0) in.add(WARN, shortRoutes + " jalur serang punya kurang dari 2 titik: beri minimal titik awal dan titik target.");
        if (bytes != null && covered < cells) in.add(WARN, "RLE mencakup " + covered + "/" + cells
                + " tile (selisih di ekor, ditoleransi game).");
        if (m.terrainEdited()) in.add(OK, "Terrain sudah diedit.");
        if (in.count(WARN) == 0 && in.count(ERROR) == 0) in.add(OK, "Semua batas loader lolos.");
        return in;
    }
}
