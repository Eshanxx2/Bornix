package com.eshan.bornix;

import android.Manifest;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.inputmethodservice.InputMethodService;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Bundle;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.speech.RecognitionListener;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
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
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridView;
import android.widget.HorizontalScrollView;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Bornix input method — original implementation. */
public class BornixIME extends InputMethodService {
    enum Mode { EN, PHONETIC, PROBHAT, JATIYO, BORNOKROM, ARABIC, SYMBOLS, EMOJI, CLIP,
                TOOLS, CALC, SEARCH, REPEATER, QUICK, AI }
    private Mode mode = Mode.PHONETIC;
    private Mode lastTextMode = Mode.PHONETIC;
    private boolean shift = false, caps = false;
    private boolean pendingCap = false;
    private int colorIndex = 0;
    private final StringBuilder composing = new StringBuilder();
    private FrameLayout frame;
    private LinearLayout root;
    private SnowView snow;
    private PopupWindow popupWin;
    private SpeechRecognizer recognizer;

    // Panel (tools) state
    private EditText activeField;
    private String panelText = "";
    private boolean fieldTyping = false;
    private String calcExpr = "";
    private TextView calcDisplay;
    private int repeaterCount = 3;
    private String aiResult = "";
    private TextView aiResultView;
    private boolean aiLoading = false;

    // Emoji state
    private int emojiCat = 0;
    private String emojiSearch = "";
    private boolean remixOn = false;
    private String remixFirst = null;
    private String toneBase = null;

    // Double-space দাঁড়ি state
    private long lastSpaceAt = 0;
    private boolean lastWasSpace = false;

    // Photo theme cache
    private String photoCacheUri = null;
    private Bitmap photoCacheBmp = null;

    private static final String[] LAYOUTS = {"en", "avro", "probhat", "jatiyo", "bornokrom", "arabic"};
    private static final String[] LAYOUT_NAMES = {"English", "অভ্র", "প্রভাত", "জাতীয়", "বর্ণক্রম", "العربية"};

    private Themes.Theme themeObj() { return Themes.get(Prefs.theme(this)); }
    private String theme() { return themeObj().id; }
    private boolean colorful() { return "colorful".equals(theme()); }
    private boolean photoActive() { return !Prefs.photoThemeUri(this).isEmpty() && photoBitmap() != null; }
    private int bg() { return themeObj().bg; }
    private int keyBg() { return themeObj().keyBg; }
    private int fnBg() { return themeObj().fnBg; }
    private int fg() { return photoActive() ? 0xFFFFFFFF : themeObj().fg; }
    private int keyStroke() { return "amoled".equals(theme()) ? 0xFF262A33 : 0; }

    private Context ctx() { return new ContextThemeWrapper(this, android.R.style.Theme_Material_NoActionBar); }

    @Override public boolean onEvaluateInputViewShown() { return true; }
    @Override public boolean onEvaluateFullscreenMode() { return false; }

    @Override public View onCreateInputView() {
        frame = new FrameLayout(ctx());
        frame.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root = new LinearLayout(ctx());
        root.setOrientation(LinearLayout.VERTICAL);
        root.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        root.setVisibility(View.VISIBLE);
        frame.addView(root);
        snow = new SnowView(ctx());
        snow.setLayoutParams(new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        snow.setVisibility(View.GONE);
        frame.addView(snow);
        mode = layoutMode(Prefs.layout(this));
        lastTextMode = mode;
        rebuild();
        return frame;
    }

    @Override public void onStartInputView(EditorInfo info, boolean restarting) {
        super.onStartInputView(info, restarting);
        mode = layoutMode(Prefs.layout(this));
        lastTextMode = mode;
        fieldTyping = false;
        if (Prefs.autoCap(this) && mode == Mode.EN) shift = true;
        if (frame == null) setInputView(onCreateInputView());
        else rebuild();
        if (root != null) root.setVisibility(View.VISIBLE);
        RemoteSwitch.check(this, false, (enabled, message) -> {
            if (root != null) rebuild();
        });
    }
    @Override public void onFinishInputView(boolean finishingInput) {
        commitComposing();
        stopRecognizer();
        super.onFinishInputView(finishingInput);
    }
    @Override public void onDestroy() { stopRecognizer(); super.onDestroy(); }

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private boolean isTextMode(Mode m) {
        return m == Mode.EN || m == Mode.PHONETIC || m == Mode.PROBHAT
                || m == Mode.JATIYO || m == Mode.BORNOKROM || m == Mode.ARABIC;
    }
    private boolean isBanglaMode(Mode m) {
        return m == Mode.PHONETIC || m == Mode.PROBHAT || m == Mode.JATIYO || m == Mode.BORNOKROM;
    }
    private Mode layoutMode(String layout) {
        switch (layout == null ? "" : layout) {
            case "en": return Mode.EN;
            case "probhat": return Mode.PROBHAT;
            case "jatiyo": return Mode.JATIYO;
            case "bornokrom": return Mode.BORNOKROM;
            case "arabic": return Mode.ARABIC;
            default: return Mode.PHONETIC;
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
        String l = modeLayout(isTextMode(mode) ? mode : lastTextMode);
        for (int i = 0; i < LAYOUTS.length; i++) if (LAYOUTS[i].equals(l)) return LAYOUT_NAMES[i];
        return "অভ্র";
    }
    private void setLayout(String layout) {
        commitComposing();
        Prefs.get(this).edit().putString("layout", layout).apply();
        mode = layoutMode(layout);
        lastTextMode = mode;
        fieldTyping = false;
        rebuild();
    }
    private void cycleLayout() {
        String cur = modeLayout(lastTextMode);
        int idx = 0;
        for (int i = 0; i < LAYOUTS.length; i++) if (LAYOUTS[i].equals(cur)) idx = i;
        setLayout(LAYOUTS[(idx + 1) % LAYOUTS.length]);
    }
    private void openPanel(Mode m) {
        commitComposing();
        if (isTextMode(mode)) lastTextMode = mode;
        mode = m;
        activeField = null;
        panelText = "";
        fieldTyping = false;
        rebuild();
    }
    private void backToText() {
        mode = lastTextMode;
        fieldTyping = false;
        activeField = null;
        rebuild();
    }

    private void rebuild() {
        if (root == null) return;
        try {
            if (activeField != null) panelText = activeField.getText().toString();
            if (snow != null) snow.setVisibility(Prefs.snowfall(this) ? View.VISIBLE : View.GONE);
            if (!RemoteSwitch.isEnabledCached(this)) buildDisabledView();
            else rebuildInner();
        } catch (Throwable t) {
            try { buildFallback(); } catch (Throwable ignored) {}
        }
    }

    /** One-hand padding: keyboard anchored to the chosen side. */
    private void applyRootPadding() {
        int base = dp(5);
        int extra = Math.round(getResources().getDisplayMetrics().widthPixels * 0.18f);
        String oh = Prefs.oneHand(this);
        int left = base, right = base;
        if ("left".equals(oh)) right += extra;       // keys on the left
        else if ("right".equals(oh)) left += extra;  // keys on the right
        root.setPadding(left, dp(5), right, dp(7));
    }

    private Bitmap photoBitmap() {
        String uri = Prefs.photoThemeUri(this);
        if (uri.isEmpty()) { photoCacheUri = null; photoCacheBmp = null; return null; }
        if (uri.equals(photoCacheUri)) return photoCacheBmp;
        photoCacheUri = uri;
        photoCacheBmp = null;
        try {
            Uri u = Uri.parse(uri);
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(u)) {
                if (in == null) return null;
                BitmapFactory.decodeStream(in, null, bounds);
            }
            int sample = 1;
            while (bounds.outWidth / sample > 1080 || bounds.outHeight / sample > 1080) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            try (InputStream in = getContentResolver().openInputStream(u)) {
                if (in != null) photoCacheBmp = BitmapFactory.decodeStream(in, null, opts);
            }
        } catch (Throwable ignored) { photoCacheBmp = null; }
        return photoCacheBmp;
    }

    private void applyRootBackground() {
        try {
            Bitmap bmp = Prefs.photoThemeUri(this).isEmpty() ? null : photoBitmap();
            if (bmp != null) {
                BitmapDrawable bd = new BitmapDrawable(getResources(), bmp);
                bd.setGravity(Gravity.FILL);
                int dimAlpha = Math.round(Prefs.photoDim(this) * 255);
                ColorDrawable dim = new ColorDrawable(Color.argb(dimAlpha, 0, 0, 0));
                root.setBackground(new LayerDrawable(new Drawable[]{bd, dim}));
                return;
            }
            Themes.Theme th = themeObj();
            if (th.gradient != null && th.gradient.length >= 2) {
                GradientDrawable g = new GradientDrawable(
                        GradientDrawable.Orientation.TOP_BOTTOM, th.gradient);
                root.setBackground(g);
            } else {
                root.setBackgroundColor(th.bg);
            }
        } catch (Throwable t) {
            try { root.setBackgroundColor(bg()); } catch (Throwable ignored) {}
        }
    }

    private void buildDisabledView() {
        root.removeAllViews();
        activeField = null;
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
        activeField = null;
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
        activeField = null;
        applyRootBackground();
        applyRootPadding();
        colorIndex = 0;
        root.addView(toolbar());
        if (composing.length() > 0) {
            TextView t = new TextView(ctx());
            t.setText(Phonetic.convert(composing.toString()) + "  ·  " + composing);
            t.setTextColor(Prefs.accent(this)); t.setTextSize(16);
            t.setPadding(dp(10), dp(2), dp(10), dp(2));
            root.addView(t);
        }
        if (isTextMode(mode) && Prefs.numberRow(this)) addNumberRow();
        switch (mode) {
            case EN: case PHONETIC: addRows(new String[]{"qwertyuiop","asdfghjkl","zxcvbnm"}); break;
            case PROBHAT: addPairs(probhatRows(), true); break;
            case JATIYO: addPairs(jatiyoRows(), true); break;
            case BORNOKROM: addBornokrom(); break;
            case ARABIC: addArabic(); break;
            case SYMBOLS:
                addRows(new String[]{"1234567890","@#৳%&-+()","*/\"':;!?"});
                addRows(new String[]{"~`|•√π÷×§","£¥€°^_={}","[]<>\\©®™"});
                break;
            case EMOJI: addEmoji(); break;
            case CLIP: addClipboard(); break;
            case TOOLS: addTools(); break;
            case CALC: addCalc(); break;
            case SEARCH: addSearch(); break;
            case REPEATER: addRepeater(); break;
            case QUICK: addQuick(); break;
            case AI: addAi(); break;
        }
        // Typing into a panel field: show letter rows under the panel.
        if (fieldTyping && !isTextMode(mode) && mode != Mode.SYMBOLS) {
            addRows(new String[]{"qwertyuiop","asdfghjkl","zxcvbnm"});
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

    /** Semi-transparent keys over a photo theme / glass theme. */
    private int keyFace(int face) {
        if (photoActive()) return Themes.withAlpha(face, 0xB3);
        if (themeObj().glass && Color.alpha(face) == 0xFF) return Themes.withAlpha(face, 0x8C);
        return face;
    }

    private Button key(String label, float weight, boolean fn, View.OnClickListener click) {
        return key(label, null, weight, fn, click);
    }

    private Button key(String label, String hint, float weight, boolean fn, View.OnClickListener click) {
        Button b = new Button(ctx());
        b.setAllCaps(false);
        b.setTextSize((label.length() > 2 ? 13 : 18) * Prefs.fontScale(this));
        Themes.Theme th = themeObj();
        int face, text;
        if (th.palette != null && !fn) {
            face = th.palette[colorIndex++ % th.palette.length];
            text = Themes.textOn(face);
        } else if (colorful() && fn) {
            face = 0xFF1C1E24; text = 0xFFF5F1E8;
        } else {
            face = fn ? fnBg() : keyBg();
            text = fn ? Prefs.accent(this) : fg();
            if (photoActive()) text = 0xFFFFFFFF;
            else if (th.gradient != null && fn) text = th.fg;
        }
        b.setBackground(keyDrawable(keyFace(face)));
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

    /** Function key with an explicit face color (palette themes' bottom row etc.). */
    private Button keyColored(String label, float weight, int face, int text, View.OnClickListener click) {
        Button b = key(label, weight, true, click);
        if (themeObj().palette != null) {
            b.setBackground(keyDrawable(keyFace(face)));
            b.setTextColor(text);
        }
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
        if (android.os.Build.VERSION.SDK_INT >= 26)
            v.vibrate(VibrationEffect.createOneShot(12, VibrationEffect.DEFAULT_AMPLITUDE));
        else v.vibrate(12);
    }

    private void keySound() {
        if (!Prefs.keySound(this)) return;
        try {
            AudioManager am = (AudioManager) getSystemService(Context.AUDIO_SERVICE);
            if (am == null) return;
            int fx;
            switch (Prefs.soundType(this)) {
                case 1: fx = AudioManager.FX_KEYPRESS_SPACEBAR; break;
                case 2: fx = AudioManager.FX_KEYPRESS_DELETE; break;
                case 3: fx = AudioManager.FX_KEYPRESS_RETURN; break;
                default: fx = AudioManager.FX_KEYPRESS_STANDARD; break;
            }
            am.playSoundEffect(fx, Prefs.soundVolume(this));
        } catch (Exception ignored) {}
    }

    private String oneHandLabel() {
        String oh = Prefs.oneHand(this);
        return "left".equals(oh) ? "⇤" : "right".equals(oh) ? "⇥" : "⇔";
    }
    private void cycleOneHand() {
        String oh = Prefs.oneHand(this);
        String next = "off".equals(oh) ? "left" : "left".equals(oh) ? "right" : "off";
        Prefs.get(this).edit().putString("oneHand", next).apply();
        Toast.makeText(this, "এক-হাত মোড: " + ("off".equals(next) ? "বন্ধ"
                : "left".equals(next) ? "বাম" : "ডান"), Toast.LENGTH_SHORT).show();
        rebuild();
    }

    private LinearLayout toolbar() {
        LinearLayout r = row(46);
        r.addView(key("🌐", 0.9f, true, v -> cycleLayout()));
        Button pill = key(layoutName(), 1.6f, true, v -> cycleLayout());
        GradientDrawable pd = new GradientDrawable();
        pd.setColor(Prefs.accent(this)); pd.setCornerRadius(dp(23));
        pill.setBackground(pd);
        pill.setTextColor(Prefs.accent(this) == 0xFFE2B438 ? 0xFF17191F : 0xFFFFFFFF);
        r.addView(pill);
        r.addView(key("📋", 0.9f, true, v -> openPanel(Mode.CLIP)));
        r.addView(key("😊", 0.9f, true, v -> openPanel(Mode.EMOJI)));
        r.addView(key("🧰", 0.9f, true, v -> openPanel(Mode.TOOLS)));
        r.addView(key(oneHandLabel(), 0.8f, true, v -> cycleOneHand()));
        r.addView(key("🎤", 0.9f, true, v -> voiceInput()));
        r.addView(key("⚙", 0.9f, true, v -> {
            Intent i = new Intent(this, MainActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK); startActivity(i);
        }));
        return r;
    }

    private void stopRecognizer() {
        try { if (recognizer != null) { recognizer.destroy(); recognizer = null; } }
        catch (Throwable ignored) {}
    }

    private void voiceInput() {
        boolean granted = checkSelfPermission(Manifest.permission.RECORD_AUDIO)
                == PackageManager.PERMISSION_GRANTED;
        if (granted && SpeechRecognizer.isRecognitionAvailable(this)) {
            try {
                stopRecognizer();
                recognizer = SpeechRecognizer.createSpeechRecognizer(this);
                recognizer.setRecognitionListener(new RecognitionListener() {
                    @Override public void onReadyForSpeech(Bundle p) {
                        Toast.makeText(BornixIME.this, "🎤 বলুন…", Toast.LENGTH_SHORT).show();
                    }
                    @Override public void onBeginningOfSpeech() {}
                    @Override public void onRmsChanged(float rms) {}
                    @Override public void onBufferReceived(byte[] b) {}
                    @Override public void onEndOfSpeech() {}
                    @Override public void onError(int error) {
                        stopRecognizer();
                        Toast.makeText(BornixIME.this,
                                "ভয়েস চেনা যায়নি, আবার চেষ্টা করুন", Toast.LENGTH_SHORT).show();
                    }
                    @Override public void onResults(Bundle results) {
                        ArrayList<String> list = results.getStringArrayList(
                                SpeechRecognizer.RESULTS_RECOGNITION);
                        stopRecognizer();
                        if (list != null && !list.isEmpty() && !list.get(0).trim().isEmpty()) {
                            commitComposing();
                            commit(list.get(0).trim() + " ");
                        }
                    }
                    @Override public void onPartialResults(Bundle p) {}
                    @Override public void onEvent(int t, Bundle p) {}
                });
                Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD");
                i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, "bn-BD");
                i.putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false);
                recognizer.startListening(i);
                return;
            } catch (Throwable ignored) { stopRecognizer(); }
        }
        if (!granted) {
            Toast.makeText(this, "মাইক অনুমতি নেই — অ্যাপ সেটিংসে চালু করুন",
                    Toast.LENGTH_LONG).show();
        }
        voiceIntentFallback();
    }

    private void voiceIntentFallback() {
        try {
            Intent i = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            i.putExtra(RecognizerIntent.EXTRA_LANGUAGE, "bn-BD");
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
        boolean letters = mode == Mode.EN || mode == Mode.PHONETIC || fieldTyping;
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

    // ---------- Panel helpers ----------

    private LinearLayout panelHeader(String title, boolean withTyping) {
        LinearLayout r = row(44);
        r.addView(key("←", 0.9f, true, v -> backToText()));
        TextView t = new TextView(ctx());
        t.setText(title);
        t.setTextColor(fg());
        t.setTextSize(16 * Prefs.fontScale(this));
        t.setGravity(Gravity.CENTER_VERTICAL);
        t.setPadding(dp(8), 0, dp(4), 0);
        t.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 4f));
        r.addView(t);
        if (withTyping) {
            r.addView(key(fieldTyping ? "⌨✓" : "⌨ লিখো", 1.6f, true, v -> {
                fieldTyping = !fieldTyping;
                rebuild();
            }));
        }
        return r;
    }

    private EditText panelField(String hint, boolean multiLine) {
        EditText et = new EditText(ctx());
        et.setHint(hint);
        et.setText(panelText);
        et.setSelection(panelText.length());
        et.setTextColor(fg());
        et.setHintTextColor(Themes.withAlpha(fg(), 0x99));
        et.setTextSize(16);
        et.setSingleLine(!multiLine);
        if (multiLine) { et.setMinLines(2); et.setMaxLines(3); }
        et.setBackground(keyDrawable(keyFace(keyBg())));
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        et.setLayoutParams(lp);
        et.setOnClickListener(v -> {
            if (!fieldTyping) { fieldTyping = true; rebuild(); }
        });
        activeField = et;
        return et;
    }

    private Button panelButton(String label, View.OnClickListener click) {
        Button b = new Button(ctx());
        b.setText(label);
        b.setAllCaps(false);
        b.setTextSize(15 * Prefs.fontScale(this));
        b.setTextColor(fg());
        b.setBackground(keyDrawable(keyFace(keyBg())));
        b.setPadding(dp(10), dp(8), dp(10), dp(8));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.setMargins(dp(3), dp(3), dp(3), dp(3));
        b.setLayoutParams(lp);
        b.setOnClickListener(v -> { haptic(); keySound(); click.onClick(v); });
        return b;
    }

    private TextView panelNote(String text) {
        TextView t = new TextView(ctx());
        t.setText(text);
        t.setTextColor(Themes.withAlpha(fg(), 0xCC));
        t.setTextSize(13);
        t.setPadding(dp(10), dp(4), dp(10), dp(4));
        return t;
    }

    private String fieldText() {
        return activeField != null ? activeField.getText().toString() : panelText;
    }
    private void setFieldText(String s) {
        panelText = s;
        if (activeField != null) {
            activeField.setText(s);
            activeField.setSelection(s.length());
        }
    }

    // ---------- Emoji (184 curated PNG + generated Unicode set, GridView) ----------

    private static final String[] EMOJI184 = {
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

    private static final class EmojiItem {
        final String text; final int pngIndex; // pngIndex >= 0 only for curated 184
        EmojiItem(String text, int pngIndex) { this.text = text; this.pngIndex = pngIndex; }
    }

    private static List<EmojiItem> emojiAllCache = null;
    private static int emojiTotalCache = -1;

    private static String flagEmoji(String cc) {
        StringBuilder sb = new StringBuilder();
        for (char c : cc.toCharArray()) sb.appendCodePoint(0x1F1E6 + (c - 'A'));
        return sb.toString();
    }

    /** Base list: curated 184 first (PNG), then generated Unicode ranges. */
    private static List<EmojiItem> allEmojis() {
        if (emojiAllCache != null) return emojiAllCache;
        List<EmojiItem> list = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < EMOJI184.length; i++) {
            list.add(new EmojiItem(EMOJI184[i], i));
            seen.add(EMOJI184[i]);
            seen.add(EMOJI184[i].replace("\uFE0F", ""));
        }
        String[] flags = {"BD","IN","PK","SA","AE","US","GB","CN","JP","KR","TR","EG","MY","ID",
                "QA","KW","OM","BH","NP","LK","MM","TH","SG","CA","AU","DE","FR","IT","ES","BR",
                "AR","MX","RU","UA","PS"};
        for (String f : flags) {
            String e = flagEmoji(f);
            if (seen.add(e)) list.add(new EmojiItem(e, -1));
        }
        for (char c : "0123456789#*".toCharArray()) {
            String e = c + "\uFE0F\u20E3";
            if (seen.add(e)) list.add(new EmojiItem(e, -1));
        }
        int[][] ranges = {
            {0x1F600, 0x1F64F}, // emoticons
            {0x1F466, 0x1F487}, // people
            {0x1F9D0, 0x1F9FF}, // people / fantasy / animals / objects (supplemental)
            {0x1F400, 0x1F43F}, // animals
            {0x1F32D, 0x1F37F}, // food & drink
            {0x1F3A0, 0x1F3FF}, // activities
            {0x1F680, 0x1F6FF}, // travel & transport
            {0x1F4A0, 0x1F4FF}, // objects
            {0x2600, 0x27BF},   // misc symbols & dingbats
            {0x1F300, 0x1F32C}, // weather / nature
            {0x1F380, 0x1F39F}, // celebration
            {0x1F440, 0x1F465}, // body / people
            {0x1F488, 0x1F49F}, // hearts etc.
            {0x1F500, 0x1F5FF}, // misc pictographs
            {0x1F650, 0x1F67F}, // ornamental dingbats
            {0x1F900, 0x1F9CF}, // supplemental symbols
            {0x1FA70, 0x1FAFF}, // symbols extended-A
            {0x2B00, 0x2BFF},   // stars / arrows
            {0x2300, 0x23FF},   // misc technical
        };
        for (int[] r : ranges) {
            for (int cp = r[0]; cp <= r[1]; cp++) {
                if (Character.getType(cp) == Character.UNASSIGNED) continue;
                if (cp >= 0x1F3FB && cp <= 0x1F3FF) continue; // skin modifiers alone
                if (cp >= 0x1F9B0 && cp <= 0x1F9B3) continue; // hair components
                String e = new String(Character.toChars(cp));
                if (seen.add(e)) list.add(new EmojiItem(e, -1));
            }
        }
        emojiAllCache = list;
        return list;
    }

    private static boolean skinCapableCp(int cp) {
        return (cp >= 0x1F466 && cp <= 0x1F487)
                || (cp >= 0x1F9D1 && cp <= 0x1F9DD)
                || (cp >= 0x1F918 && cp <= 0x1F91F)
                || (cp >= 0x1F926 && cp <= 0x1F93E)
                || (cp >= 0x1F9B5 && cp <= 0x1F9BB)
                || (cp >= 0x1F446 && cp <= 0x1F450)
                || (cp >= 0x270A && cp <= 0x270D)
                || cp == 0x261D || cp == 0x26F9
                || cp == 0x1F590 || cp == 0x1F595 || cp == 0x1F596
                || cp == 0x1F4AA || cp == 0x1F64C || cp == 0x1F64F
                || (cp >= 0x1FAF0 && cp <= 0x1FAF6)
                || cp == 0x1F574 || cp == 0x1F575 || cp == 0x1F57A || cp == 0x1F483;
    }

    private static final Set<String> SKIN_LONG_PRESS = new HashSet<>();
    static {
        String[] hands = {"👍","👎","👌","✌","🤞","🤟","👊","👏","🙌","🙏","💪","🫶","🤝",
                "🫡","👋","✋","🖖","👈","👉","👆","👇","☝"};
        for (String h : hands) SKIN_LONG_PRESS.add(h);
    }
    private static final String[] SKIN_TONES = {"🏻","🏼","🏽","🏾","🏿"};

    private static boolean skinCapable(String emoji) {
        String bare = emoji.replace("\uFE0F", "");
        if (SKIN_LONG_PRESS.contains(bare)) return true;
        if (emoji.isEmpty()) return false;
        return skinCapableCp(emoji.codePointAt(0));
    }

    /** Base emojis + skin-tone variants (capable bases × 5 tones). */
    private static int emojiTotalCount() {
        if (emojiTotalCache >= 0) return emojiTotalCache;
        List<EmojiItem> all = allEmojis();
        int variants = 0;
        for (EmojiItem e : all) if (skinCapable(e.text)) variants += SKIN_TONES.length;
        emojiTotalCache = all.size() + variants;
        return emojiTotalCache;
    }

    private static final String[] EMOJI_CATS =
            {"সব", "মুখ", "হৃদয়", "হাত", "প্রাণী", "খাবার", "খেলা", "জিনিস"};

    private static boolean inCat(String emoji, int cat) {
        if (cat == 0) return true;
        if (emoji.isEmpty()) return false;
        int cp = emoji.codePointAt(0);
        switch (cat) {
            case 1: // মুখ
                return (cp >= 0x1F600 && cp <= 0x1F644) || (cp >= 0x1F900 && cp <= 0x1F92F)
                        || (cp >= 0x1F970 && cp <= 0x1F978) || cp == 0x1F60A;
            case 2: // হৃদয়
                return (cp >= 0x1F493 && cp <= 0x1F49F) || cp == 0x2764 || cp == 0x2665
                        || cp == 0x1F9E1 || cp == 0x1F90D || cp == 0x1F90E || cp == 0x1F5A4
                        || (cp >= 0x1FA75 && cp <= 0x1FA77) || cp == 0x1F498 || cp == 0x1F49D;
            case 3: // হাত
                return skinCapableCp(cp) || (cp >= 0x1F440 && cp <= 0x1F450)
                        || cp == 0x1F9E0;
            case 4: // প্রাণী
                return (cp >= 0x1F400 && cp <= 0x1F43F) || (cp >= 0x1F980 && cp <= 0x1F9A2)
                        || (cp >= 0x1F9A5 && cp <= 0x1F9AE) || cp == 0x1F577 || cp == 0x1F578;
            case 5: // খাবার
                return (cp >= 0x1F32D && cp <= 0x1F37F) || (cp >= 0x1F950 && cp <= 0x1F96F)
                        || (cp >= 0x1F9C0 && cp <= 0x1F9CB);
            case 6: // খেলা
                return (cp >= 0x1F3A0 && cp <= 0x1F3FF) || cp == 0x26BD || cp == 0x26BE
                        || (cp >= 0x1F947 && cp <= 0x1F94C);
            case 7: // জিনিস
                return (cp >= 0x1F4A0 && cp <= 0x1F4FF) || (cp >= 0x1F680 && cp <= 0x1F6FF)
                        || (cp >= 0x1F500 && cp <= 0x1F5FF) || (cp >= 0x1F300 && cp <= 0x1F32C);
            default: return true;
        }
    }

    private static final Map<String, String> EMOJI_KEYWORDS = new HashMap<>();
    static {
        EMOJI_KEYWORDS.put("হাসি", "😀😁😂🤣😊😄😆");
        EMOJI_KEYWORDS.put("smile", "😀😁😂🤣😊😄😆");
        EMOJI_KEYWORDS.put("ভালোবাসা", "❤️🧡💛💚💙💜🖤🤍💕💖");
        EMOJI_KEYWORDS.put("love", "❤️🧡💛💚💙💜🖤🤍💕💖😍🥰");
        EMOJI_KEYWORDS.put("বিড়াল", "🐱🐈😺😸😹");
        EMOJI_KEYWORDS.put("cat", "🐱🐈😺😸😹");
        EMOJI_KEYWORDS.put("কুকুর", "🐶🐕🦮🐩");
        EMOJI_KEYWORDS.put("dog", "🐶🐕🦮🐩");
        EMOJI_KEYWORDS.put("আগুন", "🔥💥⚡");
        EMOJI_KEYWORDS.put("fire", "🔥💥⚡");
        EMOJI_KEYWORDS.put("ফুল", "🌸🌹🌻🌷🌺🌼💐");
        EMOJI_KEYWORDS.put("flower", "🌸🌹🌻🌷🌺🌼💐");
        EMOJI_KEYWORDS.put("খাবার", "🍔🍟🍕🍛🍜🍣🍰🍦");
        EMOJI_KEYWORDS.put("food", "🍔🍟🍕🍛🍜🍣🍰🍦");
        EMOJI_KEYWORDS.put("ক্রিকেট", "🏏🏆🥇");
        EMOJI_KEYWORDS.put("cricket", "🏏🏆🥇");
        EMOJI_KEYWORDS.put("ফুটবল", "⚽🥅🏆");
        EMOJI_KEYWORDS.put("football", "⚽🥅🏆");
        EMOJI_KEYWORDS.put("টাকা", "💰💵💸🤑");
        EMOJI_KEYWORDS.put("money", "💰💵💸🤑");
        EMOJI_KEYWORDS.put("দুঃখ", "😢😭😔🥺");
        EMOJI_KEYWORDS.put("sad", "😢😭😔🥺");
        EMOJI_KEYWORDS.put("রাগ", "😡🤬😤");
        EMOJI_KEYWORDS.put("angry", "😡🤬😤");
        EMOJI_KEYWORDS.put("বাংলাদেশ", "🇧🇩");
        EMOJI_KEYWORDS.put("bangladesh", "🇧🇩");
        EMOJI_KEYWORDS.put("মসজিদ", "🕌🕋🌙");
        EMOJI_KEYWORDS.put("mosque", "🕌🕋🌙");
        EMOJI_KEYWORDS.put("গাড়ি", "🚗🏍️🚕🚌🚚");
        EMOJI_KEYWORDS.put("car", "🚗🏍️🚕🚌🚚");
        EMOJI_KEYWORDS.put("তারা", "⭐🌟✨💫");
        EMOJI_KEYWORDS.put("star", "⭐🌟✨💫");
    }

    private List<EmojiItem> filteredEmojis() {
        List<EmojiItem> all = allEmojis();
        String q = emojiSearch.trim().toLowerCase(Locale.ROOT);
        List<EmojiItem> out = new ArrayList<>();
        if (!q.isEmpty()) {
            for (int c = 1; c < EMOJI_CATS.length; c++) {
                if (EMOJI_CATS[c].equals(q)) {
                    for (EmojiItem e : all) if (inCat(e.text, c)) out.add(e);
                    return out;
                }
            }
            String kw = EMOJI_KEYWORDS.get(q);
            if (kw != null) {
                Set<String> want = new HashSet<>();
                for (int i = 0; i < kw.length(); ) {
                    int cp = kw.codePointAt(i);
                    int len = Character.charCount(cp);
                    String e = kw.substring(i, i + len);
                    // absorb variation selector / ZWJ sequences loosely
                    want.add(e);
                    i += len;
                    if (i < kw.length() && kw.charAt(i) == '\uFE0F') i++;
                }
                for (EmojiItem e : all) {
                    if (want.contains(e.text.replace("\uFE0F", "")) || kw.contains(e.text)) out.add(e);
                }
                if (!out.isEmpty()) return out;
            }
            boolean hex = q.matches("[0-9a-f]{3,6}");
            for (EmojiItem e : all) {
                if (hex) {
                    String cpHex = Integer.toHexString(e.text.codePointAt(0));
                    if (cpHex.contains(q)) out.add(e);
                } else if (e.text.contains(emojiSearch.trim())) {
                    out.add(e);
                }
            }
            return out;
        }
        for (EmojiItem e : all) if (inCat(e.text, emojiCat)) out.add(e);
        return out;
    }

    private final Map<Integer, Bitmap> emojiCache = new HashMap<>();

    private Bitmap emojiBitmap(int index) {
        Bitmap cached = emojiCache.get(index);
        if (cached != null) return cached;
        try (InputStream in = getAssets().open(
                String.format(Locale.US, "emoji/e%03d.png", index))) {
            Bitmap bmp = BitmapFactory.decodeStream(in);
            if (bmp != null) emojiCache.put(index, bmp);
            return bmp;
        } catch (Exception e) {
            return null;
        }
    }

    private String bnDigits(int n) {
        String s = String.valueOf(n);
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) sb.append("০১২৩৪৫৬৭৮৯".charAt(c - '0'));
        return sb.toString();
    }

    private void handleEmojiTap(String e) {
        lastWasSpace = false;
        if (remixOn) {
            if (remixFirst == null) {
                remixFirst = e;
                Toast.makeText(this, "প্রথমটা " + e + " — এবার দ্বিতীয়টা বাছুন",
                        Toast.LENGTH_SHORT).show();
                rebuild();
                return;
            }
            String combo;
            boolean single1 = remixFirst.codePointCount(0, remixFirst.length()) <= 2;
            boolean single2 = e.codePointCount(0, e.length()) <= 2;
            combo = (single1 && single2) ? remixFirst + "\u200D" + e : remixFirst + e;
            remixFirst = null;
            commit(combo);
            saveRemix(combo);
            rebuild();
            return;
        }
        commit(e);
    }

    private void saveRemix(String combo) {
        List<String> list = remixRecents();
        list.remove(combo);
        list.add(0, combo);
        while (list.size() > 12) list.remove(list.size() - 1);
        StringBuilder sb = new StringBuilder();
        for (String s : list) { if (sb.length() > 0) sb.append("\u0001"); sb.append(s); }
        Prefs.get(this).edit().putString("remixRecents", sb.toString()).apply();
    }
    private List<String> remixRecents() {
        List<String> list = new ArrayList<>();
        String raw = Prefs.get(this).getString("remixRecents", "");
        if (raw != null && !raw.isEmpty())
            for (String s : raw.split("\u0001")) if (!s.isEmpty()) list.add(s);
        return list;
    }

    private void addEmoji() {
        // Header: count + remix toggle
        LinearLayout head = row(42);
        TextView title = new TextView(ctx());
        title.setText("ইমোজি " + bnDigits(emojiTotalCount()) + "+");
        title.setTextColor(fg());
        title.setTextSize(15 * Prefs.fontScale(this));
        title.setGravity(Gravity.CENTER_VERTICAL);
        title.setPadding(dp(8), 0, 0, 0);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 3f));
        head.addView(title);
        head.addView(key(remixOn ? "রিমিক্স ✓" : "রিমিক্স", 1.7f, true, v -> {
            remixOn = !remixOn;
            remixFirst = null;
            rebuild();
        }));
        root.addView(head);

        // Search field (type with ⌨ rows below, or paste an emoji / hex code)
        LinearLayout searchRow = new LinearLayout(ctx());
        searchRow.setOrientation(LinearLayout.HORIZONTAL);
        searchRow.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        panelText = emojiSearch;
        EditText search = panelField("খুঁজুন: হাসি / cat / 1f600", false);
        search.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 4f));
        searchRow.addView(search);
        Button go = panelButton("🔍 খুঁজো", v -> {
            emojiSearch = fieldText();
            fieldTyping = false;
            rebuild();
        });
        go.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1.6f));
        searchRow.addView(go);
        if (!emojiSearch.isEmpty()) {
            Button clear = panelButton("✕", v -> { emojiSearch = ""; panelText = ""; rebuild(); });
            clear.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 0.8f));
            searchRow.addView(clear);
        }
        root.addView(searchRow);

        // Categories
        HorizontalScrollView hsv = new HorizontalScrollView(ctx());
        hsv.setHorizontalScrollBarEnabled(false);
        hsv.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        LinearLayout cats = new LinearLayout(ctx());
        cats.setOrientation(LinearLayout.HORIZONTAL);
        for (int c = 0; c < EMOJI_CATS.length; c++) {
            final int cat = c;
            Button b = new Button(ctx());
            b.setText(EMOJI_CATS[c]);
            b.setAllCaps(false);
            b.setTextSize(14 * Prefs.fontScale(this));
            boolean sel = emojiCat == c && emojiSearch.isEmpty();
            b.setTextColor(sel ? 0xFF17191F : fg());
            GradientDrawable d = new GradientDrawable();
            d.setColor(sel ? Prefs.accent(this) : keyFace(keyBg()));
            d.setCornerRadius(dp(18));
            b.setBackground(d);
            b.setPadding(dp(14), dp(6), dp(14), dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, -2);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            b.setLayoutParams(lp);
            b.setOnClickListener(v -> {
                haptic();
                emojiCat = cat;
                emojiSearch = "";
                panelText = "";
                fieldTyping = false;
                rebuild();
            });
            cats.addView(b);
        }
        hsv.addView(cats);
        root.addView(hsv);

        // Remix recents / status
        if (remixOn) {
            root.addView(panelNote(remixFirst == null
                    ? "রিমিক্স: দুটো ইমোজি বাছুন, জোড়া হয়ে বসবে"
                    : "রিমিক্স: প্রথমটা " + remixFirst + " — দ্বিতীয়টা বাছুন"));
        }
        List<String> recents = remixRecents();
        if (!recents.isEmpty()) {
            LinearLayout rr = row(44);
            TextView lab = new TextView(ctx());
            lab.setText("রিমিক্স:");
            lab.setTextColor(fg());
            lab.setGravity(Gravity.CENTER_VERTICAL);
            lab.setLayoutParams(new LinearLayout.LayoutParams(-2, -1));
            rr.addView(lab);
            HorizontalScrollView rhsv = new HorizontalScrollView(ctx());
            rhsv.setHorizontalScrollBarEnabled(false);
            rhsv.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 1f));
            LinearLayout chips = new LinearLayout(ctx());
            chips.setOrientation(LinearLayout.HORIZONTAL);
            for (String combo : recents) {
                Button b = new Button(ctx());
                b.setText(combo);
                b.setAllCaps(false);
                b.setTextSize(18);
                b.setBackgroundColor(0x00000000);
                b.setPadding(dp(6), 0, dp(6), 0);
                b.setLayoutParams(new LinearLayout.LayoutParams(-2, -1));
                b.setOnClickListener(v -> { haptic(); commit(combo); });
                chips.addView(b);
            }
            rhsv.addView(chips);
            rr.addView(rhsv);
            root.addView(rr);
        }

        // Skin-tone row (long-press a hand/person emoji)
        if (toneBase != null) {
            LinearLayout tr = row(50);
            TextView lab = new TextView(ctx());
            lab.setText("রং:");
            lab.setTextColor(fg());
            lab.setGravity(Gravity.CENTER_VERTICAL);
            lab.setPadding(dp(8), 0, 0, 0);
            lab.setLayoutParams(new LinearLayout.LayoutParams(-2, -1));
            tr.addView(lab);
            String bare = toneBase.replace("\uFE0F", "");
            tr.addView(key(bare, 1f, false, v -> {
                commit(bare); toneBase = null; rebuild();
            }));
            for (String tone : SKIN_TONES) {
                final String toned = bare + tone;
                tr.addView(key(toned, 1f, false, v -> {
                    commit(toned); toneBase = null; rebuild();
                }));
            }
            tr.addView(key("✕", 0.8f, true, v -> { toneBase = null; rebuild(); }));
            root.addView(tr);
        }

        final List<EmojiItem> items = filteredEmojis();
        if (items.isEmpty()) {
            root.addView(panelNote("কিছু পাওয়া যায়নি — অন্য শব্দে খুঁজুন"));
        }
        GridView grid = new GridView(ctx());
        grid.setNumColumns(8);
        grid.setVerticalScrollBarEnabled(true);
        grid.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(fieldTyping ? 130 : 200)));
        GradientDrawable panel = new GradientDrawable();
        panel.setColor(keyFace(themeObj().light && !photoActive() ? 0xFFFBF8F1 : fnBg()));
        panel.setCornerRadius(dp(16));
        grid.setBackground(panel);
        grid.setPadding(dp(6), dp(6), dp(6), dp(6));
        grid.setAdapter(new BaseAdapter() {
            @Override public int getCount() { return items.size(); }
            @Override public Object getItem(int pos) { return items.get(pos); }
            @Override public long getItemId(int pos) { return pos; }
            @Override public View getView(int pos, View convert, ViewGroup parent) {
                EmojiItem item = items.get(pos);
                Bitmap bmp = item.pngIndex >= 0 ? emojiBitmap(item.pngIndex) : null;
                int cell = dp(46);
                if (bmp != null) {
                    ImageButton ib;
                    if (convert instanceof ImageButton) ib = (ImageButton) convert;
                    else ib = new ImageButton(ctx());
                    ib.setImageBitmap(bmp);
                    ib.setScaleType(ImageView.ScaleType.FIT_CENTER);
                    ib.setBackgroundColor(0x00000000);
                    ib.setPadding(dp(4), dp(4), dp(4), dp(4));
                    ib.setLayoutParams(new GridView.LayoutParams(-1, cell));
                    ib.setContentDescription(item.text);
                    ib.setOnClickListener(v -> { haptic(); keySound(); handleEmojiTap(item.text); });
                    ib.setOnLongClickListener(v -> emojiLongPress(item.text));
                    return ib;
                }
                Button b;
                if (convert instanceof Button) b = (Button) convert;
                else b = new Button(ctx());
                b.setText(item.text);
                b.setAllCaps(false);
                b.setTextSize(22);
                b.setTextColor(fg());
                b.setBackgroundColor(0x00000000);
                b.setPadding(0, 0, 0, 0);
                b.setMinWidth(0);
                b.setMinimumWidth(0);
                b.setLayoutParams(new GridView.LayoutParams(-1, cell));
                b.setOnClickListener(v -> { haptic(); keySound(); handleEmojiTap(item.text); });
                b.setOnLongClickListener(v -> emojiLongPress(item.text));
                return b;
            }
        });
        root.addView(grid);
        root.addView(panelNote("হাত/মানুষ ইমোজিতে লং-প্রেস = গায়ের রং বাছুন"));
    }

    private boolean emojiLongPress(String e) {
        if (skinCapable(e)) {
            haptic();
            toneBase = e;
            rebuild();
            return true;
        }
        return false;
    }

    // ---------- Clipboard (text + image) ----------

    private Bitmap loadBitmap(Uri uri, int maxPx) {
        try {
            BitmapFactory.Options bounds = new BitmapFactory.Options();
            bounds.inJustDecodeBounds = true;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                if (in == null) return null;
                BitmapFactory.decodeStream(in, null, bounds);
            }
            int sample = 1;
            while (bounds.outWidth / sample > maxPx || bounds.outHeight / sample > maxPx) sample *= 2;
            BitmapFactory.Options opts = new BitmapFactory.Options();
            opts.inSampleSize = sample;
            try (InputStream in = getContentResolver().openInputStream(uri)) {
                return in == null ? null : BitmapFactory.decodeStream(in, null, opts);
            }
        } catch (Throwable t) { return null; }
    }

    private void addClipboard() {
        root.addView(panelHeader("📋 ক্লিপবোর্ড", false));
        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        // Image clip?
        Uri imageUri = null;
        if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null) {
            ClipData clip = cm.getPrimaryClip();
            for (int i = 0; i < clip.getItemCount(); i++) {
                Uri u = clip.getItemAt(i).getUri();
                if (u != null) { imageUri = u; break; }
            }
        }
        if (imageUri != null) {
            final Uri uri = imageUri;
            Bitmap thumb = loadBitmap(uri, 480);
            if (thumb != null) {
                ImageView iv = new ImageView(ctx());
                iv.setImageBitmap(thumb);
                iv.setScaleType(ImageView.ScaleType.CENTER_CROP);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, dp(120));
                lp.setMargins(dp(6), dp(4), dp(6), dp(4));
                iv.setLayoutParams(lp);
                root.addView(iv);
            }
            root.addView(panelNote("ছবি কপি করা আছে — কিবোর্ড দিয়ে সরাসরি বসানো যায় না, শেয়ার করুন"));
            root.addView(panelButton("🖼 ছবিটা শেয়ার করুন", v -> {
                try {
                    Intent send = new Intent(Intent.ACTION_SEND);
                    send.setType("image/*");
                    send.putExtra(Intent.EXTRA_STREAM, uri);
                    send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                    Intent chooser = Intent.createChooser(send, "ছবি শেয়ার করুন");
                    chooser.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(chooser);
                } catch (Exception e) {
                    Toast.makeText(this, "শেয়ার করা যাচ্ছে না", Toast.LENGTH_SHORT).show();
                }
            }));
        }

        List<String> items = new ArrayList<>();
        String pinned = Prefs.get(this).getString("pinnedClip", "");
        if (pinned != null && !pinned.isEmpty()) items.add("📌 " + pinned);
        if (cm != null && cm.hasPrimaryClip() && cm.getPrimaryClip() != null) {
            for (int i = 0; i < cm.getPrimaryClip().getItemCount(); i++) {
                CharSequence t = cm.getPrimaryClip().getItemAt(i).coerceToText(this);
                if (t != null && t.length() > 0) {
                    items.add(t.toString());
                    saveClip(t.toString());
                }
            }
        }
        String history = Prefs.get(this).getString("clipHistory", "");
        if (history != null && !history.isEmpty())
            for (String h : history.split("\u0001"))
                if (!h.isEmpty() && !items.contains(h)) items.add(h);
        if (items.isEmpty()) {
            if (imageUri == null)
                root.addView(panelNote("ক্লিপবোর্ড খালি — কিছু কপি করলে এখানে দেখাবে"));
            return;
        }
        ScrollView sv = new ScrollView(ctx());
        sv.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(170)));
        LinearLayout col = new LinearLayout(ctx()); col.setOrientation(LinearLayout.VERTICAL);
        for (String item : items) {
            String clean = item.startsWith("📌 ") ? item.substring(3) : item;
            Button b = new Button(ctx()); b.setText(item); b.setAllCaps(false); b.setTextColor(fg());
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            b.setBackground(keyDrawable(keyFace(keyBg())));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            b.setLayoutParams(lp);
            b.setPadding(dp(12), dp(10), dp(12), dp(10));
            b.setOnClickListener(v -> { haptic(); commit(clean); backToText(); });
            b.setOnLongClickListener(v -> {
                Prefs.get(this).edit().putString("pinnedClip", clean).apply();
                Toast.makeText(this, "পিন করা হলো 📌", Toast.LENGTH_SHORT).show(); rebuild(); return true;
            });
            col.addView(b);
        }
        sv.addView(col); root.addView(sv);
        root.addView(panelNote("লং-প্রেস = পিন"));
    }

    private void saveClip(String text) {
        if (text == null || text.trim().isEmpty()) return;
        String history = Prefs.get(this).getString("clipHistory", "");
        List<String> list = new ArrayList<>();
        list.add(text);
        if (history != null && !history.isEmpty())
            for (String h : history.split("\u0001"))
                if (!h.equals(text) && list.size() < 50) list.add(h);
        StringBuilder sb = new StringBuilder();
        for (String s : list) { if (sb.length() > 0) sb.append("\u0001"); sb.append(s); }
        Prefs.get(this).edit().putString("clipHistory", sb.toString()).apply();
    }

    // ---------- Tools ----------

    private void launchToolActivity(String className) {
        try {
            Intent i = new Intent();
            i.setClassName(getPackageName(), className);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "এই টুলটা শীঘ্রই আসছে", Toast.LENGTH_SHORT).show();
        }
    }

    private void addTools() {
        root.addView(panelHeader("🧰 টুলস", false));
        String snowState = Prefs.snowfall(this) ? "চালু" : "বন্ধ";
        String oh = Prefs.oneHand(this);
        String ohState = "left".equals(oh) ? "বাম" : "right".equals(oh) ? "ডান" : "বন্ধ";
        Object[][] tools = {
            {"🧮\nক্যালকুলেটর", (Runnable) () -> openPanel(Mode.CALC)},
            {"🔍\nসার্চ", (Runnable) () -> openPanel(Mode.SEARCH)},
            {"🔁\nরিপিটার", (Runnable) () -> openPanel(Mode.REPEATER)},
            {"💬\nকুইক মেসেজ", (Runnable) () -> openPanel(Mode.QUICK)},
            {"🤖\nAI রিপ্লাই", (Runnable) () -> openPanel(Mode.AI)},
            {"🖼\nস্টিকার", (Runnable) () -> launchToolActivity("com.eshan.bornix.StickerActivity")},
            {"✏️\nহাতে আঁকা", (Runnable) () -> launchToolActivity("com.eshan.bornix.DrawActivity")},
            {"❄️\nতুষারপাত: " + snowState, (Runnable) () -> {
                Prefs.get(this).edit().putBoolean("snowfall", !Prefs.snowfall(this)).apply();
                rebuild();
            }},
            {"👆\nএক-হাত: " + ohState, (Runnable) this::cycleOneHand},
        };
        for (int i = 0; i < tools.length; i += 3) {
            LinearLayout r = row(64);
            for (int j = i; j < Math.min(i + 3, tools.length); j++) {
                final Runnable action = (Runnable) tools[j][1];
                Button b = key((String) tools[j][0], 1f, false, v -> action.run());
                b.setTextSize(14 * Prefs.fontScale(this));
                r.addView(b);
            }
            root.addView(r);
        }
    }

    // ---------- Calculator ----------

    private void addCalc() {
        root.addView(panelHeader("🧮 ক্যালকুলেটর", false));
        calcDisplay = new TextView(ctx());
        calcDisplay.setText(calcExpr.isEmpty() ? "0" : calcExpr);
        calcDisplay.setTextColor(fg());
        calcDisplay.setTextSize(26);
        calcDisplay.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        calcDisplay.setBackground(keyDrawable(keyFace(keyBg())));
        calcDisplay.setPadding(dp(14), dp(10), dp(14), dp(10));
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, dp(58));
        dlp.setMargins(dp(3), dp(3), dp(3), dp(3));
        calcDisplay.setLayoutParams(dlp);
        root.addView(calcDisplay);

        String[][] pad = {
            {"C", "⌫", "%", "÷"},
            {"7", "8", "9", "×"},
            {"4", "5", "6", "-"},
            {"1", "2", "3", "+"},
            {"√", "0", ".", "x²"},
        };
        for (String[] rowKeys : pad) {
            LinearLayout r = row(50);
            for (String k : rowKeys) {
                final String kk = k;
                boolean fn = !k.matches("[0-9.]");
                r.addView(key(k, 1f, fn, v -> calcKey(kk)));
            }
            root.addView(r);
        }
        LinearLayout actions = row(52);
        actions.addView(key("=", 1.4f, true, v -> calcEquals()));
        actions.addView(key("বসাও", 1.4f, true, v -> {
            String res = calcResultText();
            if (res != null) { commit(res); backToText(); }
        }));
        actions.addView(key("কপি", 1f, true, v -> {
            String res = calcResultText();
            if (res != null) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Bornix", res));
                Toast.makeText(this, "কপি হলো: " + res, Toast.LENGTH_SHORT).show();
            }
        }));
        root.addView(actions);
    }

    private void calcRefresh() {
        if (calcDisplay != null)
            calcDisplay.setText(calcExpr.isEmpty() ? "0" : calcExpr);
    }
    private void calcKey(String k) {
        switch (k) {
            case "C": calcExpr = ""; break;
            case "⌫":
                if (!calcExpr.isEmpty()) calcExpr = calcExpr.substring(0, calcExpr.length() - 1);
                break;
            case "x²": calcExpr += "²"; break;
            case "√": calcExpr += "√"; break;
            default: calcExpr += k; break;
        }
        calcRefresh();
    }
    private String formatNum(double v) {
        if (Double.isNaN(v) || Double.isInfinite(v)) return null;
        if (v == Math.rint(v) && Math.abs(v) < 1e15)
            return String.valueOf((long) v);
        String s = String.format(Locale.US, "%.10f", v);
        s = s.replaceAll("0+$", "").replaceAll("\\.$", "");
        return s;
    }
    private String calcResultText() {
        try {
            double v = new CalcParser(calcExpr).parse();
            String s = formatNum(v);
            if (s == null) throw new IllegalArgumentException();
            return s;
        } catch (Exception e) {
            Toast.makeText(this, "হিসাবটা ঠিক নেই", Toast.LENGTH_SHORT).show();
            return null;
        }
    }
    private void calcEquals() {
        String res = calcResultText();
        if (res != null) { calcExpr = res; calcRefresh(); }
    }

    /** Tiny safe arithmetic parser: + - × ÷ % √ ² parentheses, unary minus. */
    private static final class CalcParser {
        private final String s; private int pos;
        CalcParser(String s) { this.s = s.replace(" ", ""); }
        double parse() {
            if (s.isEmpty()) throw new IllegalArgumentException();
            double v = expr();
            if (pos != s.length()) throw new IllegalArgumentException();
            return v;
        }
        private char peek() { return pos < s.length() ? s.charAt(pos) : '\0'; }
        private double expr() {
            double v = term();
            while (peek() == '+' || peek() == '-') {
                char op = s.charAt(pos++);
                double rhs = term();
                v = op == '+' ? v + rhs : v - rhs;
            }
            return v;
        }
        private double term() {
            double v = factor();
            while (peek() == '×' || peek() == '÷' || peek() == '*' || peek() == '/') {
                char op = s.charAt(pos++);
                double rhs = factor();
                if ((op == '÷' || op == '/') && rhs == 0) throw new IllegalArgumentException();
                v = (op == '×' || op == '*') ? v * rhs : v / rhs;
            }
            return v;
        }
        private double factor() {
            if (peek() == '-') { pos++; return -factor(); }
            if (peek() == '+') { pos++; return factor(); }
            if (peek() == '√') { pos++; return Math.sqrt(factor()); }
            double v = primary();
            while (peek() == '²' || peek() == '%') {
                char op = s.charAt(pos++);
                v = op == '²' ? v * v : v / 100.0;
            }
            return v;
        }
        private double primary() {
            if (peek() == '(') {
                pos++;
                double v = expr();
                if (peek() != ')') throw new IllegalArgumentException();
                pos++;
                return v;
            }
            int start = pos;
            boolean dot = false;
            while (pos < s.length()) {
                char c = s.charAt(pos);
                if (Character.isDigit(c)) pos++;
                else if (c == '.' && !dot) { dot = true; pos++; }
                else break;
            }
            if (start == pos) throw new IllegalArgumentException();
            return Double.parseDouble(s.substring(start, pos));
        }
    }

    // ---------- Search ----------

    private void openUrl(String url) {
        try {
            Intent i = new Intent(Intent.ACTION_VIEW, Uri.parse(url));
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(i);
        } catch (Exception e) {
            Toast.makeText(this, "খোলা যাচ্ছে না", Toast.LENGTH_SHORT).show();
        }
    }

    private void addSearch() {
        root.addView(panelHeader("🔍 সার্চ", true));
        root.addView(panelField("যা খুঁজতে চান লিখুন", false));
        root.addView(panelButton("সিলেক্ট করা লেখা নিন", v -> {
            InputConnection ic = getCurrentInputConnection();
            CharSequence sel = ic != null ? ic.getSelectedText(0) : null;
            if (sel != null && sel.length() > 0) setFieldText(sel.toString());
            else Toast.makeText(this, "কোনো লেখা সিলেক্ট করা নেই", Toast.LENGTH_SHORT).show();
        }));
        String[][] engines = {
            {"Google", "https://www.google.com/search?q="},
            {"YouTube", "https://www.youtube.com/results?search_query="},
            {"Facebook", "https://www.facebook.com/search/top/?q="},
            {"Wikipedia", "https://bn.wikipedia.org/wiki/Special:Search?search="},
        };
        for (int i = 0; i < engines.length; i += 2) {
            LinearLayout r = row(52);
            for (int j = i; j < Math.min(i + 2, engines.length); j++) {
                final String base = engines[j][1];
                r.addView(key(engines[j][0], 1f, true, v -> {
                    String q = fieldText().trim();
                    if (q.isEmpty()) {
                        Toast.makeText(this, "আগে কিছু লিখুন", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    try { openUrl(base + URLEncoder.encode(q, "UTF-8")); }
                    catch (Exception ignored) {}
                }));
            }
            root.addView(r);
        }
    }

    // ---------- Repeater ----------

    private void addRepeater() {
        root.addView(panelHeader("🔁 রিপিটার", true));
        root.addView(panelField("যা বারবার বসাতে চান", true));
        LinearLayout countRow = row(50);
        countRow.addView(key("−", 1f, true, v -> {
            repeaterCount = Math.max(1, repeaterCount - 1); rebuild();
        }));
        TextView count = new TextView(ctx());
        count.setText(bnDigits(repeaterCount) + " বার");
        count.setTextColor(fg());
        count.setTextSize(17);
        count.setGravity(Gravity.CENTER);
        count.setLayoutParams(new LinearLayout.LayoutParams(0, -1, 2f));
        countRow.addView(count);
        countRow.addView(key("+", 1f, true, v -> {
            repeaterCount = Math.min(50, repeaterCount + 1); rebuild();
        }));
        root.addView(countRow);

        LinearLayout caseRow = row(48);
        caseRow.addView(key("UPPER", 1f, true, v ->
                setFieldText(fieldText().toUpperCase(Locale.ROOT))));
        caseRow.addView(key("lower", 1f, true, v ->
                setFieldText(fieldText().toLowerCase(Locale.ROOT))));
        caseRow.addView(key("Title", 1f, true, v -> setFieldText(titleCase(fieldText()))));
        root.addView(caseRow);

        root.addView(panelButton("বসাও (" + bnDigits(repeaterCount) + " বার)", v -> {
            String text = fieldText();
            if (text.isEmpty()) {
                Toast.makeText(this, "আগে কিছু লিখুন", Toast.LENGTH_SHORT).show();
                return;
            }
            String sep = text.codePointCount(0, text.length()) > 1
                    && !text.endsWith(" ") && !text.endsWith("\n") ? " " : "";
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < repeaterCount; i++) {
                if (i > 0) sb.append(sep);
                sb.append(text);
            }
            commit(sb.toString());
            backToText();
        }));
    }

    private String titleCase(String s) {
        StringBuilder sb = new StringBuilder();
        boolean start = true;
        for (char c : s.toCharArray()) {
            if (Character.isWhitespace(c)) { start = true; sb.append(c); }
            else if (start) { sb.append(Character.toUpperCase(c)); start = false; }
            else sb.append(Character.toLowerCase(c));
        }
        return sb.toString();
    }

    // ---------- Quick messages ----------

    private void addQuick() {
        root.addView(panelHeader("💬 কুইক মেসেজ", false));
        List<String> msgs = new ArrayList<>();
        String custom = Prefs.quickMessages(this);
        if (!custom.isEmpty())
            for (String line : custom.split("\n"))
                if (!line.trim().isEmpty()) msgs.add(line.trim());
        String[] presets = {
            "আসসালামু আলাইকুম", "ওয়ালাইকুমুস সালাম", "কেমন আছেন?", "আলহামদুলিল্লাহ, ভালো আছি",
            "ধন্যবাদ", "জাযাকাল্লাহু খাইরান", "ঠিক আছে", "আসছি", "পরে কথা হবে",
            "শুভ সকাল", "শুভ রাত্রি", "ইনশাআল্লাহ", "মাশাআল্লাহ", "দুঃখিত", "একটু অপেক্ষা করুন"
        };
        for (String p : presets) if (!msgs.contains(p)) msgs.add(p);
        ScrollView sv = new ScrollView(ctx());
        sv.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(216)));
        LinearLayout col = new LinearLayout(ctx());
        col.setOrientation(LinearLayout.VERTICAL);
        for (String m : msgs) {
            Button b = panelButton(m, v -> { commit(m); backToText(); });
            b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            col.addView(b);
        }
        sv.addView(col);
        root.addView(sv);
        root.addView(panelNote("নিজের মেসেজ অ্যাপ সেটিংসে যোগ করা যায়"));
    }

    // ---------- AI reply (Gemini, user-initiated only) ----------

    private void addAi() {
        root.addView(panelHeader("🤖 AI রিপ্লাই", true));
        if (Prefs.geminiKey(this).isEmpty()) {
            root.addView(panelNote("AI ব্যবহার করতে অ্যাপ সেটিংসে আপনার Gemini API key যোগ করুন। "
                    + "key ছাড়া এই টুল কাজ করবে না।"));
            root.addView(panelButton("⚙ অ্যাপ সেটিংস খুলুন", v -> {
                Intent i = new Intent(this, MainActivity.class);
                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                startActivity(i);
            }));
            return;
        }
        root.addView(panelField("কী লিখতে চান? যেমন: বন্ধুকে জন্মদিনের শুভেচ্ছা", true));
        root.addView(panelButton(aiLoading ? "⏳ লিখছে…" : "✨ তৈরি করুন", v -> {
            if (!aiLoading) runGemini(fieldText().trim());
        }));
        ScrollView sv = new ScrollView(ctx());
        sv.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(110)));
        aiResultView = new TextView(ctx());
        aiResultView.setText(aiResult.isEmpty() ? "AI-এর উত্তর এখানে দেখাবে" : aiResult);
        aiResultView.setTextColor(fg());
        aiResultView.setTextSize(15);
        aiResultView.setPadding(dp(12), dp(10), dp(12), dp(10));
        aiResultView.setBackground(keyDrawable(keyFace(keyBg())));
        sv.addView(aiResultView);
        root.addView(sv);
        root.addView(panelButton("বসাও", v -> {
            if (!aiResult.isEmpty()) { commit(aiResult); backToText(); }
            else Toast.makeText(this, "আগে উত্তর তৈরি করুন", Toast.LENGTH_SHORT).show();
        }));
    }

    private static String jsonEscape(String s) {
        StringBuilder sb = new StringBuilder();
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default:
                    if (c < 0x20) sb.append(String.format(Locale.US, "\\u%04x", (int) c));
                    else sb.append(c);
            }
        }
        return sb.toString();
    }

    private static String extractJsonText(String json) {
        int idx = json.indexOf("\"text\"");
        if (idx < 0) return null;
        int colon = json.indexOf(':', idx);
        if (colon < 0) return null;
        int start = json.indexOf('"', colon);
        if (start < 0) return null;
        StringBuilder sb = new StringBuilder();
        for (int i = start + 1; i < json.length(); i++) {
            char c = json.charAt(i);
            if (c == '\\' && i + 1 < json.length()) {
                char n = json.charAt(++i);
                switch (n) {
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'u':
                        if (i + 4 < json.length()) {
                            try {
                                sb.append((char) Integer.parseInt(json.substring(i + 1, i + 5), 16));
                                i += 4;
                            } catch (NumberFormatException ignored) {}
                        }
                        break;
                    default: sb.append(n); break;
                }
            } else if (c == '"') {
                return sb.toString();
            } else sb.append(c);
        }
        return sb.toString();
    }

    private void runGemini(String prompt) {
        if (prompt.isEmpty()) {
            Toast.makeText(this, "আগে কিছু লিখুন", Toast.LENGTH_SHORT).show();
            return;
        }
        String key = Prefs.geminiKey(this);
        aiLoading = true;
        if (aiResultView != null) aiResultView.setText("⏳ লিখছে…");
        new Thread(() -> {
            String result;
            HttpURLConnection conn = null;
            try {
                URL url = new URL("https://generativelanguage.googleapis.com/v1beta/"
                        + "models/gemini-1.5-flash:generateContent");
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("POST");
                conn.setConnectTimeout(15000);
                conn.setReadTimeout(30000);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setRequestProperty("x-goog-api-key", key);
                String body = "{\"contents\":[{\"parts\":[{\"text\":\""
                        + jsonEscape(prompt) + "\"}]}]}";
                try (OutputStream os = conn.getOutputStream()) {
                    os.write(body.getBytes(StandardCharsets.UTF_8));
                }
                int code = conn.getResponseCode();
                InputStream in = code >= 200 && code < 300
                        ? conn.getInputStream() : conn.getErrorStream();
                StringBuilder sb = new StringBuilder();
                if (in != null) {
                    try (BufferedReader br = new BufferedReader(
                            new InputStreamReader(in, StandardCharsets.UTF_8))) {
                        String line;
                        while ((line = br.readLine()) != null) sb.append(line);
                    }
                }
                if (code >= 200 && code < 300) {
                    String text = extractJsonText(sb.toString());
                    result = text != null && !text.trim().isEmpty()
                            ? text.trim() : "উত্তর পাওয়া যায়নি, আবার চেষ্টা করুন";
                } else {
                    result = "AI সার্ভারে সমস্যা (কোড " + code + ") — key ঠিক আছে কিনা দেখুন";
                }
            } catch (Exception e) {
                result = "ইন্টারনেট সংযোগ পাওয়া যাচ্ছে না";
            } finally {
                if (conn != null) conn.disconnect();
            }
            final String finalResult = result;
            if (root != null) root.post(() -> {
                aiLoading = false;
                aiResult = finalResult;
                if (aiResultView != null) aiResultView.setText(finalResult);
                rebuild();
            });
        }).start();
    }

    // ---------- Bottom row & typing ----------

    private Button backspaceKey(float w) {
        Button b = keyColored("⌫", w, 0xFFF5F1E8, 0xFF17191F, v -> backspace());
        b.setOnLongClickListener(v -> { for (int i = 0; i < 10; i++) backspace(); return true; });
        return b;
    }

    private LinearLayout bottomRow() {
        LinearLayout r = row(56);
        r.addView(keyColored(mode == Mode.SYMBOLS ? "ABC" : "?123", 1.6f, 0xFFD93A2B, 0xFFFFFFFF, v -> {
            commitComposing();
            if (mode == Mode.SYMBOLS) mode = lastTextMode;
            else { if (isTextMode(mode)) lastTextMode = mode; mode = Mode.SYMBOLS; }
            fieldTyping = false;
            rebuild();
        }));
        r.addView(keyColored(",", 1f, 0xFFF5F1E8, 0xFF17191F, v -> typeText(",")));
        Button space = keyColored(layoutName(), 4.5f, 0xFF1C1E24, Prefs.accent(this), v -> space());
        if (themeObj().palette == null) space.setTextColor(Prefs.accent(this));
        space.setOnLongClickListener(v -> { cycleLayout(); return true; });
        r.addView(space);
        r.addView(keyColored(".", 1f, 0xFF1C1E24, 0xFFF5F1E8, v -> typeText(".")));
        Button enter = keyColored("↵", 1.6f, 0xFFD93A2B, 0xFFFFFFFF, v -> enter());
        if (themeObj().palette == null) {
            enter.setBackground(keyDrawable(keyFace(Prefs.accent(this))));
            enter.setTextColor(Prefs.accent(this) == 0xFFE2B438 ? 0xFF17191F : 0xFFFFFFFF);
        }
        r.addView(enter);
        return r;
    }

    private void insertIntoField(String s) {
        if (activeField == null) { panelText += s; return; }
        int start = Math.max(0, activeField.getSelectionStart());
        int end = Math.max(start, activeField.getSelectionEnd());
        activeField.getText().replace(start, end, s);
        activeField.setSelection(start + s.length());
        panelText = activeField.getText().toString();
    }

    private void typeText(String s) {
        lastWasSpace = false;
        if (fieldTyping && !isTextMode(mode)) {
            insertIntoField(s);
            if (shift && !caps) { shift = false; rebuild(); }
            return;
        }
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
        if (fieldTyping && !isTextMode(mode)) { insertIntoField(" "); return; }
        long now = System.currentTimeMillis();
        // Double-space দাঁড়ি in Bangla modes: "word␣␣" -> "word। "
        if (Prefs.doubleSpaceDari(this) && isBanglaMode(mode)
                && composing.length() == 0 && lastWasSpace && now - lastSpaceAt < 600) {
            InputConnection ic = getCurrentInputConnection();
            if (ic != null) {
                CharSequence before = ic.getTextBeforeCursor(2, 0);
                if (before != null && before.length() == 2
                        && before.charAt(1) == ' '
                        && before.charAt(0) != ' ' && before.charAt(0) != '\n') {
                    ic.deleteSurroundingText(1, 0);
                    commit("। ");
                    lastWasSpace = false;
                    return;
                }
            }
        }
        if (composing.length() > 0) { commitComposing(); commit(" "); rebuild(); }
        else commit(" ");
        lastWasSpace = true;
        lastSpaceAt = now;
        if (pendingCap && mode == Mode.EN) { pendingCap = false; shift = true; rebuild(); }
    }

    private void enter() {
        lastWasSpace = false;
        if (fieldTyping && !isTextMode(mode)) { insertIntoField("\n"); return; }
        commitComposing();
        InputConnection ic = getCurrentInputConnection();
        if (ic != null) ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER));
        if (ic != null) ic.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
        if (Prefs.autoCap(this) && mode == Mode.EN) { shift = true; rebuild(); }
    }

    private void backspace() {
        lastWasSpace = false;
        if (fieldTyping && !isTextMode(mode) && activeField != null) {
            int start = activeField.getSelectionStart();
            int end = activeField.getSelectionEnd();
            if (start != end) activeField.getText().delete(Math.min(start, end), Math.max(start, end));
            else if (start > 0) activeField.getText().delete(start - 1, start);
            panelText = activeField.getText().toString();
            return;
        }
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
