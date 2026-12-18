package com.eshan.bornix;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public class MainActivity extends Activity {
    private static final int REQ_EXPORT_CLIP = 4101;
    private static final int REQ_IMPORT_CLIP = 4102;
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        boolean dark = Prefs.dark(this);
        ScrollView sv = new ScrollView(this);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(20 * getResources().getDisplayMetrics().density);
        col.setPadding(pad, pad, pad, pad);
        col.setBackgroundColor(dark ? 0xFF111318 : 0xFFF2EFE9);
        sv.addView(col);

        TextView title = text("Bornix বোর্নিক্স", 30, dark); col.addView(title);
        col.addView(text("Privacy-first offline Bangla + English keyboard.\nকোনো ইন্টারনেট পারমিশন নেই — টাইপিং ফোনেই থাকে।", 16, dark));

        Button enable = btn("1. কিবোর্ড চালু করো (Enable)");
        enable.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        col.addView(enable);
        Button choose = btn("2. Bornix বেছে নাও (Choose keyboard)");
        choose.setOnClickListener(v -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showInputMethodPicker();
        });
        col.addView(choose);

        col.addView(text("\n3. এখানে চাপ দিয়ে টাইপ করে পরীক্ষা করো (Test here)", 16, dark));
        EditText test = new EditText(this);
        test.setHint("এখানে লেখো… ami → আমি");
        test.setTextSize(18);
        test.setTextColor(dark ? 0xFFEAE6E1 : 0xFF17191F);
        test.setHintTextColor(dark ? 0xFF9A958C : 0xFF6B6659);
        test.setMinLines(2);
        test.setGravity(android.view.Gravity.TOP);
        int tp = Math.round(12 * getResources().getDisplayMetrics().density);
        test.setPadding(tp, tp, tp, tp);
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.setMargins(0, 6, 0, 6);
        test.setLayoutParams(tlp);
        col.addView(test);

        col.addView(text("\nক্লিপবোর্ড ব্যাকআপ", 20, dark));
        col.addView(text("পিন করা লেখা আর ক্লিপবোর্ড ইতিহাস ফাইলে সেভ করে রাখো। Bornix মুছে ফেললেও ওই ফাইল থেকে আবার ফিরিয়ে আনা যাবে।", 15, dark));
        Button exportBtn = btn("ক্লিপবোর্ড ব্যাকআপ সেভ করো (Export)");
        exportBtn.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/json");
            i.putExtra(Intent.EXTRA_TITLE, "bornix-clipboard-backup.json");
            startActivityForResult(i, REQ_EXPORT_CLIP);
        });
        col.addView(exportBtn);
        Button importBtn = btn("ব্যাকআপ থেকে ফিরিয়ে আনো (Import)");
        importBtn.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_IMPORT_CLIP);
        });
        col.addView(importBtn);

        col.addView(text("\nসেটিংস", 20, dark));
        col.addView(toggle("ডার্ক থিম", "dark", true, dark));
        col.addView(toggle("হ্যাপটিক ভাইব্রেশন", "haptics", true, dark));
        col.addView(toggle("কী পপআপ প্রিভিউ", "popup", true, dark));

        Button modeBtn = btn("বাংলা মোড: " + ("probhat".equals(Prefs.banglaMode(this)) ? "প্রভাত" : "ফনেটিক (ami → আমি)"));
        modeBtn.setOnClickListener(v -> {
            String next = "probhat".equals(Prefs.banglaMode(this)) ? "phonetic" : "probhat";
            Prefs.get(this).edit().putString("banglaMode", next).apply(); recreate();
        });
        col.addView(modeBtn);

        col.addView(text("\nঅ্যাকসেন্ট রং", 16, dark));
        LinearLayout colors = new LinearLayout(this);
        int[] accents = {0xFFE2B438, 0xFFC23636, 0xFF2A6FDB, 0xFF00A86B, 0xFF9B5DE5};
        String[] names = {"হলুদ","লাল","নীল","সবুজ","বেগুনি"};
        for (int i = 0; i < accents.length; i++) {
            final int c = accents[i];
            Button cb = btn(names[i]); cb.setTextColor(c);
            cb.setOnClickListener(v -> Prefs.get(this).edit().putInt("accent", c).apply());
            colors.addView(cb);
        }
        col.addView(colors);

        col.addView(text("\nকিবোর্ডের উচ্চতা", 16, dark));
        SeekBar seek = new SeekBar(this);
        seek.setMax(60); seek.setProgress(Math.round((Prefs.heightScale(this) - 0.8f) * 100));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                Prefs.get(MainActivity.this).edit().putFloat("height", 0.8f + p / 100f).apply();
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        col.addView(seek);

        col.addView(text("\nব্যবহার:\n• বাংলা বাটন = ইংরেজি ↔ বাংলা\n• ফনেটিক: ami → আমি, kemon acho → কেমন আছো\n• প্রভাত লেআউটও আছে, Shift = যুক্তাক্ষর/বড় হরফ\n• 📋 ক্লিপবোর্ড (লং-প্রেস = পিন), 😊 ইমোজি\n• Shift লং-প্রেস = Caps Lock\n\nBornix v1.0.1 · Original code · Offline only", 15, dark));
        setContentView(sv);
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        if (requestCode == REQ_EXPORT_CLIP) exportClipboard(uri);
        else if (requestCode == REQ_IMPORT_CLIP) importClipboard(uri);
    }

    private void exportClipboard(Uri uri) {
        try {
            JSONObject root = new JSONObject();
            root.put("app", "Bornix");
            root.put("type", "clipboard-backup");
            root.put("version", 1);
            root.put("pinned", Prefs.get(this).getString("pinnedClip", ""));
            JSONArray history = new JSONArray();
            String h = Prefs.get(this).getString("clipHistory", "");
            if (!h.isEmpty()) for (String item : h.split("\u0001")) if (!item.isEmpty()) history.put(item);
            root.put("history", history);
            try (OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                if (out == null) throw new IllegalStateException("no output stream");
                out.write(root.toString(2).getBytes(StandardCharsets.UTF_8));
            }
            Toast.makeText(this, "ব্যাকআপ সেভ হয়েছে ✅ (" + history.length() + "টি লেখা)", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "ব্যাকআপ সেভ হয়নি: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private void importClipboard(Uri uri) {
        try {
            StringBuilder sb = new StringBuilder();
            try (InputStream in = getContentResolver().openInputStream(uri);
                 BufferedReader reader = new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) sb.append(line).append('\n');
            }
            JSONObject root = new JSONObject(sb.toString());
            String pinned = root.optString("pinned", "");
            JSONArray history = root.optJSONArray("history");
            List<String> items = new ArrayList<>();
            if (history != null) {
                for (int i = 0; i < history.length() && items.size() < 50; i++) {
                    String item = history.optString(i, "");
                    if (!item.isEmpty() && !items.contains(item)) items.add(item);
                }
            }
            // Merge with anything already on this install, newest (imported) first.
            String existing = Prefs.get(this).getString("clipHistory", "");
            if (!existing.isEmpty()) {
                for (String item : existing.split("\u0001")) {
                    if (!item.isEmpty() && !items.contains(item) && items.size() < 50) items.add(item);
                }
            }
            StringBuilder joined = new StringBuilder();
            for (String item : items) {
                if (joined.length() > 0) joined.append('\u0001');
                joined.append(item);
            }
            android.content.SharedPreferences.Editor ed = Prefs.get(this).edit();
            ed.putString("clipHistory", joined.toString());
            if (!pinned.isEmpty()) ed.putString("pinnedClip", pinned);
            ed.apply();
            Toast.makeText(this, "ব্যাকআপ ফিরিয়ে আনা হয়েছে ✅ (" + items.size() + "টি লেখা)", Toast.LENGTH_LONG).show();
        } catch (Exception e) {
            Toast.makeText(this, "ব্যাকআপ পড়া যায়নি: " + e.getMessage(), Toast.LENGTH_LONG).show();
        }
    }

    private TextView text(String s, int size, boolean dark) {
        TextView t = new TextView(this); t.setText(s); t.setTextSize(size);
        t.setTextColor(dark ? 0xFFEAE6E1 : 0xFF17191F);
        t.setPadding(0, 8, 0, 8); return t;
    }
    private Button btn(String s) {
        Button b = new Button(this); b.setText(s); b.setAllCaps(false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, 6, 0, 6); b.setLayoutParams(lp); return b;
    }
    private Switch toggle(String label, String keyName, boolean def, boolean dark) {
        Switch s = new Switch(this); s.setText(label); s.setTextSize(16);
        s.setTextColor(dark ? 0xFFEAE6E1 : 0xFF17191F);
        s.setChecked(Prefs.get(this).getBoolean(keyName, def));
        s.setOnCheckedChangeListener((v, checked) -> {
            Prefs.get(this).edit().putBoolean(keyName, checked).apply();
            if (keyName.equals("dark")) recreate();
        });
        return s;
    }
}
