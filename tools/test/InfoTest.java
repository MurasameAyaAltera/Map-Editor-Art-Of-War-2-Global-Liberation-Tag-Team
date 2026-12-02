import aowtool.*;
import java.nio.file.*;
import java.util.*;

/** Checks the Info menu data on the 15 stock maps and on deliberately broken edits. */
public class InfoTest {
    static int fails = 0;
    static void check(boolean ok, String what) { if (!ok) { fails++; System.out.println("FAIL: " + what); } }
    static String get(MapInfo in, String label) {
        for (String[] r : in.rows) if (r[0].equals(label)) return r[1];
        return null;
    }
    static boolean has(MapInfo in, int level, String part) {
        for (MapInfo.Item i : in.items) if (i.level == level && i.text.contains(part)) return true;
        return false;
    }

    public static void main(String[] a) throws Exception {
        String dir = a.length > 0 ? a[0] : "jar";
        for (int i = 1; i <= 15; i++) {
            String id = "map" + i;
            byte[] raw = Files.readAllBytes(Paths.get(dir, id));
            AowMap m = AowMap.parse(raw);
            byte[] before = m.toBytes();
            MapInfo in = MapInfo.of(id, m);
            check(Arrays.equals(before, m.toBytes()) && m.isUnmodified(), id + " info is read only");
            check(get(in, "Status").equals("belum diedit"), id + " status");
            // one line per map, compared with the HTML editor
            System.out.println("DATA " + id + " | " + get(in, "Run RLE").replaceAll("[^0-9/]+", " ").trim()
                    + " | " + m.objects.size() + " | " + m.buildings.size() + " | " + get(in, "Event skrip")
                    + " | " + get(in, "Titik spawn (op 27)") + " | " + get(in, "Jalur serang (bO)").replaceAll("[^0-9]+", " ").trim().replace(" 0 1 2", "")
                    + " | " + get(in, "String briefing") + " | " + raw.length
                    + " | err " + in.count(MapInfo.ERROR) + " warn " + in.count(MapInfo.WARN));

            m.set(0, 0, m.get(0, 0) == 5 ? 6 : 5);
            in = MapInfo.of(id, m);
            check(get(in, "Status").equals("sudah diedit") && has(in, MapInfo.OK, "Terrain sudah diedit"), id + " edited");

            List<int[]> ev = m.script();
            if (ev.size() <= AowMap.MAX_EVENTS - 3) {
                ev.add(new int[]{27, 1, 1, 12, 0, 0});    // crashes for the enemy
                ev.add(new int[]{27, 1, 1, 15, 0, 0});    // broken
                ev.add(new int[]{27, 1, 1, 90, 0, 0});    // nothing
                check(m.setScript(ev) == null, id + " add spawns");
                in = MapInfo.of(id, m);
                check(has(in, MapInfo.ERROR, "CRASH") && has(in, MapInfo.WARN, "zona rusak") && has(in, MapInfo.WARN, "tidak men-spawn"), id + " spawn status");
            }
            for (int g = 0; g < 3; g++) m.setAttackRoutes(g, new ArrayList<List<int[]>>());
            m.objects.add(new int[]{1, 200, 200});
            while (m.countOwner(1) <= 50) m.buildings.add(new int[]{14, 1, 1, 0});
            in = MapInfo.of(id, m);
            check(has(in, MapInfo.WARN, "Tidak ada jalur serang"), id + " no routes");
            check(has(in, MapInfo.WARN, "objek di luar"), id + " outside object");
            check(has(in, MapInfo.ERROR, "Bangunan musuh = 51"), id + " too many buildings");
            while (m.objects.size() < 7000) m.objects.add(new int[]{1, 1, 1});
            check(has(MapInfo.of(id, m), MapInfo.ERROR, "melewati buffer"), id + " too big");

            MapInfo copy = MapInfo.of(id, AowMap.parse(raw).copy());
            check(get(copy, "Status").equals("map baru/salinan"), id + " copy status");
        }
        // spawnStatus agrees with the dialog labels for every code and group
        for (int g : new int[]{0, 3, 128, 131}) for (int x = 0; x < 256; x++) {
            String l = MapScript.spawnLabel(x, g);
            int want = l.contains("CRASH") ? MapScript.SPAWN_CRASHES : l.startsWith("zona rusak") ? MapScript.SPAWN_BROKEN
                    : l.startsWith("tidak men-spawn") ? MapScript.SPAWN_NOTHING : MapScript.SPAWN_OK;
            check(MapScript.spawnStatus(x, g) == want, "status " + x + " " + g);
        }
        System.out.println(fails == 0 ? "ALL OK" : fails + " FAILURES");
        System.exit(fails == 0 ? 0 : 1);
    }
}
