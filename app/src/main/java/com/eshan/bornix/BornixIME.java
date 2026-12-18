package com.eshan.bornix;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.media.AudioManager;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.RecognizerIntent;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.text.style.RelativeSizeSpan;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Bornix input method — original implementation. */
public class BornixIME extends InputMethodService {
    enum Mode { EN, PHONETIC, PROBHAT, JATIYO, BORNOKROM, ARABIC, SYMBOLS, EMOJI, CLIP }
    private Mode mode = Mode.PHONETIC;
    private Mode lastTextMode = Mode.PHONETIC;
    private boolean shift = false, caps = false;
    private boolean pendingCap = false;
    private int colorIndex = 0;
    private final StringBuilder composing = new StringBuilder();
    private LinearLayout root;
    private PopupWindow popupWin;

    // Layout cycle order + display names (spacebar / toolbar).
    private static final String[] LAYOUTS = {"en", "avro", "probhat", "jatiyo", "bornokrom", "arabic"};
    private static final String[] LAYOUT_NAMES = {"English", "অভ্র", "প্রভাত", "জাতীয়", "বর্ণক্রম", "العربية"};

    private String theme() { return Prefs.theme(this); }
    private boolean colorful() { return "colorful".equals(theme()); }
    private int bg() {
        switch (theme()) {
            case "light": return 0xFFF2EFE9;
            case "amoled": return 0xFF000000;
            case "dark": return 0xFF0B0C0F;
            default: return 0xFF050607; // colorful on near-black
        }
    }
    private int keyBg() {
        switch (theme()) {
            case "light": return 0xFFFFFFFF;
            case "amoled": return 0xFF0E0F12;
            default: return 0xFF23262E;
        }
    }
    private int fnBg() {
        switch (theme()) {
            case "light": return 0xFFE3DED2;
            case "amoled": return 0xFF000000;
            default: return 0xFF171A21;
        }
    }
    private int fg() { return "light".equals(theme()) ? 0xFF17191F : 0xFFEAE6E1; }
    private int keyStroke() { return "amoled".equals(theme()) ? 0xFF262A33 : 0; }

    // Bornix colorful palette (own arrangement): yellow, blue, black, white, red.
    private static final int[] PALETTE = {0xFFF2C230, 0xFF2A6FDB, 0xFF1C1E24, 0xFFF5F1E8, 0xFFD93A2B};
    private int paletteText(int c) {
        return (c == 0xFFF2C230 || c == 0xFFF5F1E8) ? 0xFF17191F : 0xFFFFFFFF;
    }

    private Context ctx() { return new ContextThemeWrapper(this, android.R.style.Theme_Material_NoActionBar); }

    @Override public boolean onEvaluateInputViewShown() { return true; }
    @Override public boolean onEvaluateFullscreenMode() { return false; }

    @Override public View onCreateInputView() {
        root = new LinearLayout(ctx());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.setVisibility(View.VISIBLE);
        mode = layoutMode(Prefs.layout(this));
        lastTextMode = mode;
        rebuild();
        return root;
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        // Open in the layout chosen on the home-screen cards.
        mode = layoutMode(Prefs.layout(this));
        lastTextMode = mode;
        if (Prefs.autoCap(this) && mode == Mode.EN) shift = true;
        if (root == null) setInputView(onCreateInputView());
        else rebuild();
        if (root != null) root.setVisibility(View.VISIBLE);
        // Remote switch check (background, throttled, never blocks typing).
        RemoteSwitch.check(this, false, (enabled, message) -> {
            if (root != null) rebuild();
        });
    }
    @Override public void onFinishInputView(boolean finishingInput) { commitComposing(); super.onFinishInputView(finishingInput); }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private Mode layoutMode(String layout) {
        switch (layout == null ? "" : layout) {
            case "en": return Mode.EN;
            case "probhat": return Mode.PROBHAT;
            case "jatiyo": return Mode.JATIYO;
            case "bornokrom": return Mode.BORNOKROM;
            case "arabic": return Mode.ARABIC;
            default: return Mode.PHONETIC; // avro
        }
    }
    private String modeLayout(Mode m) {
        switch (m) {
            case EN: return "en";
            case PROBHAT: return "probhat";
            case JATIYO: return "jatiyo";
            case BORNOKROM: return "bornokrom";
            case ARABIC: return "arabic";
            default: return "avro";
        }
    }
    private String layoutName() {
        String l = modeLayout(mode == Mode.SYMBOLS || mode == Mode.EMOJI || mode == Mode.CLIP ? lastTextMode : mode);
        for (int i = 0; i < LAYOUTS.length; i++) if (LAYOUTS[i].equals(l)) return LAYOUT_NAMES[i];
        return "অভ্র";
    }
    private void setLayout(String layout) {
        commitComposing();
        Prefs.get(this).edit().putString("layout", layout).apply();
        mode = layoutMode(layout);
        lastTextMode = mode;
        rebuild();
    }
    private void cycleLayout() {
        String cur = modeLayout(lastTextMode);
        int idx = 0;
        for (int i = 0; i < LAYOUTS.length; i++) if (LAYOUTS[i].equals(cur)) idx = i;
        setLayout(LAYOUTS[(idx + 1) % LAYOUTS.length]);
    }

    private void rebuild() {
        if (root == null) return;
        try {
            if (!RemoteSwitch.isEnabledCached(this)) buildDisabledView();
            else rebuildInner();
        } catch (Throwable t) {
            try { buildFallback(); } catch (Throwable ignored) {}
        }
    }

    /** Shown instead of keys when the owner turned the remote switch off. */
    private void buildDisabledView() {
        root.removeAllViews();
        root.setBackgroundColor(0xFF111318);
        root.setPadding(dp(20), dp(24), dp(20), dp(24));
        TextView t = new TextView(ctx());
        String msg = RemoteSwitch.messageCached(this);
        t.setText("⛔ Bornix বন্ধ করা হয়েছে\n"
                + (msg.isEmpty() ? "এই কিবোর্ডটি মালিক বন্ধ করে দিয়েছেন।" : msg));
        t.setTextColor(0xFFEAE6E1);
        t.setTextSize(17);
        t.setGravity(Gravity.CENTER);
        root.addView(t);
        Button retry = new Button(ctx());
        retry.setText("আবার চেক করো");
        retry.setAllCaps(false);
        retry.setTextColor(0xFFEAE6E1);
        retry.setBackgroundColor(0xFF23262E);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(52));
        lp.setMargins(0, dp(16), 0, 0);
        retry.setLayoutParams(lp);
        retry.setOnClickListener(v -> RemoteSwitch.check(this, true,
                (enabled, message) -> rebuild()));
        root.addView(retry);
    }

    private void buildFallback() {
        root.removeAllViews();
        root.setBackgroundColor(0xFF111318);
        root.setPadding(dp(4), dp(4), dp(4), dp(6));
        String[] rows = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};
        for (String rowText : rows) {
            LinearLayout r = new LinearLayout(ctx());
            r.setOrientation(LinearLayout.HORIZONTAL);
            r.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(52)));
            for (char ch : rowText.toCharArray()) {
                final String out = String.valueOf(ch);
                Button b = new Button(ctx());
                b.setText(out); b.setAllCaps(false); b.setTextSize(17);
                b.setTextColor(0xFFEAE6E1); b.setBackgroundColor(0xFF23262E);
                b.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1f));
                b.setOnClickListener(v -> commit(out));
                r.addView(b);
            }
            root.addView(r);
        }
        LinearLayout bottom = new LinearLayout(ctx());
        bottom.setOrientation(LinearLayout.HORIZONTAL);
        bottom.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(52)));
        Button space = new Button(ctx());
        space.setText("Bornix"); space.setAllCaps(false);
        space.setTextColor(0xFFEAE6E1); space.setBackgroundColor(0xFF23262E);
        space.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 4f));
        space.setOnClickListener(v -> commit(" "));
        bottom.addView(space);
        Button del = new Button(ctx());
        del.setText("⌫"); del.setTextColor(0xFFEAE6E1); del.setBackgroundColor(0xFF191C22);
        del.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1.5f));
        del.setOnClickListener(v -> backspace());
        bottom.addView(del);
        root.addView(bottom);
    }

    private void rebuildInner() {
        root.removeAllViews();
        root.setBackgroundColor(bg());
        root.setPadding(dp(5), dp(5), dp(5), dp(7));
        colorIndex = 0;
        root.addView(toolbar());
        if (composing.length() > 0) {
            TextView t = new TextView(ctx());
            t.setText(Phonetic.convert(composing.toString()) + "  ·  " + composing);
            t.setTextColor(Prefs.accent(this)); t.setTextSize(16); t.setPadding(dp(10), dp(2), dp(10), dp(2));
            root.addView(t);
        }
        boolean textMode = mode != Mode.SYMBOLS && mode != Mode.EMOJI && mode != Mode.CLIP;
        if (textMode && Prefs.numberRow(this)) addNumberRow();
        switch (mode) {
            case EN: case PHONETIC: addRows(new String[]{"qwertyuiop","asdfghjkl","zxcvbnm"}); break;
            case PROBHAT: addPairs(probhatRows(), true); break;
            case JATIYO: addPairs(jatiyoRows(), true); break;
            case BORNOKROM: addBornokrom(); break;
            case ARABIC: addArabic(); break;
            case SYMBOLS: addRows(new String[]{"1234567890","@#৳%&-+()","*/\"':;!?"}); addRows(new String[]{"~`|•√π÷×§","£¥€°^_={}","[]<>\\©®™"}); break;
            case EMOJI: addEmoji(); break;
            case CLIP: addClipboard(); break;
        }
        root.addView(bottomRow());
    }

    private LinearLayout row() { return row(54); }
    private LinearLayout row(int heightDp) {
        LinearLayout r = new LinearLayout(ctx()); r.setOrientation(LinearLayout.HORIZONTAL);
        r.setLayoutParams(new LinearLayout.LayoutParams(-1,
                Math.round(dp(heightDp) * Prefs.heightScale(this))));
        return r;
    }

    private GradientDrawable keyDrawable(int color) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(14));
        if (keyStroke() != 0) d.setStroke(dp(1), keyStroke());
        return d;
    }

    private Button key(String label, float weight, boolean fn, View.OnClickListener click) {
        return key(label, null, weight, fn, click);
    }

    private Button key(String label, String hint, float weight, boolean fn, View.OnClickListener click) {
        Button b = new Button(ctx());
        b.setAllCaps(false);
        b.setTextSize(label.length() > 2 ? 13 : 18);
        int face, text;
        if (colorful() && !fn) {
            face = PALETTE[colorIndex++ % PALETTE.length];
            text = paletteText(face);
        } else if (colorful() && fn) {
            face = 0xFF1C1E24; text = 0xFFF5F1E8;
        } else {
            face = fn ? fnBg() : keyBg();
            text = fn ? Prefs.accent(this) : fg();
        }
        b.setBackground(keyDrawable(face));
        b.setTextColor(text);
        if (hint != null && !hint.isEmpty()) {
            SpannableString ss = new SpannableString(label + " " + hint);
            int start = label.length() + 1;
            ss.setSpan(new RelativeSizeSpan(0.55f), start, ss.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            ss.setSpan(new ForegroundColorSpan((text & 0x00FFFFFF) | 0x99000000),
                    start, ss.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            b.setText(ss);
        } else {
            b.setText(label);
        }
        b.setTypeface(Typeface.DEFAULT);
        b.setPadding(0, 0, 0, 0); b.setMinWidth(0); b.setMinimumWidth(0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, weight);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3)); b.setLayoutParams(lp);
        b.setOnClickListener(v -> { haptic(); keySound(); showPopup(b, label); click.onClick(v); });
        return b;
    }

    /** Function key with an explicit face color (colorful theme bottom row etc.). */
    private Button keyColored(String label, float weight, int face, int text, View.OnClickListener click) {
        Button b = key(label, weight, true, click);
        if (colorful()) { b.setBackground(keyDrawable(face)); b.setTextColor(text); }
        return b;
    }

    private void showPopup(View anchor, String label) {
        if (!Prefs.popup(this) || label.length() != 1) return;
        try {
            if (popupWin != null) popupWin.dismiss();
            TextView t = new TextView(ctx()); t.setText(label); t.setTextSize(26); t.setTextColor(fg());
            t.setGravity(Gravity.CENTER); t.setPadding(dp(14), dp(6), dp(14), dp(6));
            GradientDrawable d = new GradientDrawable(); d.setColor(keyBg()); d.setCornerRadius(dp(12));
            d.setStroke(dp(1), Prefs.accent(this)); t.setBackground(d);
            popupWin = new PopupWindow(t, -2, -2);
            popupWin.showAsDropDown(anchor, 0, -dp(100));
            anchor.postDelayed(() -> { if (popupWin != null) popupWin.dismiss(); }, 350);
        } catch (Exception ignored) {}
    }

    private void haptic() {
        if (!Prefs.haptics(this)) return;
        Vibrator v = (Vibrator) getSystemService(Context.VIBRATOR_SERVICE);
        if (v == null) return;
        if (android.os.Build.VERSION.SDK_INT >= 26) v.vibrate(VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE));
        else v.vibrate(12);
    }

    private void keySound() {
        if (!Prefs.keySound(this)) return;
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am != null) am.playSoundEffect(AudioManager.FX_KEYPRESS_STANDARD, 0.4f);
        } catch (Exception ignored) {}
    }

    private LinearLayout toolbar() {
        LinearLayout r = row(46);
        r.addView(key("🌐", 1f, true, v -> cycleLayout()));
        // Current-layout pill in accent color.
        Button pill = key(layoutName(), 1.8f, true, v -> cycleLayout());
        GradientDrawable pd = new GradientDrawable();
        pd.setColor(Prefs.accent(this)); pd.setCornerRadius(dp(23));
        pill.setBackground(pd);
        pill.setTextColor(Prefs.accent(this) == 0xFFE2B438 ? 0xFF17191F : 0xFFFFFFFF);
        r.addView(pill);
        r.addView(key("📋", 1f, true, v -> { commitComposing(); mode = Mode.CLIP; rebuild(); }));
        r.addView(key("😊", 1f, true, v -> { commitComposing(); mode = Mode.EMOJI; rebuild(); }));
        r.addView(key("🎤", 1f, true, v -> voiceInput()));
        r.addView(key("⚙", 1f, true, v -> {
            Intent i = new Intent(this, MainActivity.class); i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i);
        }));
        return r;
    }

    private void voiceInput() {
        try {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault());
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "ভয়েস ইনপুট এই ফোনে পাওয়া যাচ্ছে না", Toast.LENGTH_SHORT).show();
        }
    }

    private void addNumberRow() {
        LinearLayout r = row(44);
        String digits = (mode == Mode.EN || mode == Mode.ARABIC) ? "1234567890" : "১২৩৪৫৬৭৮৯০";
        for (char ch : digits.toCharArray()) {
            final String out = String.valueOf(ch);
            r.addView(key(out, 1f, false, v -> typeText(out)));
        }
        root.addView(r);
    }

    private static final String[] QWERTY_HINTS = {"1234567890", "@#$%&-+()", null};

    private void addRows(String[] rows) {
        boolean letters = mode == Mode.EN || mode == Mode.PHONETIC;
        for (int ri = 0; ri < rows.length; ri++) {
            LinearLayout r = row();
            if (ri == 2 && letters) {
                Button sh = keyColored(caps ? "⇪" : "⇧", 1.5f, 0xFFF2C230, 0xFF17191F,
                        v -> { shift = !shift; rebuild(); });
                sh.setOnLongClickListener(v -> { caps = !caps; shift = caps; rebuild(); return true; });
                r.addView(sh);
            }
            for (int ci = 0; ci < rows[ri].length(); ci++) {
                char ch = rows[ri].charAt(ci);
                String label = String.valueOf(ch);
                if (letters && (shift || caps)) label = label.toUpperCase();
                final String out = label;
                String hint = null;
                if (letters && ri < 2 && ci < QWERTY_HINTS[ri].length())
                    hint = String.valueOf(QWERTY_HINTS[ri].charAt(ci));
                r.addView(key(label, hint, 1f, false, v -> typeText(out)));
            }
            if (ri == 2) r.addView(backspaceKey(1.5f));
            root.addView(r);
        }
    }

    private String[][] probhatRows() {
        return new String[][]{
            {"দ|ধ","ূ|ঊ","ী|ঈ","র|ড়","ট|ঠ","এ|ঐ","ু|উ","ি|ই","ও|ঔ","প|ফ"},
            {"া|অ","স|ষ","ড|ঢ","ত|থ","গ|ঘ","হ|ঃ","জ|ঝ","ক|খ","ল|ং"},
            {"য়|য","শ|ঢ়","চ|ছ","আ|ঋ","ব|ভ","ন|ণ","ম|ঙ","ৃ|","।|ঁ"}
        };
    }

    /** Jatiyo (national) layout — best-effort standard arrangement, Shift = variant. */
    private String[][] jatiyoRows() {
        return new String[][]{
            {"ঙ|ং","ঞ|ঁ","ণ|ন","ঁ|ং","ং|ঃ","ঃ|ঃ","ঋ|ৃ","এ|ঐ","ও|ঔ","প|ফ"},
            {"অ|আ","া|আ","ি|ঈ","ী|ঈ","ু|ঊ","ূ|ঊ","ে|ৈ","ো|ৌ","্|্"},
            {"ক|খ","গ|ঘ","চ|ছ","জ|ঝ","ট|ঠ","ড|ঢ","ত|থ","দ|ধ","ব|ভ"}
        };
    }

    /** Fixed Bangla layouts with "normal|shift" pairs + an extra signs row. */
    private void addPairs(String[][] rows, boolean extraRow) {
        for (int ri = 0; ri < rows.length; ri++) {
            LinearLayout r = row();
            if (ri == 2) {
                Button sh = keyColored(caps ? "⇪" : "⇧", 1.3f, 0xFFF2C230, 0xFF17191F,
                        v -> { shift = !shift; rebuild(); });
                sh.setOnLongClickListener(v -> { caps = !caps; shift = caps; rebuild(); return true; });
                r.addView(sh);
            }
            for (String pair : rows[ri]) {
                String[] p = pair.split("\\|", -1);
                String label = (shift || caps) && p.length > 1 && !p[1].isEmpty() ? p[1] : p[0];
                String hint = p.length > 1 && !p[1].isEmpty() && !(shift || caps) ? p[1] : null;
                r.addView(key(label, hint, 1f, false, v -> typeText(label)));
            }
            if (ri == 2) r.addView(backspaceKey(1.3f));
            root.addView(r);
        }
        if (extraRow) {
            LinearLayout extra = row(48);
            String[] signs = mode == Mode.JATIYO
                    ? new String[]{"ন","ম","য","র","ল","শ","স","হ","ড়","ঢ়"}
                    : new String[]{"্","ং","ঃ","ঁ","ৎ","ড়","ঢ়","য়","৳","।"};
            for (String s : signs) extra.addView(key(s, 1f, false, v -> typeText(s)));
            root.addView(extra);
        }
    }

    /** Bangla alphabetical (বর্ণক্রম): signs, vowels, then consonants in order. */
    private void addBornokrom() {
        String[][] rows = {
            {"া","ি","ী","ু","ূ","ৃ","ে","ৈ","ো","ৌ","্"},
            {"অ","আ","ই","ঈ","উ","ঊ","ঋ","এ","ঐ","ও","ঔ"},
            {"ক","খ","গ","ঘ","ঙ","চ","ছ","জ","ঝ","ঞ"},
            {"ট","ঠ","ড","ঢ","ণ","ত","থ","দ","ধ","ন"},
            {"প","ফ","ব","ভ","ম","য","র","ল","শ","ষ"},
            {"স","হ","ড়","ঢ়","য়","ৎ","ং","ঃ","ঁ","।"}
        };
        for (int ri = 0; ri < rows.length; ri++) {
            LinearLayout r = row(46);
            for (String s : rows[ri]) r.addView(key(s, 1f, false, v -> typeText(s)));
            if (ri == rows.length - 1) r.addView(backspaceKey(1.2f));
            root.addView(r);
        }
    }

    /** Standard Arabic rows + diacritics row. */
    private void addArabic() {
        String[][] rows = {
            {"ض","ص","ث","ق","ف","غ","ع","ه","خ","ح"},
            {"ش","س","ي","ب","ل","ا","ت","ن","م","ك"},
            {"ئ","ء","ؤ","ر","لا","ى","ة","و","ز","ظ"},
            {"ّ","َ","ُ","ِ","ْ","ً","ٌ","ٍ","ـ","،"}
        };
        for (int ri = 0; ri < rows.length; ri++) {
            LinearLayout r = row(50);
            for (String s : rows[ri]) r.addView(key(s, 1f, false, v -> typeText(s)));
            if (ri == 2) r.addView(backspaceKey(1.2f));
            root.addView(r);
        }
    }

    private final java.util.Map<Integer, android.graphics.Bitmap> emojiCache = new java.util.HashMap<>();

    private android.graphics.Bitmap emojiBitmap(int index) {
        android.graphics.Bitmap cached = emojiCache.get(index);
        if (cached != null) return cached;
        try (java.io.InputStream in = getAssets().open(String.format(java.util.Locale.US, "emoji/e%03d.png", index))) {
            android.graphics.Bitmap bmp = android.graphics.BitmapFactory.decodeStream(in);
            if (bmp != null) emojiCache.put(index, bmp);
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }

    private void addEmoji() {
        // 184 emojis, 8 per row, glossy Noto Color Emoji artwork (OFL)
        // bundled as PNG assets; tapping still commits the Unicode emoji text.
        String[] emojis = {
            "😀","😁","😂","🤣","😊","😍","🥰","😘","😎","🤩","🥳","😴","🤔","🙄","😏","😌",
            "😔","😷","🥵","🥶","😱","😢","😭","😡","🤬","💀","👻","🤖","🎃","❤️","🧡","💛",
            "💚","💙","💜","🖤","🤍","💔","💕","💖","💘","✨","⭐","🌟","🔥","⚡","💥","🌈",
            "☀️","🌙","⛅","🌧️","❄️","👍","👎","👌","✌️","🤞","🤟","👊","👏","🙌","🙏","💪",
            "👀","👄","💋","🐶","🐱","🐰","🦊","🐻","🐼","🐯","🦁","🐸","🐵","🐔","🐧","🦉",
            "🦋","🐢","🐍","🐙","🐠","🐬","🦈","🐘","🦒","🐎","🦄","🐝","🌸","🌹","🌻","🌷",
            "🌴","🍀","🍎","🍌","🍉","🍇","🍓","🍒","🥭","🍍","🥥","🍅","🥑","🌶️","🍞","🧀",
            "🍳","🍔","🍟","🍕","🌮","🍜","🍛","🍣","🍦","🍰","🎂","🍫","🍿","🍩","🍪","☕",
            "🍵","🥤","🍺","⚽","🏀","🎾","🏏","🏆","🥇","🎮","🎲","🎯","🎸","🎤","🎧","🎬",
            "🎨","📷","📱","💻","⌚","💡","💰","💎","🔑","🎁","🎈","🎉","🚗","🏍️","✈️","🚀",
            "🏠","🕌","🇧🇩","✅","❌","💯","🙈","😹","🫶","🤝","🫡","🥹","🫠","🥲","😇","🤠",
            "🥸","🤯","🥴","🤮","🤧","🥱","😤","🫣"
        };
        ScrollView sv = new ScrollView(ctx());
        sv.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(216)));
        sv.setVerticalScrollBarEnabled(true);
        GradientDrawable panel = new GradientDrawable();
        panel.setColor("light".equals(theme()) ? 0xFFFBF8F1 : 0xFF171A21);
        panel.setCornerRadius(dp(16));
        sv.setBackground(panel);
        sv.setPadding(dp(6), dp(6), dp(6), dp(6));
        LinearLayout col = new LinearLayout(ctx());
        col.setOrientation(LinearLayout.VERTICAL);
        for (int i = 0; i < emojis.length; i += 8) {
            LinearLayout r = row();
            for (int j = i; j < Math.min(i + 8, emojis.length); j++) {
                final String e = emojis[j];
                android.graphics.Bitmap bmp = emojiBitmap(j);
                if (bmp != null) {
                    android.widget.ImageButton ib = new android.widget.ImageButton(ctx());
                    ib.setImageBitmap(bmp);
                    ib.setScaleType(android.widget.ImageView.ScaleType.FIT_CENTER);
                    ib.setBackgroundColor(0x00000000);
                    ib.setPadding(dp(5), dp(5), dp(5), dp(5));
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
                    lp.setMargins(dp(2), dp(2), dp(2), dp(2));
                    ib.setLayoutParams(lp);
                    ib.setContentDescription(e);
                    ib.setOnClickListener(v -> { haptic(); commit(e); });
                    r.addView(ib);
                } else {
                    r.addView(key(e, 1f, false, v -> commit(e)));
                }
            }
            col.addView(r);
        }
        sv.addView(col);
        root.addView(sv);
    }
    private void addClipboard() {
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        List<String> items = new ArrayList<>();
        String pinned = Prefs.get(this).getString("pinnedClip", "");
        if (!pinned.isEmpty()) items.add("📌 " + pinned);
        if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null) {
            for (int i = 0; i < cm.getPrimaryClip().getItemCount(); i++) {
                CharSequence t = cm.getPrimaryClip().getItemAt(i).coerceToText(this);
                if (t != null && t.length() > 0) {
                    items.add(t.toString());
                    // Remember copied text in history so it can be backed up.
                    saveClip(t.toString());
                }
            }
        }
        String history = Prefs.get(this).getString("clipHistory", "");
        if (!history.isEmpty()) for (String h : history.split("\u0001")) if (!h.isEmpty() && !items.contains(h)) items.add(h);
        if (items.isEmpty()) {
            TextView t = new TextView(ctx()); t.setText("ক্লিপবোর্ড খালি — কিছু কপি করলে এখানে দেখাবে");
            t.setTextColor(fg()); t.setPadding(dp(12), dp(16), dp(12), dp(16)); root.addView(t); return;
        }
        ScrollView sv = new ScrollView(ctx());
        sv.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(180)));
        LinearLayout col = new LinearLayout(ctx()); col.setOrientation(LinearLayout.VERTICAL);
        for (String item : items) {
            String clean = item.startsWith("📌 ") ? item.substring(3) : item;
            Button b = new Button(ctx()); b.setText(item); b.setAllCaps(false); b.setTextColor(fg());
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL); b.setBackgroundColor(keyBg());
            b.setOnClickListener(v -> { haptic(); commit(clean); mode = lastTextMode; rebuild(); });
            b.setOnLongClickListener(v -> {
                Prefs.get(this).edit().putString("pinnedClip", clean).apply();
                Toast.makeText(this, "পিন করা হলো 📌", Toast.LENGTH_SHORT).show(); rebuild(); return true;
            });
            col.addView(b);
        }
        sv.addView(col); root.addView(sv);
        TextView hint = new TextView(ctx()); hint.setText("লং-প্রেস = পিন"); hint.setTextColor(fg()); hint.setPadding(dp(12),0,0,0);
        root.addView(hint);
    }

    private void saveClip(String text) {
        if (text == null || text.trim().isEmpty()) return;
        String history = Prefs.get(this).getString("clipHistory", "");
        List<String> list = new ArrayList<>();
        list.add(text);
        if (!history.isEmpty()) for (String h : history.split("\u0001")) if (!h.equals(text) && list.size() < 50) list.add(h);
        StringBuilder sb = new StringBuilder();
        for (String s : list) { if (sb.length() > 0) sb.append("\u0001"); sb.append(s); }
        Prefs.get(this).edit().putString("clipHistory", sb.toString()).apply();
    }

    private Button backspaceKey(float w) {
        Button b = keyColored("⌫", w, 0xFFF5F1E8, 0xFF17191F, v -> backspace());
        b.setOnLongClickListener(v -> { for (int i = 0; i < 10; i++) backspace(); return true; });
        return b;
    }

    private LinearLayout bottomRow() {
        LinearLayout r = row(56);
        r.addView(keyColored(mode == Mode.SYMBOLS ? "ABC" : "?123", 1.6f, 0xFFD93A2B, 0xFFFFFFFF, v -> {
            commitComposing();
            mode = (mode == Mode.SYMBOLS) ? lastTextMode : Mode.SYMBOLS; rebuild();
        }));
        r.addView(keyColored(",", 1f, 0xFFF5F1E8, 0xFF17191F, v -> typeText(",")));
        Button space = keyColored(layoutName(), 4.5f, 0xFF1C1E24, Prefs.accent(this), v -> space());
        if (!colorful()) space.setTextColor(Prefs.accent(this));
        space.setOnLongClickListener(v -> { cycleLayout(); return true; });
        r.addView(space);
        r.addView(keyColored(".", 1f, 0xFF1C1E24, 0xFFF5F1E8, v -> typeText(".")));
        Button enter = keyColored("↵", 1.6f, 0xFFD93A2B, 0xFFFFFFFF, v -> enter());
        if (!colorful()) { // accent enter key in classic themes
            enter.setBackground(keyDrawable(Prefs.accent(this)));
            enter.setTextColor(Prefs.accent(this) == 0xFFE2B438 ? 0xFF17191F : 0xFFFFFFFF);
        }
        r.addView(enter);
        return r;
    }

    private void typeText(String s) {
        if (mode == Mode.PHONETIC && s.length() == 1 && Character.isLetter(s.charAt(0))) {
            composing.append(s);
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) ic.setComposingText(Phonetic.convert(composing.toString()), 1);
            if (shift && !caps) shift = false;
            rebuild(); return;
        }
        commitComposing();
        commit(s);
        if (Prefs.autoCap(this) && (s.equals(".") || s.equals("!") || s.equals("?"))) pendingCap = true;
        if (shift && !caps) { shift = false; rebuild(); }
    }

    private void space() {
        if (composing.length() > 0) { commitComposing(); commit(" "); rebuild(); }
        else commit(" ");
        if (pendingCap && mode == Mode.EN) { pendingCap = false; shift = true; rebuild(); }
    }

    private void enter() {
        commitComposing();
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
        if (ic != null) ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
        if (Prefs.autoCap(this) && mode == Mode.EN) { shift = true; rebuild(); }
    }

    private void backspace() {
        if (composing.length() > 0) {
            composing.deleteCharAt(composing.length() - 1);
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) {
                if (composing.length() == 0) ic.finishComposingText();
                else ic.setComposingText(Phonetic.convert(composing.toString()), 1);
            }
            rebuild(); return;
        }
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.deleteSurroundingText(1, 0);
    }

    private void commitComposing() {
        if (composing.length() == 0) return;
        String text = Phonetic.convert(composing.toString());
        composing.setLength(0);
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) { ic.finishComposingText(); ic.commitText(text, 1); }
    }

    private void commit(String s) {
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.commitText(s, 1);
        if (s.length() > 3) saveClip(s);
    }
}
