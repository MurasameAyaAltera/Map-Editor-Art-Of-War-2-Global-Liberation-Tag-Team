package aowtool;

import java.io.IOException;

/**
 * Satu misi Custom Campaign: judul, briefing, dan file peta mentah ([u16 panjang][byte peta], format sama dengan
 * map1..31 di JAR). Teks disimpan apa adanya (belum dikapitalkan); game yang mengubahnya ke huruf besar saat tampil.
 */
public final class CampaignMission {
    public String title = "";
    public String briefing = "";
    /** File peta mentah termasuk 2 byte panjang di depan, atau null bila belum ada / hilang di JAR. */
    private byte[] mapFile;
    private String infoCache;

    public CampaignMission() {}

    public CampaignMission(String title, String briefing, byte[] mapFile) {
        this.title = title == null ? "" : title;
        this.briefing = briefing == null ? "" : briefing;
        this.mapFile = mapFile;
    }

    public byte[] mapFile() { return mapFile; }

    public boolean hasMap() { return mapFile != null; }

    public void setMapFile(byte[] f) {
        mapFile = f;
        infoCache = null;
    }

    /** Panjang data peta (tanpa 2 byte header) = angka yang dibatasi 19900 oleh game; -1 bila belum ada peta. */
    public int mapLength() {
        return mapFile == null ? -1 : Math.max(0, mapFile.length - 2);
    }

    /** True bila header panjang di 2 byte pertama cocok dengan ukuran file. */
    public boolean headerOk() {
        return mapFile != null && mapFile.length >= 2
                && (((mapFile[0] & 255) << 8) | (mapFile[1] & 255)) + 2 == mapFile.length;
    }

    public boolean mapTooBig() {
        return mapFile != null && mapLength() > CustomCampaign.MAX_MAP_LEN;
    }

    /** Teks ukuran untuk daftar: "5070/19900 B", diberi tanda bila melebihi batas. */
    public String sizeLabel() {
        if (mapFile == null) return "peta HILANG";
        return mapLength() + "/" + CustomCampaign.MAX_MAP_LEN + " B" + (mapTooBig() ? "  \u26a0 MELEBIHI BATAS" : "");
    }

    /** Ringkasan peta ("40x40, tileset 0, 12 bangunan"), atau alasan peta tidak terbaca. Di-cache sampai peta berganti. */
    public String mapInfo() {
        if (mapFile == null) return "-";
        if (infoCache != null) return infoCache;
        try {
            AowMap m = parseMap();
            infoCache = m.width + "x" + m.height + ", tileset " + m.tileset + ", " + m.buildings.size() + " bangunan";
        } catch (IOException ex) {
            infoCache = "peta tidak valid";
        }
        return infoCache;
    }

    /** Membaca peta sebagai AowMap baru (objek baru tiap panggilan; aman diubah oleh canvas). */
    public AowMap parseMap() throws IOException {
        if (mapFile == null) throw new IOException("Misi ini belum punya peta");
        return JarProject.parseMapFile(mapFile);
    }

    public CampaignMission copy() {
        return new CampaignMission(title, briefing, mapFile == null ? null : mapFile.clone());
    }
}
