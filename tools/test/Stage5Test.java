import aowtool.CustomCampaignPatcher;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Uji patch Stage 5 (save terpisah). Pakai: java -cp <aowtool>:<test> Stage5Test <e.class sebelum Stage 5 (Stage 4: pubflag + dm belum / sudah, tanpa svn/ldn)> <JAR Stage 5 referensi (AoW_2_GL_RestartFix2.jar)> */
public class Stage5Test {
    static int fail = 0;
    static void chk(String n, boolean ok) { System.out.println((ok ? "LULUS " : "GAGAL ") + n); if (!ok) fail++; }
    static byte[] rd(InputStream is) throws IOException { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[8192]; int n; while ((n = is.read(b)) > 0) o.write(b, 0, n); return o.toByteArray(); }
    public static void main(String[] a) throws Exception {
        byte[] raw = rd(new FileInputStream(a[0]));
        ZipFile z = new ZipFile(a[1]);
        byte[] ref = rd(z.getInputStream(z.getEntry("e.class"))), refS0 = rd(z.getInputStream(z.getEntry("0/s0")));
        byte[] p1 = CustomCampaignPatcher.patchEClass(raw);
        chk("e.class mentah -> identik byte dengan JAR Stage 5 (" + p1.length + " vs " + ref.length + ")", Arrays.equals(p1, ref));
        chk("e.class Stage 5 dipatch lagi: tidak berubah", Arrays.equals(CustomCampaignPatcher.patchEClass(ref), ref));
        chk("patch dua kali dari mentah identik", Arrays.equals(CustomCampaignPatcher.patchEClass(p1), p1));
        // 0/s0 mentah = referensi tanpa 3 teks tambahan dan id 40 = Delete Map
        String s = new String(refS0, "ISO-8859-1");
        String add = "Random Map|Custom Campaign|Record|";
        chk("referensi berakhiran teks tambahan", s.endsWith(add));
        String[] parts = s.substring(0, s.length() - add.length()).split("\\|", -1);
        parts[40] = "Delete Map";
        StringBuilder sb = new StringBuilder(); for (int i = 0; i < parts.length - 1; i++) sb.append(parts[i]).append('|');
        byte[] rawS0 = sb.toString().getBytes("ISO-8859-1");
        byte[] n0 = CustomCampaignPatcher.patchS0(rawS0);
        chk("0/s0 mentah -> identik dengan JAR Stage 5", Arrays.equals(n0, refS0));
        chk("0/s0 Stage 4 (id 40 Delete Map, sudah 3 teks) -> id 40 Random Map", Arrays.equals(CustomCampaignPatcher.patchS0(replace40(refS0)), refS0));
        chk("0/s0 Stage 5 dipatch lagi: tidak berubah", Arrays.equals(CustomCampaignPatcher.patchS0(refS0), refS0));
        // pola tak dikenal harus ditolak, bukan merusak
        try { CustomCampaignPatcher.patchEClass(new byte[] {1, 2, 3}); chk("class rusak ditolak", false); } catch (IOException e) { chk("class rusak ditolak", true); }
        System.out.println(fail == 0 ? "SEMUA LULUS" : "ADA GAGAL");
        System.exit(fail);
    }
    static byte[] replace40(byte[] s0) throws Exception {
        String s = new String(s0, "ISO-8859-1"); int p = 0;
        for (int i = 0; i < 40; i++) p = s.indexOf('|', p) + 1;
        return (s.substring(0, p) + "Delete Map" + s.substring(p + 10)).getBytes("ISO-8859-1");
    }
}
