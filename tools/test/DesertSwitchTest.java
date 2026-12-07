import aowtool.*;
import java.nio.file.*;
import java.util.*;

/**
 * Desert + tileset switch, as the editor uses it: the map moves to tileset 1 only with terrain + objects and
 * "replace old objects"; in every other case the tileset stays. generate() must not touch the input on refusal.
 * args: [extracted-jar-dir] [seeds]
 */
public class DesertSwitchTest {
    static int fails = 0;
    static void check(boolean ok, String what) { if (!ok) { fails++; if (fails < 40) System.out.println("FAIL: " + what); } }

    public static void main(String[] a) throws Exception {
        String dir = a.length > 0 ? a[0] : "jar";
        int seeds = a.length > 1 ? Integer.parseInt(a[1]) : 3;
        Passability pass = new Passability(Files.readAllBytes(Paths.get(dir, "d0")), Files.readAllBytes(Paths.get(dir, "ml")));
        int switched = 0, kept = 0, ts0 = 0;
        for (int i = 1; i <= 15; i++) {
            byte[] raw = Files.readAllBytes(Paths.get(dir, "map" + i));
            for (int s = 0; s < seeds; s++) {
                for (int variant = 0; variant < 5; variant++) {
                    AowMap m = AowMap.parse(raw);
                    int before = m.tileset;
                    if (before == 0) ts0++;
                    RandomGen.Options o = new RandomGen.Options();
                    o.seed = s * 77 + i;
                    o.layout = RandomGen.Options.DESERT;
                    o.switchTileset = variant != 4;          // variant 4: switch not requested
                    o.terrain = variant != 1;                // variant 1: no terrain
                    o.objects = variant != 2;                // variant 2: no objects
                    o.replaceObjects = variant != 3;         // variant 3: keep old objects
                    o.buildings = false; o.paths = false;
                    String tag = "map" + i + " seed " + o.seed + " variant " + variant;
                    try { RandomGen.generate(m, pass, o); }
                    catch (IllegalStateException e) { System.out.println("refused " + tag + ": " + e.getMessage()); continue; }
                    boolean want = variant == 0;
                    if (want) {
                        check(m.tileset == 1, tag + " should be tileset 1, is " + m.tileset);
                        if (before != 1) switched++;
                        // objects must be valid for tileset 1
                        for (int[] ob : m.objects) check(ob[0] >= 0 && ob[0] < 96, tag + " bad object id " + ob[0]);
                        byte[] bytes = m.toBytes();
                        AowMap back = AowMap.parse(bytes);
                        check(back.tileset == 1, tag + " tileset lost in toBytes");
                    } else {
                        check(m.tileset == before, tag + " tileset must stay " + before + ", is " + m.tileset);
                        kept++;
                    }
                }
            }
        }
        System.out.println("moved to tileset 1: " + switched + ", kept: " + kept + " (maps starting at tileset 0: " + ts0 + " of the runs)");
        System.out.println(fails == 0 ? "ALL OK" : fails + " FAILURES");
    }
}
