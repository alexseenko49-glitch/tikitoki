package ahb.payload;

import android.content.Context;
import android.content.SharedPreferences;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;

final class Cfg {
    static final String[] NAMES = {"Выкл", "Красный", "Жёлтый", "Синий", "Зелёный", "Чёрный", "Белый", "Оранжевый", "Фиолетовый", "Розовый", "Бирюзовый"};
    static final int[] VALS = {0, 0xFFFF1E1E, 0xFFFFD60A, 0xFF1E6BFF, 0xFF22C55E, 0xFF000000, 0xFFFFFFFF, 0xFFFF8A00, 0xFF8B3DFF, 0xFFFF5CAA, 0xFF00D1C1};
    private static SharedPreferences sp;

    static void init(Context c) {
        sp = c.getSharedPreferences("ahbsolutok", 0);
        if (sp.getBoolean("init", false)) return;
        SharedPreferences.Editor e = sp.edit().putBoolean("init", true);
        try {
            InputStream in = c.getAssets().open("ahb_config.json");
            ByteArrayOutputStream o = new ByteArrayOutputStream();
            byte[] b = new byte[4096]; int n;
            while ((n = in.read(b)) > 0) o.write(b, 0, n);
            JSONObject j = new JSONObject(o.toString("UTF-8"));
            e.putInt("color", j.optInt("color", 0)).putString("phrases", j.optString("phrases", "")).putBoolean("skip", j.optBoolean("skip", true));
        } catch (Throwable t) { Lg.add("cfg: " + t); }
        e.apply();
    }
    static int colorIdx() { int i = sp.getInt("color", 0); return i < 0 || i >= VALS.length ? 0 : i; }
    static int color() { return VALS[colorIdx()]; }
    static boolean likeAlways() { return sp.getBoolean("always", false); }
    static boolean skip() { return sp != null && sp.getBoolean("skip", true); }
    static boolean textScan() { return sp.getBoolean("textscan", true); }
    static String phrases() { return sp.getString("phrases", ""); }
    static void save(int color, boolean always, boolean skip, boolean textscan, String phrases) {
        sp.edit().putInt("color", color).putBoolean("always", always).putBoolean("skip", skip).putBoolean("textscan", textscan).putString("phrases", phrases).apply();
    }
}
