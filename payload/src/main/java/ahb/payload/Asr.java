package ahb.payload;

import android.content.Context;
import android.media.AudioTrack;
import android.os.SystemClock;
import org.json.JSONObject;
import org.vosk.LibVosk;
import org.vosk.LogLevel;
import org.vosk.Model;
import org.vosk.Recognizer;
import top.canyie.pine.Pine;
import top.canyie.pine.callback.MethodHook;

import java.io.File;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;

/** Перехват звука AudioTrack.write (Pine) -> Vosk -> поиск фраз. */
final class Asr {
    private static final ArrayBlockingQueue<short[]> Q = new ArrayBlockingQueue<>(100);
    private static volatile String state = "запускается";
    private static volatile String last = "";
    private static volatile long frames;
    private static Recognizer rec;
    // ресемплер -> 16 кГц моно
    private static final Object LK = new Object();
    private static AudioTrack leaseTrack; private static long leaseT;
    private static double sum, phase; private static int cnt;

    static String status() { return "ASR: " + state + "\nаудио-сэмплов перехвачено: " + frames + "\nпоследнее: " + last; }

    static void start(final Context c) {
        new Thread(new Runnable() { public void run() {
            try {
                File root = prepareModel(c);
                LibVosk.setLogLevel(LogLevel.WARNINGS);
                rec = new Recognizer(new Model(root.getAbsolutePath()), 16000f);
                state = "модель загружена, ставлю перехват звука";
                hook();
                state = "работает";
                Lg.add("asr ready");
                while (true) feed(Q.take());
            } catch (Throwable t) { state = "ОШИБКА: " + t; Lg.add("asr: " + t); }
        } }, "ahb-asr").start();
    }

    private static File prepareModel(Context c) throws Exception {
        File dir = new File(c.getFilesDir(), "ahb_model");
        File ok = new File(dir, ".ok");
        if (!ok.exists()) {
            state = "распаковываю модель (первый запуск)";
            del(dir); dir.mkdirs();
            String base = dir.getCanonicalPath() + File.separator;
            try (ZipInputStream z = new ZipInputStream(c.getAssets().open("ahb_model.zip"))) {
                ZipEntry e; byte[] b = new byte[1 << 16];
                while ((e = z.getNextEntry()) != null) {
                    File f = new File(dir, e.getName());
                    if (!f.getCanonicalPath().startsWith(base)) continue;
                    if (e.isDirectory()) { f.mkdirs(); continue; }
                    f.getParentFile().mkdirs();
                    try (FileOutputStream o = new FileOutputStream(f)) { int n; while ((n = z.read(b)) > 0) o.write(b, 0, n); }
                }
            }
            new FileOutputStream(ok).close();
        }
        File m = find(dir);
        if (m == null) throw new IllegalStateException("в архиве нет модели Vosk (папка am/)");
        return m;
    }
    private static File find(File d) {
        if (new File(d, "am").isDirectory()) return d;
        File[] k = d.listFiles();
        if (k != null) for (File f : k) if (f.isDirectory()) { File r = find(f); if (r != null) return r; }
        return null;
    }
    private static void del(File f) {
        File[] k = f.listFiles();
        if (k != null) for (File x : k) del(x);
        f.delete();
    }

    private static void hook() throws Throwable {
        MethodHook h = new MethodHook() {
            @Override public void beforeCall(Pine.CallFrame f) { try { onWrite(f); } catch (Throwable t) { } }
        };
        int n = 0;
        for (Method m : AudioTrack.class.getDeclaredMethods()) {
            if (!m.getName().equals("write") || Modifier.isStatic(m.getModifiers())) continue;
            Class<?>[] p = m.getParameterTypes();
            boolean arr4 = p.length == 4 && (p[0] == byte[].class || p[0] == short[].class || p[0] == float[].class);
            boolean buf3 = p.length == 3 && p[0] == ByteBuffer.class;
            if (arr4 || buf3) { Pine.hook(m, h); n++; }
        }
        Lg.add("hooked AudioTrack.write x" + n);
    }

    private static boolean lease(AudioTrack t) {
        synchronized (LK) {
            long now = SystemClock.uptimeMillis();
            if (leaseTrack == t) { leaseT = now; return true; }
            if (leaseTrack == null || now - leaseT > 600) { leaseTrack = t; leaseT = now; sum = 0; cnt = 0; phase = 0; return true; }
            return false;
        }
    }

    private static void onWrite(Pine.CallFrame f) {
        if (!Cfg.skip() || rec == null) return;
        AudioTrack t = (AudioTrack) f.thisObject;
        if (!lease(t)) return;
        Object[] a = f.args;
        int ch = Math.max(1, t.getChannelCount()), enc = t.getAudioFormat();
        double ratio = t.getSampleRate() / 16000.0;
        short[] out;
        synchronized (LK) {
            float[] mono;
            if (a[0] instanceof byte[]) {
                if (enc != 2) return;
                byte[] b = (byte[]) a[0]; int off = (Integer) a[1], size = (Integer) a[2];
                int ns = size / 2; mono = new float[ns / ch];
                for (int i = 0; i < mono.length; i++) { float s = 0; for (int c = 0; c < ch; c++) { int p = off + (i * ch + c) * 2; s += (short) ((b[p] & 0xFF) | (b[p + 1] << 8)) / 32768f; } mono[i] = s / ch; }
            } else if (a[0] instanceof short[]) {
                short[] b = (short[]) a[0]; int off = (Integer) a[1], size = (Integer) a[2];
                mono = new float[size / ch];
                for (int i = 0; i < mono.length; i++) { float s = 0; for (int c = 0; c < ch; c++) s += b[off + i * ch + c] / 32768f; mono[i] = s / ch; }
            } else if (a[0] instanceof float[]) {
                float[] b = (float[]) a[0]; int off = (Integer) a[1], size = (Integer) a[2];
                mono = new float[size / ch];
                for (int i = 0; i < mono.length; i++) { float s = 0; for (int c = 0; c < ch; c++) s += b[off + i * ch + c]; mono[i] = s / ch; }
            } else if (a[0] instanceof ByteBuffer) {
                ByteBuffer d = ((ByteBuffer) a[0]).duplicate().order(ByteOrder.LITTLE_ENDIAN);
                int size = Math.min((Integer) a[1], d.remaining()), bps = enc == 4 ? 4 : 2;
                if (enc != 2 && enc != 4) return;
                int pos = d.position(); mono = new float[size / bps / ch];
                for (int i = 0; i < mono.length; i++) { float s = 0; for (int c = 0; c < ch; c++) { int p = pos + (i * ch + c) * bps; s += enc == 4 ? d.getFloat(p) : d.getShort(p) / 32768f; } mono[i] = s / ch; }
            } else return;
            frames += mono.length;
            out = new short[(int) (mono.length / ratio) + 2]; int k = 0;
            for (float s : mono) {
                sum += s; cnt++; phase += 1;
                if (phase >= ratio) {
                    phase -= ratio;
                    float v = (float) (sum / cnt) * 32767f; sum = 0; cnt = 0;
                    out[k++] = (short) Math.max(-32768, Math.min(32767, v));
                }
            }
            if (k == 0) return;
            if (k < out.length) out = java.util.Arrays.copyOf(out, k);
        }
        Q.offer(out); // если очередь полна - просто теряем кусок
    }

    private static void feed(short[] s) {
        try {
            boolean fin = rec.acceptWaveForm(s, s.length);
            String txt = new JSONObject(fin ? rec.getResult() : rec.getPartialResult()).optString(fin ? "text" : "partial");
            if (txt.length() == 0) return;
            last = txt;
            if (fin) Lg.add("heard: " + txt);
            String hit = Matcher.any(txt, Cfg.phrases(), true);
            if (hit != null) { Lg.add("HIT '" + hit + "' in: " + txt); rec.reset(); Skipper.trigger("audio: " + hit); }
        } catch (Throwable t) { Lg.add("feed: " + t); }
    }
}
