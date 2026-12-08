package aowtool;

import java.io.ByteArrayOutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.List;

/**
 * Briefing text of a map. It sits in "rest" right after the mission script:
 *   u16 length, length bytes of Windows-1251 text (strings separated by '|'),
 *   u16 ?, u16 n4, u16 n3, then n4+1, n4 and n3 bytes (kept as they are).
 * Inside one string the game uses ";&" as the line break.
 */
public final class Briefing {
    private Briefing() {}

    public static final String LINE_BREAK = ";&";
    private static final Charset CP1251 = Charset.forName("windows-1251");

    /** {position of the u16 length, text length}, or null when the data does not parse exactly. */
    private static int[] locate(byte[] r) {
        int[] L = MapScript.layout(r);
        if (L == null) return null;
        int p = L[3];
        if (p + 2 > r.length) return null;
        int len = AowMap.u16(r, p);
        int q = p + 2 + len;
        if (q + 6 > r.length) return null;
        int n4 = AowMap.u16(r, q + 2), n3 = AowMap.u16(r, q + 4);
        if (q + 6 + 2 * n4 + 1 + n3 != r.length) return null;
        return new int[]{p, len};
    }

    /** The raw bytes of every string. */
    private static List<byte[]> split(byte[] r, int[] at) {
        List<byte[]> out = new ArrayList<byte[]>();
        int from = at[0] + 2, end = from + at[1];
        for (int i = from; i <= end; i++) {
            if (i == end || r[i] == '|') {
                out.add(java.util.Arrays.copyOfRange(r, from, i));
                from = i + 1;
            }
        }
        return out;
    }

    /** The briefing strings, or null when the text block cannot be read. */
    public static List<String> strings(byte[] r) {
        int[] at = locate(r);
        if (at == null) return null;
        List<String> out = new ArrayList<String>();
        for (byte[] b : split(r, at)) out.add(new String(b, CP1251));
        return out;
    }

    /** Turns typed line breaks into the game's ";&". */
    public static String normalize(String s) {
        return s.replace("\r\n", LINE_BREAK).replace("\n", LINE_BREAK).replace("\r", LINE_BREAK);
    }

    /** Number of characters that Windows-1251 cannot hold (they are saved as '?'). */
    public static int unsupported(String s) {
        java.nio.charset.CharsetEncoder enc = CP1251.newEncoder();
        int n = 0;
        for (int i = 0; i < s.length(); ) {
            int c = Character.charCount(s.codePointAt(i));
            if (!enc.canEncode(s.substring(i, i + c))) n++;
            i += c;
        }
        return n;
    }

    /**
     * Returns a copy of {@code r} with the strings replaced. Strings that were not changed keep their original bytes.
     * Returns r itself when nothing changes, the data is unreadable, the number of strings differs, a changed string
     * contains '|', or the text is longer than 65535 bytes.
     */
    public static byte[] withStrings(byte[] r, List<String> s) {
        int[] at = locate(r);
        if (at == null) return r;
        List<byte[]> old = split(r, at);
        if (s.size() != old.size()) return r;
        ByteArrayOutputStream text = new ByteArrayOutputStream();
        boolean changed = false;
        for (int i = 0; i < old.size(); i++) {
            byte[] b = old.get(i);
            if (!s.get(i).equals(new String(b, CP1251))) {
                if (s.get(i).indexOf('|') >= 0) return r;
                b = normalize(s.get(i)).getBytes(CP1251);
                changed = true;
            }
            if (i > 0) text.write('|');
            text.write(b, 0, b.length);
        }
        if (!changed || text.size() > 0xFFFF) return r;
        byte[] t = text.toByteArray();
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        o.write(r, 0, at[0]);
        o.write(t.length >> 8); o.write(t.length);
        o.write(t, 0, t.length);
        int tail = at[0] + 2 + at[1];
        o.write(r, tail, r.length - tail);
        return o.toByteArray();
    }

    /**
     * Message table that follows the text: n4 messages, message k = text strings [off[k], off[k+1]). Returns the n4 + 1
     * offsets, or null when the data does not parse or the offsets are not ascending / beyond the string count.
     */
    public static int[] messageOffsets(byte[] r) {
        int[] at = locate(r);
        if (at == null) return null;
        int q = at[0] + 2 + at[1];
        int n4 = AowMap.u16(r, q + 2);
        int count = split(r, at).size();
        int[] off = new int[n4 + 1];
        for (int i = 0; i <= n4; i++) {
            off[i] = r[q + 6 + i] & 255;
            if (i > 0 && off[i] < off[i - 1]) return null;
            if (off[i] > count) return null;
        }
        return off;
    }
}
