import aowtool.*;
import java.nio.file.*;
import java.util.*;

/**
 * Checks the pick lists of the script event dialog against the 15 stock maps:
 * every op 20..39 has a menu line, the op usage counts shown in the menu match the maps, and every value a stock
 * event uses for A / group is offered by the lists (so picking from the list never forces a typed number for them).
 * Usage: ScriptNamesTest <folder with map1..map15>
 */
public class ScriptNamesTest {
    static int fails = 0;
    static void check(boolean ok, String what) { if (!ok) { fails++; System.out.println("FAIL: " + what); } }

    static boolean has(int[] a, int v) { for (int x : a) if (x == v) return true; return false; }

    public static void main(String[] args) throws Exception {
        String dir = args.length > 0 ? args[0] : "maps";
        int[] counts = new int[MapScript.OP_MAX - MapScript.OP_MIN + 1];
        for (int i = 1; i <= 15; i++) {
            AowMap m = AowMap.parse(Files.readAllBytes(Paths.get(dir, "map" + i)));
            for (int[] e : m.script()) {
                counts[e[0] - MapScript.OP_MIN]++;
                check(has(MapScript.aValues(e[0]), e[3]), "map" + i + " op " + e[0] + " a=" + e[3] + " not offered");
                if (e[0] == 27) {
                    String l = MapScript.spawnLabel(e[3], e[5]);
                    check(l.contains("x {"), "map" + i + " stock spawn a=" + e[3] + " group " + e[5] + " decodes to: " + l);
                }
                check(has(MapScript.groupValues(), e[5]), "map" + i + " op " + e[0] + " group=" + e[5] + " not offered");
            }
        }
        for (int op = MapScript.OP_MIN; op <= MapScript.OP_MAX; op++) {
            String l = MapScript.opMenuLabel(op);
            check(l != null && !l.isEmpty(), "op " + op + " label");
            check(MapScript.opKnown(op) && !l.startsWith("arti belum dipastikan"), "op " + op + " unnamed: " + l);
            int c = counts[op - MapScript.OP_MIN];
            check(l.endsWith(c == 0 ? "[tidak dipakai di peta bawaan]" : "[dipakai " + c + "x di peta bawaan]"), "op " + op + " count in label: " + l);
            int[] av = MapScript.aValues(op);
            check(av.length > 0, "op " + op + " has A values");
            for (int v : av) {
                check(v >= 0 && v <= 255, "op " + op + " A value range " + v);
                check(MapScript.aLabel(op, v) != null && !MapScript.aLabel(op, v).isEmpty(), "op " + op + " A label " + v);
            }
        }
        for (int g : MapScript.groupValues()) check(!MapScript.groupLabel(g).isEmpty(), "group label " + g);
        // unit codes: 36 entries, tier*30+unit
        check(MapScript.aValues(27).length == 36 && MapScript.aValues(20).length == 36, "unit code list size");
        check(MapScript.aLabel(20, 61).startsWith("hanya tier 1, jenis unit 1"), "op 20: 61 = tier 1 only, unit 1: " + MapScript.aLabel(20, 61));
        check(MapScript.aLabel(20, 5).startsWith("kedua tier, jenis unit 5"), "op 20: 5 = both tiers: " + MapScript.aLabel(20, 5));
        for (int op = MapScript.OP_MIN; op <= MapScript.OP_MAX; op++) check(MapScript.opKnown(op) && !MapScript.opName(op).contains("belum dipastikan"), "op " + op + " still unnamed");
        check(MapScript.aLabel(33, 26).startsWith("TIDAK BERPENGARUH"), "op 33 A=26 no effect");
        check(MapScript.aLabel(33, 20).contains("bm[2] = 0") && MapScript.aLabel(33, 23).contains("bm[2] = 4") && MapScript.aLabel(33, 22).startsWith("KUNCI"), "op 33 tech locks");
        check(MapScript.aLabel(33, 100, 3).contains("CRASH") && MapScript.aLabel(33, 8, 3).indexOf("CRASH") < 0, "op 33 group crash only for A=0,1,30+");
        check(MapScript.groupValues(33, 1).length == 3 && MapScript.groupValues(33, 8).length == MapScript.groupValues().length, "op 33 group list");
        check(MapScript.aLabel(33, 8).contains("x0.4") && MapScript.aLabel(33, 18).contains("x7.6"), "op 33 K>=4 factors");
        check(MapScript.aLabel(20, 5, 3).contains("CRASH") && MapScript.aLabel(20, 5, 1).indexOf("CRASH") < 0 && MapScript.aLabel(27, 11, 3).indexOf("CRASH") < 0, "group crash on AI-array ops only");
        check(MapScript.groupValues(32, 1).length == 3 && MapScript.groupValues(27, 11).length == MapScript.groupValues().length, "group list per op");
        check(MapScript.aLabel(20, 90).contains("CRASH") && MapScript.aLabel(30, 3).contains("CRASH") && MapScript.aLabel(30, 2).indexOf("CRASH") < 0, "op 20/30 A range");
        check(MapScript.aLabel(33, 8).contains("PEMAIN") && MapScript.aLabel(33, 15).contains("MUSUH") && MapScript.aLabel(33, 100).contains("tebar"), "op 33 sub-commands");
        // op 27 decoding (checked against the other editor's JS for every A 0..255 and both sides, see README v1.4.2)
        check(MapScript.spawnLabel(11, 3).equals("10x {Penyerbu, Penyerbu berat, Flamethrower} + 6x {varian TM-40, T-21 Palu, varian T-22, MLRS Grad}"), "27/11/pemain: " + MapScript.spawnLabel(11, 3));
        check(MapScript.spawnLabel(30, 3).equals("3x {Penyerbu}"), "27/30/pemain: " + MapScript.spawnLabel(30, 3));
        check(MapScript.spawnLabel(0, 0).equals("3x {Infanteri} + 2x {Coyote, Armadillo}"), "27/0/musuh: " + MapScript.spawnLabel(0, 0));
        check(MapScript.spawnLabel(90, 0).startsWith("tidak men-spawn"), "A >= 90");
        check(MapScript.spawnLabel(12, 0).startsWith("MEMBUAT GAME CRASH") && MapScript.spawnLabel(12, 3).startsWith("zona rusak"), "A 12 crash for enemy only");
        for (int a : MapScript.aValues(27)) for (int g : new int[]{0, 3}) {
            String l = MapScript.spawnLabel(a, g);
            check(l.contains("x {") && !l.contains("CRASH") && !l.startsWith("zona rusak"), "valid code " + a + " group " + g + ": " + l);
        }
        check(MapScript.aLabel(23, 255).contains("terus"), "255 = terus");
        for (int op : new int[]{20, 25, 33, 38}) {
            System.out.println("op " + op + ": " + MapScript.opMenuLabel(op));
        }
        System.out.println("A 11 @27 pemain: " + MapScript.aLabel(27, 11, 3) + "\nA 11 @27 musuh : " + MapScript.aLabel(27, 11, 0) + "\nA 61 @20 : " + MapScript.aLabel(20, 61) + " | A 255 @23: " + MapScript.aLabel(23, 255) + " | A 100 @33: " + MapScript.aLabel(33, 100));
        System.out.println(fails == 0 ? "ScriptNamesTest OK" : fails + " FAILED");
        if (fails != 0) System.exit(1);
    }
}
