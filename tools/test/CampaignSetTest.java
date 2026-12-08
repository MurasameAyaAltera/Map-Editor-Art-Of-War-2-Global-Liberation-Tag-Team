import aowtool.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/**
 * Tes desktop multi campaign (Editor Stage 5).
 *   java -cp <aowtool-classes>:<crk.CCamp-classes>:<folder tes> CampaignSetTest <AoW_2_GL_Custom_multi.jar> <Maps.class> <rmn.class> <CCamp.class> [<keluaran.jar>]
 * Jar masukan: cc/i = [MIRROR WAR (cc/c, 10 misi), DEMO CAMPAIGN (cc/c2, 3 misi)].
 */
public class CampaignSetTest {
    static int fail;
    static void ok(boolean c, String m) { if (!c) { fail++; System.out.println("GAGAL: " + m); } else System.out.println("ok: " + m); }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        in.close();
        return bo.toByteArray();
    }

    static byte[] readFile(String p) throws IOException { return readAll(new FileInputStream(p)); }

    static JarProject open(byte[] jar, byte[] maps) throws IOException { return new JarProject(new ByteArrayInputStream(jar), maps); }

    /** Semua entri cc/* sebuah jar (hanya resource campaign). */
    static TreeMap<String, byte[]> ccRes(byte[] jar) throws IOException {
        TreeMap<String, byte[]> m = new TreeMap<String, byte[]>();
        ZipInputStream z = new ZipInputStream(new ByteArrayInputStream(jar));
        ZipEntry e;
        while ((e = z.getNextEntry()) != null) if (e.getName().startsWith("cc/")) { ByteArrayOutputStream bo = new ByteArrayOutputStream(); byte[] b = new byte[8192]; int n; while ((n = z.read(b)) > 0) bo.write(b, 0, n); m.put(e.getName(), bo.toByteArray()); }
        return m;
    }

    static boolean same(Map<String, byte[]> a, Map<String, byte[]> b) {
        if (!a.keySet().equals(b.keySet())) return false;
        for (String k : a.keySet()) if (!Arrays.equals(a.get(k), b.get(k))) return false;
        return true;
    }

    static byte[] write(JarProject p, CampaignSet set, byte[] rmn, byte[] ccamp) throws IOException {
        p.writeHook = set == null ? null : new CustomCampaignPatcher(set, rmn, ccamp);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        p.write(bo);
        p.writeHook = null;
        return bo.toByteArray();
    }

    public static void main(String[] a) throws Exception {
        byte[] jarBytes = readFile(a[0]), maps = readFile(a[1]), rmn = readFile(a[2]), ccamp = readFile(a[3]);
        JarProject jar = open(jarBytes, maps);

        // ---- 1. nama resource
        for (String n : new String[]{"cc/i", "cc/c", "cc/c2", "cc/c8", "cc/c12", "cc/m1", "cc/m10", "cc/m2_1", "cc/m8_20"})
            ok(CampaignSet.isCampaignRes(n), "isCampaignRes(" + n + ")");
        for (String n : new String[]{"cc/", "cc/m", "cc/c_", "cc/cx", "cc/m2_", "cc/m_1", "cc/m2_x", "cc/m2_1_3", "cc/x", "cc/ii", "i0", "crk/CCamp.class", "cc/m1a"})
            ok(!CampaignSet.isCampaignRes(n), "bukan resource campaign: " + n);
        ok(CampaignSet.metaName(1).equals("cc/c") && CampaignSet.metaName(2).equals("cc/c2") && CampaignSet.metaName(8).equals("cc/c8"), "metaName");
        ok(CampaignSet.mapPrefix(1).equals("cc/m") && CampaignSet.mapPrefix(3).equals("cc/m3_"), "mapPrefix");

        // ---- 2. cleanName identik dengan crk.CCamp.cleanName (acak)
        java.lang.reflect.Method cn = Class.forName("crk.CCamp").getDeclaredMethod("cleanName", String.class, int.class);
        cn.setAccessible(true);
        Random r = new Random(11);
        String alpha = "abcXYZ019 .,!?:-'/()&\n\t_#@éßı<>;\"   aaaaaaaaaaaaaaaaaaaa bb";
        int bad = 0;
        for (int i = 0; i < 20000; i++) {
            StringBuilder sb = new StringBuilder();
            int len = r.nextInt(40);
            for (int k = 0; k < len; k++) sb.append(alpha.charAt(r.nextInt(alpha.length())));
            int idx = r.nextInt(8);
            String g = (String) cn.invoke(null, sb.toString(), idx), e = CampaignSet.cleanName(sb.toString(), idx);
            if (!g.equals(e)) { if (bad++ < 3) System.out.println("beda: [" + sb + "] game=[" + g + "] editor=[" + e + "]"); }
        }
        ok(bad == 0, "cleanName identik dengan game (20000 kasus acak), beda=" + bad);

        // ---- 3. baca jar multi
        String[] err = new String[1];
        CampaignSet set = CampaignSet.fromJar(jar, err);
        ok(set != null, "fromJar membaca cc/i (" + err[0] + ")");
        ok(set.size() == 2 && set.items.get(0).cc.size() == 10 && set.items.get(1).cc.size() == 3, "2 campaign: 10 + 3 misi");
        ok(set.items.get(0).name.equals("MIRROR WAR") && set.items.get(1).name.equals("DEMO CAMPAIGN"), "nama dari cc/i");
        ok(set.isValid() && set.loadWarnings.isEmpty(), "valid tanpa peringatan baca: " + set.errors() + set.loadWarnings);

        // ---- 4. resource hasil == resource asli (byte-identik)
        TreeMap<String, byte[]> orig = ccRes(jarBytes);
        LinkedHashMap<String, byte[]> res = set.toResources();
        ok(same(new TreeMap<String, byte[]>(res), orig), "toResources == semua cc/* di jar asli (" + res.size() + " berkas, byte-identik)");

        // ---- 5. patcher mode set: tulis jar, baca ulang
        byte[] out1 = write(open(jarBytes, maps), set, rmn, ccamp);
        ok(same(ccRes(out1), orig), "jar hasil patcher: cc/* identik dengan asli");
        JarProject j1 = open(out1, maps);
        CampaignSet back = CampaignSet.fromJar(j1, err);
        ok(back != null && back.size() == 2 && back.items.get(1).cc.missions.get(2).mapLength() == set.items.get(1).cc.missions.get(2).mapLength(), "jar hasil terbaca ulang: 2 campaign");
        byte[] out1b = write(open(out1, maps), back, rmn, ccamp);
        ok(same(ccRes(out1b), orig), "tulis kedua kali (idempoten): cc/* tetap identik");

        // ---- 6. hapus campaign 2 -> cc/i, cc/c2, cc/m2_* hilang dari jar
        CampaignSet s2 = CampaignSet.fromJar(open(jarBytes, maps), err);
        s2.remove(1);
        byte[] out2 = write(open(jarBytes, maps), s2, rmn, ccamp);
        TreeMap<String, byte[]> r2 = ccRes(out2);
        boolean onlyFirst = !r2.containsKey("cc/i") && !r2.containsKey("cc/c2") && r2.containsKey("cc/c");
        for (String k : r2.keySet()) if (k.startsWith("cc/m2_")) onlyFirst = false;
        ok(onlyFirst && r2.size() == 11, "hapus campaign 2: cc/i, cc/c2, cc/m2_* terhapus; sisa cc/c + 10 peta (" + r2.size() + " berkas)");
        ok(Arrays.equals(r2.get("cc/c"), orig.get("cc/c")), "campaign 1 byte-identik dengan Stage 4 (progres aow2cc tetap terbaca)");

        // ---- 7. geser: campaign 2 jadi nomor 1 -> pindah ke cc/c; peta nomor 2 -> cc/m2_*
        CampaignSet s3 = CampaignSet.fromJar(open(jarBytes, maps), err);
        ok(s3.move(1, -1) == 0, "move(1,-1) -> 0");
        LinkedHashMap<String, byte[]> r3 = s3.toResources();
        CampaignSet re3 = CampaignSet.parse(srcOf(r3));
        ok(re3.size() == 2 && re3.items.get(0).name.equals("DEMO CAMPAIGN") && re3.items.get(0).cc.size() == 3 && re3.items.get(1).cc.size() == 10, "urutan tertukar terbaca benar");
        ok(r3.containsKey("cc/m2_10") && r3.containsKey("cc/m3") && !r3.containsKey("cc/m10"), "peta MIRROR WAR (10) jadi cc/m2_1..m2_10; cc/m10 tidak ada");

        // ---- 8. tiga campaign + satu campaign: tanpa cc/i
        CampaignSet s4 = CampaignSet.fromJar(open(jarBytes, maps), err);
        s4.duplicate(1);
        ok(s4.size() == 3 && s4.items.get(2).name.endsWith(" 2") && s4.shownName(2).length() <= 15, "duplicate: nama berakhiran ' 2' (" + s4.items.get(2).name + ")");
        LinkedHashMap<String, byte[]> r4 = s4.toResources();
        ok(r4.containsKey("cc/i") && r4.containsKey("cc/c3") && r4.containsKey("cc/m3_3"), "3 campaign: cc/c3 + cc/m3_3");
        CampaignSet one = CampaignSet.of(set.items.get(0).cc);
        ok(!one.toResources().containsKey("cc/i"), "satu campaign: tanpa cc/i (perilaku Stage 3.4)");
        byte[] outOne = write(open(jarBytes, maps), one, rmn, ccamp);
        TreeMap<String, byte[]> r5 = ccRes(outOne);
        ok(r5.size() == 11 && !r5.containsKey("cc/i") && !r5.containsKey("cc/c2"), "tulis satu campaign ke jar multi: sisa cc/c + 10 peta, campaign lama dibersihkan");

        // ---- 9. kumpulan kosong / tanpa misi: jar tidak disentuh
        CampaignSet empty = new CampaignSet();
        ok(!CustomCampaignPatcher.active(empty) && !CustomCampaignPatcher.active((CampaignSet) null), "kumpulan kosong tidak aktif");
        byte[] outEmpty = write(open(jarBytes, maps), empty, rmn, ccamp);
        ok(same(ccRes(outEmpty), orig), "kumpulan kosong: cc/* jar tidak diubah");
        CampaignSet blank = new CampaignSet();
        blank.add("A", new CustomCampaign());
        ok(!CustomCampaignPatcher.active(blank), "satu campaign tanpa misi: tidak aktif");

        // ---- 10. validasi
        CampaignSet v = CampaignSet.fromJar(open(jarBytes, maps), err);
        v.add("KOSONG", new CustomCampaign());
        ok(!v.isValid() && v.errors().get(0).startsWith("Campaign 3 (KOSONG): "), "campaign kosong memblokir: " + v.errors());
        boolean thrown = false;
        try { write(open(jarBytes, maps), v, rmn, ccamp); } catch (IOException ex) { thrown = ex.getMessage().contains("Campaign 3"); }
        ok(thrown, "patcher menolak set tidak valid dengan pesan campaign 3");
        CampaignSet full = new CampaignSet();
        for (int i = 0; i < CampaignSet.MAX; i++) full.add("C" + i, set.items.get(1).cc);
        ok(!full.canAdd(), "batas 8 campaign");
        boolean ise = false;
        try { full.add("X", set.items.get(1).cc); } catch (IllegalStateException ex) { ise = true; }
        ok(ise, "add ke-9 ditolak");
        ok(full.duplicate(0) < 0, "duplikasi saat penuh ditolak");
        CampaignSet dupN = CampaignSet.fromJar(open(jarBytes, maps), err);
        dupN.rename(1, "mirror  war");
        ok(dupN.warnings().toString().contains("nama sama"), "peringatan nama kembar: " + dupN.warnings());
        dupN.rename(1, "NAMA PANJANG SEKALI MELEBIHI BATAS");
        ok(dupN.shownName(1).length() == 15 && dupN.warnings().toString().contains("dipersingkat"), "nama panjang dipotong 15 huruf dan diperingatkan: " + dupN.shownName(1));

        // ---- 11. proyek multi (.aowcc) tulis-baca
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        set.writeProject(bo);
        CampaignSet pr = CampaignSet.readZip(bo.toByteArray());
        ok(pr.size() == 2 && pr.items.get(0).name.equals("MIRROR WAR") && pr.items.get(1).cc.size() == 3 && same(new TreeMap<String, byte[]>(pr.toResources()), orig), "proyek multi: tulis lalu baca = identik");
        CustomCampaign oldRead = CustomCampaign.readZip(bo.toByteArray());
        ok(oldRead.size() == 10, "editor lama membaca proyek multi sebagai campaign 1 (" + oldRead.size() + " misi)");
        ByteArrayOutputStream bo1 = new ByteArrayOutputStream();
        set.items.get(1).cc.writeProject(bo1);
        CampaignSet single = CampaignSet.readZip(bo1.toByteArray());
        ok(single.size() == 1 && single.items.get(0).cc.size() == 3, "berkas .aowcc satu campaign terbaca sebagai set 1 campaign");
        // JAR sebagai sumber zip
        CampaignSet fromJarZip = CampaignSet.readZip(jarBytes);
        ok(fromJarZip.size() == 2, "JAR multi dibaca lewat readZip: 2 campaign");

        // ---- 12. patcher lama (satu CustomCampaign) tetap menjaga cc/i dan campaign 2.. (kompatibel mundur)
        CustomCampaign c1 = set.items.get(0).cc;
        JarProject pj = open(jarBytes, maps);
        pj.writeHook = new CustomCampaignPatcher(c1, rmn, ccamp);
        ByteArrayOutputStream bl = new ByteArrayOutputStream();
        pj.write(bl);
        ok(same(ccRes(bl.toByteArray()), orig), "konstruktor lama (CustomCampaign): cc/i + campaign 2 tetap di jar");

        // ---- 13. cc/i dengan resource hilang -> campaign dibuang + peringatan
        TreeMap<String, byte[]> broken = new TreeMap<String, byte[]>(orig);
        broken.remove("cc/c2");
        final TreeMap<String, byte[]> fb = broken;
        CampaignSet pb = CampaignSet.parse(new CustomCampaign.Source() { public byte[] get(String n) { return fb.get(n); } });
        ok(pb.size() == 1 && !pb.loadWarnings.isEmpty() && pb.loadWarnings.get(0).contains("cc/c2"), "meta hilang: campaign dibuang + peringatan: " + pb.loadWarnings);

        if (a.length > 4) { try (FileOutputStream fo = new FileOutputStream(a[4])) { fo.write(out1); } System.out.println("jar contoh: " + a[4]); }
        System.out.println(fail == 0 ? "SEMUA LULUS" : fail + " GAGAL");
        System.exit(fail == 0 ? 0 : 1);
    }

    static CustomCampaign.Source srcOf(final Map<String, byte[]> m) {
        return new CustomCampaign.Source() { public byte[] get(String n) { return m.get(n); } };
    }
}
