import aowtool.*;
import java.nio.file.*;
import java.util.*;

/**
 * Checks AI zone (hC) reading and writing on the 15 stock maps: no-op edits are byte-identical, real edits re-parse,
 * everything after the zones (wall zones, rally points, routes, script, briefing) stays untouched, and the limits
 * (5 per list, inside the map, at least 1x1, 20000 bytes) are enforced with the map left unchanged.
 * Usage: ZoneTest [folder with map1..map15]
 */
public class ZoneTest {
    static int fails = 0;
    static void check(boolean ok, String what) { if (!ok) { fails++; System.out.println("FAIL: " + what); } }

    static String routesOf(AowMap m) {
        StringBuilder sb = new StringBuilder();
        for (int g = 0; g < 3; g++) {
            for (List<int[]> r : m.attackRoutes(g)) for (int[] q : r) sb.append(q[0]).append(',').append(q[1]).append(';');
            for (int[] q : m.attackPath(g)) sb.append(q[0]).append(',').append(q[1]).append('|');
        }
        return sb.toString();
    }

    public static void main(String[] a) throws Exception {
        String dir = a.length > 0 ? a[0] : "jar";
        for (int i = 1; i <= 15; i++) {
            String tag = "map" + i;
            byte[] raw = Files.readAllBytes(Paths.get(dir, tag));
            AowMap m = AowMap.parse(raw);
            check(m.scriptEditable(), tag + " editable");
            List<int[]> zs = m.aiZones();
            int[][] cnt = new int[2][3];
            for (int[] z : zs) cnt[z[0]][z[1]]++;
            System.out.println(tag + " " + m.width + "x" + m.height + " zones=" + zs.size()
                    + " set0=" + Arrays.toString(cnt[0]) + " set1=" + Arrays.toString(cnt[1]));

            // same zones back: nothing changes
            check(m.setAiZones(zs) == null, tag + " set same zones");
            check(m.isUnmodified(), tag + " untouched after same-value edit");
            check(Arrays.equals(m.toBytes(), raw), tag + " bytes identical");

            // every stock zone lies inside its map and is at least 1x1
            for (int[] z : zs)
                check(z[4] >= 1 && z[5] >= 1 && z[2] + z[4] <= m.width && z[3] + z[5] <= m.height, tag + " stock zone inside map");

            String before = routesOf(m);
            int scriptN = m.script().size();
            List<int[]> walls = m.wallZones();
            List<String> brief = m.briefing();

            // real edit: add a zone to set 1 / group 2, resize the first existing one
            List<int[]> edit = m.aiZones();
            edit.add(new int[]{1, 2, 3, 4, 5, 6});
            if (!zs.isEmpty()) { int[] f = edit.get(0); f[4] = Math.max(1, f[4] - 1); }
            check(m.setAiZones(edit) == null, tag + " add zone");
            AowMap r = AowMap.parse(m.toBytes());
            List<int[]> back = r.aiZones();
            check(back.size() == zs.size() + 1, tag + " zone count after reparse");
            boolean found = false;
            for (int[] z : back) if (z[0] == 1 && z[1] == 2 && z[2] == 3 && z[3] == 4 && z[4] == 5 && z[5] == 6) found = true;
            check(found, tag + " new zone content");
            if (!zs.isEmpty()) {
                int[] f0 = zs.get(0);
                boolean resized = false;
                for (int[] z : back) if (z[0] == f0[0] && z[1] == f0[1] && z[2] == f0[2] && z[3] == f0[3] && z[4] == Math.max(1, f0[4] - 1)) resized = true;
                check(resized, tag + " resized zone");
            }
            check(routesOf(r).equals(before), tag + " routes and rally points untouched");
            check(r.script().size() == scriptN, tag + " script untouched");
            check(r.wallZones().size() == walls.size(), tag + " wall zones untouched");
            check(brief == null || brief.equals(r.briefing()), tag + " briefing untouched");
            check(r.buildings.size() == m.buildings.size() && Arrays.equals(r.tiles, m.tiles), tag + " buildings and terrain untouched");

            // remove everything: all six lists empty, the rest still parses
            check(m.setAiZones(new ArrayList<int[]>()) == null, tag + " clear zones");
            AowMap e = AowMap.parse(m.toBytes());
            check(e.aiZones().isEmpty() && routesOf(e).equals(before) && e.script().size() == scriptN, tag + " cleared map re-parses");

            // limits: the map is unchanged after a refusal
            byte[] ok = m.toBytes();
            List<int[]> six = new ArrayList<int[]>();
            for (int k = 0; k < 6; k++) six.add(new int[]{0, 1, 0, 0, 1, 1});
            check(m.setAiZones(six) != null, tag + " refuses 6 zones in one list");
            List<int[]> out = new ArrayList<int[]>();
            out.add(new int[]{0, 0, m.width - 1, 0, 2, 1});
            check(m.setAiZones(out) != null, tag + " refuses zone beyond the right edge");
            out.clear(); out.add(new int[]{0, 0, 0, m.height, 1, 1});
            check(m.setAiZones(out) != null, tag + " refuses zone below the map");
            out.clear(); out.add(new int[]{0, 0, 0, 0, 0, 3});
            check(m.setAiZones(out) != null, tag + " refuses width 0");
            out.clear(); out.add(new int[]{0, 0, 0, 0, 3, 0});
            check(m.setAiZones(out) != null, tag + " refuses height 0");
            out.clear(); out.add(new int[]{2, 0, 0, 0, 1, 1});
            check(m.setAiZones(out) != null, tag + " refuses set 2");
            out.clear(); out.add(new int[]{0, 3, 0, 0, 1, 1});
            check(m.setAiZones(out) != null, tag + " refuses group 3");
            check(Arrays.equals(m.toBytes(), ok), tag + " unchanged after refusals");

            // file size limit: a 100x100 map is already near 20000 bytes, so filling every list must be refused there
            AowMap big = AowMap.parse(raw);
            List<int[]> full = new ArrayList<int[]>();
            for (int s = 0; s < 2; s++) for (int g = 0; g < 3; g++) for (int k = 0; k < 5; k++) full.add(new int[]{s, g, 0, 0, 1, 1});
            int sizeNow = raw.length;
            int sizeFull = sizeNow - 4 * zs.size() + 4 * full.size();
            String err = big.setAiZones(full);
            if (sizeFull > AowMap.MAX_FILE_BYTES) {
                check(err != null, tag + " refuses " + sizeFull + " bytes");
                check(Arrays.equals(big.toBytes(), raw), tag + " unchanged after size refusal");
            } else {
                check(err == null, tag + " accepts " + sizeFull + " bytes");
                check(AowMap.parse(big.toBytes()).aiZones().size() == 30, tag + " 30 zones after reparse");
            }
        }
        if (fails == 0) System.out.println("ALL OK");
        else { System.out.println(fails + " FAILED"); System.exit(1); }
    }
}
