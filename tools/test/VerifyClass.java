import jdk.internal.org.objectweb.asm.*;
import jdk.internal.org.objectweb.asm.tree.*;
import jdk.internal.org.objectweb.asm.tree.analysis.*;
import java.nio.file.*;
public class Ver {
    public static void main(String[] a) throws Exception {
        ClassReader cr = new ClassReader(Files.readAllBytes(Paths.get(a[0])));
        ClassNode cn = new ClassNode();
        cr.accept(cn, ClassReader.SKIP_FRAMES);
        int ok = 0, bad = 0;
        for (MethodNode mn : cn.methods) {
            if (mn.instructions.size() == 0) continue;
            try {
                // BasicVerifier checks stack/local type consistency without loading classes
                new Analyzer<BasicValue>(new BasicVerifier()).analyze(cn.name, mn);
                ok++;
            } catch (Throwable t) {
                bad++;
                System.out.println("FAIL " + mn.name + mn.desc + " : " + t.getMessage());
            }
        }
        System.out.println(a[0] + " methods ok=" + ok + " fail=" + bad);
    }
}
