import aowtool.*;
import java.io.*;
import java.util.*;

/** Acak Bangunan pada setiap map bawaan: tidak boleh ada pengecualian dan listrik sisi itu harus cukup. Pemakaian: PowerTest <jar mod>. */
public class PowerTest {
    static final int[] USE = {0, 0, 2, 3, 2, 1, 1, 2, 0, 0, 2, 3, 2, 1, 1};

    public static void main(String[] a) throws Exception {
        JarProject p = new JarProject(new FileInputStream(a[0]), new byte[0]);
        Passability pass = new Passability(p.resource("d0"), p.resource("ml"));
        int runs = 0, errors = 0, shortage = 0;
        for (JarProject.Entry e : p.maps) {
            if (e.campaign < 0 && e.id > 15) continue;
            for (int side = 0; side <= 1; side++)
                for (int rep = 0; rep <= 1; rep++)
                    for (long seed = 1; seed <= 6; seed++) {
                        AowMap m = AowMap.parse(e.map.toBytes());
                        RandomGen.Options o = new RandomGen.Options();
                        o.buildings = true; o.side = side; o.replaceBuildings = rep == 1; o.seed = seed * 7919;
                        runs++;
                        try {
                            RandomGen.generate(m, pass, o);
                        } catch (Throwable t) { errors++; System.out.println(e.name + " side " + side + ": " + t); continue; }
                        int prod = 0, use = 0;
                        for (int[] b : m.buildings) {
                            if (AowMap.isWall(b[0]) || AowMap.ownerOf(b) != side) continue;
                            int k = AowMap.realKind(b[0]);
                            if (k == 1 || k == 9) prod += 6; else use += USE[k];
                        }
                        if (prod < use) { shortage++; System.out.println(e.name + " side " + side + ": listrik " + prod + " < " + use); }
                    }
        }
        System.out.println("runs=" + runs + " pengecualian=" + errors + " kurangListrik=" + shortage);
        if (errors > 0 || shortage > 0) System.exit(1);
    }
}
