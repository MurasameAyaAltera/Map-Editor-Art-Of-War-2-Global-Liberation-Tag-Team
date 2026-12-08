import aowtool.*;
import java.io.*;
import java.util.*;

/**
 * Uji hook CustomCampaignPatcher pada JAR game Stage 5 (AoW_2_GL_RestartFix2.jar).
 *   java -cp <aowtool>:<test> Stage5JarTest <JAR Stage 5> <e.class sebelum Stage 5> <assets/rmn.class> <assets/crk/CCamp.class> [hasil.jar]
 * 1. JAR Stage 5 + campaign-nya sendiri -> hook tidak mengubah byte apa pun (e.class, a, 0/s0, rmn, CCamp, cc/*), urutan entri sama
 * 2. JAR yang sama tapi e.class diganti versi sebelum Stage 5 dan 0/s0 id 40 = Delete Map (mirip JAR Stage 4) -> hasil identik dengan JAR Stage 5
 * 3. patch kedua tidak mengubah apa pun
 */
public class Stage5JarTest {
    static int fail;
    static void chk(String n, boolean ok) { System.out.println((ok ? "LULUS " : "GAGAL ") + n); if (!ok) fail++; }
    public static void main(String[] a) throws Exception {
        final LinkedHashMap<String, byte[]> ref = PatcherTest.load(a[0]);
        byte[] pre = PatcherTest.file(a[1]), rmn = PatcherTest.file(a[2]), ccamp = PatcherTest.file(a[3]);
        CampaignSet set = CampaignSet.parse(new CustomCampaign.Source() { public byte[] get(String n) { return ref.get(n); } });
        chk("campaign terbaca dari JAR Stage 5 (" + set.size() + " campaign, " + set.totalMissions() + " misi)", set.hasContent());
        LinkedHashMap<String, byte[]> m1 = PatcherTest.copy(ref);
        new CustomCampaignPatcher(set, rmn, ccamp).apply(m1);
        chk("1. JAR Stage 5: hasil identik byte" + (PatcherTest.same(ref, m1, true) ? "" : " (beda: " + PatcherTest.diff(ref, m1) + ")"), PatcherTest.same(ref, m1, true));
        LinkedHashMap<String, byte[]> m2 = PatcherTest.copy(ref);
        m2.put("e.class", pre);
        byte[] s0 = m2.get("0/s0");
        String s = new String(s0, "ISO-8859-1"); int p = 0;
        for (int i = 0; i < 40; i++) p = s.indexOf('|', p) + 1;
        m2.put("0/s0", (s.substring(0, p) + "Delete Map" + s.substring(p + 10)).getBytes("ISO-8859-1"));
        new CustomCampaignPatcher(set, rmn, ccamp).apply(m2);
        chk("2. JAR sebelum Stage 5 -> identik dengan JAR Stage 5" + (PatcherTest.same(ref, m2, false) ? "" : " (beda: " + PatcherTest.diff(ref, m2) + ")"), PatcherTest.same(ref, m2, false));
        LinkedHashMap<String, byte[]> m3 = PatcherTest.copy(m2);
        new CustomCampaignPatcher(set, rmn, ccamp).apply(m3);
        chk("3. patch kedua tidak mengubah apa pun", PatcherTest.same(m2, m3, true));
        if (a.length > 4) {
            try (java.util.zip.ZipOutputStream zo = new java.util.zip.ZipOutputStream(new FileOutputStream(a[4]))) {
                for (Map.Entry<String, byte[]> e : m2.entrySet()) { zo.putNextEntry(new java.util.zip.ZipEntry(e.getKey())); zo.write(e.getValue()); zo.closeEntry(); }
            }
        }
        System.out.println(fail == 0 ? "SEMUA LULUS" : "ADA GAGAL");
        System.exit(fail);
    }
}
