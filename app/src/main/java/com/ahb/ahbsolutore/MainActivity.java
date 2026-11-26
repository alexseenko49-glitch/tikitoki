package com.ahb.ahbsolutore;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.view.View;
import android.widget.*;
import androidx.core.content.FileProvider;

import java.io.File;
import java.io.FileOutputStream;

public class MainActivity extends Activity {
    private static final String[] COLORS = {"Выкл", "Красный", "Жёлтый", "Синий", "Зелёный", "Чёрный", "Белый", "Оранжевый", "Фиолетовый", "Розовый", "Бирюзовый"};
    private static final String[] LANG = {"Русский (45 МБ)", "Украинский (73 МБ)", "English (40 МБ)"};
    private static final String[] URLS = {
        "https://alphacephei.com/vosk/models/vosk-model-small-ru-0.22.zip",
        "https://alphacephei.com/vosk/models/vosk-model-small-uk-v3-nano.zip",
        "https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip"};
    private TextView logv, picked; private EditText phrases, url; private Spinner lang, color; private Button build, install;
    private File input, output;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout l = new LinearLayout(this); l.setOrientation(LinearLayout.VERTICAL);
        int p = (int) (16 * getResources().getDisplayMetrics().density); l.setPadding(p, p * 2, p, p);
        TextView t = new TextView(this); t.setText("AHbsolutore"); t.setTextSize(24); l.addView(t);
        l.addView(small("Вставь APK обычного TikTok, и я соберу AHbsoluTok."));
        Button pick = new Button(this); pick.setText("1. Выбрать TikTok APK"); l.addView(pick);
        picked = small("файл не выбран"); l.addView(picked);
        l.addView(small("Язык, на котором звучит реклама:"));
        lang = new Spinner(this); lang.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, LANG)); l.addView(lang);
        l.addView(small("Ссылка на модель Vosk (можно заменить):"));
        url = new EditText(this); url.setText(URLS[0]); url.setTextSize(12); l.addView(url);
        lang.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            public void onItemSelected(AdapterView<?> a, View v, int i, long id) { url.setText(URLS[i]); }
            public void onNothingSelected(AdapterView<?> a) {} });
        l.addView(small("Фразы для пропуска (по одной в строке; потом меняются в самом AHbsoluTok):"));
        phrases = new EditText(this); phrases.setText("Natria VPN\nкогда обычный VPN уже не справляется"); phrases.setMinLines(3); l.addView(phrases);
        l.addView(small("Цвет лайка по умолчанию:"));
        color = new Spinner(this); color.setAdapter(new ArrayAdapter<>(this, android.R.layout.simple_spinner_dropdown_item, COLORS)); l.addView(color);
        build = new Button(this); build.setText("2. Собрать AHbsoluTok"); l.addView(build);
        install = new Button(this); install.setText("3. Установить"); install.setEnabled(false); l.addView(install);
        logv = small(""); l.addView(logv);
        ScrollView sv = new ScrollView(this); sv.addView(l); setContentView(sv);

        pick.setOnClickListener(new View.OnClickListener() { public void onClick(View v) {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*");
            startActivityForResult(i, 1); } });
        build.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { build(); } });
        install.setOnClickListener(new View.OnClickListener() { public void onClick(View v) { install(); } });
    }
    private TextView small(String s) { TextView t = new TextView(this); t.setText(s); t.setTextSize(13); t.setPadding(0, 12, 0, 4); return t; }
    private void log(final String s) { runOnUiThread(new Runnable() { public void run() { logv.append(s + "\n"); } }); }

    @Override protected void onActivityResult(int req, int res, final Intent data) {
        if (req != 1 || res != RESULT_OK || data == null) return;
        final Uri u = data.getData();
        picked.setText("копирую файл...");
        new Thread(new Runnable() { public void run() {
            try {
                File f = new File(getCacheDir(), "input.apk");
                Patcher.copy(getContentResolver().openInputStream(u), new FileOutputStream(f));
                input = f;
                runOnUiThread(new Runnable() { public void run() { picked.setText("выбрано: " + u.getLastPathSegment() + " (" + input.length() / 1048576 + " МБ)"); } });
            } catch (Throwable e) { runOnUiThread(new Runnable() { public void run() { picked.setText("ошибка копирования"); } }); log("" + e); }
        } }).start();
    }

    private void build() {
        if (input == null) { Toast.makeText(this, "Сначала выбери TikTok APK", Toast.LENGTH_SHORT).show(); return; }
        build.setEnabled(false); install.setEnabled(false); logv.setText("");
        final String u = url.getText().toString().trim(), ph = phrases.getText().toString();
        final int ci = color.getSelectedItemPosition();
        File dir = getExternalFilesDir(null); if (dir == null) dir = getFilesDir();
        output = new File(dir, "AHbsoluTok.apk");
        new Thread(new Runnable() { public void run() {
            try {
                Patcher.run(MainActivity.this, input, u, ci, ph, output, new java.util.function.Consumer<String>() { public void accept(String s) { log(s); } });
                runOnUiThread(new Runnable() { public void run() { install.setEnabled(true); } });
            } catch (Throwable e) {
                java.io.StringWriter sw = new java.io.StringWriter(); e.printStackTrace(new java.io.PrintWriter(sw));
                log("ОШИБКА: " + sw);
            }
            runOnUiThread(new Runnable() { public void run() { build.setEnabled(true); } });
        } }).start();
    }

    private void install() {
        Uri u = FileProvider.getUriForFile(this, getPackageName() + ".files", output);
        startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(u, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK));
    }
}
