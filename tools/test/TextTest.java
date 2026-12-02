import aowtool.*;
import java.nio.file.*;
import java.util.*;

/** Checks briefing text editing on the 15 stock maps. */
public class TextTest {
    static int fails = 0;
    static void check(boolean ok, String what) { if (!ok) { fails++; System.out.println("FAIL: " + what); } }
    static String rep(char c, int n) { char[] a = new char[n]; Arrays.fill(a, c); return new String(a); }

    public static void main(String[] a) throws Exception {
        String dir = a.length > 0 ? a[0] : "jar";
        for (int i = 1; i <= 15; i++) {
            String id = "map" + i;
            byte[] raw = Files.readAllBytes(Paths.get(dir, id));
            AowMap m = AowMap.parse(raw);
            List<String> s = m.briefing();
            check(s != null && s.size() == 17, id + " 17 strings");
            check(m.setBriefing(m.briefing()) == null && m.isUnmodified(), id + " no-op");
            check(Arrays.equals(m.toBytes(), raw), id + " no-op bytes");

            List<String> t = m.briefing();
            t.set(0, "- Rebut markas musuh.\n- Привет 😀");
            t.set(16, "");
            check(m.setBriefing(t) == null, id + " edit");
            byte[] out = m.toBytes();
            AowMap r = AowMap.parse(out);
            check(r.briefing().get(0).equals("- Rebut markas musuh.;&- Привет ?"), id + " newline, cyrillic, unsupported");
            check(r.briefing().get(16).equals("") && r.briefing().size() == 17, id + " empty last");
            for (int k = 1; k < 16; k++) check(r.briefing().get(k).equals(s.get(k)), id + " string " + k + " kept");
            check(r.script().size() == AowMap.parse(raw).script().size() && r.scriptEditable(), id + " script kept");
            check(r.roundTrip() <= 1, id + " reparse round trip");
            // script edits after a text edit keep the new text
            List<int[]> ev = r.script();
            if (ev.size() < AowMap.MAX_EVENTS) {
                ev.add(new int[]{27, 3, 4, 32, 5, 3});
                check(r.setScript(ev) == null && r.briefing().get(0).startsWith("- Rebut"), id + " script after text");
            }
            // restoring the old strings gives back the original file
            check(m.setBriefing(s) == null && Arrays.equals(m.toBytes(), raw), id + " restore");

            byte[] before = m.rest.clone();
            t = m.briefing(); t.set(1, "a|b");
            check(m.setBriefing(t) != null, id + " pipe refused");
            t = m.briefing(); t.set(1, rep('x', 25000));
            check(m.setBriefing(t) != null, id + " oversize refused");
            check(m.setBriefing(new ArrayList<String>(Arrays.asList("x"))) != null, id + " count refused");
            check(Arrays.equals(before, m.rest), id + " refused edits change nothing");
            int room = AowMap.MAX_FILE_BYTES - raw.length + s.get(1).length();
            t = m.briefing(); t.set(1, rep('x', room));
            check(m.setBriefing(t) == null && m.toBytes().length == AowMap.MAX_FILE_BYTES, id + " exact limit");
            if (i == 1) {   // sample for the cross-check with editor.html
                t = s; t.set(0, "- Rebut markas;&- Привет");
                m.setBriefing(t);
                Files.write(Paths.get(System.getProperty("java.io.tmpdir"), "map1_text"), m.toBytes());
            }
        }
        System.out.println(fails == 0 ? "ALL OK" : fails + " FAILURES");
        System.exit(fails == 0 ? 0 : 1);
    }
}
