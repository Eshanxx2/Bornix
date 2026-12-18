package com.eshan.bornix;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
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

/** Bornix settings/home — original dark card UI. */
public class MainActivity extends Activity {
    private static final int REQ_EXPORT_CLIP = 4101;
    private static final int REQ_IMPORT_CLIP = 4102;

    private static final int BG = 0xFF050607;
    private static final int CARD = 0xFF121317;
    private static final int CARD2 = 0xFF1A1C21;
    private static final int TEXT = 0xFFF2EFE9;
    private static final int MUTED = 0xFF9A958C;

    private final int[] accentValues = {0xFFE2B438, 0xFFC23636, 0xFF2A6FDB, 0xFF00A86B, 0xFF9B5DE5};
    private final String[] accentNames = {"হলুদ", "লাল", "নীল", "সবুজ", "বেগুনি"};
    private final Button[] accentButtons = new Button[accentValues.length];

    // Layout cards: id, title, chip, sample, description, color
    private static final String[][] LAYOUT_CARDS = {
        {"en", "English", "EN", "q w e r t", "QWERTY typing", "2A6FDB"},
        {"avro", "Avro", "অভ্র", "ami • আমি", "Phonetic typing", "E2B438"},
        {"probhat", "Probhat", "প্রভাত", "দ ূ ী র ট", "Probhat layout", "9B5DE5"},
        {"jatiyo", "Jatiyo", "জাতীয়", "ঙ ঞ ণ ঁ ং", "National standard", "00A86B"},
        {"bornokrom", "Bangla", "বর্ণক্রম", "অ আ ক খ", "Alphabetical typing", "C23636"},
        {"arabic", "Arabic", "العربية", "ض ص ث ق", "Arabic layout", "1F9E8E"},
    };
    private final LinearLayout[] layoutCardViews = new LinearLayout[LAYOUT_CARDS.length];

    // Theme cards: id, name, bar colors
    private static final String[][] THEME_CARDS = {
        {"colorful", "Bornix Colorful", "F2C230,2A6FDB,D93A2B,F5F1E8,1C1E24"},
        {"dark", "Classic Dark", "23262E,2E323C,EAE6E1,C23636"},
        {"amoled", "AMOLED", "000000,101216,EAE6E1,C23636"},
        {"light", "Classic Light", "FFFFFF,F2EFE9,17191F,C23636"},
    };
    private final LinearLayout[] themeCardViews = new LinearLayout[THEME_CARDS.length];

    private LinearLayout[] pages;
    private boolean blockedShown = false;
    private Button[] navButtons;

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private GradientDrawable rounded(int color, float radiusDp, int strokeColor, int strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) d.setStroke(dp(strokeDp), strokeColor);
        return d;
    }

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        LinearLayout rootCol = new LinearLayout(this);
        rootCol.setOrientation(LinearLayout.VERTICAL);
        rootCol.setBackgroundColor(BG);

        ScrollView sv = new ScrollView(this);
        sv.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(18), dp(18), dp(18));
        sv.addView(col);
        rootCol.addView(sv);

        // Header
        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = text("Bornix বোর্নিক্স", 28, TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        header.addView(title);
        header.addView(text("v1.2.0", 14, MUTED));
        col.addView(header);
        col.addView(text("Privacy-first keyboard · টাইপিং ফোনেই থাকে", 14, MUTED));

        pages = new LinearLayout[]{homePage(), keyboardPage(), morePage()};
        for (LinearLayout p : pages) col.addView(p);

        // Bottom pill navigation: home / keyboard / more
        LinearLayout navWrap = new LinearLayout(this);
        navWrap.setPadding(dp(36), dp(8), dp(36), dp(16));
        LinearLayout nav = new LinearLayout(this);
        nav.setOrientation(LinearLayout.HORIZONTAL);
        nav.setBackground(rounded(CARD2, 32, Prefs.accent(this), 1));
        nav.setPadding(dp(6), dp(6), dp(6), dp(6));
        nav.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        String[] navLabels = {"⌂", "⌨", "•••"};
        navButtons = new Button[3];
        for (int i = 0; i < 3; i++) {
            final int idx = i;
            Button nb = new Button(this);
            nb.setText(navLabels[i]);
            nb.setTextSize(20);
            nb.setAllCaps(false);
            nb.setLayoutParams(new LinearLayout.LayoutParams(0, dp(52), 1f));
            nb.setOnClickListener(v -> showPage(idx));
            navButtons[i] = nb;
            nav.addView(nb);
        }
        navWrap.addView(nav);
        rootCol.addView(navWrap);

        setContentView(rootCol);
        // Remote switch: if the owner disabled the app, show the blocked
        // screen instead of the normal UI (cached state applies instantly,
        // fresh check runs in the background).
        if (!RemoteSwitch.isEnabledCached(this)) {
            showBlocked(RemoteSwitch.messageCached(this));
        }
        RemoteSwitch.check(this, false, (enabled, message) -> {
            if (!enabled) showBlocked(message);
            else if (blockedShown) recreate();
        });
        showPage(0);
        refreshLayoutCards();
        refreshThemeCards();
        refreshAccentPicker();
    }

    /** Full-screen blocked screen when the remote switch is off. */
    private void showBlocked(String message) {
        blockedShown = true;
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setGravity(Gravity.CENTER);
        col.setBackgroundColor(BG);
        col.setPadding(dp(28), dp(28), dp(28), dp(28));
        TextView title = text("⛔ Bornix বন্ধ করা হয়েছে", 24, TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setGravity(Gravity.CENTER);
        col.addView(title);
        TextView body = text(message == null || message.isEmpty()
                ? "এই অ্যাপটি মালিক বন্ধ করে দিয়েছেন।" : message, 16, MUTED);
        body.setGravity(Gravity.CENTER);
        col.addView(body);
        Button retry = pillButton("আবার চেক করো");
        retry.setOnClickListener(v -> {
            retry.setText("চেক হচ্ছে…");
            RemoteSwitch.check(this, true, (enabled, msg) -> {
                if (enabled) recreate();
                else showBlocked(msg);
            });
        });
        col.addView(retry);
        setContentView(col);
    }

    private void showPage(int idx) {
        for (int i = 0; i < pages.length; i++)
            pages[i].setVisibility(i == idx ? View.VISIBLE : View.GONE);
        for (int i = 0; i < navButtons.length; i++) {
            boolean active = i == idx;
            navButtons[i].setBackground(active
                    ? rounded(Prefs.accent(this), 26, 0, 0)
                    : rounded(0x00000000, 26, 0, 0));
            navButtons[i].setTextColor(active
                    ? (Prefs.accent(this) == 0xFFE2B438 ? 0xFF17191F : Color.WHITE)
                    : MUTED);
        }
    }

    // ---------- Home: enable steps + layout cards + test box ----------
    private LinearLayout homePage() {
        LinearLayout page = pageCol();
        Button enable = pillButton("1. কিবোর্ড চালু করো (Enable)");
        enable.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        page.addView(enable);
        Button choose = pillButton("2. Bornix বেছে নাও (Choose keyboard)");
        choose.setOnClickListener(v -> {
            InputMethodManager imm = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (imm != null) imm.showInputMethodPicker();
        });
        page.addView(choose);

        page.addView(sectionLabel("ACTIVE LAYOUTS ●"));
        for (int rowStart = 0; rowStart < LAYOUT_CARDS.length; rowStart += 2) {
            LinearLayout rowL = new LinearLayout(this);
            rowL.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = rowStart; i < Math.min(rowStart + 2, LAYOUT_CARDS.length); i++) {
                LinearLayout card = layoutCard(i);
                layoutCardViews[i] = card;
                rowL.addView(card);
            }
            page.addView(rowL);
        }

        page.addView(sectionLabel("পরীক্ষা করো (Try typing)"));
        EditText test = new EditText(this);
        test.setHint("এখানে লেখো… ami → আমি");
        test.setTextSize(18);
        test.setTextColor(TEXT);
        test.setHintTextColor(MUTED);
        test.setMinLines(2);
        test.setGravity(Gravity.TOP);
        test.setPadding(dp(16), dp(14), dp(16), dp(14));
        test.setBackground(rounded(CARD, 24, 0xFF262A33, 1));
        LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(-1, -2);
        tlp.setMargins(0, dp(6), 0, dp(6));
        test.setLayoutParams(tlp);
        page.addView(test);
        return page;
    }

    private LinearLayout layoutCard(int idx) {
        String[] c = LAYOUT_CARDS[idx];
        int color = 0xFF000000 | Integer.parseInt(c[5], 16);
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMargins(dp(5), dp(5), dp(5), dp(5));
        card.setLayoutParams(lp);

        LinearLayout top = new LinearLayout(this);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView name = text(c[1], 19, TEXT);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        name.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        top.addView(name);
        TextView dot = text("●", 14, color);
        top.addView(dot);
        card.addView(top);

        TextView chip = text(c[2], 14, color);
        chip.setPadding(dp(10), dp(2), dp(10), dp(2));
        chip.setBackground(rounded(CARD2, 10, color, 1));
        LinearLayout.LayoutParams chipLp = new LinearLayout.LayoutParams(-2, -2);
        chipLp.setMargins(0, dp(8), 0, dp(8));
        chip.setLayoutParams(chipLp);
        card.addView(chip);

        TextView sample = text(c[3], 20, TEXT);
        sample.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(sample);
        card.addView(text(c[4], 13, MUTED));

        card.setOnClickListener(v -> {
            Prefs.get(this).edit().putString("layout", c[0]).apply();
            refreshLayoutCards();
            Toast.makeText(this, "লেআউট বেছে নেওয়া হয়েছে: " + c[1] + " (" + c[2] + ")",
                    Toast.LENGTH_SHORT).show();
        });
        return card;
    }

    private void refreshLayoutCards() {
        String active = Prefs.layout(this);
        for (int i = 0; i < LAYOUT_CARDS.length; i++) {
            if (layoutCardViews[i] == null) continue;
            int color = 0xFF000000 | Integer.parseInt(LAYOUT_CARDS[i][5], 16);
            boolean sel = LAYOUT_CARDS[i][0].equals(active);
            layoutCardViews[i].setBackground(rounded(sel ? CARD2 : CARD, 22, color, sel ? 2 : 1));
        }
    }

    // ---------- Keyboard page: themes + accent + height ----------
    private LinearLayout keyboardPage() {
        LinearLayout page = pageCol();
        page.addView(sectionLabel("THEMES ●"));
        for (int rowStart = 0; rowStart < THEME_CARDS.length; rowStart += 2) {
            LinearLayout rowL = new LinearLayout(this);
            rowL.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = rowStart; i < Math.min(rowStart + 2, THEME_CARDS.length); i++) {
                LinearLayout card = themeCard(i);
                themeCardViews[i] = card;
                rowL.addView(card);
            }
            page.addView(rowL);
        }

        LinearLayout accentCard = sectionCard("অ্যাকসেন্ট রং", "কিবোর্ডে দেখা যাবে");
        for (int rowStart = 0; rowStart < accentValues.length; rowStart += 3) {
            LinearLayout colors = new LinearLayout(this);
            colors.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = rowStart; i < Math.min(rowStart + 3, accentValues.length); i++) {
                final int idx = i;
                Button cb = new Button(this);
                cb.setAllCaps(false);
                cb.setTextSize(16);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
                lp.setMargins(dp(4), dp(4), dp(4), dp(4));
                cb.setLayoutParams(lp);
                cb.setOnClickListener(v -> {
                    Prefs.get(this).edit().putInt("accent", accentValues[idx]).apply();
                    refreshAccentPicker();
                    Toast.makeText(this, "Accent রং বদলে গেছে: " + accentNames[idx]
                            + " — কিবোর্ড খুললেই দেখা যাবে", Toast.LENGTH_SHORT).show();
                });
                accentButtons[i] = cb;
                colors.addView(cb);
            }
            accentCard.addView(colors);
        }
        page.addView(accentCard);

        LinearLayout heightCard = sectionCard("কিবোর্ডের উচ্চতা", "স্লাইডার টেনে ঠিক করো");
        SeekBar seek = new SeekBar(this);
        seek.setMax(60);
        seek.setProgress(Math.round((Prefs.heightScale(this) - 0.8f) * 100));
        seek.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onProgressChanged(SeekBar s, int p, boolean fromUser) {
                Prefs.get(MainActivity.this).edit().putFloat("height", 0.8f + p / 100f).apply();
            }
            public void onStartTrackingTouch(SeekBar s) {}
            public void onStopTrackingTouch(SeekBar s) {}
        });
        heightCard.addView(seek);
        page.addView(heightCard);
        return page;
    }

    private LinearLayout themeCard(int idx) {
        String[] t = THEME_CARDS[idx];
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(14), dp(14), dp(14), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
        lp.setMargins(dp(5), dp(5), dp(5), dp(5));
        card.setLayoutParams(lp);

        LinearLayout bars = new LinearLayout(this);
        bars.setOrientation(LinearLayout.HORIZONTAL);
        bars.setGravity(Gravity.CENTER);
        for (String hex : t[2].split(",")) {
            View bar = new View(this);
            int c = 0xFF000000 | Integer.parseInt(hex, 16);
            bar.setBackground(rounded(c, 6, 0xFF33373F, 1));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(dp(12), dp(38));
            blp.setMargins(dp(3), dp(4), dp(3), dp(8));
            bar.setLayoutParams(blp);
            bars.addView(bar);
        }
        card.addView(bars);
        TextView name = text(t[1], 15, TEXT);
        name.setGravity(Gravity.CENTER);
        card.addView(name);

        card.setOnClickListener(v -> {
            Prefs.get(this).edit().putString("theme", t[0]).apply();
            refreshThemeCards();
            Toast.makeText(this, "থিম বদলে গেছে: " + t[1], Toast.LENGTH_SHORT).show();
        });
        return card;
    }

    private void refreshThemeCards() {
        String active = Prefs.theme(this);
        for (int i = 0; i < THEME_CARDS.length; i++) {
            if (themeCardViews[i] == null) continue;
            boolean sel = THEME_CARDS[i][0].equals(active);
            themeCardViews[i].setBackground(rounded(sel ? CARD2 : CARD, 20,
                    sel ? Prefs.accent(this) : 0xFF262A33, sel ? 2 : 1));
        }
    }

    private void refreshAccentPicker() {
        int selected = Prefs.accent(this);
        for (int i = 0; i < accentValues.length; i++) {
            Button cb = accentButtons[i];
            if (cb == null) continue;
            boolean isSelected = accentValues[i] == selected;
            cb.setBackground(rounded(accentValues[i], 14, 0xFFFFFFFF, isSelected ? 3 : 0));
            cb.setTextColor(accentValues[i] == 0xFFE2B438 ? 0xFF17191F : Color.WHITE);
            cb.setText((isSelected ? "✓ " : "") + accentNames[i]);
        }
    }

    // ---------- More page: sectioned settings ----------
    private LinearLayout morePage() {
        LinearLayout page = pageCol();

        LinearLayout typing = sectionCard("✎  TYPING & INPUT", "টাইপিং সেটিংস");
        typing.addView(toggle("অটো-ক্যাপ (Auto-cap)", "autoCap", false));
        typing.addView(toggle("কী পপআপ প্রিভিউ", "popup", true));
        page.addView(typing);

        LinearLayout haptics = sectionCard("♪  HAPTICS & SOUND", "ভাইব্রেশন ও শব্দ");
        haptics.addView(toggle("হ্যাপটিক ভাইব্রেশন", "haptics", true));
        haptics.addView(toggle("কী শব্দ (Key sound)", "keySound", false));
        page.addView(haptics);

        LinearLayout layoutKeys = sectionCard("⌨  LAYOUT & KEYS", "লেআউট ও কী");
        layoutKeys.addView(toggle("নম্বর সারি (Number row)", "numberRow", false));
        layoutKeys.addView(text("🌐 বাটন বা স্পেসবার লং-প্রেস = লেআউট বদলাও\nEnglish → অভ্র → প্রভাত → জাতীয় → বর্ণক্রম → العربية", 14, MUTED));
        page.addView(layoutKeys);

        LinearLayout tools = sectionCard("🎤  VOICE & TOOLS", "ভয়েস ও ক্লিপবোর্ড");
        tools.addView(text("কিবোর্ডের 🎤 বাটনে ভয়েস ইনপুট, 📋 বাটনে ক্লিপবোর্ড (লং-প্রেস = পিন)।", 14, MUTED));
        Button exportBtn = pillButton("ক্লিপবোর্ড ব্যাকআপ সেভ করো (Export)");
        exportBtn.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_CREATE_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("application/json");
            i.putExtra(Intent.EXTRA_TITLE, "bornix-clipboard-backup.json");
            startActivityForResult(i, REQ_EXPORT_CLIP);
        });
        tools.addView(exportBtn);
        Button importBtn = pillButton("ব্যাকআপ থেকে ফিরিয়ে আনো (Import)");
        importBtn.setOnClickListener(v -> {
            Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            i.addCategory(Intent.CATEGORY_OPENABLE);
            i.setType("*/*");
            startActivityForResult(i, REQ_IMPORT_CLIP);
        });
        tools.addView(importBtn);
        page.addView(tools);

        LinearLayout langs = sectionCard("🌐  LANGUAGES", "লেআউট বেছে নাও হোম পেজ থেকে");
        Button langBtn = pillButton("ইনপুট মেথড সেটিংস খোলো");
        langBtn.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_INPUT_METHOD_SETTINGS)));
        langs.addView(langBtn);
        page.addView(langs);

        LinearLayout about = sectionCard("About Bornix", "v1.2.0");
        about.addView(text("Bornix বোর্নিক্স — original, privacy-first Bangla + English + Arabic keyboard.\n"
                + "ইন্টারনেট শুধু remote switch চেক করতে ব্যবহৃত হয় — টাইপিং কখনো ফোনের বাইরে যায় না।\n\n"
                + "ব্যবহার:\n• অভ্র ফনেটিক: ami → আমি, kemon acho → কেমন আছো\n"
                + "• প্রভাত / জাতীয়: Shift = যুক্তাক্ষর/বড় হরফ\n"
                + "• বর্ণক্রম: অ আ ই… সাজানো বাংলা\n"
                + "• 📋 ক্লিপবোর্ড (লং-প্রেস = পিন), 😊 ইমোজি\n"
                + "• Shift লং-প্রেস = Caps Lock\n\n"
                + "Bornix v1.2.0 · Original code", 14, MUTED));
        page.addView(about);
        return page;
    }

    // ---------- shared UI helpers ----------
    private LinearLayout pageCol() {
        LinearLayout p = new LinearLayout(this);
        p.setOrientation(LinearLayout.VERTICAL);
        return p;
    }

    private TextView text(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(0, dp(4), 0, dp(4));
        return t;
    }

    private TextView sectionLabel(String s) {
        TextView t = text(s, 14, MUTED);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setPadding(dp(4), dp(16), 0, dp(6));
        return t;
    }

    private LinearLayout sectionCard(String title, String subtitle) {
        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(18), dp(14), dp(18), dp(14));
        card.setBackground(rounded(CARD, 24, 0xFF262A33, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(6), 0, dp(6));
        card.setLayoutParams(lp);
        TextView t = text(title, 17, TEXT);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(t);
        card.addView(text(subtitle, 13, MUTED));
        return card;
    }

    private Button pillButton(String s) {
        Button b = new Button(this);
        b.setText(s);
        b.setAllCaps(false);
        b.setTextSize(16);
        b.setTextColor(TEXT);
        b.setBackground(rounded(CARD2, 28, 0xFF262A33, 1));
        b.setPadding(dp(16), dp(12), dp(16), dp(12));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(0, dp(6), 0, dp(6));
        b.setLayoutParams(lp);
        return b;
    }

    private Switch toggle(String label, String keyName, boolean def) {
        Switch s = new Switch(this);
        s.setText(label);
        s.setTextSize(16);
        s.setTextColor(TEXT);
        s.setPadding(0, dp(8), 0, dp(8));
        s.setChecked(Prefs.get(this).getBoolean(keyName, def));
        s.setOnCheckedChangeListener((v, checked) ->
                Prefs.get(this).edit().putBoolean(keyName, checked).apply());
        return s;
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

}
