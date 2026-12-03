package aowtool;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;

/**
 * Minimal class-file patcher. Rewrites aow2.startApp so that
 *     new crk.canvas().start()          (invokevirtual crk/canvas.start:()V)
 * becomes
 *     crk.Maps.run(canvas)              (invokestatic  crk/Maps.run:(Lcrk/canvas;)V)
 * Both are 3-byte instructions with the same stack effect (pop one reference, push nothing),
 * so no offsets, exception tables or StackMap frames change. Only new constant-pool entries are appended.
 */
public class ClassPatcher {

    public static boolean isPatched(byte[] cls) {
        return indexOf(cls, "crk/Maps".getBytes()) >= 0;
    }

    public static byte[] patchAow2(byte[] cls) throws IOException {
        if (isPatched(cls)) return cls;
        int cpCount = u16(cls, 8);
        int[] off = new int[cpCount];
        int[] tag = new int[cpCount];
        int p = 10;
        for (int i = 1; i < cpCount; i++) {
            off[i] = p; tag[i] = cls[p] & 255;
            switch (tag[i]) {
                case 1: p += 3 + u16(cls, p + 1); break;
                case 3: case 4: case 9: case 10: case 11: case 12: case 17: case 18: p += 5; break;
                case 5: case 6: p += 9; i++; break;
                case 7: case 8: case 16: p += 3; break;
                case 15: p += 4; break;
                default: throw new IOException("unknown constant tag " + tag[i]);
            }
        }
        int cpEnd = p;
        // find Methodref crk/canvas.start:()V
        int target = -1;
        for (int i = 1; i < cpCount && target < 0; i++) {
            if (tag[i] != 10) continue;
            int ci = u16(cls, off[i] + 1), nt = u16(cls, off[i] + 3);
            if (!utf(cls, off, u16(cls, off[ci] + 1)).equals("crk/canvas")) continue;
            if (utf(cls, off, u16(cls, off[nt] + 1)).equals("start")
                    && utf(cls, off, u16(cls, off[nt] + 3)).equals("()V")) target = i;
        }
        if (target < 0) throw new IOException("crk/canvas.start()V not referenced - is this the expected jar?");
        int hit = -1;
        for (int i = cpEnd; i + 2 < cls.length; i++) {
            if ((cls[i] & 255) == 0xB6 && u16(cls, i + 1) == target) {
                if (hit >= 0) throw new IOException("ambiguous call site");
                hit = i;
            }
        }
        if (hit < 0) throw new IOException("call site not found");

        int n = cpCount;
        ByteArrayOutputStream add = new ByteArrayOutputStream();
        DataOutputStream d = new DataOutputStream(add);
        d.writeByte(1); d.writeUTF("crk/Maps");              // n
        d.writeByte(7); d.writeShort(n);                     // n+1 Class
        d.writeByte(1); d.writeUTF("run");                   // n+2
        d.writeByte(1); d.writeUTF("(Lcrk/canvas;)V");       // n+3
        d.writeByte(12); d.writeShort(n + 2); d.writeShort(n + 3); // n+4
        d.writeByte(10); d.writeShort(n + 1); d.writeShort(n + 4); // n+5 Methodref
        byte[] a = add.toByteArray();

        byte[] out = new byte[cls.length + a.length];
        System.arraycopy(cls, 0, out, 0, cpEnd);
        System.arraycopy(a, 0, out, cpEnd, a.length);
        System.arraycopy(cls, cpEnd, out, cpEnd + a.length, cls.length - cpEnd);
        out[8] = (byte) ((n + 6) >> 8); out[9] = (byte) (n + 6);
        int h = hit + a.length;
        out[h] = (byte) 0xB8; out[h + 1] = (byte) ((n + 5) >> 8); out[h + 2] = (byte) (n + 5);
        return out;
    }

    // ------------------------------------------------------------------ owner flag in the map loader

    /** Name of an otherwise unused constant-pool string that marks a class already patched by {@link #patchOwnerFlag}. */
    private static final String OWNER_MARK = "aowmod.ownerflag";

    public static boolean hasOwnerFlag(byte[] cls) {
        return indexOf(cls, OWNER_MARK.getBytes()) >= 0 || hasNativeOwnerFlag(cls);
    }

    /**
     * True when the map loader already carries the owner-flag rule WITHOUT this editor's marker string, i.e. the mod jar's author
     * patched class e by hand (AoW2_GL_Final v7 does). That patch is the same rule ({@code owner = (kind / 8) ^ (group >> 7)},
     * {@code group &= 127}) and is recognised by its appended blocks, which share one new local variable L:
     *   1) iload 5; bipush 7; ishr; iconst_1; iand; istore L; iload 5; bipush 127; iand; istore 5; iload_2; iflt
     *   2) iload 4; bipush 8; idiv; iload L; ixor; goto      (twice: building add + enemy list test)
     */
    public static boolean hasNativeOwnerFlag(byte[] cls) {
        final int[] G = {0x15, 5, 0x10, 7, 0x7A, 0x04, 0x7E, 0x36, -1, 0x15, 5, 0x10, 0x7F, 0x7E, 0x36, 5, 0x1C, 0x9B};
        for (int i = 0; i + G.length <= cls.length; i++) {
            if (!mw(cls, i, G)) continue;
            int L = cls[i + 8] & 255;
            final int[] O = {0x15, 4, 0x10, 8, 0x6C, 0x15, L, 0x82, 0xA7};
            int n = 0;
            for (int j = 0; j + O.length <= cls.length; j++) if (mw(cls, j, O)) n++;
            if (n >= 2) return true;
        }
        return false;
    }

    /**
     * Teaches the game's map loader (class e, the method that reads {kind,x,y,group} of every placed building) one new rule:
     * bit 7 of the group byte flips the owner that the loader derives from kind / 8, and is removed from the group.
     *     owner = (kind / 8) ^ (group >> 7)      group = group & 127
     * Maps without the bit (all stock maps, group is 0..2) load exactly as before.
     *
     * The loader has three places to change, each needs more bytes than the original instructions, so each one is replaced
     * by a 3 byte goto into a block appended at the END of the method code (nothing before it moves, so no branch offset,
     * exception table or line number changes) and the block jumps back. The flag lives in a new local variable.
     *   1) after the group byte is read ("istore 5; iload_2; iflt"): flag = group >> 7 & 1; group &= 127
     *   2) building add:         owner argument  "iload 4; bipush 8; idiv"  ->  "...; iload flag; ixor"
     *   3) enemy base list test: same expression.
     * The three sites are located by their byte patterns and must each occur exactly once in one method, otherwise
     * an IOException is thrown and nothing is changed.
     */
    public static byte[] patchOwnerFlag(byte[] cls) throws IOException {
        if (hasOwnerFlag(cls)) return cls;
        int cpCount = u16(cls, 8);
        int p = 10;
        for (int i = 1; i < cpCount; i++) {
            int t = cls[p] & 255;
            switch (t) {
                case 1: p += 3 + u16(cls, p + 1); break;
                case 3: case 4: case 9: case 10: case 11: case 12: case 17: case 18: p += 5; break;
                case 5: case 6: p += 9; i++; break;
                case 7: case 8: case 16: p += 3; break;
                case 15: p += 4; break;
                default: throw new IOException("unknown constant tag " + t);
            }
        }
        int cpEnd = p;
        int[] off = new int[cpCount];
        { int q = 10; for (int i = 1; i < cpCount; i++) { off[i] = q; int t = cls[q] & 255;
            if (t == 1) q += 3 + u16(cls, q + 1); else if (t == 5 || t == 6) { q += 9; i++; }
            else if (t == 7 || t == 8 || t == 16) q += 3; else if (t == 15) q += 4; else q += 5; } }
        p += 6;                                           // access, this, super
        p += 2 + u16(cls, p) * 2;                         // interfaces
        int found = 0, attrStart = -1, body = -1, codeLen = 0;
        int gPc = -1, bPc = -1, aPc = -1;
        for (int pass = 0; pass < 2; pass++) {
            int n = u16(cls, p); p += 2;
            for (int i = 0; i < n; i++) {
                p += 6;
                int ac = u16(cls, p); p += 2;
                for (int k = 0; k < ac; k++) {
                    String an = utf(cls, off, u16(cls, p));
                    int al = i32(cls, p + 2);
                    if (pass == 1 && an.equals("Code")) {
                        int b = p + 6, cl = i32(cls, b + 4), cs = b + 8;
                        int g = -1, bb = -1, aa = -1, gc = 0, bc = 0, ac2 = 0;
                        for (int j = 0; j + 8 < cl; j++) {
                            // iload 4; bipush 8; idiv; iload 5; iconst_1; invokevirtual      (building add, owner + group args)
                            if (m(cls, cs + j, 0x15, 4, 0x10, 8, 0x6C, 0x15, 5, 0x04, 0xB6)) { bb = j; bc++; }
                            // if_icmpge; iload 4; bipush 8; idiv; aload_0; getfield           (enemy list test)
                            if (j >= 3 && m(cls, cs + j, 0x15, 4, 0x10, 8, 0x6C, 0x2A, 0xB4) && (cls[cs + j - 3] & 255) == 0xA2) { aa = j; ac2++; }
                            // istore 5; iload_2; iflt; iload_3; iflt                            (after the group byte is read)
                            if (m(cls, cs + j, 0x36, 5, 0x1C, 0x9B) && (cls[cs + j + 6] & 255) == 0x1D && (cls[cs + j + 7] & 255) == 0x9B) { g = j + 2; gc++; }
                        }
                        if (gc == 1 && bc == 1 && ac2 == 1) {
                            found++; attrStart = p; body = b; codeLen = cl; gPc = g; bPc = bb; aPc = aa;
                        }
                    }
                    p += 6 + al;
                }
            }
        }
        if (found != 1) throw new IOException("map loader pattern not found (" + found + ") - is this the expected game jar?");
        int cs = body + 8;
        int maxLocals = u16(cls, body + 2);
        if (maxLocals > 250) throw new IOException("too many locals");
        int L = maxLocals;                                // new local variable index
        int tgtG = gPc + 1 + s16(cls, cs + gPc + 2);      // where "iflt" of the original site jumps

        ByteArrayOutputStream blk = new ByteArrayOutputStream();
        int P = codeLen;                                  // pc of the first appended byte
        // block 1: flag = group >> 7 & 1 ; group &= 127 ; original "iload_2; iflt tgt" ; goto back
        int[] g1 = {0x15, 5, 0x10, 7, 0x7A, 0x04, 0x7E, 0x36, L, 0x15, 5, 0x10, 0x7F, 0x7E, 0x36, 5, 0x1C};
        for (int v : g1) blk.write(v);
        int ifltPc = P + g1.length;
        blk.write(0x9B); w16(blk, tgtG - ifltPc);
        int gotoPc = ifltPc + 3;
        blk.write(0xA7); w16(blk, (gPc + 4) - gotoPc);
        int pcB = P + blk.size();
        int[] own = {0x15, 4, 0x10, 8, 0x6C, 0x15, L, 0x82};
        for (int v : own) blk.write(v);
        blk.write(0xA7); w16(blk, (bPc + 5) - (pcB + own.length));
        int pcA = P + blk.size();
        for (int v : own) blk.write(v);
        blk.write(0xA7); w16(blk, (aPc + 5) - (pcA + own.length));
        byte[] add = blk.toByteArray();
        if (codeLen + add.length > 65535) throw new IOException("method too long");

        byte[] c = cls.clone();
        // in-place rewrites: goto block (+ nops)
        put3(c, cs + gPc, 0xA7, P - gPc); c[cs + gPc + 3] = 0;
        put3(c, cs + bPc, 0xA7, pcB - bPc); c[cs + bPc + 3] = 0; c[cs + bPc + 4] = 0;
        put3(c, cs + aPc, 0xA7, pcA - aPc); c[cs + aPc + 3] = 0; c[cs + aPc + 4] = 0;
        // header: max_locals, code_length, attribute_length
        c[body + 2] = (byte) ((maxLocals + 1) >> 8); c[body + 3] = (byte) (maxLocals + 1);
        wi32(c, body + 4, codeLen + add.length);
        wi32(c, attrStart + 2, i32(cls, attrStart + 2) + add.length);

        ByteArrayOutputStream mark = new ByteArrayOutputStream();
        DataOutputStream md = new DataOutputStream(mark);
        md.writeByte(1); md.writeUTF(OWNER_MARK);
        byte[] mk = mark.toByteArray();
        int codeEnd = cs + codeLen;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(c, 0, cpEnd);
        out.write(mk, 0, mk.length);
        out.write(c, cpEnd, codeEnd - cpEnd);
        out.write(add, 0, add.length);
        out.write(c, codeEnd, c.length - codeEnd);
        byte[] r = out.toByteArray();
        r[8] = (byte) ((cpCount + 1) >> 8); r[9] = (byte) (cpCount + 1);
        return r;
    }

    // ------------------------------------------------------------------ owner flag in the script spawn (op 27)

    private static final String SPAWN_MARK = "aowmod.spawnflag";

    public static boolean hasSpawnFlag(byte[] cls) {
        return indexOf(cls, SPAWN_MARK.getBytes()) >= 0 || hasNativeSpawnFlag(cls);
    }

    /**
     * True when the script runner (class h) already carries the spawn-swap rule without this editor's marker string (the mod jar's
     * author patched it by hand; AoW2_GL_Final v7 does). Recognised by the three appended blocks that share one new local L:
     *   A) baload; dup; bipush 31; iushr; istore L; bipush 127; iand; iconst_3; if_icmpge
     *   B) iload_1; iload L; ixor; iconst_4; imul; goto
     *   C) bipush 127; iand; invokespecial a(BIIII)I; goto
     */
    public static boolean hasNativeSpawnFlag(byte[] cls) {
        final int[] A = {0x33, 0x59, 0x10, 31, 0x7C, 0x36, -1, 0x10, 127, 0x7E, 0x06, 0xA2};
        for (int i = 0; i + A.length <= cls.length; i++) {
            if (!mw(cls, i, A)) continue;
            int L = cls[i + 6] & 255;
            final int[] B = {0x1B, 0x15, L, 0x82, 0x07, 0x68, 0xA7};
            final int[] C = {0x10, 127, 0x7E, 0xB7, -1, -1, 0xA7};
            boolean b = false, c = false;
            for (int j = 0; j + 7 <= cls.length && !(b && c); j++) {
                if (mw(cls, j, B)) b = true;
                if (mw(cls, j, C)) c = true;
            }
            if (b && c) return true;
        }
        return false;
    }

    /**
     * Teaches the game's script runner (class h, method C, op 27 "spawn units") one new rule: bit 7 of the event's group byte
     * swaps WHICH unit list is used while the owner stays what the group says.
     *     owner = (group & 127) < 3 ? enemy : player          (as before, but ignoring bit 7)
     *     list  = owner ^ bit7                                (stock: list = owner)
     *     unit group = group & 127
     * So group 131 (128 + 3) = player-owned units of the enemy (red) types, group 128 = enemy-owned units of the player types.
     * Groups below 128 behave exactly as before. Three sites change, each by a 3 byte goto into a block appended at the END of the
     * method code (nothing moves, so no branch offset / exception table changes); the flag lives in one new local variable:
     *   A) "baload; iconst_3; if_icmpge L1; iconst_1; goto L2; iconst_0; istore_1"   (side from group)
     *   B) "bipush 116; iload_1; iconst_4; imul; iadd"                              (unit list offset by side)
     *   C) "iload_1; hU[5][it]; invokespecial a(BIIII)I; pop"                       (unit creation: group argument)
     * Each site must occur exactly once, in one method, otherwise an IOException is thrown and nothing is changed.
     */
    public static byte[] patchSpawnFlag(byte[] cls) throws IOException {
        if (hasSpawnFlag(cls)) return cls;
        int cpCount = u16(cls, 8);
        int[] off = new int[cpCount];
        int p = 10;
        for (int i = 1; i < cpCount; i++) {
            off[i] = p;
            int t = cls[p] & 255;
            switch (t) {
                case 1: p += 3 + u16(cls, p + 1); break;
                case 3: case 4: case 9: case 10: case 11: case 12: case 17: case 18: p += 5; break;
                case 5: case 6: p += 9; i++; break;
                case 7: case 8: case 16: p += 3; break;
                case 15: p += 4; break;
                default: throw new IOException("unknown constant tag " + t);
            }
        }
        int cpEnd = p;
        p += 6;
        p += 2 + u16(cls, p) * 2;
        final int[] A = {0x33, 0x06, 0xA2, 0x00, 0x07, 0x04, 0xA7, 0x00, 0x04, 0x03, 0x3C};
        final int[] B = {0x10, 0x74, 0x1B, 0x07, 0x68, 0x60, 0x2A, 0xB4, -1, -1, 0x05, 0x68, 0x60, 0x36, 0x06};
        final int[] C = {0x1B, 0x2A, 0xB4, -1, -1, 0x08, 0x32, 0x2A, 0xB4, -1, -1, 0x33, 0xB7, -1, -1, 0x57};
        int found = 0, attrStart = -1, body = -1, codeLen = 0, pa = -1, pb = -1, pc = -1;
        for (int pass = 0; pass < 2; pass++) {
            int n = u16(cls, p); p += 2;
            for (int i = 0; i < n; i++) {
                p += 6;
                int ac = u16(cls, p); p += 2;
                for (int k = 0; k < ac; k++) {
                    String an = utf(cls, off, u16(cls, p));
                    int al = i32(cls, p + 2);
                    if (pass == 1 && an.equals("Code")) {
                        int b = p + 6, cl = i32(cls, b + 4), cs = b + 8;
                        int ia = -1, ib = -1, ic = -1, na = 0, nb = 0, nc = 0;
                        for (int j = 0; j + 16 < cl; j++) {
                            if (mw(cls, cs + j, A)) { ia = j; na++; }
                            if (mw(cls, cs + j, B)) { ib = j; nb++; }
                            if (mw(cls, cs + j, C)) { ic = j; nc++; }
                        }
                        if (na == 1 && nb == 1 && nc == 1) {
                            found++; attrStart = p; body = b; codeLen = cl; pa = ia; pb = ib; pc = ic;
                        }
                    }
                    p += 6 + al;
                }
            }
        }
        if (found != 1) throw new IOException("script spawn pattern not found (" + found + ") - is this the expected game jar?");
        int cs = body + 8;
        int maxLocals = u16(cls, body + 2);
        if (maxLocals > 250) throw new IOException("too many locals");
        final int L = maxLocals;
        int origIfTarget = pa + 2 + 7;           // where "if_icmpge" of site A jumped (the "iconst_0")
        int fallA = pa + 5;                      // the "iconst_1" after it
        int afterB = pb + 5;                     // the "iadd" after the replaced "iload_1; iconst_4; imul"
        int afterC = pc + 15;                    // the "pop" after the invokespecial

        ByteArrayOutputStream blk = new ByteArrayOutputStream();
        int P = codeLen;
        int blkA = P;
        int[] a1 = {0x33, 0x59, 0x10, 31, 0x7C, 0x36, L, 0x10, 127, 0x7E, 0x06};
        for (int v : a1) blk.write(v);
        int ifPc = P + a1.length;
        blk.write(0xA2); w16(blk, origIfTarget - ifPc);
        int gotoPc = ifPc + 3;
        blk.write(0xA7); w16(blk, fallA - gotoPc);
        int blkB = P + blk.size();
        int[] b1 = {0x1B, 0x15, L, 0x82, 0x07, 0x68};
        for (int v : b1) blk.write(v);
        blk.write(0xA7); w16(blk, afterB - (blkB + b1.length));
        int blkC = P + blk.size();
        int[] c1 = {0x10, 127, 0x7E, 0xB7, cls[cs + pc + 13] & 255, cls[cs + pc + 14] & 255};
        for (int v : c1) blk.write(v);
        blk.write(0xA7); w16(blk, afterC - (blkC + c1.length));
        byte[] add = blk.toByteArray();
        if (codeLen + add.length > 65535) throw new IOException("method too long");

        byte[] c = cls.clone();
        put3(c, cs + pa, 0xA7, blkA - pa); c[cs + pa + 3] = 0; c[cs + pa + 4] = 0;
        put3(c, cs + pb + 2, 0xA7, blkB - (pb + 2));
        put3(c, cs + pc + 12, 0xA7, blkC - (pc + 12));
        c[body + 2] = (byte) ((maxLocals + 1) >> 8); c[body + 3] = (byte) (maxLocals + 1);
        wi32(c, body + 4, codeLen + add.length);
        wi32(c, attrStart + 2, i32(cls, attrStart + 2) + add.length);

        ByteArrayOutputStream mark = new ByteArrayOutputStream();
        DataOutputStream md = new DataOutputStream(mark);
        md.writeByte(1); md.writeUTF(SPAWN_MARK);
        byte[] mk = mark.toByteArray();
        int codeEnd = cs + codeLen;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(c, 0, cpEnd);
        out.write(mk, 0, mk.length);
        out.write(c, cpEnd, codeEnd - cpEnd);
        out.write(add, 0, add.length);
        out.write(c, codeEnd, c.length - codeEnd);
        byte[] r = out.toByteArray();
        r[8] = (byte) ((cpCount + 1) >> 8); r[9] = (byte) (cpCount + 1);
        return r;
    }

    // ------------------------------------------------------------------ AI production for enemy-owned player-type buildings

    private static final String PROD_MARK = "aowmod.enemyprod";

    public static boolean hasEnemyProduction(byte[] cls) {
        return indexOf(cls, PROD_MARK.getBytes()) >= 0 || hasNativeEnemyProduction(cls);
    }

    /**
     * True when class h already carries the enemy production rule without this editor's marker string (a jar patched by hand with
     * the same technique). Recognised by the three appended blocks:
     *   J gate    : iconst_3; irem; ifle; goto
     *   J class   : iconst_3; irem; iconst_1; isub; istore; goto
     *   p / q tech: if_icmpne; K; iconst_1; if_icmplt; K; iconst_2; if_icmpgt; iconst_1; goto
     */
    public static boolean hasNativeEnemyProduction(byte[] cls) {
        final int[] G = {0x06, 0x70, 0x9E, -1, -1, 0xA7, -1, -1};
        final int[] K = {0x06, 0x70, 0x04, 0x64, 0x36, -1, 0xA7, -1, -1};
        final int[] T1 = {0xA0, -1, -1, 0x1B, 0x04, 0xA1, -1, -1, 0x1B, 0x05, 0xA3, -1, -1, 0x04, 0xA7};
        final int[] T2 = {0xA0, -1, -1, 0x1C, 0x04, 0xA1, -1, -1, 0x1C, 0x05, 0xA3, -1, -1, 0x04, 0xA7};
        boolean g = false, k = false, t1 = false, t2 = false;
        for (int i = 0; i + 15 <= cls.length; i++) {
            if (mw(cls, i, G)) g = true;
            if (mw(cls, i, K)) k = true;
            if (mw(cls, i, T1)) t1 = true;
            if (mw(cls, i, T2)) t2 = true;
        }
        return g && k && t1 && t2;
    }

    /** "Class.name:desc" of a Fieldref constant, or "" for anything else. */
    private static String fieldRef(byte[] c, int[] off, int idx) {
        if (idx <= 0 || idx >= off.length - 1 || off[idx] == 0 || c[off[idx]] != 9) return "";
        int cls = u16(c, off[idx] + 1), nt = u16(c, off[idx] + 3);
        int cn = u16(c, off[cls] + 1), nm = u16(c, off[nt] + 1), ds = u16(c, off[nt] + 3);
        return utf(c, off, cn) + "." + utf(c, off, nm) + ":" + utf(c, off, ds);
    }

    /** Offsets of every constant-pool entry; the extra last element is the end of the pool. */
    private static int[] cpOffsets(byte[] cls) throws IOException {
        int cpCount = u16(cls, 8);
        int[] off = new int[cpCount + 1];
        int p = 10;
        for (int i = 1; i < cpCount; i++) {
            off[i] = p;
            int t = cls[p] & 255;
            switch (t) {
                case 1: p += 3 + u16(cls, p + 1); break;
                case 3: case 4: case 9: case 10: case 11: case 12: case 17: case 18: p += 5; break;
                case 5: case 6: p += 9; i++; break;
                case 7: case 8: case 16: p += 3; break;
                case 15: p += 4; break;
                default: throw new IOException("unknown constant tag " + t);
            }
        }
        off[cpCount] = p;
        return off;
    }

    /**
     * Lets the AI of the enemy side produce units from PLAYER-type buildings (Infantry Center = type 2, Vehicle Factory = type 3)
     * that carry the enemy owner flag. Stock game: only the red types 10/11 produce for the enemy. Three places in class h change,
     * each by a goto into a block appended at the END of that method's code (nothing moves, no branch offset / exception table
     * changes, max_stack and max_locals stay):
     *   J, gate  : "iconst_3; if_icmple skip"        -> "(category % 3) <= 0 ? skip : go"   (categories 1,2,4,5 pass; 0,3,-1 skip)
     *   J, class : "iconst_4; isub; istore 4"        -> "(category % 3) - 1; istore 4"      (1->0, 2->1, 4->0, 5->1)
     *   p and q  : "e.bm[category]" (tech level)      -> 1 when the building side is the enemy (gE == a.fh) and category is 1 or 2
     * Players keep their own tech level; maps without enemy-owned type 2/3 buildings behave exactly as before. Each site must occur
     * exactly once, otherwise an IOException is thrown and nothing is changed.
     */
    public static byte[] patchEnemyProduction(byte[] cls) throws IOException {
        if (hasEnemyProduction(cls)) return cls;
        int[] off = cpOffsets(cls);
        int cpCount = off.length - 1, cpEnd = off[cpCount];
        int p = cpEnd + 6;
        p += 2 + u16(cls, p) * 2;
        final int[] P1 = {0x33, 0x06, 0xA4, -1, -1, 0x2A, 0xB4, -1, -1, 0x11, 0x1A, 0x6F, 0x1D, 0x60, 0x33, 0x9C};
        final int[] P2 = {0x33, 0x07, 0x64, 0x36, -1, 0x1C, 0x15, -1, 0x9F};
        final int[][] P3 = {{0x2A, 0xB4, -1, -1, 0xB4, -1, -1, 0x1B, 0x33, 0x60, 0x33, 0x60},
                            {0x2A, 0xB4, -1, -1, 0xB4, -1, -1, 0x1C, 0x33, 0x60, 0x33, 0x60}};
        int jAttr = -1, jBody = -1, jLen = 0, j1 = -1, j2 = -1, jMethods = 0;
        int[] kAttr = {-1, -1}, kBody = {-1, -1}, kLen = new int[2], kAt = new int[2], kMeth = new int[2];
        int totalP1 = 0, totalP2 = 0;
        for (int pass = 0; pass < 2; pass++) {
            int n = u16(cls, p); p += 2;
            for (int i = 0; i < n; i++) {
                p += 6;
                int ac = u16(cls, p); p += 2;
                for (int k = 0; k < ac; k++) {
                    String an = utf(cls, off, u16(cls, p));
                    int al = i32(cls, p + 2);
                    if (pass == 1 && an.equals("Code")) {
                        int b = p + 6, cl = i32(cls, b + 4), cs = b + 8;
                        int a1 = -1, a2 = -1, n1 = 0, n2 = 0;
                        int[] at = {-1, -1}, nn = {0, 0};
                        for (int j = 0; j + 16 <= cl; j++) {
                            if (mw(cls, cs + j, P1)) { a1 = j; n1++; }
                            if (mw(cls, cs + j, P2)) { a2 = j; n2++; }
                            for (int v = 0; v < 2; v++) if (mw(cls, cs + j, P3[v])) { at[v] = j; nn[v]++; }
                        }
                        totalP1 += n1; totalP2 += n2;
                        if (n1 == 1 && n2 == 1) { jMethods++; jAttr = p; jBody = b; jLen = cl; j1 = a1; j2 = a2; }
                        for (int v = 0; v < 2; v++) if (nn[v] > 0) {
                            if (nn[v] != 1 || kBody[v] >= 0) throw new IOException("enemy production pattern P3 is not unique - is this the expected game jar?");
                            kAttr[v] = p; kBody[v] = b; kLen[v] = cl; kAt[v] = at[v];
                        }
                    }
                    p += 6 + al;
                }
            }
        }
        if (jMethods != 1 || totalP1 != 1 || totalP2 != 1 || kBody[0] < 0 || kBody[1] < 0 || kBody[0] == kBody[1] || kBody[0] == jBody || kBody[1] == jBody)
            throw new IOException("enemy production patterns not found - is this the expected game jar?");

        // field references the new blocks need: h.gE, h.a (type a) and a.fh; verified against the fields the original code reads
        int ofs0 = kBody[0] + 8 + kAt[0];
        String fb = fieldRef(cls, off, u16(cls, ofs0 + 2)), fbm = fieldRef(cls, off, u16(cls, ofs0 + 5));
        int dot = fb.indexOf('.');
        if (dot < 0 || !fb.endsWith(":Le;") || !fbm.endsWith(":[B") || !fbm.startsWith("e.bm:"))
            throw new IOException("enemy production: unexpected field references (" + fb + ", " + fbm + ")");
        String self = fb.substring(0, dot);
        int gE = -1, fA = -1, fh = -1;
        for (int i = 1; i < cpCount; i++) {
            if (off[i] == 0 || cls[off[i]] != 9) continue;
            String s = fieldRef(cls, off, i);
            if (s.equals(self + ".gE:I")) gE = i;
            else if (s.equals(self + ".a:La;")) fA = i;
            else if (s.equals("a.fh:I")) fh = i;
        }
        if (gE < 0 || fA < 0 || fh < 0) throw new IOException("enemy production: fields gE / a / a.fh not found");

        byte[] c = cls.clone();
        ByteArrayOutputStream[] add = {new ByteArrayOutputStream(), new ByteArrayOutputStream(), new ByteArrayOutputStream()};
        int jcs = jBody + 8;
        int C1 = jLen;
        int tgt1 = (j1 + 2) + s16(cls, jcs + j1 + 3);        // where "if_icmple" jumped (iconst_3 sits at j1+1, if_icmple at j1+2)
        int s1 = j1 + 1, cont1 = s1 + 4;
        ByteArrayOutputStream o = add[0];
        o.write(0x06); o.write(0x70);
        o.write(0x9E); w16(o, tgt1 - (C1 + 2));
        o.write(0xA7); w16(o, cont1 - (C1 + 5));
        int C2 = jLen + o.size();
        int s2 = j2 + 1, cont2 = s2 + 4, loc = cls[jcs + s2 + 3] & 255;
        o.write(0x06); o.write(0x70); o.write(0x04); o.write(0x64); o.write(0x36); o.write(loc);
        o.write(0xA7); w16(o, cont2 - (C2 + 6));
        put3(c, jcs + s1, 0xA7, C1 - s1); c[jcs + s1 + 3] = 0;
        put3(c, jcs + s2, 0xA7, C2 - s2); c[jcs + s2 + 3] = 0;
        wi32(c, jBody + 4, jLen + o.size());
        wi32(c, jAttr + 2, i32(cls, jAttr + 2) + o.size());
        for (int v = 0; v < 2; v++) {
            int cs = kBody[v] + 8, s = kAt[v], C = kLen[v], K = v == 0 ? 0x1B : 0x1C, cont = s + 9;
            int hb = u16(cls, cs + s + 2), hbm = u16(cls, cs + s + 5);
            ByteArrayOutputStream q = add[v + 1];
            q.write(0x2A); q.write(0xB4); w16(q, gE);
            q.write(0x2A); q.write(0xB4); w16(q, fA);
            q.write(0xB4); w16(q, fh);
            q.write(0xA0); w16(q, 17);
            q.write(K); q.write(0x04); q.write(0xA1); w16(q, 12);
            q.write(K); q.write(0x05); q.write(0xA3); w16(q, 7);
            q.write(0x04); q.write(0xA7); w16(q, cont - (C + 25));
            q.write(0x2A); q.write(0xB4); w16(q, hb);
            q.write(0xB4); w16(q, hbm);
            q.write(K); q.write(0x33);
            q.write(0xA7); w16(q, cont - (C + 37));
            if (q.size() != 40) throw new IOException("internal error: block size " + q.size());
            put3(c, cs + s, 0xA7, C - s);
            for (int z = 3; z < 9; z++) c[cs + s + z] = 0;
            wi32(c, kBody[v] + 4, C + q.size());
            wi32(c, kAttr[v] + 2, i32(cls, kAttr[v] + 2) + q.size());
        }
        // splice: marker constant at the end of the pool, each block at the end of its method's code (ascending file position)
        int[][] ins = new int[3][];                   // {file position, index into add}
        ins[0] = new int[] {jBody + 8 + jLen, 0};
        ins[1] = new int[] {kBody[0] + 8 + kLen[0], 1};
        ins[2] = new int[] {kBody[1] + 8 + kLen[1], 2};
        java.util.Arrays.sort(ins, new java.util.Comparator<int[]>() { public int compare(int[] x, int[] y) { return x[0] - y[0]; } });
        ByteArrayOutputStream mark = new ByteArrayOutputStream();
        DataOutputStream md = new DataOutputStream(mark);
        md.writeByte(1); md.writeUTF(PROD_MARK);
        byte[] mk = mark.toByteArray();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        out.write(c, 0, cpEnd);
        out.write(mk, 0, mk.length);
        int pos = cpEnd;
        for (int[] x : ins) {
            out.write(c, pos, x[0] - pos);
            byte[] ab = add[x[1]].toByteArray();
            out.write(ab, 0, ab.length);
            pos = x[0];
        }
        out.write(c, pos, c.length - pos);
        byte[] r = out.toByteArray();
        r[8] = (byte) ((cpCount + 1) >> 8); r[9] = (byte) (cpCount + 1);
        return r;
    }

    /** Byte pattern match where -1 is a wildcard. */
    private static boolean mw(byte[] c, int at, int[] v) {
        if (at + v.length > c.length) return false;
        for (int i = 0; i < v.length; i++) if (v[i] >= 0 && (c[at + i] & 255) != v[i]) return false;
        return true;
    }

    private static boolean m(byte[] c, int at, int... v) {
        if (at + v.length > c.length) return false;
        for (int i = 0; i < v.length; i++) if ((c[at + i] & 255) != v[i]) return false;
        return true;
    }
    private static void put3(byte[] c, int at, int op, int rel) {
        c[at] = (byte) op; c[at + 1] = (byte) (rel >> 8); c[at + 2] = (byte) rel;
    }
    private static void w16(ByteArrayOutputStream o, int v) { o.write(v >> 8); o.write(v); }
    private static void wi32(byte[] b, int at, int v) { b[at] = (byte) (v >> 24); b[at + 1] = (byte) (v >> 16); b[at + 2] = (byte) (v >> 8); b[at + 3] = (byte) v; }
    private static int i32(byte[] b, int o) { return ((b[o] & 255) << 24) | ((b[o + 1] & 255) << 16) | ((b[o + 2] & 255) << 8) | (b[o + 3] & 255); }
    private static int s16(byte[] b, int o) { return (short) (((b[o] & 255) << 8) | (b[o + 1] & 255)); }

    /**
     * Marks a class as Java 5 (49) AND removes every StackMapTable attribute.
     * A v49 class must not carry compressed frames: ASM-based converters (JL-Mod / J2ME Loader)
     * fail with "Class versions V1_5 or less must use F_NEW frames." if they are left in.
     * Old-style (type inference) verification does not need them.
     */
    public static byte[] asVersion49(byte[] cls) throws IOException {
        int cpCount = u16(cls, 8);
        int[] off = new int[cpCount];
        int[] tag = new int[cpCount];
        int p = 10;
        for (int i = 1; i < cpCount; i++) {
            off[i] = p; tag[i] = cls[p] & 255;
            switch (tag[i]) {
                case 1: p += 3 + u16(cls, p + 1); break;
                case 3: case 4: case 9: case 10: case 11: case 12: case 17: case 18: p += 5; break;
                case 5: case 6: p += 9; i++; break;
                case 7: case 8: case 16: p += 3; break;
                case 15: p += 4; break;
                default: throw new IOException("unknown constant tag " + tag[i]);
            }
        }
        for (int i = 1; i < cpCount; i++) {
            if (tag[i] == 18) throw new IOException("class uses invokedynamic - compile helper with -source/-target 8 and no lambdas");
        }
        ByteArrayOutputStream bo = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bo);
        out.write(cls, 0, 6);
        out.writeShort(49);
        out.write(cls, 8, p - 8);                 // constant pool unchanged
        out.write(cls, p, 6);                     // access, this, super
        p += 6;
        int ic = u16(cls, p); out.write(cls, p, 2 + ic * 2); p += 2 + ic * 2;
        for (int pass = 0; pass < 2; pass++) {    // fields, then methods
            int n = u16(cls, p); out.writeShort(n); p += 2;
            for (int i = 0; i < n; i++) {
                out.write(cls, p, 6); p += 6;     // access, name, descriptor
                p = copyAttributes(cls, off, p, out, pass == 1);
            }
        }
        p = copyAttributes(cls, off, p, out, false);   // class attributes
        return bo.toByteArray();
    }

    /** Copies an attribute table; inside Code attributes drops StackMapTable. */
    private static int copyAttributes(byte[] c, int[] off, int p, DataOutputStream out, boolean inMethod) throws IOException {
        int n = u16(c, p); out.writeShort(n); p += 2;
        for (int i = 0; i < n; i++) {
            int nameIdx = u16(c, p);
            int len = ((c[p + 2] & 255) << 24) | ((c[p + 3] & 255) << 16) | ((c[p + 4] & 255) << 8) | (c[p + 5] & 255);
            String name = utf(c, off, nameIdx);
            int body = p + 6;
            if (inMethod && name.equals("Code")) {
                int codeLen = ((c[body + 4] & 255) << 24) | ((c[body + 5] & 255) << 16) | ((c[body + 6] & 255) << 8) | (c[body + 7] & 255);
                int q = body + 8 + codeLen;
                int excCount = u16(c, q);
                q += 2 + excCount * 8;
                int headEnd = q;                      // up to and including exception table
                int attrCount = u16(c, q); q += 2;
                ByteArrayOutputStream tail = new ByteArrayOutputStream();
                DataOutputStream td = new DataOutputStream(tail);
                int kept = 0;
                for (int k = 0; k < attrCount; k++) {
                    String an = utf(c, off, u16(c, q));
                    int al = ((c[q + 2] & 255) << 24) | ((c[q + 3] & 255) << 16) | ((c[q + 4] & 255) << 8) | (c[q + 5] & 255);
                    if (!an.equals("StackMapTable")) { td.write(c, q, 6 + al); kept++; }
                    q += 6 + al;
                }
                byte[] t = tail.toByteArray();
                int newLen = (headEnd - body) + 2 + t.length;
                out.writeShort(nameIdx); out.writeInt(newLen);
                out.write(c, body, headEnd - body);
                out.writeShort(kept);
                out.write(t, 0, t.length);
            } else {
                out.write(c, p, 6 + len);
            }
            p = body + len;
        }
        return p;
    }

    static String utf(byte[] c, int[] off, int idx) {
        int o = off[idx];
        return new String(c, o + 3, u16(c, o + 1));
    }
    static int u16(byte[] b, int o) { return ((b[o] & 255) << 8) | (b[o + 1] & 255); }
    /**
     * Value of a {@code static final int} field's ConstantValue attribute (e.g. crk.Maps.RSLOT), or def when the class has no such field.
     * Reads the class file directly; nothing is modified.
     */
    public static int constantInt(byte[] cls, String field, int def) {
        try {
            int cpCount = u16(cls, 8);
            int[] off = new int[cpCount];
            int p = 10;
            for (int i = 1; i < cpCount; i++) {
                off[i] = p;
                switch (cls[p] & 255) {
                    case 1: p += 3 + u16(cls, p + 1); break;
                    case 3: case 4: case 9: case 10: case 11: case 12: case 17: case 18: p += 5; break;
                    case 5: case 6: p += 9; i++; break;
                    case 7: case 8: case 16: p += 3; break;
                    case 15: p += 4; break;
                    default: return def;
                }
            }
            p += 6;                                   // access, this, super
            p += 2 + 2 * u16(cls, p);                 // interfaces
            int nf = u16(cls, p); p += 2;
            for (int f = 0; f < nf; f++) {
                String name = utf(cls, off, u16(cls, p + 2));
                int na = u16(cls, p + 6); p += 8;
                for (int a = 0; a < na; a++) {
                    String an = utf(cls, off, u16(cls, p));
                    int len = ((cls[p + 2] & 255) << 24) | ((cls[p + 3] & 255) << 16) | ((cls[p + 4] & 255) << 8) | (cls[p + 5] & 255);
                    if (name.equals(field) && an.equals("ConstantValue")) {
                        int q = off[u16(cls, p + 6)];
                        if ((cls[q] & 255) == 3)
                            return ((cls[q + 1] & 255) << 24) | ((cls[q + 2] & 255) << 16) | ((cls[q + 3] & 255) << 8) | (cls[q + 4] & 255);
                    }
                    p += 6 + len;
                }
            }
        } catch (RuntimeException ex) { /* malformed class: fall through */ }
        return def;
    }

    static int indexOf(byte[] h, byte[] n) {
        outer:
        for (int i = 0; i + n.length <= h.length; i++) {
            for (int j = 0; j < n.length; j++) if (h[i + j] != n[j]) continue outer;
            return i;
        }
        return -1;
    }
}
