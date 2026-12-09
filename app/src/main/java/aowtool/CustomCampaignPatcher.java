package aowtool;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Engine Custom Campaign (Editor Stage 2): menanamkan Custom Campaign ke JAR lewat {@link JarProject.WriteHook}.
 * Pure Java (tanpa dependency Android); class {@code rmn} dan {@code crk/CCamp} (Java v49) diterima sebagai byte array.
 *
 * Port byte-demi-byte dari tools/pubflag.py, tools/fixdm.py dan tools/patch_res.py (AoW_2_GL_CC_src9). Semua langkah IDEMPOTEN:
 * JAR yang sudah dipatch dibiarkan apa adanya, dan hasil patch kedua identik dengan patch pertama.
 *
 *  1. cc/c + cc/m<k> (campaign 1) lama dibuang, cc/c + cc/m1..mN dari {@link CustomCampaign#toResources()} ditulis (cc/i dan campaign 2.. dibiarkan); rmn.class dan crk/CCamp.class ditimpa.
 *  2. e.class: method al()V, c(B)V, a(I)V, j()V, aj()V jadi public; awal dm(Ld;IIII)V disisipi "if (id &lt; 0) id &amp;= 255" (13 byte);
 *     Stage 5: an()/ao() memanggil rmn.svn/ldn untuk nama store SAVE/LOAD per menu (tools/savesplit.py).
 *  3. resource 0/s0: + "Random Map|Custom Campaign|Record|" (id 128..130); id 40 "Delete Map" -> "Random Map" (Stage 5).
 *  4. resource a: potongan 80..83 (menu CUSTOM GAME = SELECT MAP, RANDOM MAP, CUSTOM CAMPAIGN, RECORD).
 *
 * Campaign null / tanpa misi: hook tidak mengubah apa pun.
 */
public final class CustomCampaignPatcher implements JarProject.WriteHook {
    public static final String RMN = "rmn.class", CCAMP = "crk/CCamp.class", ECLASS = "e.class", RES_A = "a", RES_S0 = "0/s0";

    /** Teks tambahan 0/s0 (id 128, 129, 130). */
    static final String S0_ADD = "Random Map|Custom Campaign|Record|";

    private final CustomCampaign campaign;
    /** Mode multi campaign (Editor Stage 5): bila tidak null, SEMUA resource campaign di JAR diganti oleh isi set ini. */
    private final CampaignSet set;
    private final byte[] rmnClass, ccampClass;

    /**
     * @param campaign   campaign aktif (boleh null: hook tidak melakukan apa-apa)
     * @param rmnClass   rmn.class (Java v49, tanpa StackMapTable) dari assets
     * @param ccampClass crk/CCamp.class (Java v49) dari assets
     */
    public CustomCampaignPatcher(CustomCampaign campaign, byte[] rmnClass, byte[] ccampClass) {
        this.campaign = campaign;
        this.set = null;
        this.rmnClass = rmnClass;
        this.ccampClass = ccampClass;
    }

    /**
     * Multi campaign: cc/i, cc/c, cc/c2.., cc/m.., cc/m2_.. lama di JAR dibuang semuanya, lalu diganti oleh isi {@code set}
     * (campaign yang sudah dihapus di editor ikut hilang dari JAR).
     */
    public CustomCampaignPatcher(CampaignSet set, byte[] rmnClass, byte[] ccampClass) {
        this.campaign = null;
        this.set = set;
        this.rmnClass = rmnClass;
        this.ccampClass = ccampClass;
    }

    /** True bila hook mode multi akan mengubah JAR (minimal satu campaign punya misi). */
    public static boolean active(CampaignSet s) {
        return s != null && s.hasContent();
    }

    /** True bila hook akan mengubah JAR (ada campaign dengan minimal satu misi). */
    public static boolean active(CustomCampaign cc) {
        return cc != null && !cc.missions.isEmpty();
    }

    public void apply(LinkedHashMap<String, byte[]> o) throws IOException {
        if (set != null ? !active(set) : !active(campaign)) return;   // edit map biasa: JAR ditulis seperti semula
        List<String> err = set != null ? set.errors() : campaign.errors();
        if (!err.isEmpty()) throw new IOException("Custom Campaign belum valid: " + err.get(0)
                + (err.size() > 1 ? " (+" + (err.size() - 1) + " masalah lain)" : ""));
        checkClass(rmnClass, "rmn.class");
        checkClass(ccampClass, "crk/CCamp.class");
        LinkedHashMap<String, byte[]> res = set != null ? set.toResources() : campaign.toResources();

        byte[] e = o.get(ECLASS), s0 = o.get(RES_S0), a = o.get(RES_A);
        if (e == null) throw new IOException("JAR tidak punya e.class: bukan JAR Art of War 2 Global Liberation yang dikenal");
        if (s0 == null) throw new IOException("JAR tidak punya resource 0/s0 (teks menu)");
        if (a == null) throw new IOException("JAR tidak punya resource a (tabel menu)");

        // semua patch dihitung dulu; map o baru diubah bila semuanya berhasil
        byte[] ne = patchEClass(e), ns0 = patchS0(s0), na = patchResA(a);

        boolean keepOwn = isTranslatedPatched(s0) && o.get(RMN) != null && o.get(CCAMP) != null;
        if (!keepOwn) {                                      // JAR terjemahan yang sudah dipatch: rmn.class / CCamp.class JAR dipertahankan
            o.put(RMN, rmnClass);                            // timpa / tambah (posisi entri lama dipertahankan)
            o.put(CCAMP, ccampClass);
        }
        for (Iterator<Map.Entry<String, byte[]>> it = o.entrySet().iterator(); it.hasNext();)
            if (set != null ? CampaignSet.isCampaignRes(it.next().getKey()) : isFirstCampaignRes(it.next().getKey())) it.remove();
            // mode satu campaign: hanya cc/c + cc/m<k> campaign 1 lama; cc/i dan campaign 2.. dibiarkan. Mode multi: semua resource campaign diganti.
        o.putAll(res);
        o.put(ECLASS, ne);
        o.put(RES_S0, ns0);
        o.put(RES_A, na);
    }

    /**
     * Multi campaign (game Stage 4): cc/i = daftar campaign; campaign 1 = cc/c + cc/m<angka> (yang dibaca dan ditulis editor ini),
     * campaign ke-k (k >= 2) = cc/c<k> + cc/m<k>_<angka>. Editor hanya mengganti campaign 1, jadi campaign lain di JAR tidak ikut terhapus.
     */
    static boolean isFirstCampaignRes(String k) {
        if (k.equals("cc/c")) return true;
        if (!k.startsWith("cc/m") || k.length() == 4) return false;
        for (int i = 4; i < k.length(); i++) if (k.charAt(i) < '0' || k.charAt(i) > '9') return false;
        return true;
    }

    private static void checkClass(byte[] c, String name) throws IOException {
        if (c == null || c.length < 10 || (c[0] & 255) != 0xCA || (c[1] & 255) != 0xFE || (c[2] & 255) != 0xBA || (c[3] & 255) != 0xBE)
            throw new IOException("Aset " + name + " di APK hilang atau rusak");
        int major = ((c[6] & 255) << 8) | (c[7] & 255);
        if (major > 49) throw new IOException("Aset " + name + " harus class Java v49 (ditemukan v" + major + ")");
    }

    // ------------------------------------------------------------------ e.class

    private static final String[][] PUBLIC_METHODS = {{"al", "()V"}, {"c", "(B)V"}, {"a", "(I)V"}, {"j", "()V"}, {"aj", "()V"}, {"ao", "()V"}};

    /** awal dm yang disisipkan: iload 4; ifge +11; iload 4; sipush 255; iand; istore 4. */
    static final byte[] DM_INS = {0x15, 0x04, (byte) 0x9C, 0x00, 0x0B, 0x15, 0x04, 0x11, 0x00, (byte) 0xFF, 0x7E, 0x36, 0x04};
    /** awal dm asli: iload 4; bipush 80; if_icmpne. */
    private static final byte[] DM_HEAD = {0x15, 0x04, 0x10, 0x50, (byte) 0xA0};

    private static int u2(byte[] b, int o) { return ((b[o] & 255) << 8) | (b[o + 1] & 255); }
    private static int u4(byte[] b, int o) { return ((b[o] & 255) << 24) | ((b[o + 1] & 255) << 16) | ((b[o + 2] & 255) << 8) | (b[o + 3] & 255); }
    private static void w2(byte[] b, int o, int v) { b[o] = (byte) (v >> 8); b[o + 1] = (byte) v; }
    private static void w4(byte[] b, int o, int v) { b[o] = (byte) (v >> 24); b[o + 1] = (byte) (v >> 16); b[o + 2] = (byte) (v >> 8); b[o + 3] = (byte) v; }

    /** Posisi bagian class: utf8 constant pool, offset awal daftar method. */
    private static final class Cls {
        String[] utf;
        int methodsAt;      // offset u2 jumlah method
    }

    private static Cls parse(byte[] b) throws IOException {
        if (b.length < 12 || u4(b, 0) != 0xCAFEBABE) throw new IOException("e.class bukan class Java");
        Cls c = new Cls();
        int n = u2(b, 8), p = 10;
        c.utf = new String[n];
        for (int i = 1; i < n; i++) {
            int t = b[p] & 255;
            switch (t) {
                case 1: {
                    int len = u2(b, p + 1);
                    c.utf[i] = new String(b, p + 3, len, "ISO-8859-1");   // nama method hanya ASCII
                    p += 3 + len;
                    break;
                }
                case 3: case 4: case 9: case 10: case 11: case 12: case 17: case 18: p += 5; break;
                case 5: case 6: p += 9; i++; break;
                case 7: case 8: case 16: p += 3; break;
                case 15: p += 4; break;
                default: throw new IOException("e.class: tag constant pool tidak dikenal " + t);
            }
        }
        p += 6;                                   // access, this, super
        p += 2 + 2 * u2(b, p);                    // interfaces
        int fc = u2(b, p); p += 2;
        for (int i = 0; i < fc; i++) {
            int ac = u2(b, p + 6); p += 8;
            for (int k = 0; k < ac; k++) p += 6 + u4(b, p + 2);
        }
        c.methodsAt = p;
        return c;
    }

    /** Patch e.class (pubflag + dm). Idempoten; mengembalikan array yang sama bila tak ada yang perlu diubah. */
    public static byte[] patchEClass(byte[] cls) throws IOException {
        Cls c = parse(cls);
        byte[] b = cls.clone();
        boolean changed = false;
        // ---- 1. akses public (tools/pubflag.py)
        boolean[] seen = new boolean[PUBLIC_METHODS.length];
        int p = c.methodsAt, cnt = u2(b, p); p += 2;
        for (int i = 0; i < cnt; i++) {
            int fl = u2(b, p);
            String nm = c.utf[u2(b, p + 2)], ds = c.utf[u2(b, p + 4)];
            for (int t = 0; t < PUBLIC_METHODS.length; t++) {
                if (!PUBLIC_METHODS[t][0].equals(nm) || !PUBLIC_METHODS[t][1].equals(ds)) continue;
                seen[t] = true;
                if ((fl & 0x0001) != 0) continue;                       // sudah public
                w2(b, p, (fl & ~0x0006) | 0x0001);                      // buang private/protected, pasang public
                changed = true;
            }
            int ac = u2(b, p + 6); p += 8;
            for (int k = 0; k < ac; k++) p += 6 + u4(b, p + 2);
        }
        for (int t = 0; t < seen.length; t++)
            if (!seen[t]) throw new IOException("e.class: method " + PUBLIC_METHODS[t][0] + PUBLIC_METHODS[t][1] + " tidak ditemukan (bukan JAR yang dikenal)");
        // ---- 2. dm(Ld;IIII)V: if (id < 0) id &= 255 (tools/fixdm.py)
        byte[] r = patchDm(b, c);
        if (r != null) { b = r; changed = true; }
        // ---- 3. save terpisah per menu (game Stage 5, tools/savesplit.py): nama store SAVE/LOAD lewat rmn.svn / rmn.ldn
        r = patchSaveSplit(b);
        if (r != null) { b = r; changed = true; }
        return changed ? b : cls;
    }

    /** Sisipkan DM_INS di awal dm; null bila sudah dipatch. {@code b} sudah berisi perubahan flag (offset tidak bergeser). */
    private static byte[] patchDm(byte[] b, Cls c) throws IOException {
        int p = c.methodsAt, cnt = u2(b, p); p += 2;
        for (int i = 0; i < cnt; i++) {
            String nm = c.utf[u2(b, p + 2)], ds = c.utf[u2(b, p + 4)];
            int ac = u2(b, p + 6), q = p + 8;
            for (int k = 0; k < ac; k++) {
                String an = c.utf[u2(b, q)];
                int alen = u4(b, q + 2);
                if (nm.equals("dm") && ds.equals("(Ld;IIII)V") && an.equals("Code")) {
                    int cs = q + 6;                                     // max_stack(2) max_locals(2) code_length(4) code...
                    if (u2(b, cs) < 2 || u2(b, cs + 2) != 5) throw new IOException("e.class: dm punya max_stack/max_locals tak terduga");
                    int cl = u4(b, cs + 4), code = cs + 8;
                    if (regionEquals(b, code, DM_INS)) return null;     // sudah dipatch
                    if (!regionEquals(b, code, DM_HEAD)) throw new IOException("e.class: awal dm tidak dikenal");
                    int exc = code + cl;
                    if (u2(b, exc) != 0) throw new IOException("e.class: dm punya exception table");
                    if (u2(b, exc + 2) != 0) throw new IOException("e.class: dm punya atribut (LineNumberTable dll)");
                    if (alen != 12 + cl) throw new IOException("e.class: panjang atribut Code dm tidak terduga");
                    byte[] out = new byte[b.length + DM_INS.length];
                    System.arraycopy(b, 0, out, 0, code);
                    System.arraycopy(DM_INS, 0, out, code, DM_INS.length);
                    System.arraycopy(b, code, out, code + DM_INS.length, b.length - code);
                    w4(out, cs + 4, cl + DM_INS.length);
                    w4(out, q + 2, alen + DM_INS.length);
                    return out;
                }
                q += 6 + alen;
            }
            p = q;
        }
        throw new IOException("e.class: method dm(Ld;IIII)V tidak ditemukan");
    }

    private static boolean regionEquals(byte[] b, int at, byte[] v) {
        if (at < 0 || at + v.length > b.length) return false;
        for (int i = 0; i < v.length; i++) if (b[at + i] != v[i]) return false;
        return true;
    }

    // ------------------------------------------------------------------ Stage 5: save terpisah (tools/savesplit.py)

    /** Constant pool e.class lengkap (entri mentah) untuk menambah Methodref. */
    private static final class Pool {
        final byte[] b;
        final List<byte[]> raw = new ArrayList<byte[]>();   // indeks 0 = null; entri kedua long/double = null
        final List<String> utf = new ArrayList<String>();
        int end;                                            // offset byte sesudah constant pool

        Pool(byte[] b) throws IOException {
            this.b = b;
            if (b.length < 12 || u4(b, 0) != 0xCAFEBABE) throw new IOException("e.class bukan class Java");
            int n = u2(b, 8), p = 10;
            raw.add(null); utf.add(null);
            for (int i = 1; i < n; i++) {
                int t = b[p] & 255, sz;
                String u = null;
                switch (t) {
                    case 1: sz = 3 + u2(b, p + 1); u = new String(b, p + 3, sz - 3, "ISO-8859-1"); break;
                    case 3: case 4: case 9: case 10: case 11: case 12: case 17: case 18: sz = 5; break;
                    case 5: case 6: sz = 9; break;
                    case 7: case 8: case 16: sz = 3; break;
                    case 15: sz = 4; break;
                    default: throw new IOException("e.class: tag constant pool tidak dikenal " + t);
                }
                raw.add(java.util.Arrays.copyOfRange(b, p, p + sz)); utf.add(u);
                p += sz;
                if (t == 5 || t == 6) { raw.add(null); utf.add(null); i++; }
            }
            end = p;
        }

        int findUtf(String s) {
            for (int i = 1; i < raw.size(); i++) if (raw.get(i) != null && raw.get(i)[0] == 1 && s.equals(utf.get(i))) return i;
            return 0;
        }

        int findNamed(int tag, String s) {          // 7 = class, 8 = string: indeks utf8 di byte 1..2
            for (int i = 1; i < raw.size(); i++) {
                byte[] e = raw.get(i);
                if (e != null && (e[0] & 255) == tag && s.equals(utf.get(u2(e, 1)))) return i;
            }
            return 0;
        }

        int findField(String cls, String name, String desc) {
            for (int i = 1; i < raw.size(); i++) {
                byte[] e = raw.get(i);
                if (e == null || e[0] != 9) continue;
                int c = u2(e, 1), nt = u2(e, 3);
                if (!cls.equals(utf.get(u2(raw.get(c), 1)))) continue;
                if (name.equals(utf.get(u2(raw.get(nt), 1))) && desc.equals(utf.get(u2(raw.get(nt), 3)))) return i;
            }
            return 0;
        }

        int add(byte[] e, String u) {
            raw.add(e); utf.add(u);
            return raw.size() - 1;
        }

        int addUtf(String s) throws IOException {
            int i = findUtf(s);
            if (i != 0) return i;
            byte[] v = s.getBytes("ISO-8859-1"), e = new byte[3 + v.length];
            e[0] = 1; w2(e, 1, v.length); System.arraycopy(v, 0, e, 3, v.length);
            return add(e, s);
        }

        int addMethodref(int cls, String name, String desc) throws IOException {
            int n = addUtf(name), d = addUtf(desc);
            byte[] nt = new byte[5]; nt[0] = 12; w2(nt, 1, n); w2(nt, 3, d);
            int ntI = add(nt, null);
            byte[] mr = new byte[5]; mr[0] = 10; w2(mr, 1, cls); w2(mr, 3, ntI);
            return add(mr, null);
        }

        /** Posisi awal atribut Code (name_index) tiap method bernama nm dengan deskriptor ()V. */
        List<Integer> codeOf(String nm) {
            List<Integer> out = new ArrayList<Integer>();
            int p = end + 6;
            p += 2 + 2 * u2(b, p);
            int fc = u2(b, p); p += 2;
            for (int i = 0; i < fc; i++) { int ac = u2(b, p + 6); p += 8; for (int k = 0; k < ac; k++) p += 6 + u4(b, p + 2); }
            int mc = u2(b, p); p += 2;
            for (int i = 0; i < mc; i++) {
                String n = utf.get(u2(b, p + 2)), d = utf.get(u2(b, p + 4));
                int ac = u2(b, p + 6); p += 8;
                int code = -1;
                for (int k = 0; k < ac; k++) { if ("Code".equals(utf.get(u2(b, p)))) code = p; p += 6 + u4(b, p + 2); }
                if (n.equals(nm) && d.equals("()V") && code >= 0) out.add(code);
            }
            return out;
        }

        byte[] serialize(byte[] body) {
            java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream(body.length + 64);
            o.write(body, 0, 8);
            int cnt = raw.size();
            o.write(cnt >> 8); o.write(cnt);
            for (int i = 1; i < raw.size(); i++) if (raw.get(i) != null) o.write(raw.get(i), 0, raw.get(i).length);
            o.write(body, end, body.length - end);
            return o.toByteArray();
        }
    }

    /** Ganti pola di Code (panjang sama) lalu buang entri StackMap di offset (awal+13, awal+16). Mengembalikan atribut Code baru (dari name_index). */
    private static byte[] patchCode(Pool cf, byte[] b, int off, byte[] pat, byte[] repl, int want) throws IOException {
        int alen = u4(b, off + 2);
        byte[] attr = java.util.Arrays.copyOfRange(b, off + 6, off + 6 + alen);
        int clen = u4(attr, 4);
        byte[] code = java.util.Arrays.copyOfRange(attr, 8, 8 + clen);
        List<Integer> starts = new ArrayList<Integer>();
        for (int i = 0; i + pat.length <= clen; i++) if (regionEquals(code, i, pat)) starts.add(i);
        if (starts.size() != want) throw new IOException("e.class: pola save/load " + starts.size() + "x ditemukan, diharapkan " + want + "x (bukan JAR yang dikenal)");
        for (int s : starts) System.arraycopy(repl, 0, code, s, repl.length);
        int q = 8 + clen, etl = u2(attr, q);
        for (int k = 0; k < etl; k++)
            for (int s : starts) for (int j = 0; j < 3; j++) {
                int x = u2(attr, q + 2 + 8 * k + 2 * j);
                if (x > s && x < s + 16) throw new IOException("e.class: exception table di dalam pola save/load");
            }
        q += 2 + 8 * etl;
        int subCnt = u2(attr, q); q += 2;
        java.io.ByteArrayOutputStream subs = new java.io.ByteArrayOutputStream();
        int removed = 0;
        for (int i = 0; i < subCnt; i++) {
            int nm = u2(attr, q), ln = u4(attr, q + 2);
            byte[] data = java.util.Arrays.copyOfRange(attr, q + 6, q + 6 + ln);
            q += 6 + ln;
            String an = cf.utf.get(nm);
            if ("StackMap".equals(an)) {
                int n = u2(data, 0), r = 2;
                java.io.ByteArrayOutputStream keep = new java.io.ByteArrayOutputStream();
                int kept = 0;
                for (int f = 0; f < n; f++) {
                    int st = r, o = u2(data, r);
                    r += 2;
                    for (int part = 0; part < 2; part++) {
                        int cnt = u2(data, r); r += 2;
                        for (int v = 0; v < cnt; v++) { int t = data[r] & 255; r += (t == 7 || t == 8) ? 3 : 1; }
                    }
                    boolean drop = false;
                    for (int s : starts) {
                        if (o == s + 13 || o == s + 16) drop = true;
                        else if (o > s && o < s + 16) throw new IOException("e.class: frame StackMap di dalam pola save/load");
                    }
                    if (drop) { removed++; continue; }
                    keep.write(data, st, r - st); kept++;
                }
                if (r != data.length) throw new IOException("e.class: StackMap tak terduga");
                byte[] nd = new byte[2 + keep.size()];
                w2(nd, 0, kept); System.arraycopy(keep.toByteArray(), 0, nd, 2, keep.size());
                data = nd;
            } else if ("StackMapTable".equals(an)) {
                throw new IOException("e.class: StackMapTable tak diharapkan");
            }
            byte[] h = new byte[6]; w2(h, 0, nm); w4(h, 2, data.length);
            subs.write(h, 0, 6); subs.write(data, 0, data.length);
        }
        if (removed != 2 * starts.size()) throw new IOException("e.class: frame StackMap pola save/load tidak lengkap");
        java.io.ByteArrayOutputStream na = new java.io.ByteArrayOutputStream();
        na.write(attr, 0, 8); na.write(code, 0, clen);
        na.write(attr, 8 + clen, 2 + 8 * etl);
        na.write(subCnt >> 8); na.write(subCnt);    // jumlah atribut tidak berubah
        na.write(subs.toByteArray(), 0, subs.size());
        byte[] body = na.toByteArray(), out = new byte[6 + body.length];
        out[0] = b[off]; out[1] = b[off + 1]; w4(out, 2, body.length);
        System.arraycopy(body, 0, out, 6, body.length);
        return out;
    }

    /**
     * e.an() (SAVE) dan e.ao() (LOAD) membangun nama store "aow21" + (H == 0 ? "1" : "4"). Pola 16 byte itu diganti
     * {@code aload_0; invokestatic rmn.svn / rmn.ldn (Le;)Ljava/lang/String;} + 12 nop (panjang sama, offset lain tak bergeser).
     * null bila sudah dipatch.
     */
    static byte[] patchSaveSplit(byte[] cls) throws IOException {
        Pool cf = new Pool(cls);
        int rmn = cf.findNamed(7, "rmn");
        if (rmn == 0) throw new IOException("e.class tanpa referensi rmn (bukan JAR yang dikenal)");
        if (cf.findUtf("svn") != 0 && cf.findUtf("ldn") != 0) return null;
        int H = cf.findField("e", "H", "I"), s1 = cf.findNamed(8, "1"), s4 = cf.findNamed(8, "4");
        if (H == 0 || s1 == 0 || s4 == 0) throw new IOException("e.class: field H / teks \"1\" / \"4\" tidak ditemukan (bukan JAR yang dikenal)");
        byte[] pat = new byte[16];
        pat[0] = 0x2a; pat[1] = (byte) 0xb4; w2(pat, 2, H); pat[4] = (byte) 0x9a; pat[5] = 0; pat[6] = 9;
        pat[7] = 0x13; w2(pat, 8, s1); pat[10] = (byte) 0xa7; pat[11] = 0; pat[12] = 6; pat[13] = 0x13; w2(pat, 14, s4);
        int sv = cf.addMethodref(rmn, "svn", "(Le;)Ljava/lang/String;");
        int ld = cf.addMethodref(rmn, "ldn", "(Le;)Ljava/lang/String;");
        if (cf.raw.size() >= 65535) throw new IOException("e.class: constant pool penuh");
        byte[] repSv = new byte[16], repLd = new byte[16];
        repSv[0] = repLd[0] = 0x2a; repSv[1] = repLd[1] = (byte) 0xb8; w2(repSv, 2, sv); w2(repLd, 2, ld);
        List<Integer> an = cf.codeOf("an"), ao = cf.codeOf("ao");
        if (an.size() != 1 || ao.size() != 1) throw new IOException("e.class: an()/ao() tidak ditemukan");
        byte[] b = cls.clone();
        // dari belakang ke depan supaya offset depan tidak bergeser
        int[] offs = {an.get(0), ao.get(0)};
        byte[][] reps = {repSv, repLd};
        int[] wants = {2, 1};
        byte[][] news = new byte[2][];
        for (int i = 0; i < 2; i++) news[i] = patchCode(cf, cls, offs[i], pat, reps[i], wants[i]);
        for (int k : offs[0] > offs[1] ? new int[] {0, 1} : new int[] {1, 0}) {
            int off = offs[k], old = 6 + u4(b, off + 2);
            byte[] nb = new byte[b.length - old + news[k].length];
            System.arraycopy(b, 0, nb, 0, off);
            System.arraycopy(news[k], 0, nb, off, news[k].length);
            System.arraycopy(b, off + old, nb, off + news[k].length, b.length - off - old);
            b = nb;
        }
        return cf.serialize(b);
    }

    // ------------------------------------------------------------------ 0/s0

    /** Teks menu: tambah "Random Map|Custom Campaign|Record|" (id 128..130). Idempoten. */
    public static byte[] patchS0(byte[] s0) throws IOException {
        if (isTranslatedPatched(s0)) return s0;   // JAR terjemahan: sudah 131 entri, teks tambahan sudah bukan bahasa Inggris
        return fixId40(addS0(s0));
    }

    /** True bila 0/s0 sudah 131 entri (sudah dipatch) tetapi tidak berakhiran teks Inggris S0_ADD (hasil terjemahan). */
    static boolean isTranslatedPatched(byte[] s0) throws IOException {
        if (s0 == null || s0.length == 0 || s0[s0.length - 1] != '|' || count(s0, '|') != 131) return false;
        return !endsWith(s0, S0_ADD.getBytes("ISO-8859-1"));
    }

    /** Stage 5: id 40 \"Delete Map\" (yatim sejak Stage 3) -> \"Random Map\" (panjang sama), judul layar CONTINUE/NEW GAME RANDOM MAP. Idempoten. */
    static byte[] fixId40(byte[] s0) throws IOException {
        int p = 0;
        for (int i = 0; i < 40; i++) {
            while (p < s0.length && s0[p] != '|') p++;
            p++;
        }
        byte[] del = "Delete Map|".getBytes("ISO-8859-1"), rnd = "Random Map|".getBytes("ISO-8859-1");
        if (regionEquals(s0, p, rnd)) return s0;
        if (!regionEquals(s0, p, del)) throw new IOException("0/s0: entri 40 bukan Delete Map / Random Map (bukan JAR yang dikenal)");
        byte[] r = s0.clone();
        System.arraycopy(rnd, 0, r, p, rnd.length);
        return r;
    }

    private static byte[] addS0(byte[] s0) throws IOException {
        byte[] add = S0_ADD.getBytes("ISO-8859-1");
        if (endsWith(s0, add)) return s0;
        if (s0.length == 0 || s0[s0.length - 1] != '|' || count(s0, '|') != 128)
            throw new IOException("0/s0 tidak dikenal: harus berakhiran '|' dengan tepat 128 entri (ditemukan " + count(s0, '|') + ")");
        if (s0.length - 128 + 31 >= 1200) throw new IOException("0/s0 terlalu panjang untuk buffer teks game (1200 karakter)");
        byte[] r = new byte[s0.length + add.length];
        System.arraycopy(s0, 0, r, 0, s0.length);
        System.arraycopy(add, 0, r, s0.length, add.length);
        if (count(r, '|') != 131) throw new IOException("0/s0: jumlah entri hasil patch tidak 131");   // < 140 (d.x = short[140])
        return r;
    }

    private static boolean endsWith(byte[] b, byte[] v) {
        return b.length >= v.length && regionEquals(b, b.length - v.length, v);
    }

    private static int count(byte[] b, char ch) {
        int n = 0;
        for (int i = 0; i < b.length; i++) if (b[i] == ch) n++;
        return n;
    }

    // ------------------------------------------------------------------ a (tabel menu)

    private static int le16(byte[] b, int o) { return (b[o] & 255) | ((b[o + 1] & 255) << 8); }

    /** Potongan 80..83 resource a (tools/patch_res.py). Idempoten: potongan 80 pada di=6 sudah [14,128,129,130] = sudah dipatch. */
    public static byte[] patchResA(byte[] a) throws IOException {
        final int PIECES = 139;
        int[] st = new int[PIECES], len = new int[PIECES];
        int p = 0, total = 0;
        for (int i = 0; i < PIECES; i++) {
            if (p + 2 > a.length) throw new IOException("resource a terpotong (potongan " + i + ")");
            int n = le16(a, p);
            if (p + 2 + n > a.length) throw new IOException("resource a terpotong (potongan " + i + ")");
            st[i] = p; len[i] = n; p += 2 + n; total += n;
        }
        byte[] p80 = piece(a, st[80], len[80]), p81 = piece(a, st[81], len[81]), p82 = piece(a, st[82], len[82]), p83 = piece(a, st[83], len[83]);
        if (p80.length > 26 && p80[23] == 14 && (p80[24] & 255) == 128 && (p80[25] & 255) == 129 && (p80[26] & 255) == 130) {
            // sudah dipatch: pastikan sisanya konsisten, lalu biarkan
            if (p83.length != 131 || p82[6] != 10)
                throw new IOException("resource a setengah dipatch (potongan 80 baru, 82/83 lama); pakai JAR asli");
            return a;
        }
        if (total > 5500) throw new IOException("resource a lebih besar dari buffer game (5500)");
        if (!(p80.length > 25 && p80[23] == 14 && p80[24] == 13 && p80[25] == 40))
            throw new IOException("resource a: potongan 80 tidak dikenal (menu CUSTOM GAME bukan Select/Load/Delete Map)");
        if (!(p81.length == 66 && p81[6] == 23 && p81[7] == 26)) throw new IOException("resource a: potongan 81 tidak dikenal");
        if (p82.length <= 6 || p82[6] != 12) throw new IOException("resource a: potongan 82 tidak dikenal (judul New Game)");
        if (p83.length != 128) throw new IOException("resource a: potongan 83 tidak dikenal");

        // 80: SELECT MAP tetap id 14; 3 id baru menggantikan Load/Delete Map (3 byte -> 4 byte)
        byte[] n80 = new byte[p80.length + 1];
        System.arraycopy(p80, 0, n80, 0, 23);
        n80[23] = 14; n80[24] = (byte) 128; n80[25] = (byte) 129; n80[26] = (byte) 130;
        System.arraycopy(p80, 26, n80, 27, p80.length - 26);
        if (n80.length != 93) throw new IOException("resource a: panjang potongan 80 hasil patch tidak 93");
        for (int i = 7; i < p81.length; i++) p81[i]++;               // layar sesudah di 6 bergeser satu
        p82[6] = 10;                                                 // judul "Custom Game"
        byte[] n83 = new byte[p83.length + 3];                       // aksi -1 (0xFF): ditangani rmn.ky
        System.arraycopy(p83, 0, n83, 0, p83.length);
        for (int i = p83.length; i < n83.length; i++) n83[i] = (byte) 0xFF;
        if (total + 4 > 5500) throw new IOException("resource a hasil patch melebihi buffer game (5500)");

        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream(a.length + 4);
        byte[][] np = {n80, p81, p82, n83};
        int last = 0;
        for (int k = 0; k < 4; k++) {
            int i = 80 + k;
            out.write(a, last, st[i] - last);
            out.write(np[k].length & 255); out.write((np[k].length >> 8) & 255);
            out.write(np[k], 0, np[k].length);
            last = st[i] + 2 + len[i];
        }
        out.write(a, last, a.length - last);
        return out.toByteArray();
    }

    private static byte[] piece(byte[] a, int start, int n) {
        byte[] r = new byte[n];
        System.arraycopy(a, start + 2, r, 0, n);
        return r;
    }

    /** Daftar nama resource yang disentuh hook (untuk log / uji). */
    public static List<String> touched() {
        List<String> l = new ArrayList<String>();
        l.add(RMN); l.add(CCAMP); l.add(ECLASS); l.add(RES_S0); l.add(RES_A); l.add("cc/*");
        return l;
    }
}
