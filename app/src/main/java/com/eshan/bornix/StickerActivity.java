package com.eshan.bornix;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.text.Editable;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextWatcher;
import android.view.Gravity;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.io.FileInputStream;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Bornix sticker maker — original code. Text + emoji sticker, PNG/GIF export. */
public class StickerActivity extends Activity {
    private static final int BG = 0xFF050607;
    private static final int CARD = 0xFF121317;
    private static final int CARD2 = 0xFF1A1C21;
    private static final int TEXT = 0xFFF2EFE9;
    private static final int MUTED = 0xFF9A958C;
    private static final int SIZE = 512;

    private static final String[] EMOJIS = {
        "😀", "😂", "🥰", "😎", "🤔", "😴", "🔥", "❤️", "👍", "🎉",
        "😭", "😡", "🥺", "🤣", "😍", "🙏", "💯", "✨", "🌙", "⭐"
    };
    private static final int[] BG_COLORS = {
        0xFF1C1E24, 0xFFC23636, 0xFF2A6FDB, 0xFF00A86B, 0xFFE2B438,
        0xFF9B5DE5, 0xFFFF7BAC, 0xFFF5F1E8
    };
    private static final String[] BG_NAMES = {
        "কালো", "লাল", "নীল", "সবুজ", "হলুদ", "বেগুনি", "গোলাপি", "সাদা"
    };
    private static final int[] TEXT_COLORS = {
        0xFFFFFFFF, 0xFF17191F, 0xFFE2B438, 0xFFC23636, 0xFF2EE6D6
    };
    private static final String[] TEXT_NAMES = {"সাদা", "কালো", "হলুদ", "লাল", "আকুয়া"};

    private EditText input;
    private ImageView preview;
    private String bigEmoji = "😀";
    private int bgColor = BG_COLORS[0];
    private int textColor = TEXT_COLORS[0];
    private final Button[] bgButtons = new Button[BG_COLORS.length];
    private final Button[] textButtons = new Button[TEXT_COLORS.length];

    private int dp(float v) { return Math.round(v * getResources().getDisplayMetrics().density); }

    private android.graphics.drawable.GradientDrawable rounded(int color, float r, int stroke, int sw) {
        android.graphics.drawable.GradientDrawable d = new android.graphics.drawable.GradientDrawable();
        d.setColor(color);
        d.setCornerRadius(dp(r));
        if (sw > 0) d.setStroke(dp(sw), stroke);
        return d;
    }

    private TextView label(String s, int size, int color) {
        TextView t = new TextView(this);
        t.setText(s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setPadding(0, dp(6), 0, dp(6));
        return t;
    }

    private Button pill(String s) {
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

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        ScrollView sv = new ScrollView(this);
        sv.setBackgroundColor(BG);
        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(dp(18), dp(18), dp(18), dp(18));
        sv.addView(col);

        TextView title = label("🎨 স্টিকার বানাও", 26, TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(title);
        col.addView(label("লেখা + ইমোজি দিয়ে নিজের স্টিকার বানিয়ে সেভ/শেয়ার করো।", 14, MUTED));

        input = new EditText(this);
        input.setHint("স্টিকারের লেখা লেখো…");
        input.setTextSize(18);
        input.setTextColor(TEXT);
        input.setHintTextColor(MUTED);
        input.setMinLines(2);
        input.setGravity(Gravity.TOP);
        input.setPadding(dp(16), dp(14), dp(16), dp(14));
        input.setBackground(rounded(CARD, 24, 0xFF262A33, 1));
        input.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int c, int d) {}
            public void onTextChanged(CharSequence s, int a, int c, int d) {}
            public void afterTextChanged(Editable s) { refreshPreview(); }
        });
        col.addView(input);

        col.addView(label("ইমোজি বেছে নাও (চাপ দিলে লেখায় যোগ হবে)", 14, MUTED));
        HorizontalScrollView hsv = new HorizontalScrollView(this);
        LinearLayout emojiRow = new LinearLayout(this);
        emojiRow.setOrientation(LinearLayout.HORIZONTAL);
        for (String e : EMOJIS) {
            Button eb = new Button(this);
            eb.setText(e);
            eb.setTextSize(24);
            eb.setAllCaps(false);
            eb.setBackground(rounded(CARD, 16, 0xFF262A33, 1));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(56), dp(56));
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            eb.setLayoutParams(lp);
            eb.setOnClickListener(v -> {
                bigEmoji = e;
                input.append(e);
                refreshPreview();
            });
            emojiRow.addView(eb);
        }
        hsv.addView(emojiRow);
        col.addView(hsv);

        col.addView(label("পেছনের রং", 14, MUTED));
        col.addView(colorRow(BG_COLORS, BG_NAMES, bgButtons, true));
        col.addView(label("লেখার রং", 14, MUTED));
        col.addView(colorRow(TEXT_COLORS, TEXT_NAMES, textButtons, false));

        preview = new ImageView(this);
        preview.setAdjustViewBounds(true);
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(-1, dp(320));
        plp.setMargins(0, dp(12), 0, dp(12));
        preview.setLayoutParams(plp);
        col.addView(preview);

        Button savePng = pill("PNG সেভ করো (গ্যালারিতে)");
        savePng.setOnClickListener(v -> {
            Uri uri = saveBitmapPng(renderSticker(0, 1f));
            toast(uri != null ? "স্টিকার সেভ হয়েছে ✅" : "সেভ হয়নি, আবার চেষ্টা করো");
        });
        col.addView(savePng);

        Button sharePng = pill("PNG শেয়ার করো");
        sharePng.setOnClickListener(v -> {
            Uri uri = saveBitmapPng(renderSticker(0, 1f));
            if (uri != null) share(uri, "image/png");
            else toast("শেয়ার করা যায়নি");
        });
        col.addView(sharePng);

        Button saveGif = pill("GIF সেভ করো (নাচুনে ইমোজি)");
        saveGif.setOnClickListener(v -> makeGif(false));
        col.addView(saveGif);

        Button shareGif = pill("GIF শেয়ার করো");
        shareGif.setOnClickListener(v -> makeGif(true));
        col.addView(shareGif);

        setContentView(sv);
        refreshColorRows();
        refreshPreview();
    }

    private LinearLayout colorRow(int[] colors, String[] names, Button[] holder, boolean isBg) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < colors.length; i++) {
            final int idx = i;
            Button cb = new Button(this);
            cb.setAllCaps(false);
            cb.setTextSize(12);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            cb.setLayoutParams(lp);
            cb.setOnClickListener(v -> {
                if (isBg) bgColor = colors[idx]; else textColor = colors[idx];
                refreshColorRows();
                refreshPreview();
            });
            holder[i] = cb;
            row.addView(cb);
        }
        return row;
    }

    private void refreshColorRows() {
        for (int i = 0; i < BG_COLORS.length; i++) {
            if (bgButtons[i] == null) continue;
            boolean sel = BG_COLORS[i] == bgColor;
            bgButtons[i].setBackground(rounded(BG_COLORS[i], 14, 0xFFFFFFFF, sel ? 3 : 1));
            bgButtons[i].setText(sel ? "✓" : "");
            bgButtons[i].setTextColor(BG_COLORS[i] == 0xFFF5F1E8 || BG_COLORS[i] == 0xFFE2B438
                    ? 0xFF17191F : Color.WHITE);
        }
        for (int i = 0; i < TEXT_COLORS.length; i++) {
            if (textButtons[i] == null) continue;
            boolean sel = TEXT_COLORS[i] == textColor;
            textButtons[i].setBackground(rounded(TEXT_COLORS[i], 14, 0xFF9A958C, sel ? 3 : 1));
            textButtons[i].setText(sel ? "✓" : "");
            textButtons[i].setTextColor(TEXT_COLORS[i] == 0xFFFFFFFF || TEXT_COLORS[i] == 0xFFE2B438
                    ? 0xFF17191F : Color.WHITE);
        }
    }

    private void refreshPreview() {
        try { preview.setImageBitmap(renderSticker(0, 1f)); } catch (Exception ignored) {}
    }

    /** Renders the sticker. bounceY/scale animate the big emoji for GIF frames. */
    private Bitmap renderSticker(float bounceY, float scale) {
        Bitmap bmp = Bitmap.createBitmap(SIZE, SIZE, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bmp);
        Paint bgPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        bgPaint.setColor(bgColor);
        canvas.drawRoundRect(new RectF(6, 6, SIZE - 6, SIZE - 6), 64, 64, bgPaint);

        // Big emoji, bouncing/scaling for GIF frames.
        Paint emojiPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        emojiPaint.setTextAlign(Paint.Align.CENTER);
        emojiPaint.setTextSize(150f * scale);
        canvas.drawText(bigEmoji, SIZE / 2f, 205f + bounceY, emojiPaint);

        String text = input == null ? "" : input.getText().toString().trim();
        if (text.isEmpty()) text = "Bornix স্টিকার";
        TextPaint tp = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        tp.setColor(textColor);
        tp.setTextSize(52f);
        tp.setTypeface(Typeface.DEFAULT_BOLD);
        StaticLayout layout = StaticLayout.Builder
                .obtain(text, 0, text.length(), tp, SIZE - 80)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setLineSpacing(0, 1.15f)
                .build();
        canvas.save();
        canvas.translate(40, 270);
        layout.draw(canvas);
        canvas.restore();
        return bmp;
    }

    private Uri insertMedia(String name, String mime) {
        ContentValues values = new ContentValues();
        values.put(MediaStore.MediaColumns.DISPLAY_NAME, name);
        values.put(MediaStore.MediaColumns.MIME_TYPE, mime);
        if (Build.VERSION.SDK_INT >= 29) {
            values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Bornix");
            values.put(MediaStore.MediaColumns.IS_PENDING, 1);
        }
        return getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
    }

    private void finishPending(Uri uri) {
        if (Build.VERSION.SDK_INT >= 29) {
            ContentValues done = new ContentValues();
            done.put(MediaStore.MediaColumns.IS_PENDING, 0);
            try { getContentResolver().update(uri, done, null, null); } catch (Exception ignored) {}
        }
    }

    private Uri saveBitmapPng(Bitmap bmp) {
        Uri uri = null;
        try {
            uri = insertMedia("bornix-sticker-" + System.currentTimeMillis() + ".png", "image/png");
            if (uri == null) return null;
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) return null;
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            finishPending(uri);
            return uri;
        } catch (Exception e) {
            return null;
        }
    }

    private void makeGif(boolean shareAfter) {
        toast("GIF বানানো হচ্ছে…");
        new Thread(() -> {
            Uri saved = null;
            try {
                float[] bounce = {0f, -26f, -40f, -26f, 0f, 14f};
                float[] scales = {1f, 1.08f, 1.15f, 1.08f, 1f, 0.95f};
                List<Bitmap> frames = new ArrayList<>();
                for (int i = 0; i < 6; i++) frames.add(renderSticker(bounce[i], scales[i]));
                File gifFile = new File(getCacheDir(), "bornix-sticker.gif");
                if (!GifMaker.writeGif(gifFile, frames, 140)) {
                    throw new IllegalStateException("gif write failed");
                }
                Uri uri = insertMedia("bornix-sticker-" + System.currentTimeMillis() + ".gif",
                        "image/gif");
                if (uri != null) {
                    try (FileInputStream in = new FileInputStream(gifFile);
                         OutputStream out = getContentResolver().openOutputStream(uri)) {
                        if (out != null) {
                            byte[] buf = new byte[8192];
                            int n;
                            while ((n = in.read(buf)) > 0) out.write(buf, 0, n);
                        }
                    }
                    finishPending(uri);
                    saved = uri;
                }
            } catch (Exception ignored) {
                saved = null;
            }
            final Uri result = saved;
            runOnUiThread(() -> {
                if (result == null) toast("GIF বানানো যায়নি");
                else if (shareAfter) share(result, "image/gif");
                else toast("GIF সেভ হয়েছে ✅");
            });
        }).start();
    }

    private void share(Uri uri, String mime) {
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType(mime);
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "স্টিকার শেয়ার করো"));
        } catch (Exception e) {
            toast("শেয়ার করা যায়নি");
        }
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }
}
