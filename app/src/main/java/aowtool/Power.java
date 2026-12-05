package aowtool;

/**
 * Listrik per sisi: Generator (kind 1) dan Power Plant (kind 9) menghasilkan listrik, bangunan lain memakainya.
 * Dipakai editor (notifikasi listrik habis) dan pengacak (RandomGen).
 */
public final class Power {
    /** Listrik satu Generator / Power Plant. */
    public static final int PER_PLANT = 6;
    /** Listrik yang dipakai bangunan kind 0..14 (tabel resource game). */
    public static final int[] USE = {0, 0, 2, 3, 2, 1, 1, 2, 0, 0, 2, 3, 2, 1, 1};

    private Power() {}

    public static boolean isPlant(int kind) { int k = AowMap.realKind(kind); return k == 1 || k == 9; }

    public static int use(int kind) { int k = AowMap.realKind(kind); return k >= 0 && k < USE.length ? USE[k] : 0; }

    /** {listrik dibuat, listrik dipakai} oleh semua bangunan sisi {@code side} (tembok tidak dihitung). */
    public static int[] balance(AowMap m, int side) {
        int made = 0, used = 0;
        for (int[] b : m.buildings) {
            if (AowMap.isWall(b[0]) || AowMap.ownerOf(b) != side) continue;
            if (isPlant(b[0])) made += PER_PLANT; else used += use(b[0]);
        }
        return new int[]{made, used};
    }
}
