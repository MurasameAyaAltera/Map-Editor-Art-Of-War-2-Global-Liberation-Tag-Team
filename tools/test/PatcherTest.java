import aowtool.*;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/**
 * Tes desktop CustomCampaignPatcher (Editor Stage 2).
 *   java -cp <aowtool-classes>:<folder tes> PatcherTest <JAR mentah / tanpa campaign> <AoW_2_GL_cc9.jar> <assets: rmn.class> <crk/CCamp.class> <Maps.class> [keluaran1.jar keluaran2.jar]
 * 1. JAR mentah -> patch: e.class, a, 0/s0, rmn.class, crk/CCamp.class, cc/* identik byte dengan JAR cc9 (lulus emulator)
 * 2. patch kedua pada hasilnya (dan pada cc9 langsung): tak ada byte berubah, urutan entri sama
 * 3. campaign tanpa misi / null: map tidak berubah sama sekali
 * 4. jumlah misi berkurang: cc/m* lama terhapus; campaign tidak valid: IOException berbahasa Indonesia
 * 5. alur penuh JarProject.write dua kali (hook terpasang): resource patch identik antar putaran
 */
public class PatcherTest {
    static int fail;
    static void ok(boolean c, String m) { if (!c) { fail++; System.out.println("GAGAL: " + m); } else System.out.println("ok: " + m); }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        in.close();
        return bo.toByteArray();
    }
    static byte[] file(String f) throws IOException { return readAll(new FileInputStream(f)); }

    static LinkedHashMap<String, byte[]> load(String jar) throws IOException {
        LinkedHashMap<String, byte[]> m = new LinkedHashMap<String, byte[]>();
        ZipInputStream z = new ZipInputStream(new FileInputStream(jar));
        ZipEntry e;
        while ((e = z.getNextEntry()) != null) if (!e.isDirectory()) m.put(e.getName(), readAll0(z));
        z.close();
        return m;
    }
    static byte[] readAll0(ZipInputStream z) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[8192]; int n;
        while ((n = z.read(b)) > 0) bo.write(b, 0, n);
        return bo.toByteArray();
    }
    static LinkedHashMap<String, byte[]> copy(Map<String, byte[]> m) { return new LinkedHashMap<String, byte[]>(m); }

    static boolean same(Map<String, byte[]> a, Map<String, byte[]> b, boolean order) {
        if (!a.keySet().equals(b.keySet())) return false;
        for (String k : a.keySet()) if (!Arrays.equals(a.get(k), b.get(k))) return false;
        return !order || new ArrayList<String>(a.keySet()).equals(new ArrayList<String>(b.keySet()));
    }
    static String diff(Map<String, byte[]> a, Map<String, byte[]> b) {
        StringBuilder s = new StringBuilder();
        Set<String> all = new TreeSet<String>(a.keySet()); all.addAll(b.keySet());
        for (String k : all) if (!a.containsKey(k) || !b.containsKey(k) || !Arrays.equals(a.get(k), b.get(k))) s.append(k).append(' ');
        return s.toString();
    }

    public static void main(String[] a) throws Exception {
        LinkedHashMap<String, byte[]> raw = load(a[0]), cc9 = load(a[1]);
        byte[] rmn = file(a[2]), ccamp = file(a[3]), maps = file(a[4]);

        // campaign dari cc9 (cc/c + cc/m1..m3)
        final Map<String, byte[]> cm = cc9;
        CustomCampaign cc = CustomCampaign.parse(new CustomCampaign.Source() { public byte[] get(String n) { return cm.get(n); } });
        ok(cc.size() == 3 && cc.errors().isEmpty(), "campaign cc9 terbaca: " + cc.size() + " misi, valid");

        // ---- 1. mentah -> patch == cc9
        LinkedHashMap<String, byte[]> p1 = copy(raw);
        ok(!Arrays.equals(raw.get("e.class"), cc9.get("e.class")), "uji bermakna: e.class mentah != cc9");
        new CustomCampaignPatcher(cc, rmn, ccamp).apply(p1);
        for (String k : new String[]{"e.class", "a", "0/s0", "rmn.class", "crk/CCamp.class", "cc/c", "cc/m1", "cc/m2", "cc/m3"})
            ok(Arrays.equals(p1.get(k), cc9.get(k)), "byte identik dengan cc9: " + k);
        ok(same(p1, cc9, false), "seluruh isi JAR hasil == cc9 (selisih: [" + diff(p1, cc9) + "])");

        // ---- 2. idempoten
        LinkedHashMap<String, byte[]> p2 = copy(p1);
        new CustomCampaignPatcher(cc, rmn, ccamp).apply(p2);
        ok(same(p1, p2, true), "patch ke-2 pada hasil patch ke-1: identik (isi + urutan) [" + diff(p1, p2) + "]");
        LinkedHashMap<String, byte[]> p3 = copy(cc9);
        new CustomCampaignPatcher(cc, rmn, ccamp).apply(p3);
        ok(same(p3, cc9, false), "patch pada cc9 langsung: tak ada byte berubah [" + diff(p3, cc9) + "]");
        byte[] e0 = cc9.get("e.class");
        ok(CustomCampaignPatcher.patchEClass(e0) == e0, "patchEClass idempoten (instance sama dikembalikan)");
        ok(CustomCampaignPatcher.patchS0(cc9.get("0/s0")) == cc9.get("0/s0"), "patchS0 idempoten");
        ok(CustomCampaignPatcher.patchResA(cc9.get("a")) == cc9.get("a"), "patchResA idempoten");
        ok(Arrays.equals(CustomCampaignPatcher.patchEClass(CustomCampaignPatcher.patchEClass(raw.get("e.class"))), cc9.get("e.class")), "patchEClass 2x == cc9 e.class");

        // ---- 3. tanpa campaign
        LinkedHashMap<String, byte[]> n1 = copy(raw);
        new CustomCampaignPatcher((CustomCampaign) null, rmn, ccamp).apply(n1);
        ok(same(n1, raw, true), "campaign null: JAR tak berubah");
        n1 = copy(raw);
        new CustomCampaignPatcher(new CustomCampaign(), rmn, ccamp).apply(n1);
        ok(same(n1, raw, true), "campaign kosong: JAR tak berubah");

        // ---- 4. misi berkurang; tidak valid
        CustomCampaign two = CustomCampaign.parse(new CustomCampaign.Source() { public byte[] get(String n) { return cm.get(n); } });
        two.remove(2);
        LinkedHashMap<String, byte[]> r2 = copy(cc9);
        new CustomCampaignPatcher(two, rmn, ccamp).apply(r2);
        ok(r2.containsKey("cc/m2") && !r2.containsKey("cc/m3") && r2.containsKey("cc/c"), "misi berkurang 3->2: cc/m3 terhapus");
        ok(Arrays.equals(r2.get("e.class"), cc9.get("e.class")) && Arrays.equals(r2.get("a"), cc9.get("a")), "e.class dan a tak berubah saat patch ulang");
        CustomCampaign bad = CustomCampaign.parse(new CustomCampaign.Source() { public byte[] get(String n) { return cm.get(n); } });
        bad.missions.get(0).setMapFile(new byte[20000]);
        LinkedHashMap<String, byte[]> rb = copy(raw);
        try { new CustomCampaignPatcher(bad, rmn, ccamp).apply(rb); ok(false, "campaign tak valid harus ditolak"); }
        catch (IOException ex) { ok(ex.getMessage().startsWith("Custom Campaign belum valid") && same(rb, raw, true), "campaign tak valid ditolak, JAR tak berubah: " + ex.getMessage()); }
        try { new CustomCampaignPatcher(cc, new byte[]{1, 2, 3}, ccamp).apply(copy(raw)); ok(false, "aset rusak harus ditolak"); }
        catch (IOException ex) { ok(ex.getMessage().contains("rmn.class"), "aset rusak ditolak: " + ex.getMessage()); }
        LinkedHashMap<String, byte[]> noE = copy(raw); noE.remove("e.class");
        try { new CustomCampaignPatcher(cc, rmn, ccamp).apply(noE); ok(false, "tanpa e.class harus ditolak"); }
        catch (IOException ex) { ok(true, "tanpa e.class ditolak: " + ex.getMessage()); }
        byte[] badA = raw.get("a").clone(); badA[2 + 0] ^= 0; // tetap valid; ubah isi potongan 80 -> tak dikenal
        LinkedHashMap<String, byte[]> wa = copy(raw);
        byte[] ma = wa.get("a").clone();
        int pp = 0; for (int i = 0; i < 80; i++) pp += 2 + ((ma[pp] & 255) | ((ma[pp + 1] & 255) << 8));
        ma[pp + 2 + 24] = 77; wa.put("a", ma);
        try { new CustomCampaignPatcher(cc, rmn, ccamp).apply(wa); ok(false, "tabel a asing harus ditolak"); }
        catch (IOException ex) { ok(true, "tabel a tidak dikenal ditolak: " + ex.getMessage()); }

        // ---- 5. JarProject.write dua putaran dengan hook
        if (a.length > 6) {
            final CustomCampaign fcc = cc;
            JarProject p = new JarProject(new FileInputStream(a[0]), maps);
            p.writeHook = new CustomCampaignPatcher(fcc, rmn, ccamp);
            FileOutputStream o1 = new FileOutputStream(a[5]); p.write(o1); o1.close();
            JarProject q = new JarProject(new FileInputStream(a[5]), maps);
            q.writeHook = new CustomCampaignPatcher(fcc, rmn, ccamp);
            FileOutputStream o2 = new FileOutputStream(a[6]); q.write(o2); o2.close();
            LinkedHashMap<String, byte[]> w1 = load(a[5]), w2 = load(a[6]);
            for (String k : new String[]{"e.class", "a", "0/s0", "rmn.class", "crk/CCamp.class", "cc/c", "cc/m1", "cc/m2", "cc/m3", "h.class", "aow2.class"})
                ok(Arrays.equals(w1.get(k), w2.get(k)) && w1.get(k) != null, "JarProject.write x2 identik: " + k);
            ok(Arrays.equals(w1.get("rmn.class"), cc9.get("rmn.class")) && Arrays.equals(w1.get("a"), cc9.get("a")) && Arrays.equals(w1.get("0/s0"), cc9.get("0/s0")),
               "hasil write() putaran 1: rmn/a/0-s0 == cc9");
            ok(new ArrayList<String>(w1.keySet()).equals(new ArrayList<String>(w2.keySet())), "urutan entri ZIP sama antar putaran (selisih: [" + diff(w1, w2) + "])");
            // tanpa hook / campaign kosong: tak ada rmn/cc di keluaran
            JarProject z = new JarProject(new FileInputStream(a[0]), maps);
            z.writeHook = new CustomCampaignPatcher(new CustomCampaign(), rmn, ccamp);
            ByteArrayOutputStream bz = new ByteArrayOutputStream(); z.write(bz);
            ZipInputStream zi = new ZipInputStream(new ByteArrayInputStream(bz.toByteArray())); ZipEntry ze; boolean cc2 = false;
            while ((ze = zi.getNextEntry()) != null) if (ze.getName().startsWith("cc/") || ze.getName().equals("crk/CCamp.class")) cc2 = true;
            ok(!cc2, "write() dengan campaign kosong: tidak ada cc/* atau crk/CCamp.class");
        }
        System.out.println(fail == 0 ? "SEMUA LULUS" : fail + " GAGAL");
        System.exit(fail == 0 ? 0 : 1);
    }
}
