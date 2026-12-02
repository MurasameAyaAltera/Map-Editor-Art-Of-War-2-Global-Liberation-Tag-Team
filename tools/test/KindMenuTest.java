import aowtool.AowMap;
public class KindMenuTest {
    public static void main(String[] a) {
        for (int k : AowMap.PALETTE) {
            if (!AowMap.validKind(k)) throw new AssertionError("invalid " + k);
            System.out.println(k + "  —  " + AowMap.kindMenuLabel(k));
        }
    }
}
