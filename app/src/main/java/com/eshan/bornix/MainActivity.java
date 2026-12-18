package com.eshan.bornix;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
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

public class MainActivity extends Activity {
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
