package aowtool;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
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
 * Kumpulan Custom Campaign (Editor Stage 5, pasangan game Stage 4 "Multi Custom Campaign"): 1..{@link #MAX} campaign,
 * masing-masing punya nama (tampil di layar daftar game) dan {@link CustomCampaign} sendiri (intro + maks. 20 misi).
 *
 * Aturan resource (HARUS sama dengan tools/mkmulti.py dan crk.CCamp di game):
 *   cc/i            : u8 1, u8 C, C x (UTF nama, UTF resource meta); ditulis hanya bila C >= 2
 *   campaign 1      : cc/c  + cc/m1..mN          (nama lama: progres RMS aow2cc lama tetap terbaca)
 *   campaign k >= 2 : cc/c<k> + cc/m<k>_1..mN    (progres RMS aow2cc<k>)
 * Satu campaign saja = tanpa cc/i, byte demi byte sama dengan keluaran editor Stage 2..4 (layar daftar dilewati game).
 *
 * PERHATIAN: progres pemain disimpan per NOMOR URUT campaign. Menggeser / menghapus campaign yang sudah pernah dimainkan
 * membuat progresnya berpindah ke campaign lain.
 */
public final class CampaignSet {
    public static final int MAX = 8;
    /** Maksimum huruf nama campaign (sama dengan crk.CCamp.W di game). */
    public static final int NAME_MAX = 15;
    public static final String INDEX = "cc/i";

    public static final class Entry {
        public String name;
        public CustomCampaign cc;

        public Entry(String name, CustomCampaign cc) {
            this.name = name == null ? "" : name;
            this.cc = cc;
        }
    }

    public final List<Entry> items = new ArrayList<Entry>();
    /** Peringatan saat membaca (campaign dibuang, cc/i terpotong, ...). */
    public final List<String> loadWarnings = new ArrayList<String>();
    /** Berasal dari JAR yang dibuka. */
    public boolean fromJar;
    /** Struktur berubah (tambah / hapus / geser / ganti nama) sejak dimuat atau disimpan. */
    public boolean dirty;

    // ------------------------------------------------------------------ nama resource

    /** Resource meta campaign ke-k (1-based): "cc/c", "cc/c2", ... */
    public static String metaName(int k) { return k <= 1 ? CustomCampaign.META : CustomCampaign.META + k; }

    /** Awalan resource peta campaign ke-k (1-based): "cc/m", "cc/m2_", ... */
    public static String mapPrefix(int k) { return k <= 1 ? CustomCampaign.MAP_PREFIX : CustomCampaign.MAP_PREFIX + k + "_"; }

    /**
     * True bila resource ini milik sistem campaign: cc/i, cc/c, cc/c<angka>, cc/m<angka>, cc/m<angka>_<angka>.
     * Resource lain di bawah cc/ tidak disentuh.
     */
    public static boolean isCampaignRes(String n) {
        if (n.equals(INDEX) || n.equals("cc/c")) return true;
        if (n.startsWith("cc/c")) return digits(n, 4, n.length());
        if (!n.startsWith("cc/m") || n.length() == 4) return false;
        int us = n.indexOf('_', 4);
        if (us < 0) return digits(n, 4, n.length());
        return digits(n, 4, us) && digits(n, us + 1, n.length());
    }

    private static boolean digits(String s, int from, int to) {
        if (from >= to) return false;
        for (int i = from; i < to; i++) if (s.charAt(i) < '0' || s.charAt(i) > '9') return false;
        return true;
    }

    // ------------------------------------------------------------------ nama campaign (port crk.CCamp.cleanName)

    /** Nama seperti di game: huruf besar, karakter font game, spasi ganda dirapatkan, maks. 15 huruf; kosong = "CAMPAIGN k". */
    public static String cleanName(String s, int k) {
        String t = CustomCampaign.sanitize(s).replace('\n', ' ');
        StringBuilder b = new StringBuilder();
        boolean sp = true;
        for (int i = 0; i < t.length(); i++) {
            char c = t.charAt(i);
            if (c == ' ') {
                if (!sp) b.append(' ');
                sp = true;
            } else {
                b.append(c);
                sp = false;
            }
        }
        t = b.toString();
        if (t.length() > NAME_MAX) t = t.substring(0, NAME_MAX);
        while (t.length() > 0 && t.charAt(t.length() - 1) == ' ') t = t.substring(0, t.length() - 1);
        return t.length() == 0 ? "CAMPAIGN " + (k + 1) : t;
    }

    /** Nama campaign idx (0-based) seperti tampil di game. */
    public String shownName(int idx) { return cleanName(items.get(idx).name, idx); }

    // ------------------------------------------------------------------ operasi daftar

    public CampaignSet() {}

    /** Kumpulan berisi satu campaign (untuk campaign tunggal / proyek lama). */
    public static CampaignSet of(CustomCampaign cc) {
        CampaignSet s = new CampaignSet();
        s.items.add(new Entry("", cc));
        return s;
    }

    public int size() { return items.size(); }

    public boolean canAdd() { return items.size() < MAX; }

    /** Jumlah seluruh misi di semua campaign. */
    public int totalMissions() {
        int n = 0;
        for (Entry e : items) n += e.cc.size();
        return n;
    }

    /** Ada campaign yang belum disimpan sebagai proyek (isi campaign atau struktur daftar). */
    public boolean anyDirty() {
        if (dirty) return true;
        for (Entry e : items) if (e.cc.dirty && e.cc.size() > 0) return true;
        return false;
    }

    public Entry add(String name, CustomCampaign cc) {
        if (!canAdd()) throw new IllegalStateException("Maksimal " + MAX + " campaign");
        Entry e = new Entry(name, cc);
        items.add(e);
        dirty = true;
        return e;
    }

    /** Geser campaign; mengembalikan indeks baru atau -1 bila tidak bisa. */
    public int move(int idx, int dir) {
        int to = idx + dir;
        if (idx < 0 || idx >= items.size() || to < 0 || to >= items.size()) return -1;
        Entry e = items.remove(idx);
        items.add(to, e);
        dirty = true;
        return to;
    }

    /** Salin campaign idx (peta ikut disalin) dan taruh tepat di bawahnya; -1 bila penuh. */
    public int duplicate(int idx) {
        if (idx < 0 || idx >= items.size() || !canAdd()) return -1;
        Entry s = items.get(idx);
        CustomCampaign c = new CustomCampaign();
        c.intro = s.cc.intro;
        for (CampaignMission m : s.cc.missions) c.missions.add(m.copy());
        c.dirty = true;
        String nm = shownName(idx);
        if (nm.length() > NAME_MAX - 2) nm = nm.substring(0, NAME_MAX - 2).trim();
        items.add(idx + 1, new Entry(nm + " 2", c));
        dirty = true;
        return idx + 1;
    }

    public void remove(int idx) {
        if (idx < 0 || idx >= items.size()) return;
        items.remove(idx);
        dirty = true;
    }

    public void rename(int idx, String name) {
        items.get(idx).name = name == null ? "" : name;
        dirty = true;
    }

    // ------------------------------------------------------------------ validasi

    private String tag(int i) { return "Campaign " + (i + 1) + " (" + shownName(i) + "): "; }

    /** Kesalahan yang memblokir penulisan ke JAR. Tiap pesan diawali "Campaign k (NAMA): " bila ada lebih dari satu campaign. */
    public List<String> errors() {
        List<String> e = new ArrayList<String>();
        if (items.size() > MAX) e.add("Campaign lebih dari " + MAX + ".");
        boolean multi = items.size() > 1;
        for (int i = 0; i < items.size(); i++) {
            for (String m : items.get(i).cc.errors()) e.add(multi ? tag(i) + m : m);
        }
        return e;
    }

    /** Peringatan yang tidak memblokir. */
    public List<String> warnings() {
        List<String> w = new ArrayList<String>();
        boolean multi = items.size() > 1;
        for (int i = 0; i < items.size(); i++) {
            for (String m : items.get(i).cc.warnings()) w.add(multi ? tag(i) + m : m);
            if (multi) {
                String n = shownName(i);
                for (int j = 0; j < i; j++)
                    if (shownName(j).equals(n)) { w.add(tag(i) + "nama sama dengan campaign " + (j + 1) + "."); break; }
                String raw = items.get(i).name;
                if (raw.trim().length() == 0) w.add(tag(i) + "nama kosong, game memakai nama bawaan.");
                else if (!n.equals(CustomCampaign.sanitize(raw).replace('\n', ' ').trim()))
                    w.add(tag(i) + "nama dipersingkat/dibersihkan game menjadi \"" + n + "\".");
            }
        }
        return w;
    }

    public boolean isValid() { return errors().isEmpty(); }

    /** True bila ada minimal satu campaign dengan minimal satu misi (hook patcher aktif). */
    public boolean hasContent() {
        for (Entry e : items) if (!e.cc.missions.isEmpty()) return true;
        return false;
    }

    // ------------------------------------------------------------------ resource JAR

    /** Isi cc/i untuk campaign yang ada. */
    public byte[] encodeIndex() throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(bo);
        d.writeByte(1);
        d.writeByte(items.size());
        for (int i = 0; i < items.size(); i++) {
            d.writeUTF(shownName(i));
            d.writeUTF(metaName(i + 1));
        }
        d.flush();
        return bo.toByteArray();
    }

    /**
     * Semua resource JAR: cc/i (hanya bila >= 2 campaign), lalu cc/c + cc/m.. tiap campaign. Melempar IOException bila
     * {@link #errors()} tidak kosong atau tidak ada campaign.
     */
    public LinkedHashMap<String, byte[]> toResources() throws IOException {
        if (items.isEmpty()) throw new IOException("Belum ada campaign");
        List<String> err = errors();
        if (!err.isEmpty()) throw new IOException(err.get(0) + (err.size() > 1 ? " (+" + (err.size() - 1) + " masalah lain)" : ""));
        LinkedHashMap<String, byte[]> o = new LinkedHashMap<String, byte[]>();
        if (items.size() >= 2) o.put(INDEX, encodeIndex());
        for (int i = 0; i < items.size(); i++)
            o.putAll(items.get(i).cc.toResources(metaName(i + 1), mapPrefix(i + 1)));
        return o;
    }

    // ------------------------------------------------------------------ baca dari JAR / ZIP

    /** Sumber resource untuk parser (isi JAR atau ZIP). */
    public static CampaignSet parse(CustomCampaign.Source src) throws IOException {
        byte[] idx = src.get(INDEX);
        CampaignSet set = new CampaignSet();
        if (idx == null) {
            // tanpa cc/i: satu campaign cc/c (perilaku Stage 3.4)
            if (!CustomCampaign.exists(src)) throw new IOException("Tidak ada cc/c (bukan Custom Campaign)");
            CustomCampaign cc = CustomCampaign.parse(src);
            set.items.add(new Entry("", cc));
            return set;
        }
        DataInputStream in = new DataInputStream(new ByteArrayInputStream(idx));
        int ver = in.readUnsignedByte();
        if (ver != 1) throw new IOException("Versi cc/i " + ver + " tidak dikenal (harus 1)");
        int c = in.readUnsignedByte();
        if (c > MAX) {
            set.loadWarnings.add("cc/i berisi " + c + " campaign; game hanya membaca " + MAX + ". Sisanya diabaikan.");
            c = MAX;
        }
        for (int i = 0; i < c; i++) {
            String nm, rs;
            try {
                nm = in.readUTF();
                rs = in.readUTF();
            } catch (IOException ex) {
                set.loadWarnings.add("cc/i terpotong setelah campaign " + i + "; hanya " + i + " campaign utuh yang dimuat.");
                break;
            }
            if (rs.startsWith("/")) rs = rs.substring(1);
            if (src.get(rs) == null) {
                set.loadWarnings.add("Campaign \"" + nm + "\": resource meta '" + rs + "' tidak ada; campaign dibuang (game juga membuangnya).");
                continue;
            }
            try {
                CustomCampaign cc = CustomCampaign.parse(src, rs);
                set.items.add(new Entry(nm, cc));
            } catch (IOException ex) {
                set.loadWarnings.add("Campaign \"" + nm + "\" tidak terbaca (" + ex.getMessage() + "); dibuang.");
            }
        }
        if (set.items.isEmpty()) throw new IOException("cc/i tidak berisi campaign yang utuh");
        for (int i = 0; i < set.items.size(); i++)
            for (String w : set.items.get(i).cc.loadWarnings) set.loadWarnings.add("Campaign " + (i + 1) + ": " + w);
        return set;
    }

    /** Kumpulan dari JAR yang dibuka, atau null bila JAR tidak punya campaign. Gagal baca = null + pesan di errOut[0]. */
    public static CampaignSet fromJar(final JarProject p, String[] errOut) {
        CustomCampaign.Source s = new CustomCampaign.Source() { public byte[] get(String n) { return p.resource(n); } };
        if (p.resource(INDEX) == null && !CustomCampaign.exists(s)) return null;
        try {
            CampaignSet set = parse(s);
            set.fromJar = true;
            for (Entry e : set.items) e.cc.fromJar = true;
            return set;
        } catch (IOException ex) {
            if (errOut != null && errOut.length > 0) errOut[0] = ex.getMessage();
            return null;
        }
    }

    // ------------------------------------------------------------------ proyek lokal (.aowcc / .zip)

    /**
     * Proyek multi campaign: ZIP dengan susunan resource yang sama dengan JAR (cc/i, cc/c, cc/m.., cc/c2, cc/m2_..).
     * Editor lama membacanya sebagai campaign 1; satu campaign = berkas yang sama dengan {@link CustomCampaign#writeProject}.
     */
    public void writeProject(OutputStream out) throws IOException {
        if (items.isEmpty()) throw new IOException("Belum ada campaign");
        LinkedHashMap<String, byte[]> files = new LinkedHashMap<String, byte[]>();
        if (items.size() >= 2) files.put(INDEX, encodeIndex());
        for (int i = 0; i < items.size(); i++) {
            CustomCampaign cc = items.get(i).cc;
            files.put(metaName(i + 1), cc.encodeMeta(mapPrefix(i + 1)));
            for (int k = 1; k <= cc.size(); k++) {
                byte[] f = cc.missions.get(k - 1).mapFile();
                if (f != null) files.put(mapPrefix(i + 1) + k, f);
            }
        }
        ZipOutputStream z = new ZipOutputStream(out);
        for (Map.Entry<String, byte[]> e : files.entrySet()) {
            z.putNextEntry(new ZipEntry(e.getKey()));
            z.write(e.getValue());
            z.closeEntry();
        }
        z.finish();
        z.flush();
        for (Entry e : items) e.cc.dirty = false;
        dirty = false;
    }

    /** Membaca ZIP: proyek .aowcc (satu atau banyak campaign) atau JAR yang berisi cc/c / cc/i. */
    public static CampaignSet readZip(InputStream in) throws IOException {
        final Map<String, byte[]> files = new LinkedHashMap<String, byte[]>();
        ZipInputStream zi = new ZipInputStream(in);
        ZipEntry e;
        byte[] buf = new byte[8192];
        while ((e = zi.getNextEntry()) != null) {
            if (e.isDirectory()) continue;
            String name = e.getName();
            if (!isCampaignRes(name)) continue;
            ByteArrayOutputStream bo = new ByteArrayOutputStream();
            int n;
            while ((n = zi.read(buf)) > 0) bo.write(buf, 0, n);
            files.put(name, bo.toByteArray());
        }
        if (!files.containsKey(CustomCampaign.META) && !files.containsKey(INDEX))
            throw new IOException("ZIP ini tidak berisi cc/c atau cc/i (bukan proyek Custom Campaign)");
        return parse(new CustomCampaign.Source() { public byte[] get(String n) { return files.get(n); } });
    }

    public static CampaignSet readZip(byte[] bytes) throws IOException {
        return readZip(new ByteArrayInputStream(bytes));
    }
}
