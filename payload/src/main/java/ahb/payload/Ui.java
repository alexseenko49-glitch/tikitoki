package ahb.payload;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.PorterDuff;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;

final class Ui implements Application.ActivityLifecycleCallbacks {
    static volatile Activity cur;
    static final Handler H = new Handler(Looper.getMainLooper());
    private static int tickNo;

    static void install(Application a) { a.registerActivityLifecycleCallbacks(new Ui()); }

    private static final Runnable TICK = new Runnable() { public void run() {
        Activity a = cur;
        if (a == null) return;
        try { scan(a); } catch (Throwable t) { Lg.add("tick: " + t); }
        H.postDelayed(this, 700);
    } };

    @Override public void onActivityResumed(Activity a) {
        cur = a;
        if (a.getClass().getSimpleName().toLowerCase().contains("main")) addButton(a);
        H.removeCallbacks(TICK); H.post(TICK);
    }
    @Override public void onActivityPaused(Activity a) { if (cur == a) cur = null; }
    @Override public void onActivityCreated(Activity a, Bundle b) {}
    @Override public void onActivityStarted(Activity a) {}
    @Override public void onActivityStopped(Activity a) {}
    @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}
    @Override public void onActivityDestroyed(Activity a) {}

    static int dp(Activity a, int v) { return (int) (v * a.getResources().getDisplayMetrics().density); }

    // ---------- периодический скан экрана ----------
    private static void scan(Activity a) {
        View root = a.getWindow().getDecorView();
        if (Cfg.colorIdx() > 0) tintLike(a, root, Cfg.color(), Cfg.likeAlways(), 0);
        if (Cfg.skip() && Cfg.textScan() && (++tickNo % 3 == 0)) {
            StringBuilder sb = new StringBuilder();
            text(root, sb, 0);
            String hit = Matcher.any(sb.toString(), Cfg.phrases(), false);
            if (hit != null) Skipper.trigger("text: " + hit);
        }
    }
    private static void text(View v, StringBuilder sb, int d) {
        if (v.getVisibility() != View.VISIBLE || sb.length() > 8000 || d > 40) return;
        if (v instanceof TextView && !(v instanceof EditText) && !"ahb_btn".equals(v.getTag())) {
            CharSequence t = ((TextView) v).getText();
            if (t != null && t.length() > 0) sb.append(t).append(' ');
        }
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) text(g.getChildAt(i), sb, d + 1); }
    }

    // ---------- цвет лайка (эвристика по contentDescription) ----------
    private static boolean isLike(String s) {
        return s.contains("like") || s.contains("лайк") || s.contains("нрав") || s.contains("подоба") || s.contains("сподоба");
    }
    private static boolean likedWords(String s) {
        String[] w = {"unlike", "liked", "remove like", "убрать", "отмен", "прибрати", "скасув", "не нрав"};
        for (String x : w) if (s.contains(x)) return true;
        return false;
    }
    private static boolean selectedDeep(View v, int d) {
        if (v.isSelected()) return true;
        if (v instanceof ViewGroup && d < 6) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) if (selectedDeep(g.getChildAt(i), d + 1)) return true; }
        return false;
    }
    private static void tintLike(Activity a, View v, int color, boolean always, int d) {
        CharSequence cd = v.getContentDescription();
        if (cd != null) {
            String s = cd.toString().toLowerCase();
            int max = dp(a, 160);
            if (isLike(s) && v.getWidth() > 0 && v.getWidth() <= max && v.getHeight() <= max) {
                applyTint(v, color, always || likedWords(s) || selectedDeep(v, 0));
                return;
            }
        }
        if (v instanceof ViewGroup && d < 40) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) { View c = g.getChildAt(i); if (c.getVisibility() == View.VISIBLE) tintLike(a, c, color, always, d + 1); }
        }
    }
    private static void applyTint(View v, int color, boolean on) {
        if (v instanceof ImageView) {
            if (on) ((ImageView) v).setColorFilter(color, PorterDuff.Mode.SRC_IN); else ((ImageView) v).clearColorFilter();
        }
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) applyTint(g.getChildAt(i), color, on); }
    }

    // ---------- кнопка и окно настроек ----------
    private static void addButton(final Activity a) {
        ViewGroup root = (ViewGroup) a.getWindow().getDecorView();
        if (root.findViewWithTag("ahb_btn") != null) return;
        TextView b = new TextView(a);
        b.setTag("ahb_btn"); b.setText("AHB"); b.setTextSize(11); b.setTextColor(Color.WHITE); b.setGravity(Gravity.CENTER); b.setAlpha(0.55f);
        GradientDrawable bg = new GradientDrawable(); bg.setColor(0xAA000000); bg.setCornerRadius(dp(a, 14)); b.setBackground(bg);
        b.setPadding(dp(a, 8), dp(a, 5), dp(a, 8), dp(a, 5));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.START | Gravity.CENTER_VERTICAL);
        lp.leftMargin = dp(a, 4);
        b.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { settings(a); } });
        root.addView(b, lp);
    }

    private static void settings(final Activity a) {
        LinearLayout l = new LinearLayout(a);
        l.setOrientation(LinearLayout.VERTICAL);
        l.setPadding(dp(a, 20), dp(a, 8), dp(a, 20), dp(a, 8));
        l.addView(label(a, "Цвет лайка"));
        final Spinner sp = new Spinner(a);
        sp.setAdapter(new ArrayAdapter<>(a, android.R.layout.simple_spinner_dropdown_item, Cfg.NAMES));
        sp.setSelection(Cfg.colorIdx());
        l.addView(sp);
        final CheckBox always = cb(a, "Красить, даже если не лайкнуто", Cfg.likeAlways());
        final CheckBox skip = cb(a, "Пропускать рекламу по фразам", Cfg.skip());
        l.addView(always); l.addView(skip);
        l.addView(label(a, "Фразы (по одной в строке)"));
        final EditText ph = new EditText(a);
        ph.setText(Cfg.phrases()); ph.setMinLines(3); ph.setGravity(Gravity.TOP | Gravity.START);
        l.addView(ph);
        final CheckBox ts = cb(a, "Искать фразы и в тексте на экране", Cfg.textScan());
        l.addView(ts);
        TextView st = label(a, Asr.status());
        st.setTextSize(11);
        l.addView(st);
        Button dbg = new Button(a);
        dbg.setText("Поделиться отладкой (для починки)");
        dbg.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { share(a); } });
        l.addView(dbg);
        ScrollView sv = new ScrollView(a); sv.addView(l);
        new AlertDialog.Builder(a, android.R.style.Theme_DeviceDefault_Dialog_Alert)
            .setTitle("AHbsoluTok").setView(sv)
            .setPositiveButton("Сохранить", new android.content.DialogInterface.OnClickListener() { public void onClick(android.content.DialogInterface d, int w) {
                Cfg.save(sp.getSelectedItemPosition(), always.isChecked(), skip.isChecked(), ts.isChecked(), ph.getText().toString());
            } })
            .setNegativeButton("Закрыть", null).show();
    }
    private static TextView label(Activity a, String s) { TextView t = new TextView(a); t.setText(s); t.setPadding(0, dp(a, 10), 0, dp(a, 2)); return t; }
    private static CheckBox cb(Activity a, String s, boolean v) { CheckBox c = new CheckBox(a); c.setText(s); c.setChecked(v); return c; }

    // ---------- отладка: дамп иерархии + лог ----------
    private static void share(Activity a) {
        StringBuilder sb = new StringBuilder("=== LOG ===\n").append(Lg.dump()).append("\n=== ").append(Asr.status()).append("\n\n=== VIEWS ===\n");
        dump(a, a.getWindow().getDecorView(), sb, 0);
        Intent i = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, sb.toString());
        a.startActivity(Intent.createChooser(i, "AHB debug"));
    }
    private static void dump(Activity a, View v, StringBuilder sb, int d) {
        if (sb.length() > 150000 || d > 45) return;
        for (int i = 0; i < d; i++) sb.append(' ');
        sb.append(v.getClass().getName());
        try { if (v.getId() != View.NO_ID) sb.append(" #").append(a.getResources().getResourceEntryName(v.getId())); } catch (Throwable t) { sb.append(" #").append(v.getId()); }
        sb.append(" [").append(v.getWidth()).append('x').append(v.getHeight()).append(']');
        if (v.getVisibility() != View.VISIBLE) sb.append(" gone");
        if (v.isSelected()) sb.append(" selected");
        if (v.getContentDescription() != null) sb.append(" cd='").append(v.getContentDescription()).append('\'');
        if (v instanceof TextView && !(v instanceof EditText)) { CharSequence t = ((TextView) v).getText(); if (t != null && t.length() > 0) sb.append(" text='").append(t.length() > 60 ? t.subSequence(0, 60) : t).append('\''); }
        sb.append('\n');
        if (v instanceof ViewGroup) { ViewGroup g = (ViewGroup) v; for (int i = 0; i < g.getChildCount(); i++) dump(a, g.getChildAt(i), sb, d + 1); }
    }
}
