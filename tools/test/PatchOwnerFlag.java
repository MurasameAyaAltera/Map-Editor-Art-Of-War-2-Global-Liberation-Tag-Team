import aowtool.*;
import java.nio.file.*;
public class PatchOwnerFlag {
    public static void main(String[] a) throws Exception {
        byte[] c = Files.readAllBytes(Paths.get(a[0]));
        byte[] r = ClassPatcher.patchOwnerFlag(c);
        System.out.println("before " + c.length + " after " + r.length + " marker=" + ClassPatcher.hasOwnerFlag(r));
        byte[] r2 = ClassPatcher.patchOwnerFlag(r);
        System.out.println("idempotent=" + (r2 == r));
        Files.write(Paths.get(a[1]), r);
    }
}
