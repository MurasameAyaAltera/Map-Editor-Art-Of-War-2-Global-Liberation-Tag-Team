import aowtool.*;
import java.io.*;
import java.util.*;

/**
 * Tes desktop Custom Campaign (Editor Stage 1).
 *   java -cp <aowtool-classes>:<crk.CCamp-classes>:<folder tes> CampaignTest <AoW_2_GL_cc9.jar> <Maps.class>
 * 1. wrap/sanitize identik dengan crk.CCamp.san/wrap (acak 20000 kasus; CCamp dipanggil lewat refleksi)
 * 2. baca cc/c dari JAR, tulis ulang cc/c: byte-identik
 * 3. proyek .aowcc: tulis lalu baca ulang; JAR sebagai sumber .zip
 * 4. validasi: batas 19900, 20 misi, teks
 * 5. geser / duplikasi / hapus
 */
public class CampaignTest {
    static int fail;
    static void ok(boolean c, String m) { if (!c) { fail++; System.out.println("GAGAL: " + m); } else System.out.println("ok: " + m); }

    static byte[] readAll(InputStream in) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        byte[] b = new byte[8192]; int n;
        while ((n = in.read(b)) > 0) bo.write(b, 0, n);
        in.close();
        return bo.toByteArray();
    }

    public static void main(String[] a) throws Exception {
        // ---- 1. teks vs game
        Class<?> g = Class.forName("crk.CCamp");
        java.lang.reflect.Method san = g.getMethod("san", String.class);
        java.lang.reflect.Method wrap = g.getMethod("wrap", String.class, int.class);
        Random r = new Random(7);
        String alpha = "abcXYZ019 .,!?:-'/()&\n\t_#@\u00e9\u00df\u0131<>;\"   aaaaaaaaaaaaaaaaaaaa bb ccc";
        int bad = 0;
        for (int i = 0; i < 20000; i++) {
            StringBuilder sb = new StringBuilder();
            int len = r.nextInt(120);
            for (int k = 0; k < len; k++) sb.append(alpha.charAt(r.nextInt(alpha.length())));
            String s = sb.toString();
            String s1 = CustomCampaign.sanitize(s), s2 = (String) san.invoke(null, s);
            String[] w2 = (String[]) wrap.invoke(null, s2, 15);
            List<String> w1 = CustomCampaign.wrap(s1, 15);
            if (!s1.equals(s2) || !w1.equals(Arrays.asList(w2))) { if (bad++ < 3) System.out.println("beda: [" + s + "]"); }
        }
        ok(bad == 0, "sanitize+wrap identik dengan crk.CCamp (20000 kasus acak), beda=" + bad);

        // ---- 2. baca dari JAR
        JarProject jar = new JarProject(new FileInputStream(a[0]), readAll(new FileInputStream(a[1])));
        String[] err = new String[1];
        CustomCampaign cc = CustomCampaign.fromJar(jar, err);
        ok(cc != null, "cc/c terbaca dari JAR (" + err[0] + ")");
        System.out.println("  misi=" + cc.size() + " intro=" + cc.intro.length() + " huruf, warn=" + cc.loadWarnings);
        for (int i = 0; i < cc.size(); i++) {
            CampaignMission m = cc.missions.get(i);
            System.out.println("  Misi " + (i + 1) + " '" + m.title + "' " + m.sizeLabel() + " " + m.mapInfo());
        }
        ok(cc.errors().isEmpty(), "campaign JAR valid: " + cc.errors());
        ok(Arrays.equals(cc.encodeMeta(), jar.resource("cc/c")), "encodeMeta == cc/c asli (byte-identik)");
        LinkedHashMap<String, byte[]> res = cc.toResources();
        boolean same = true;
        for (Map.Entry<String, byte[]> e : res.entrySet()) same &= Arrays.equals(e.getValue(), jar.resource(e.getKey()));
        ok(same && res.size() == cc.size() + 1, "toResources == resource JAR asli (" + res.keySet() + ")");

        // ---- 3. proyek
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        cc.writeProject(bo);
        CustomCampaign back = CustomCampaign.readZip(bo.toByteArray());
        ok(back.size() == cc.size() && back.intro.equals(cc.intro) && Arrays.equals(back.encodeMeta(), cc.encodeMeta()), "proyek .aowcc tulis/baca sama");
        for (int i = 0; i < cc.size(); i++) ok(Arrays.equals(back.missions.get(i).mapFile(), cc.missions.get(i).mapFile()), "peta misi " + (i + 1) + " sama setelah proyek");
        CustomCampaign fromJarZip = CustomCampaign.readZip(new FileInputStream(a[0]));
        ok(fromJarZip.size() == cc.size(), "JAR utuh bisa dibaca lewat readZip");
        try { CustomCampaign.readZip(new ByteArrayInputStream(new byte[]{'P', 'K', 5, 6, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0})); ok(false, "ZIP kosong harus ditolak"); }
        catch (IOException ex) { ok(true, "ZIP tanpa cc/c ditolak: " + ex.getMessage()); }

        // ---- 4. validasi
        CustomCampaign v = new CustomCampaign();
        ok(!v.errors().isEmpty(), "campaign kosong = ada kesalahan");
        byte[] map = cc.missions.get(0).mapFile();
        for (int i = 0; i < 20; i++) v.add("T" + i, "B", map.clone());
        ok(!v.canAdd(), "maks 20 misi");
        try { v.add("x", "", map); ok(false, "misi ke-21 harus ditolak"); } catch (IllegalStateException ex) { ok(true, "misi ke-21 ditolak"); }
        ok(v.errors().isEmpty(), "20 misi valid");
        byte[] big = new byte[19902 + 1];
        big[0] = (byte) ((big.length - 2) >> 8); big[1] = (byte) (big.length - 2);
        v.missions.get(3).setMapFile(big);
        ok(v.missions.get(3).mapTooBig() && v.missions.get(3).sizeLabel().contains("MELEBIHI"), "19901 B ditandai melebihi: " + v.missions.get(3).sizeLabel());
        ok(!v.errors().isEmpty(), "peta kebesaran = kesalahan");
        try { v.toResources(); ok(false, "toResources harus menolak"); } catch (IOException ex) { ok(true, "toResources menolak: " + ex.getMessage()); }
        // tepat di batas: ambil peta nyata lalu cek konstanta
        ok(CustomCampaign.MAX_MAP_LEN == 19900 && cc.missions.get(1).mapLength() <= 19900, "batas 19900; m2 asli " + cc.missions.get(1).mapLength());
        v.missions.get(3).setMapFile(map.clone());
        StringBuilder huge = new StringBuilder();
        for (int i = 0; i < 70000; i++) huge.append('a');
        v.intro = huge.toString();
        ok(!v.errors().isEmpty(), "intro > 65535 byte = kesalahan");
        v.intro = "";

        // ---- 5. susunan
        CustomCampaign o = new CustomCampaign();
        for (int i = 0; i < 3; i++) o.add("M" + i, "b" + i, map.clone());
        ok(o.move(0, -1) == -1 && o.move(2, 1) == -1, "geser melewati ujung ditolak");
        ok(o.move(2, -1) == 1 && o.missions.get(1).title.equals("M2") && o.missions.get(2).title.equals("M1"), "geser atas");
        ok(o.duplicate(0) == 1 && o.size() == 4 && o.missions.get(1).title.equals("M0") && o.missions.get(1) != o.missions.get(0), "duplikasi di bawah asli");
        o.missions.get(1).mapFile()[5] ^= 1;
        ok(o.missions.get(0).mapFile()[5] != o.missions.get(1).mapFile()[5], "salinan peta independen");
        o.remove(0);
        ok(o.size() == 3 && o.missions.get(0).title.equals("M0"), "hapus");
        byte[] meta = o.encodeMeta();
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(meta));
        in.readUnsignedByte(); in.readUnsignedByte(); in.readUTF();
        in.readUTF(); in.readUTF();
        ok(in.readUTF().equals("cc/m1"), "nama resource peta ditulis ulang berurutan cc/m1..");

        // ---- 6. layar teks
        List<String> ln = CustomCampaign.screenLines("Hello & World!! Ini coba lagi dengan kata supercalifragilistic.");
        System.out.println("  " + ln);
        ok(ln.get(0).equals("HELLO"), "'&' memecah baris");
        ok(CustomCampaign.screenTops(10, 6).equals(Arrays.asList(0, 3, 4)), "layar gulir 3 baris: " + CustomCampaign.screenTops(10, 6));
        ok(CustomCampaign.screenTops(3, 6).equals(Arrays.asList(0)), "teks pendek = 1 layar");
        ok(CustomCampaign.titleLines("A very long mission title that overflows").size() == 2 && CustomCampaign.titleOverflow("A very long mission title that overflows"), "judul dipotong 2 baris");
        ok(CustomCampaign.briefingRows(2) == 3 && CustomCampaign.briefingRows(1) == 4, "baris briefing = 6 - judul - 1");

        // ---- 7. hook tulis JAR
        final CustomCampaign hc = cc;
        jar.writeHook = new JarProject.WriteHook() {
            public void apply(LinkedHashMap<String, byte[]> out) throws IOException { out.putAll(hc.toResources()); out.put("cc/zz", new byte[]{1}); }
        };
        ByteArrayOutputStream jo = new ByteArrayOutputStream();
        jar.write(jo);
        CustomCampaign viaHook = CustomCampaign.readZip(jo.toByteArray());
        ok(viaHook.size() == cc.size(), "writeHook dipanggil saat JarProject.write, campaign terbaca lagi dari JAR hasil");
        System.out.println(fail == 0 ? "SEMUA LOLOS" : "ADA GAGAL: " + fail);
        System.exit(fail == 0 ? 0 : 1);
    }
}
