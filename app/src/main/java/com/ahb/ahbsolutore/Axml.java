package com.ahb.ahbsolutore;

import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * Минимальная правка бинарного AndroidManifest.xml: клонирует один из <provider> (без детей)
 * под нашим именем класса и authorities. Атрибуты клона уже есть в пуле строк, поэтому
 * достаточно дописать две строки в конец пула.
 */
final class Axml {
    static final class Result { byte[] data; String pkg; }

    static int u16(byte[] d, int o) { return (d[o] & 0xFF) | ((d[o + 1] & 0xFF) << 8); }
    static int i32(byte[] d, int o) { return (d[o] & 0xFF) | ((d[o + 1] & 0xFF) << 8) | ((d[o + 2] & 0xFF) << 16) | ((d[o + 3] & 0xFF) << 24); }
    static void p32(byte[] d, int o, int v) { d[o] = (byte) v; d[o + 1] = (byte) (v >> 8); d[o + 2] = (byte) (v >> 16); d[o + 3] = (byte) (v >> 24); }

    static String decode(byte[] d, int o, boolean utf8) {
        if (utf8) {
            int l = d[o++] & 0xFF; if ((l & 0x80) != 0) o++;
            int b = d[o++] & 0xFF; if ((b & 0x80) != 0) { b = ((b & 0x7F) << 8) | (d[o] & 0xFF); o++; }
            return new String(d, o, b, StandardCharsets.UTF_8);
        }
        int l = u16(d, o); o += 2;
        if ((l & 0x8000) != 0) { l = ((l & 0x7FFF) << 16) | u16(d, o); o += 2; }
        return new String(d, o, l * 2, StandardCharsets.UTF_16LE);
    }
    private static void len8(ByteArrayOutputStream o, int l) { if (l > 0x7F) { o.write((l >> 8) | 0x80); o.write(l & 0xFF); } else o.write(l); }
    static byte[] encode(String s, boolean utf8) {
        ByteArrayOutputStream o = new ByteArrayOutputStream();
        if (utf8) {
            byte[] b = s.getBytes(StandardCharsets.UTF_8);
            len8(o, s.length()); len8(o, b.length); o.write(b, 0, b.length); o.write(0);
        } else {
            o.write(s.length() & 0xFF); o.write(s.length() >> 8);
            byte[] b = s.getBytes(StandardCharsets.UTF_16LE); o.write(b, 0, b.length); o.write(0); o.write(0);
        }
        return o.toByteArray();
    }
    private static boolean isAttr(String[] strs, int[] rm, int nameIdx, int resId, String name) {
        if (rm != null && nameIdx < rm.length && rm[nameIdx] == resId) return true;
        return nameIdx >= 0 && nameIdx < strs.length && strs[nameIdx].equals(name);
    }

    static Result addProvider(byte[] d, String clazz) {
        if (u16(d, 0) != 0x0003) throw new IllegalArgumentException("Это не бинарный AndroidManifest.xml");
        int p = 8;
        if (u16(d, p) != 0x0001) throw new IllegalArgumentException("Нет пула строк");
        int hdr = u16(d, p + 2), psize = i32(d, p + 4), sc = i32(d, p + 8), stc = i32(d, p + 12), flags = i32(d, p + 16), sstart = i32(d, p + 20);
        if (stc != 0) throw new IllegalArgumentException("Стили в пуле строк манифеста не поддерживаются");
        boolean utf8 = (flags & 0x100) != 0;
        String[] strs = new String[sc];
        for (int i = 0; i < sc; i++) strs[i] = decode(d, p + sstart + i32(d, p + hdr + 4 * i), utf8);
        int q = p + psize, rmStart = q;
        int[] rm = null;
        if (u16(d, q) == 0x0180) {
            int sz = i32(d, q + 4); rm = new int[(sz - 8) / 4];
            for (int i = 0; i < rm.length; i++) rm[i] = i32(d, q + 8 + 4 * i);
            q += sz;
        }
        int rmEnd = q, nodes = q;

        String pkg = null; int best = -1, bestSize = 0, bestAttrs = Integer.MAX_VALUE;
        for (int o = nodes; o + 8 <= d.length; ) {
            int type = u16(d, o), size = i32(d, o + 4);
            if (size <= 0) break;
            if (type == 0x0102) {
                String en = strs[i32(d, o + 20)];
                int as = u16(d, o + 24), asz = u16(d, o + 26), ac = u16(d, o + 28);
                if (en.equals("manifest") && pkg == null)
                    for (int i = 0; i < ac; i++) { int a = o + 16 + as + i * asz; if (i32(d, a) == -1 && strs[i32(d, a + 4)].equals("package")) pkg = strs[i32(d, a + 8)]; }
                if (en.equals("provider")) {
                    boolean proc = false, off = false;
                    for (int i = 0; i < ac; i++) {
                        int a = o + 16 + as + i * asz, nm = i32(d, a + 4);
                        if (isAttr(strs, rm, nm, 0x01010011, "process")) proc = true;
                        if (isAttr(strs, rm, nm, 0x0101000e, "enabled") && (d[a + 15] & 0xFF) == 0x12 && i32(d, a + 16) == 0) off = true;
                    }
                    if (!proc && !off && ac < bestAttrs) { best = o; bestSize = size; bestAttrs = ac; }
                }
            }
            o += size;
        }
        if (pkg == null) throw new IllegalArgumentException("В манифесте не найден package");
        if (best < 0) throw new IllegalArgumentException("В манифесте нет подходящего <provider> в основном процессе");

        int depth = 0, endOff = -1, endSize = 0;
        for (int o = best; o + 8 <= d.length; ) {
            int type = u16(d, o), size = i32(d, o + 4);
            if (type == 0x0102) depth++;
            else if (type == 0x0103 && --depth == 0) { endOff = o; endSize = size; break; }
            o += size;
        }
        if (endOff < 0) throw new IllegalArgumentException("Не найден конец <provider>");

        String auth = "ahb." + pkg + ".provider";
        int nameIdx = sc, authIdx = sc + 1;
        byte[] st = Arrays.copyOfRange(d, best, best + bestSize);
        int as = u16(st, 24), asz = u16(st, 26), ac = u16(st, 28);
        boolean gotName = false, gotAuth = false;
        for (int i = 0; i < ac; i++) {
            int a = 16 + as + i * asz, nm = i32(st, a + 4), idx;
            if (isAttr(strs, rm, nm, 0x01010003, "name")) { idx = nameIdx; gotName = true; }
            else if (isAttr(strs, rm, nm, 0x01010018, "authorities")) { idx = authIdx; gotAuth = true; }
            else continue;
            p32(st, a + 8, idx); st[a + 15] = 3; p32(st, a + 16, idx);
        }
        if (!gotName || !gotAuth) throw new IllegalArgumentException("У шаблонного <provider> нет name/authorities");
        byte[] endCopy = Arrays.copyOfRange(d, endOff, endOff + endSize);

        // новый пул строк: старые + 2 новые
        byte[] n1 = encode(clazz, utf8), n2 = encode(auth, utf8);
        int oldData = psize - sstart;
        int dataLen = oldData + n1.length + n2.length;
        dataLen += (4 - dataLen % 4) % 4;
        int newSstart = hdr + 4 * (sc + 2), newP = newSstart + dataLen;
        byte[] np = new byte[newP];
        System.arraycopy(d, p, np, 0, hdr);
        p32(np, 4, newP); p32(np, 8, sc + 2); p32(np, 20, newSstart);
        for (int i = 0; i < sc; i++) p32(np, hdr + 4 * i, i32(d, p + hdr + 4 * i));
        p32(np, hdr + 4 * sc, oldData); p32(np, hdr + 4 * (sc + 1), oldData + n1.length);
        System.arraycopy(d, p + sstart, np, newSstart, oldData);
        System.arraycopy(n1, 0, np, newSstart + oldData, n1.length);
        System.arraycopy(n2, 0, np, newSstart + oldData + n1.length, n2.length);

        ByteArrayOutputStream out = new ByteArrayOutputStream(d.length + 512);
        out.write(d, 0, 8);
        out.write(np, 0, np.length);
        out.write(d, rmStart, rmEnd - rmStart);
        int insertAt = endOff + endSize;
        out.write(d, nodes, insertAt - nodes);
        out.write(st, 0, st.length);
        out.write(endCopy, 0, endCopy.length);
        out.write(d, insertAt, d.length - insertAt);
        byte[] r = out.toByteArray();
        p32(r, 4, r.length);
        Result res = new Result(); res.data = r; res.pkg = pkg;
        return res;
    }
}
