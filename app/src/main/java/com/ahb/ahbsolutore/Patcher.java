package com.ahb.ahbsolutore;

import android.content.Context;
import com.android.apksig.ApkSigner;
import org.json.JSONObject;

import java.io.*;
import java.net.HttpURLConnection;
import java.net.URL;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.cert.X509Certificate;
import java.util.*;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

final class Patcher {
    private static final String PROVIDER = "ahb.payload.AhbProvider";

    static void run(Context c, File inApk, String modelUrl, int colorIdx, String phrases, File outApk, Consumer<String> log) throws Exception {
        log.accept("1/5 Модель распознавания речи...");
        File model = download(c, modelUrl, log);

        File payloadApk = new File(c.getCacheDir(), "payload.apk");
        copy(c.getAssets().open("payload.apk"), new FileOutputStream(payloadApk));
        File unsigned = new File(c.getCacheDir(), "unsigned.apk");

        log.accept("2/5 Правлю манифест и собираю APK (это долго, 1-3 минуты)...");
        try (ZipFile zin = new ZipFile(inApk); ZipFile zp = new ZipFile(payloadApk); ZipW w = new ZipW(unsigned)) {
            ZipEntry man = zin.getEntry("AndroidManifest.xml");
            if (man == null) throw new IOException("В файле нет AndroidManifest.xml. Нужен ОДИН обычный .apk (не xapk/apks/apkm с разрезанными частями).");
            Axml.Result r = Axml.addProvider(readAll(zin.getInputStream(man)), PROVIDER);
            log.accept("   пакет: " + r.pkg);

            Set<String> names = new HashSet<>(); Set<String> abis = new HashSet<>();
            int maxDex = 1; boolean libsStored = false, seenLib = false;
            Pattern dex = Pattern.compile("classes(\\d*)\\.dex");
            for (Enumeration<? extends ZipEntry> en = zin.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement(); String n = e.getName(); names.add(n);
                Matcher m = dex.matcher(n);
                if (m.matches()) maxDex = Math.max(maxDex, m.group(1).isEmpty() ? 1 : Integer.parseInt(m.group(1)));
                if (n.startsWith("lib/") && n.endsWith(".so")) {
                    String[] p = n.split("/"); if (p.length >= 3) abis.add(p[1]);
                    if (!seenLib) { seenLib = true; libsStored = e.getMethod() == ZipEntry.STORED; }
                }
            }
            log.accept("   dex: " + maxDex + ", ABI: " + abis);

            int count = 0;
            for (Enumeration<? extends ZipEntry> en = zin.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement(); String n = e.getName();
                if (e.isDirectory() || n.startsWith("assets/ahb_")) continue;
                if (n.matches("META-INF/[^/]+\\.(SF|RSA|DSA|EC)") || n.equals("META-INF/MANIFEST.MF")) continue;
                if (n.equals("AndroidManifest.xml")) { w.addBytes(n, r.data); continue; }
                copyEntry(w, zin, e);
                if (++count % 500 == 0) log.accept("   записано файлов: " + count);
            }

            // наши dex
            List<String> pd = new ArrayList<>();
            for (Enumeration<? extends ZipEntry> en = zp.entries(); en.hasMoreElements(); ) { String n = en.nextElement().getName(); if (n.matches("classes\\d*\\.dex")) pd.add(n); }
            Collections.sort(pd);
            int next = maxDex + 1;
            for (String n : pd) { w.addBytes("classes" + next++ + ".dex", readAll(zp.getInputStream(zp.getEntry(n)))); }
            // наши нативные библиотеки (только для ABI, которые уже есть в TikTok)
            int libs = 0;
            for (Enumeration<? extends ZipEntry> en = zp.entries(); en.hasMoreElements(); ) {
                ZipEntry e = en.nextElement(); String n = e.getName();
                if (!n.startsWith("lib/") || !n.endsWith(".so") || names.contains(n)) continue;
                String[] p = n.split("/");
                if (p.length < 3 || (!abis.isEmpty() && !abis.contains(p[1]))) continue;
                byte[] b = readAll(zp.getInputStream(e));
                if (libsStored) { java.util.zip.CRC32 crc = new java.util.zip.CRC32(); crc.update(b); w.addStored(n, b.length, crc.getValue(), new ByteArrayInputStream(b)); }
                else w.addBytes(n, b);
                libs++;
            }
            log.accept("   добавлено dex: " + pd.size() + ", библиотек: " + libs);

            JSONObject cfg = new JSONObject().put("color", colorIdx).put("phrases", phrases).put("skip", true);
            w.addBytes("assets/ahb_config.json", cfg.toString().getBytes("UTF-8"));
            log.accept("3/5 Кладу модель речи в APK...");
            try (InputStream mi = new FileInputStream(model)) { w.addStored("assets/ahb_model.zip", model.length(), crc(model), mi); }
        }

        log.accept("4/5 Подписываю...");
        KeyStore ks = KeyStore.getInstance("PKCS12");
        char[] pw = "ahbsolutok".toCharArray();
        ks.load(c.getAssets().open("ahb.p12"), pw);
        PrivateKey key = (PrivateKey) ks.getKey("ahb", pw);
        X509Certificate cert = (X509Certificate) ks.getCertificate("ahb");
        ApkSigner.SignerConfig sc = new ApkSigner.SignerConfig.Builder("ahb", key, Collections.singletonList(cert)).build();
        if (outApk.exists()) outApk.delete();
        new ApkSigner.Builder(Collections.singletonList(sc)).setInputApk(unsigned).setOutputApk(outApk)
            .setV1SigningEnabled(true).setV2SigningEnabled(true).setV3SigningEnabled(true).build().sign();
        unsigned.delete();
        log.accept("5/5 Готово: " + outApk.getName() + " (" + outApk.length() / 1048576 + " МБ)");
    }

    private static void copyEntry(ZipW w, ZipFile z, ZipEntry e) throws IOException {
        try (InputStream in = z.getInputStream(e)) {
            if (e.getMethod() == ZipEntry.STORED) {
                long crc = e.getCrc();
                if (crc < 0) { crc = crc(z, e); }
                try (InputStream in2 = z.getInputStream(e)) { w.addStored(e.getName(), e.getSize(), crc, in2); }
            } else w.addDeflated(e.getName(), in);
        }
    }
    private static long crc(ZipFile z, ZipEntry e) throws IOException {
        java.util.zip.CRC32 c = new java.util.zip.CRC32(); byte[] b = new byte[1 << 16]; int n;
        try (InputStream in = z.getInputStream(e)) { while ((n = in.read(b)) > 0) c.update(b, 0, n); }
        return c.getValue();
    }
    private static long crc(File f) throws IOException {
        java.util.zip.CRC32 c = new java.util.zip.CRC32(); byte[] b = new byte[1 << 16]; int n;
        try (InputStream in = new FileInputStream(f)) { while ((n = in.read(b)) > 0) c.update(b, 0, n); }
        return c.getValue();
    }
    static byte[] readAll(InputStream in) throws IOException {
        try (InputStream i = in) { ByteArrayOutputStream o = new ByteArrayOutputStream(); byte[] b = new byte[1 << 16]; int n; while ((n = i.read(b)) > 0) o.write(b, 0, n); return o.toByteArray(); }
    }
    static void copy(InputStream in, OutputStream out) throws IOException {
        try (InputStream i = in; OutputStream o = out) { byte[] b = new byte[1 << 16]; int n; while ((n = i.read(b)) > 0) o.write(b, 0, n); }
    }
    private static File download(Context c, String url, Consumer<String> log) throws IOException {
        File f = new File(c.getFilesDir(), "model_" + Integer.toHexString(url.hashCode()) + ".zip");
        if (f.exists() && f.length() > 1000000) { log.accept("   модель уже скачана"); return f; }
        File tmp = new File(f.getPath() + ".part");
        HttpURLConnection h = (HttpURLConnection) new URL(url).openConnection();
        h.setConnectTimeout(20000); h.setReadTimeout(30000); h.setInstanceFollowRedirects(true);
        if (h.getResponseCode() != 200) throw new IOException("Скачивание модели: HTTP " + h.getResponseCode() + " (" + url + ")");
        long total = h.getContentLengthLong(), got = 0, mark = 0;
        try (InputStream in = h.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
            byte[] b = new byte[1 << 16]; int n;
            while ((n = in.read(b)) > 0) { out.write(b, 0, n); got += n; if (got - mark > 8 << 20) { mark = got; log.accept("   скачано " + got / 1048576 + (total > 0 ? " / " + total / 1048576 : "") + " МБ"); } }
        }
        if (!tmp.renameTo(f)) throw new IOException("Не удалось сохранить модель");
        return f;
    }
}
