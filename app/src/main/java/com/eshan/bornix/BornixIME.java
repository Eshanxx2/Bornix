package com.eshan.bornix;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.inputmethodservice.InputMethodService;
import android.os.VibrationEffect;
import android.os.Vibrator;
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

/** Bornix input method — original implementation. */
public class BornixIME extends InputMethodService {
    enum Mode { EN, PHONETIC, PROBHAT, SYMBOLS, EMOJI, CLIP }
    private Mode mode = Mode.EN;
    private Mode lastTextMode = Mode.EN;
    private boolean shift = false, caps = false;
    private final StringBuilder composing = new StringBuilder();
    private LinearLayout root;
    private PopupWindow popupWin;

    private int bg() { return Prefs.dark(this) ? 0xFF111318 : 0xFFF2EFE9; }
    private int keyBg() { return Prefs.dark(this) ? 0xFF23262E : 0xFFFFFFFF; }
    private int fnBg() { return Prefs.dark(this) ? 0xFF191C22 : 0xFFE3DED2; }
    private int fg() { return Prefs.dark(this) ? 0xFFEAE6E1 : 0xFF17191F; }

    /** Themed context for building views inside the IME window (some OEMs, e.g. Samsung
     *  One UI, can fail to inflate/show an unthemed service-context view tree). */
    private Context ctx() { return new ContextThemeWrapper(this, android.R.style.Theme_Material_NoActionBar); }

    // Always show the keyboard view when an editor asks for input, and never go
    // fullscreen/extracted — on some devices the default evaluation can leave the
    // IME selected but with no visible input view.
    @Override public boolean onEvaluateInputViewShown() { return true; }
    @Override public boolean onEvaluateFullscreenMode() { return false; }

    @Override public View onCreateInputView() {
        root = new LinearLayout(ctx());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.setVisibility(View.VISIBLE);
        rebuild();
        return root;
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        if (root == null) setInputView(onCreateInputView());
        else rebuild();
        if (root != null) root.setVisibility(View.VISIBLE);
    }
    @Override public void onFinishInputView(boolean finishingInput) { commitComposing(); super.onFinishInputView(finishingInput); }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private void rebuild() {
        if (root == null) return;
        try {
            rebuildInner();
        } catch (Throwable t) {
            // Never leave the user with a selected-but-invisible keyboard:
            // fall back to a minimal, dependency-free keyboard view.
            try { buildFallback(); } catch (Throwable ignored) {}
        }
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
        root.setPadding(dp(4), dp(4), dp(4), dp(6));
        root.addView(toolbar());
        if (composing.length() > 0) {
            TextView t = new TextView(ctx());
            t.setText(Phonetic.convert(composing.toString()) + "  ·  " + composing);
            t.setTextColor(Prefs.accent(this)); t.setTextSize(16); t.setPadding(dp(10), dp(2), dp(10), dp(2));
            root.addView(t);
        }
        switch (mode) {
            case EN: case PHONETIC: addRows(new String[]{"qwertyuiop","asdfghjkl","zxcvbnm"}); break;
            case PROBHAT: addProbhat(); break;
            case SYMBOLS: addRows(new String[]{"1234567890","@#৳%&-+()","*/\"':;!?"}); addRows(new String[]{"~`|•√π÷×§","£¥€°^_={}","[]<>\\©®™"}); break;
            case EMOJI: addEmoji(); break;
            case CLIP: addClipboard(); break;
        }
        root.addView(bottomRow());
    }

    private LinearLayout row() {
        LinearLayout r = new LinearLayout(ctx()); r.setOrientation(LinearLayout.HORIZONTAL);
        r.setLayoutParams(new LinearLayout.LayoutParams(-1, Math.round(dp(52) * Prefs.heightScale(this))));
        return r;
    }

    private Button key(String label, float weight, boolean fn, View.OnClickListener click) {
        Button b = new Button(ctx());
        b.setText(label); b.setAllCaps(false); b.setTextSize(label.length() > 2 ? 13 : 17);
        b.setTextColor(fn ? Prefs.accent(this) : fg());
        b.setTypeface(Typeface.DEFAULT);
        GradientDrawable d = new GradientDrawable();
        d.setColor(fn ? fnBg() : keyBg()); d.setCornerRadius(dp(8));
        b.setBackground(d); b.setPadding(0,0,0,0); b.setMinWidth(0); b.setMinimumWidth(0);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, weight);
        lp.setMargins(dp(2), dp(2), dp(2), dp(2)); b.setLayoutParams(lp);
        b.setOnClickListener(v -> { haptic(); showPopup(b, label); click.onClick(v); });
        return b;
    }

    private void showPopup(View anchor, String label) {
        if (!Prefs.popup(this) || label.length() != 1) return;
        try {
            if (popupWin != null) popupWin.dismiss();
            TextView t = new TextView(ctx()); t.setText(label); t.setTextSize(26); t.setTextColor(fg());
            t.setGravity(Gravity.CENTER); t.setPadding(dp(14), dp(6), dp(14), dp(6));
            GradientDrawable d = new GradientDrawable(); d.setColor(keyBg()); d.setCornerRadius(dp(10));
            d.setStroke(dp(1), Prefs.accent(this)); t.setBackground(d);
            popupWin = new PopupWindow(t, -2, -2);
            popupWin.showAsDropDown(anchor, 0, -dp(96));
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

    private LinearLayout toolbar() {
        LinearLayout r = row();
        r.addView(key(mode == Mode.EN ? "বাংলা" : "EN", 1.4f, true, v -> toggleLanguage()));
        r.addView(key(mode == Mode.PROBHAT ? "ফনেটিক" : "প্রভাত", 1.4f, true, v -> {
            commitComposing();
            mode = (mode == Mode.PROBHAT) ? Mode.PHONETIC : Mode.PROBHAT;
            lastTextMode = mode; rebuild();
        }));
        r.addView(key("📋", 1f, true, v -> { commitComposing(); mode = Mode.CLIP; rebuild(); }));
        r.addView(key("😊", 1f, true, v -> { commitComposing(); mode = Mode.EMOJI; rebuild(); }));
        r.addView(key(Prefs.dark(this) ? "☀" : "🌙", 1f, true, v -> {
            Prefs.get(this).edit().putBoolean("dark", !Prefs.dark(this)).apply(); rebuild();
        }));
        r.addView(key("⚙", 1f, true, v -> {
            Intent i = new Intent(this, MainActivity.class); i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i);
        }));
        return r;
    }

    private void toggleLanguage() {
        commitComposing();
        if (mode == Mode.EN) mode = "probhat".equals(Prefs.banglaMode(this)) ? Mode.PROBHAT : Mode.PHONETIC;
        else mode = Mode.EN;
        lastTextMode = mode; rebuild();
    }

    private void addRows(String[] rows) {
        for (int ri = 0; ri < rows.length; ri++) {
            LinearLayout r = row();
            if (ri == 2 && (mode == Mode.EN || mode == Mode.PHONETIC)) {
                Button sh = key(caps ? "⇪" : "⇧", 1.5f, true, v -> { shift = !shift; rebuild(); });
                sh.setOnLongClickListener(v -> { caps = !caps; shift = caps; rebuild(); return true; });
                r.addView(sh);
            }
            for (char ch : rows[ri].toCharArray()) {
                String label = String.valueOf(ch);
                if ((mode == Mode.EN || mode == Mode.PHONETIC) && (shift || caps)) label = label.toUpperCase();
                final String out = label;
                r.addView(key(label, 1f, false, v -> typeText(out)));
            }
            if (ri == 2) r.addView(backspaceKey(1.5f));
            root.addView(r);
        }
    }

    private void addProbhat() {
        String[][] rows = {
            {"দ|ধ","ূ|ঊ","ী|ঈ","র|ড়","ট|ঠ","এ|ঐ","ু|উ","ি|ই","ও|ঔ","প|ফ"},
            {"া|অ","স|ষ","ড|ঢ","ত|থ","গ|ঘ","হ|ঃ","জ|ঝ","ক|খ","ল|ং"},
            {"য়|য","শ|ঢ়","চ|ছ","আ|ঋ","ব|ভ","ন|ণ","ম|ঙ","ৃ|","।|ঁ"}
        };
        for (int ri = 0; ri < rows.length; ri++) {
            LinearLayout r = row();
            if (ri == 2) r.addView(key(caps ? "⇪" : "⇧", 1.5f, true, v -> { shift = !shift; rebuild(); }));
            for (String pair : rows[ri]) {
                String[] p = pair.split("\\|", -1);
                String label = (shift || caps) && p.length > 1 && !p[1].isEmpty() ? p[1] : p[0];
                r.addView(key(label, 1f, false, v -> typeText(label)));
            }
            if (ri == 2) r.addView(backspaceKey(1.5f));
            root.addView(r);
        }
        LinearLayout extra = row();
        for (String s : new String[]{"্","ং","ঃ","ঁ","ৎ","ড়","ঢ়","য়","৳"}) extra.addView(key(s, 1f, false, v -> typeText(s)));
        root.addView(extra);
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
        panel.setColor(Prefs.dark(this) ? 0xFF171A21 : 0xFFFBF8F1);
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
        Button b = key("⌫", w, true, v -> backspace());
        b.setOnLongClickListener(v -> { for (int i = 0; i < 10; i++) backspace(); return true; });
        return b;
    }

    private LinearLayout bottomRow() {
        LinearLayout r = row();
        r.addView(key(mode == Mode.SYMBOLS ? "ABC" : "?123", 1.6f, true, v -> {
            commitComposing();
            mode = (mode == Mode.SYMBOLS) ? lastTextMode : Mode.SYMBOLS; rebuild();
        }));
        r.addView(key(",", 1f, false, v -> typeText(",")));
        r.addView(key(mode == Mode.EN ? "Bornix · English" : "Bornix · বাংলা", 4.5f, false, v -> space()));
        r.addView(key(".", 1f, false, v -> typeText(".")));
        r.addView(key("↵", 1.6f, true, v -> enter()));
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
        if (shift && !caps) { shift = false; rebuild(); }
    }

    private void space() {
        if (composing.length() > 0) { commitComposing(); commit(" "); rebuild(); }
        else commit(" ");
    }

    private void enter() {
        commitComposing();
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
        if (ic != null) ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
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
