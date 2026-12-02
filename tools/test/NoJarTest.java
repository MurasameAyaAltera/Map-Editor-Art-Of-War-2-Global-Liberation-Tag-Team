import aowtool.*;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;

public class NoJarTest {
    static int fails = 0;
    static void check(boolean ok, String what) { System.out.println((ok ? "OK   " : "FAIL ") + what); if (!ok) fails++; }
    public static void main(String[] a) throws Exception {
        String A = a[0] + "/", jar = a[1];
        byte[] helper = Files.readAllBytes(Paths.get(A + "Maps.class"));
        // 1. bundled assets are usable on their own
        byte[] i0 = Files.readAllBytes(Paths.get(A + "game/i0")), d0 = Files.readAllBytes(Paths.get(A + "game/d0")), ml = Files.readAllBytes(Paths.get(A + "game/ml"));
        Art.Png dec = new Art.Png() {
            public int[] decode(byte[] d, int off, int len, int[] wh) throws IOException {
                java.awt.image.BufferedImage im = javax.imageio.ImageIO.read(new ByteArrayInputStream(d, off, len));
                wh[0] = im.getWidth(); wh[1] = im.getHeight();
                int[] px = new int[wh[0] * wh[1]]; im.getRGB(0, 0, wh[0], wh[1], px, 0, wh[0]); return px; }
        };
        Art art = new Art(i0, d0, ml, dec);
        check(art.tileCount(1) > 0 && art.objectCount(1) > 0, "Art from bundled i0/d0/ml: tileset1 tiles=" + art.tileCount(1) + " objs=" + art.objectCount(1));
        check(art.tile(1, 5) != null, "tile image decodes");
        boolean allKinds = true; int enemyDiff = 0;
        for (int k = 0; k <= 14; k++) { if (art.kindImage(k, k >= 8) == null) allKinds = false; }
        check(allKinds, "building images for kinds 0..14 exist");
        Passability pass = new Passability(d0, ml);
        check(pass.footprint(1, 3) != null, "Passability from bundled d0/ml");
        // 2. bundled maps
        List<JarProject.Entry> idx = JarProject.readIndex(Files.readAllBytes(Paths.get(A + "game/maps/maps.idx")));
        int stock = 0;
        for (JarProject.Entry e : idx) {
            if (e.id > 15) continue;
            byte[] raw = Files.readAllBytes(Paths.get(A + "game/maps/" + e.file));
            AowMap m = JarProject.parseMapFile(raw);
            if (!Arrays.equals(m.toBytes(), raw)) { check(false, "roundtrip " + e.name); }
            stock++;
        }
        check(stock == 15, "15 bundled stock maps parse and round-trip");
        // 3. direct (single) project
        AowMap w = AowMap.parse(Files.readAllBytes(Paths.get(A + "game/maps/map6")));
        JarProject one = JarProject.single("Warpath", "map6", w);
        check(one.maps.size() == 1 && one.isStandalone() && one.resource("i0") == null, "single(): 1 map, standalone, no resources");
        try { one.write(new ByteArrayOutputStream()); check(false, "single().write refuses"); } catch (IOException ex) { check(true, "single().write refuses: " + ex.getMessage()); }
        // edit + sync with bundled passability like the editor does in direct mode
        byte[] before = w.toBytes();
        w.set(3, 3, 1);
        w.syncPassability(pass);
        byte[] after = w.toBytes();
        check(!Arrays.equals(before, after), "edited direct map re-encodes");
        AowMap back = AowMap.parse(after);
        check(back.width == w.width && back.get(3, 3) == 1, "edited map parses back");
        // 4. Final JAR: add()/remove() and write() with the v1.3.9 rules
        byte[] origJarMaps;
        try (ZipFile zf = new ZipFile(jar)) { origJarMaps = zf.getInputStream(zf.getEntry("crk/Maps.class")).readAllBytes(); }
        try (InputStream in = new FileInputStream(jar)) {
            JarProject p = new JarProject(in, helper);
            check(p.maps.size() == 30, "Final jar: 30 maps");
            JarProject.Entry n = p.add("Test", p.maps.get(0).map.copy());
            check(n.slot == 31 && n.id == 32 && n.file.equals("map32"), "add(): slot " + n.slot + " id " + n.id + " file " + n.file);
            check(p.canRemove(n) && !p.canRemove(p.maps.get(0)), "canRemove(): custom yes, stock no");
            p.remove(n);
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            p.write(bo);
            Map<String, byte[]> out = new HashMap<String, byte[]>();
            try (ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(bo.toByteArray()))) {
                ZipEntry e; while ((e = z.getNextEntry()) != null) { ByteArrayOutputStream b = new ByteArrayOutputStream(); byte[] buf = new byte[8192]; int r; while ((r = z.read(buf)) > 0) b.write(buf, 0, r); out.put(e.getName(), b.toByteArray()); }
            }
            check(Arrays.equals(out.get("crk/Maps.class"), origJarMaps), "saved crk/Maps.class is the jar's own (random-map hooks kept)");
            check(out.containsKey("crk/RGen.class") && !out.containsKey("map32"), "RGen kept, removed map not written");
            boolean same = true;
            for (JarProject.Entry e : idx) if (e.id <= 15 && !Arrays.equals(out.get(e.file), Files.readAllBytes(Paths.get(A + "game/maps/" + e.file)))) same = false;
            check(same, "stock maps written byte-identical");
            check(Arrays.equals(out.get("i0"), i0) && Arrays.equals(out.get("d0"), d0), "i0/d0 in the jar equal the bundled copies");
        }
        System.out.println(fails == 0 ? "ALL OK" : fails + " FAILED");
        System.exit(fails == 0 ? 0 : 1);
    }
}
