package com.ahb.ahbsolutore;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.CRC32;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;

/** Простой ZIP-писатель с выравниванием STORED-записей (как zipalign): 4 байта, .so - 4096. */
final class ZipW implements Closeable {
    private static final class Cen { byte[] name; int flags, method; long crc, csize, size, off; }
    private static final class Cnt extends FilterOutputStream {
        long n; Cnt(OutputStream o) { super(o); }
        @Override public void write(int b) throws IOException { out.write(b); n++; }
        @Override public void write(byte[] b, int o, int l) throws IOException { out.write(b, o, l); n += l; }
    }
    private final Cnt out;
    private final List<Cen> cens = new ArrayList<>();
    private boolean closed;

    ZipW(File f) throws IOException { out = new Cnt(new BufferedOutputStream(new FileOutputStream(f), 1 << 16)); }

    private void w16(int v) throws IOException { out.write(v); out.write(v >> 8); }
    private void w32(long v) throws IOException { w16((int) v & 0xFFFF); w16((int) (v >> 16) & 0xFFFF); }

    void addStored(String name, long size, long crc, InputStream in) throws IOException {
        byte[] nb = name.getBytes(StandardCharsets.UTF_8);
        int align = name.endsWith(".so") ? 4096 : 4;
        long dataStart = out.n + 30 + nb.length;
        int pad = (int) ((align - dataStart % align) % align);
        if (pad > 0 && pad < 4) pad += align;
        byte[] extra = new byte[pad];
        if (pad > 0) { extra[0] = 0x35; extra[1] = (byte) 0xD9; extra[2] = (byte) (pad - 4); extra[3] = (byte) ((pad - 4) >> 8); }
        Cen c = new Cen(); c.name = nb; c.flags = 0x0800; c.method = 0; c.crc = crc; c.csize = size; c.size = size; c.off = out.n;
        w32(0x04034b50); w16(10); w16(c.flags); w16(0); w16(0); w16(0x21); w32(crc); w32(size); w32(size); w16(nb.length); w16(extra.length);
        out.write(nb, 0, nb.length); out.write(extra, 0, extra.length);
        byte[] buf = new byte[1 << 16]; long left = size; int n;
        while (left > 0 && (n = in.read(buf, 0, (int) Math.min(buf.length, left))) > 0) { out.write(buf, 0, n); left -= n; }
        if (left != 0) throw new IOException("Короткий вход для " + name);
        cens.add(c);
    }

    void addDeflated(String name, InputStream in) throws IOException {
        byte[] nb = name.getBytes(StandardCharsets.UTF_8);
        Cen c = new Cen(); c.name = nb; c.flags = 0x0808; c.method = 8; c.off = out.n;
        w32(0x04034b50); w16(20); w16(c.flags); w16(8); w16(0); w16(0x21); w32(0); w32(0); w32(0); w16(nb.length); w16(0);
        out.write(nb, 0, nb.length);
        long start = out.n;
        CRC32 crc = new CRC32();
        Deflater df = new Deflater(3, true);
        DeflaterOutputStream dos = new DeflaterOutputStream(new FilterOutputStream(out) {
            @Override public void write(byte[] b, int o, int l) throws IOException { out.write(b, o, l); }
            @Override public void close() { }
        }, df, 1 << 16);
        byte[] buf = new byte[1 << 16]; int n; long size = 0;
        while ((n = in.read(buf)) > 0) { crc.update(buf, 0, n); dos.write(buf, 0, n); size += n; }
        dos.finish(); df.end();
        c.crc = crc.getValue(); c.size = size; c.csize = out.n - start;
        w32(0x08074b50); w32(c.crc); w32(c.csize); w32(c.size);
        cens.add(c);
    }

    void addBytes(String name, byte[] b) throws IOException { addDeflated(name, new ByteArrayInputStream(b)); }

    @Override public void close() throws IOException {
        if (closed) return;
        closed = true;
        long cdStart = out.n;
        for (Cen c : cens) {
            w32(0x02014b50); w16(0x0314); w16(c.method == 0 ? 10 : 20); w16(c.flags); w16(c.method); w16(0); w16(0x21);
            w32(c.crc); w32(c.csize); w32(c.size); w16(c.name.length); w16(0); w16(0); w16(0); w16(0); w32(0); w32(c.off);
            out.write(c.name, 0, c.name.length);
        }
        long cdSize = out.n - cdStart;
        if (cens.size() > 65534 || out.n > 0xFFFFFFFEL) throw new IOException("Слишком большой архив (нужен zip64)");
        w32(0x06054b50); w16(0); w16(0); w16(cens.size()); w16(cens.size()); w32(cdSize); w32(cdStart); w16(0);
        out.flush(); out.close();
    }
}
