import aowtool.*;
import java.nio.file.*;
import java.util.*;

/** Checks attack-route (bO/bM/bN) reading and writing: no-op edits are byte-identical, real edits re-parse. */
public class RouteTest {
    static int fails = 0;
    static void check(boolean ok, String what) { if (!ok) { fails++; System.out.println("FAIL: " + what); } }

    public static void main(String[] a) throws Exception {
        String dir = a.length > 0 ? a[0] : "jar";
        for (int i = 1; i <= 15; i++) {
            byte[] raw = Files.readAllBytes(Paths.get(dir, "map" + i));
            AowMap m = AowMap.parse(raw);
            check(m.scriptEditable(), "map" + i + " editable");
            StringBuilder sb = new StringBuilder("map" + i + ":");
            for (int g = 0; g < 3; g++) {
                List<List<int[]>> rs = m.attackRoutes(g);
                sb.append(" g").append(g).append("=").append(rs.size()).append("r/");
                int pts = 0; for (List<int[]> r : rs) pts += r.size();
                sb.append(pts).append("p");
                check(m.setAttackRoutes(g, rs) == null, "map" + i + " set same routes g" + g);
            }
            System.out.println(sb);
            check(m.isUnmodified(), "map" + i + " untouched after same-value edits");
            check(Arrays.equals(m.toBytes(), raw), "map" + i + " bytes identical");

            // real edit: add a route to group 1, keep everything else
            List<int[]> ev = m.script();
            List<List<int[]>> g0 = m.attackRoutes(0), g2 = m.attackRoutes(2);
            List<int[]> rally1 = m.attackPath(1);
            List<List<int[]>> g1 = m.attackRoutes(1);
            List<int[]> nr = new ArrayList<int[]>();
            nr.add(new int[]{1, 2}); nr.add(new int[]{3, 4}); nr.add(new int[]{5, 6});
            g1.add(nr);
            check(m.setAttackRoutes(1, g1) == null, "map" + i + " add route");
            AowMap r = AowMap.parse(m.toBytes());
            List<List<int[]>> back = r.attackRoutes(1);
            check(back.size() == g1.size(), "map" + i + " route count after reparse");
            check(back.get(back.size() - 1).size() == 3 && back.get(back.size() - 1).get(2)[0] == 5, "map" + i + " new route content");
            check(r.attackRoutes(0).size() == g0.size() && r.attackRoutes(2).size() == g2.size(), "map" + i + " other groups untouched");
            check(r.attackPath(1).size() == rally1.size(), "map" + i + " rally points untouched");
            check(r.script().size() == ev.size(), "map" + i + " script untouched");

            // limits
            List<List<int[]>> many = new ArrayList<List<int[]>>();
            for (int k = 0; k < 11; k++) many.add(new ArrayList<int[]>());
            check(m.setAttackRoutes(0, many) != null, "map" + i + " refuses 11 routes");
            List<int[]> big = new ArrayList<int[]>();
            for (int k = 0; k < 51; k++) big.add(new int[]{0, 0});
            List<List<int[]>> one = new ArrayList<List<int[]>>(); one.add(big);
            check(m.setAttackRoutes(0, one) != null, "map" + i + " refuses >100 bytes");
        }
        System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
    }
}
