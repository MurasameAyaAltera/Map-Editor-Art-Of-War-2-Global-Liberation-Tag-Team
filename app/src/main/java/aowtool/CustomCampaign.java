package aowtool;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Model Custom Campaign untuk JAR AoW2 GL (cc9).
 *
 * Format di JAR (DataOutputStream big-endian):
 *   cc/c  : u8 versi(1), u8 N(1..20), UTF intro, N x (UTF judul, UTF briefing, UTF "cc/m"+k)
 *   cc/mK : [u16 panjang][byte peta], panjang <= 19900 (identik dengan map1..31)
 *
 * Proyek lokal (.aowcc / .zip) = ZIP berisi persis entri di atas (cc/c, cc/m1..cc/mN), jadi bisa dibuka dengan
 * pengelola arsip biasa dan JAR yang sudah berisi campaign juga bisa dimuat dengan jalur yang sama.
 *
 * Helper teks {@link #sanitize}, {@link #wrap} adalah port persis dari crk.CCamp.san / wrap di game, supaya
 * pratinjau sama dengan layar J2ME.
 */
public final class CustomCampaign {
    public static final int VERSION = 1;
    public static final int MAX_MISSIONS = 20;
    /** Batas panjang data peta (tanpa 2 byte header); file penuh maksimum 19902 byte. */
    public static final int MAX_MAP_LEN = 19900;
    /** Maksimum huruf per baris layar game. */
    public static final int WIDTH = 15;
    /** Baris per halaman layar Intro; kartu misi memakai PAGE_ROWS - baris judul - 1. */
    public static final int PAGE_ROWS = 6;
    public static final int TITLE_MAX_ROWS = 2;
    /** Game menggulir 3 baris per ketukan atas/bawah. */
    public static final int SCROLL_STEP = 3;

    public static final String META = "cc/c";
    public static final String MAP_PREFIX = "cc/m";

    public String intro = "";
    public final List<CampaignMission> missions = new ArrayList<CampaignMission>();
    /** Peringatan saat membaca (berkas terpotong, peta hilang, lebih dari 20 misi, ...). */
    public final List<String> loadWarnings = new ArrayList<String>();
    /** Berasal dari cc/c di JAR yang dibuka (bukan proyek baru / proyek lokal). */
    public boolean fromJar;
    /** Ada perubahan sejak dimuat / terakhir disimpan sebagai proyek. */
    public boolean dirty;

    // ------------------------------------------------------------------ teks (port crk.CCamp)

    /** Huruf besar; hanya A-Z 0-9 spasi dan .,!?:-'/() yang lolos, sisanya jadi spasi. '&' dan baris baru = pecah baris. */
    public static String sanitize(String s) {
        if (s == null) return "";
        s = s.toUpperCase();   // sama dengan game: String.toUpperCase() (mis. ß -> SS), bukan per-karakter
        StringBuilder b = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&' || c == '\n') b.append('\n');
            else if ((c >= 'A' && c <= 'Z') || (c >= '0' && c <= '9') || c == ' ' || ".,!?:-'/()".indexOf(c) >= 0) b.append(c);
            else b.append(' ');
        }
        return b.toString();
    }

    /** Bungkus kata ke baris <= w huruf (kata lebih panjang dipotong). Baris kosong antar paragraf dipertahankan. */
    public static List<String> wrap(String s, int w) {
        List<String> v = new ArrayList<String>();
        int p = 0, len = s.length();
        while (p <= len) {
            int q = s.indexOf('\n', p);
            if (q < 0) q = len;
            para(s.substring(p, q), w, v);
            p = q + 1;
        }
        while (v.size() > 0 && v.get(v.size() - 1).length() == 0) v.remove(v.size() - 1);
        return v;
    }

    private static void para(String s, int w, List<String> v) {
        StringBuilder ln = new StringBuilder();
        int i = 0, len = s.length();
        boolean any = false;
        while (i < len) {
            while (i < len && s.charAt(i) == ' ') i++;
            if (i >= len) break;
            int j = i;
            while (j < len && s.charAt(j) != ' ') j++;
            String wd = s.substring(i, j);
            i = j;
            any = true;
            while (wd.length() > w) {
                if (ln.length() > 0) {
                    v.add(ln.toString());
                    ln.setLength(0);
                }
                v.add(wd.substring(0, w));
                wd = wd.substring(w);
            }
            if (ln.length() == 0) ln.append(wd);
            else if (ln.length() + 1 + wd.length() <= w) ln.append(' ').append(wd);
            else {
                v.add(ln.toString());
                ln.setLength(0);
                ln.append(wd);
            }
        }
        if (ln.length() > 0) v.add(ln.toString());
        else if (!any) v.add("");
    }

    /** Baris layar untuk teks mentah (kapital, dibungkus 15 huruf). Dipakai Intro dan Briefing. */
    public static List<String> screenLines(String raw) {
        return wrap(sanitize(raw), WIDTH);
    }

    /** Judul misi seperti di kartu game: maksimal 2 baris, minimal 1 baris (kosong bila judul kosong). */
    public static List<String> titleLines(String title) {
        List<String> h = wrap(sanitize(title), WIDTH);
        if (h.isEmpty()) h.add("");
        if (h.size() > TITLE_MAX_ROWS) return new ArrayList<String>(h.subList(0, TITLE_MAX_ROWS));
        return h;
    }

    /** True bila judul butuh lebih dari 2 baris (baris ke-3 dst. dipotong game). */
    public static boolean titleOverflow(String title) {
        return wrap(sanitize(title), WIDTH).size() > TITLE_MAX_ROWS;
    }

    /** Baris briefing yang terlihat sekaligus di kartu misi, menurut jumlah baris judul. */
    public static int briefingRows(int titleRows) {
        return PAGE_ROWS - titleRows - 1;
    }

    /**
     * Posisi baris-awal (top) tiap layar bila pemain menekan bawah berulang: game menggulir 3 baris per ketukan dan
     * berhenti di (jumlah baris - baris tampak). Selalu ada minimal 1 layar (top = 0).
     */
    public static List<Integer> screenTops(int lineCount, int rows) {
        List<Integer> tops = new ArrayList<Integer>();
        int mx = Math.max(0, lineCount - rows);
        for (int t = 0; ; t += SCROLL_STEP) {
            if (t > mx) t = mx;
            tops.add(t);
            if (t >= mx) break;
        }
        return tops;
    }

    /** Panjang byte writeUTF (modified UTF-8) sebuah string; batas format 65535. */
    public static int utfLength(String s) {
        int n = 0;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            n += (c >= 1 && c <= 127) ? 1 : (c > 2047 ? 3 : 2);
        }
        return n;
    }

    // ------------------------------------------------------------------ operasi daftar misi

    public int size() { return missions.size(); }

    public boolean isEmpty() { return missions.isEmpty() && intro.length() == 0; }

    public boolean canAdd() { return missions.size() < MAX_MISSIONS; }

    public String defaultTitle() { return "MISSION " + (missions.size() + 1); }

    public CampaignMission add(String title, String briefing, byte[] mapFile) {
        if (!canAdd()) throw new IllegalStateException("Maksimal " + MAX_MISSIONS + " misi");
        CampaignMission m = new CampaignMission(title, briefing, mapFile);
        missions.add(m);
        dirty = true;
        return m;
    }

    /** Geser misi ke atas (dir = -1) atau bawah (dir = +1). Mengembalikan indeks baru, atau -1 bila tidak bisa. */
    public int move(int idx, int dir) {
        int to = idx + dir;
        if (idx < 0 || idx >= missions.size() || to < 0 || to >= missions.size()) return -1;
        CampaignMission m = missions.remove(idx);
        missions.add(to, m);
        dirty = true;
        return to;
    }

    /** Menyalin misi idx dan menaruhnya tepat di bawahnya. Mengembalikan indeks salinan, atau -1 bila sudah 20 misi. */
    public int duplicate(int idx) {
        if (idx < 0 || idx >= missions.size() || !canAdd()) return -1;
        CampaignMission c = missions.get(idx).copy();
        missions.add(idx + 1, c);
        dirty = true;
        return idx + 1;
    }

    public void remove(int idx) {
        if (idx < 0 || idx >= missions.size()) return;
        missions.remove(idx);
        dirty = true;
    }

    // ------------------------------------------------------------------ validasi

    /** Kesalahan yang memblokir penulisan ke JAR (dicek Editor Stage 2 sebelum menyimpan). */
    public List<String> errors() {
        List<String> e = new ArrayList<String>();
        if (missions.isEmpty()) e.add("Belum ada misi (minimal 1).");
        if (missions.size() > MAX_MISSIONS) e.add("Misi lebih dari " + MAX_MISSIONS + ".");
        if (utfLength(intro) > 65535) e.add("Intro terlalu panjang (" + utfLength(intro) + " byte, maks 65535).");
        for (int i = 0; i < missions.size(); i++) {
            CampaignMission m = missions.get(i);
            String p = "Misi " + (i + 1) + ": ";
            if (!m.hasMap()) { e.add(p + "peta belum ada."); continue; }
            if (!m.headerOk()) e.add(p + "header panjang peta tidak cocok dengan ukuran file.");
            if (m.mapTooBig()) e.add(p + "peta " + m.mapLength() + " B melebihi batas " + MAX_MAP_LEN + " B.");
            try {
                m.parseMap();
            } catch (IOException ex) {
                e.add(p + "peta tidak valid (" + ex.getMessage() + ").");
            }
            if (utfLength(m.title) > 65535) e.add(p + "judul terlalu panjang.");
            if (utfLength(m.briefing) > 65535) e.add(p + "briefing terlalu panjang (" + utfLength(m.briefing) + " byte, maks 65535).");
        }
        return e;
    }

    /** Peringatan yang tidak memblokir (tampilan teks di game akan terpotong / kosong). */
    public List<String> warnings() {
        List<String> w = new ArrayList<String>();
        if (intro.trim().length() == 0) w.add("Intro kosong (layar intro tetap muncul tanpa isi).");
        for (int i = 0; i < missions.size(); i++) {
            CampaignMission m = missions.get(i);
            String p = "Misi " + (i + 1) + ": ";
            if (m.title.trim().length() == 0) w.add(p + "judul kosong.");
            else if (titleOverflow(m.title)) w.add(p + "judul lebih dari " + TITLE_MAX_ROWS + " baris, sisanya dipotong game.");
            if (m.briefing.trim().length() == 0) w.add(p + "briefing kosong.");
        }
        return w;
    }

    public boolean isValid() { return errors().isEmpty(); }

    // ------------------------------------------------------------------ cc/c dan resource

    /** Isi file cc/c. Nama resource peta selalu ditulis ulang berurutan: cc/m1 .. cc/mN. */
    public byte[] encodeMeta() throws IOException {
        return encodeMeta(MAP_PREFIX);
    }

    /** Isi file meta dengan resource peta {@code mapPrefix}1 .. {@code mapPrefix}N (campaign ke-k >= 2: "cc/m<k>_"). */
    public byte[] encodeMeta(String mapPrefix) throws IOException {
        if (missions.isEmpty()) throw new IOException("Belum ada misi");
        if (missions.size() > MAX_MISSIONS) throw new IOException("Misi lebih dari " + MAX_MISSIONS);
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(bo);
        d.writeByte(VERSION);
        d.writeByte(missions.size());
        d.writeUTF(intro);
        for (int k = 1; k <= missions.size(); k++) {
            CampaignMission m = missions.get(k - 1);
            d.writeUTF(m.title);
            d.writeUTF(m.briefing);
            d.writeUTF(mapPrefix + k);
        }
        d.flush();
        return bo.toByteArray();
    }

    /**
     * Semua resource JAR untuk campaign ini: "cc/c" lalu "cc/m1".."cc/mN" (urutan tetap). Dipakai Editor Stage 2.
     * Melempar IOException bila {@link #errors()} tidak kosong.
     */
    public LinkedHashMap<String, byte[]> toResources() throws IOException {
        return toResources(META, MAP_PREFIX);
    }

    /** Seperti {@link #toResources()} dengan nama resource meta dan awalan peta sendiri (campaign ke-k >= 2 di multi campaign). */
    public LinkedHashMap<String, byte[]> toResources(String metaName, String mapPrefix) throws IOException {
        List<String> err = errors();
        if (!err.isEmpty()) throw new IOException(err.get(0) + (err.size() > 1 ? " (+" + (err.size() - 1) + " masalah lain)" : ""));
        LinkedHashMap<String, byte[]> o = new LinkedHashMap<String, byte[]>();
        o.put(metaName, encodeMeta(mapPrefix));
        for (int k = 1; k <= missions.size(); k++) o.put(mapPrefix + k, missions.get(k - 1).mapFile());
        return o;
    }

    /** Sumber resource untuk parser (isi JAR atau isi ZIP proyek). */
    public interface Source { byte[] get(String name); }

    /** True bila sumber punya cc/c. */
    public static boolean exists(Source src) {
        byte[] c = src.get(META);
        return c != null && c.length >= 3;
    }

    /** Membaca campaign dari cc/c + cc/mK. Melempar IOException bila cc/c tidak ada / versi tidak dikenal / tidak ada misi utuh. */
    public static CustomCampaign parse(Source src) throws IOException {
        return parse(src, META);
    }

    /** Seperti {@link #parse(Source)} untuk resource meta bernama {@code metaName} (mis. "cc/c2"). Nama peta diambil dari isi meta. */
    public static CustomCampaign parse(Source src, String metaName) throws IOException {
        byte[] c = src.get(metaName);
        if (c == null) throw new IOException("Tidak ada " + metaName + " (bukan Custom Campaign)");
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(c));
        int ver;
        try {
            ver = in.readUnsignedByte();
        } catch (EOFException ex) {
            throw new IOException(metaName + " kosong");
        }
        if (ver != VERSION) throw new IOException("Versi " + metaName + " " + ver + " tidak dikenal (harus " + VERSION + ")");
        CustomCampaign cc = new CustomCampaign();
        int n = in.readUnsignedByte();
        if (n > MAX_MISSIONS) {
            cc.loadWarnings.add(metaName + " berisi " + n + " misi; game hanya membaca " + MAX_MISSIONS + ". Sisanya diabaikan.");
            n = MAX_MISSIONS;
        }
        cc.intro = in.readUTF();
        for (int k = 0; k < n; k++) {
            String t, b, r;
            try {
                t = in.readUTF();
                b = in.readUTF();
                r = in.readUTF();
            } catch (IOException ex) {
                cc.loadWarnings.add(metaName + " terpotong setelah misi " + k + "; hanya " + k + " misi utuh yang dimuat.");
                break;
            }
            byte[] mf = src.get(r);
            if (mf == null && r.startsWith("/")) mf = src.get(r.substring(1));
            if (mf == null) cc.loadWarnings.add("Misi " + (k + 1) + ": resource peta '" + r + "' tidak ada di sumber.");
            else if (mf.length < 2 || (((mf[0] & 255) << 8) | (mf[1] & 255)) + 2 != mf.length)
                cc.loadWarnings.add("Misi " + (k + 1) + ": header panjang peta '" + r + "' tidak cocok dengan ukuran file.");
            cc.missions.add(new CampaignMission(t, b, mf));
        }
        if (cc.missions.isEmpty()) throw new IOException(metaName + " tidak berisi misi yang utuh");
        return cc;
    }

    /** Campaign dari JAR yang dibuka, atau null bila JAR itu tidak punya cc/c. Gagal baca = null + pesan di errOut[0]. */
    public static CustomCampaign fromJar(final JarProject p, String[] errOut) {
        Source s = new Source() { public byte[] get(String n) { return p.resource(n); } };
        if (!exists(s)) return null;
        try {
            CustomCampaign cc = parse(s);
            cc.fromJar = true;
            return cc;
        } catch (IOException ex) {
            if (errOut != null && errOut.length > 0) errOut[0] = ex.getMessage();
            return null;
        }
    }

    // ------------------------------------------------------------------ proyek lokal (.aowcc / .zip)

    /** Menulis proyek: ZIP dengan cc/c dan cc/mK. Peta yang hilang dilewati (cc/c tetap menyebutnya). */
    public void writeProject(OutputStream out) throws IOException {
        byte[] meta = encodeMeta();
        ZipOutputStream z = new ZipOutputStream(out);
        put(z, META, meta);
        for (int k = 1; k <= missions.size(); k++) {
            byte[] f = missions.get(k - 1).mapFile();
            if (f != null) put(z, MAP_PREFIX + k, f);
        }
        z.finish();
        z.flush();
        dirty = false;
    }

    private static void put(ZipOutputStream z, String n, byte[] b) throws IOException {
        z.putNextEntry(new ZipEntry(n));
        z.write(b);
        z.closeEntry();
    }

    /** Membaca ZIP (proyek .aowcc / .zip, atau JAR yang berisi cc/c). */
    public static CustomCampaign readZip(InputStream in) throws IOException {
        final Map<String, byte[]> files = new LinkedHashMap<String, byte[]>();
        ZipInputStream zi = new ZipInputStream(in);
        ZipEntry e;
        byte[] buf = new byte[8192];
        while ((e = zi.getNextEntry()) != null) {
            if (e.isDirectory()) continue;
            String name = e.getName();
            if (!name.equals(META) && !name.startsWith(MAP_PREFIX)) {
                // entri lain (kelas, suara, gambar) tidak dibutuhkan: lewati tanpa menyimpan
                continue;
            }
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            int n;
            while ((n = zi.read(buf)) > 0) bo.write(buf, 0, n);
            files.put(name, bo.toByteArray());
        }
        if (!files.containsKey(META)) throw new IOException("ZIP ini tidak berisi cc/c (bukan proyek Custom Campaign)");
        CustomCampaign cc = parse(new Source() { public byte[] get(String n) { return files.get(n); } });
        return cc;
    }

    public static CustomCampaign readZip(byte[] bytes) throws IOException {
        return readZip(new ByteArrayInputStream(bytes));
    }
}
