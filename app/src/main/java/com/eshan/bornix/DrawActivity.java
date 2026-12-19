package com.eshan.bornix;

import android.app.Activity;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.MediaStore;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/**
 * Bornix draw pad — original code. Draw / hand-write, then save or share
 * as a PNG image. Handwriting-to-text recognition is deferred; for now the
 * drawing is shared as an image.
 */
public class DrawActivity extends Activity {
    private static final int BG = 0xFF050607;
    private static final int CARD2 = 0xFF1A1C21;
    private static final int TEXT = 0xFFF2EFE9;
    private static final int MUTED = 0xFF9A958C;

    private static final int[] COLORS = {
        0xFF17191F, 0xFFC23636, 0xFF2A6FDB, 0xFF00A86B,
        0xFFE2B438, 0xFF9B5DE5, 0xFFFF7BAC
    };
    private static final float[] WIDTHS = {6f, 12f, 22f};
    private static final String[] WIDTH_NAMES = {"সরু", "মাঝারি", "মোটা"};

    private DrawView pad;
    private final Button[] colorButtons = new Button[COLORS.length];
    private final Button[] widthButtons = new Button[WIDTHS.length];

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

        TextView title = label("✏️ হাতে লেখো / আঁকো", 26, TEXT);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        col.addView(title);
        col.addView(label("আঙুল দিয়ে লেখো বা আঁকো, তারপর ছবি হিসেবে সেভ/শেয়ার করো। "
                + "হাতের লেখা টেক্সটে বদলানো এখনো আসেনি — আপাতত ছবি হিসেবেই পাঠাতে হবে।",
                14, MUTED));

        pad = new DrawView(this);
        pad.setBackground(rounded(0xFFFFFFFF, 24, 0xFF262A33, 1));
        LinearLayout.LayoutParams padLp = new LinearLayout.LayoutParams(-1, dp(380));
        padLp.setMargins(0, dp(10), 0, dp(10));
        pad.setLayoutParams(padLp);
        col.addView(pad);

        col.addView(label("কালির রং", 14, MUTED));
        LinearLayout colorRow = new LinearLayout(this);
        colorRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < COLORS.length; i++) {
            final int idx = i;
            Button cb = new Button(this);
            cb.setAllCaps(false);
            cb.setTextSize(14);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(48), 1f);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            cb.setLayoutParams(lp);
            cb.setOnClickListener(v -> { pad.setColor(COLORS[idx]); refreshPickers(); });
            colorButtons[i] = cb;
            colorRow.addView(cb);
        }
        col.addView(colorRow);

        col.addView(label("কালির মোটা-সরু", 14, MUTED));
        LinearLayout widthRow = new LinearLayout(this);
        widthRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < WIDTHS.length; i++) {
            final int idx = i;
            Button wb = new Button(this);
            wb.setAllCaps(false);
            wb.setTextSize(15);
            wb.setTextColor(TEXT);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1f);
            lp.setMargins(dp(3), dp(3), dp(3), dp(3));
            wb.setLayoutParams(lp);
            wb.setOnClickListener(v -> { pad.setStrokeWidth(WIDTHS[idx]); refreshPickers(); });
            widthButtons[i] = wb;
            widthRow.addView(wb);
        }
        col.addView(widthRow);

        LinearLayout actions = new LinearLayout(this);
        actions.setOrientation(LinearLayout.HORIZONTAL);
        Button undo = pill("↩ শেষটা মুছো");
        undo.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        undo.setOnClickListener(v -> pad.undo());
        actions.addView(undo);
        Button clear = pill("সব মুছে ফেলো");
        clear.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        clear.setOnClickListener(v -> pad.clearAll());
        actions.addView(clear);
        col.addView(actions);

        Button save = pill("PNG সেভ করো (গ্যালারিতে)");
        save.setOnClickListener(v -> {
            Uri uri = savePng(pad.renderBitmap(1024));
            toast(uri != null ? "ছবি সেভ হয়েছে ✅" : "সেভ হয়নি, আবার চেষ্টা করো");
        });
        col.addView(save);

        Button share = pill("PNG শেয়ার করো");
        share.setOnClickListener(v -> {
            Uri uri = savePng(pad.renderBitmap(1024));
            if (uri != null) share(uri);
            else toast("শেয়ার করা যায়নি");
        });
        col.addView(share);

        setContentView(sv);
        refreshPickers();
    }

    private void refreshPickers() {
        for (int i = 0; i < COLORS.length; i++) {
            if (colorButtons[i] == null) continue;
            boolean sel = COLORS[i] == pad.currentColor();
            colorButtons[i].setBackground(rounded(COLORS[i], 14, 0xFFFFFFFF, sel ? 3 : 1));
            colorButtons[i].setText(sel ? "✓" : "");
            colorButtons[i].setTextColor(COLORS[i] == 0xFFE2B438 ? 0xFF17191F : Color.WHITE);
        }
        for (int i = 0; i < WIDTHS.length; i++) {
            if (widthButtons[i] == null) continue;
            boolean sel = WIDTHS[i] == pad.currentWidth();
            widthButtons[i].setBackground(rounded(sel ? 0xFFE2B438 : CARD2, 16,
                    sel ? 0xFFFFFFFF : 0xFF262A33, sel ? 2 : 1));
            widthButtons[i].setTextColor(sel ? 0xFF17191F : TEXT);
            widthButtons[i].setText((sel ? "✓ " : "") + WIDTH_NAMES[i]);
        }
    }

    private Uri savePng(Bitmap bmp) {
        try {
            ContentValues values = new ContentValues();
            values.put(MediaStore.MediaColumns.DISPLAY_NAME,
                    "bornix-draw-" + System.currentTimeMillis() + ".png");
            values.put(MediaStore.MediaColumns.MIME_TYPE, "image/png");
            if (Build.VERSION.SDK_INT >= 29) {
                values.put(MediaStore.MediaColumns.RELATIVE_PATH, "Pictures/Bornix");
                values.put(MediaStore.MediaColumns.IS_PENDING, 1);
            }
            Uri uri = getContentResolver()
                    .insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values);
            if (uri == null) return null;
            try (OutputStream out = getContentResolver().openOutputStream(uri)) {
                if (out == null) return null;
                bmp.compress(Bitmap.CompressFormat.PNG, 100, out);
            }
            if (Build.VERSION.SDK_INT >= 29) {
                ContentValues done = new ContentValues();
                done.put(MediaStore.MediaColumns.IS_PENDING, 0);
                try { getContentResolver().update(uri, done, null, null); }
                catch (Exception ignored) {}
            }
            return uri;
        } catch (Exception e) {
            return null;
        }
    }

    private void share(Uri uri) {
        try {
            Intent send = new Intent(Intent.ACTION_SEND);
            send.setType("image/png");
            send.putExtra(Intent.EXTRA_STREAM, uri);
            send.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
            startActivity(Intent.createChooser(send, "ছবি শেয়ার করো"));
        } catch (Exception e) {
            toast("শেয়ার করা যায়নি");
        }
    }

    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    /** One stroke: points in view coordinates, plus its color/width. */
    private static class Stroke {
        final List<PointF> points = new ArrayList<>();
        final int color;
        final float width;
        Stroke(int color, float width) { this.color = color; this.width = width; }
    }

    /** Simple finger-draw pad with undo. */
    private class DrawView extends View {
        private final List<Stroke> strokes = new ArrayList<>();
        private Stroke current;
        private int color = COLORS[0];
        private float strokeWidth = WIDTHS[1];
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);

        DrawView(Context c) {
            super(c);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        void setColor(int c) { color = c; }
        void setStrokeWidth(float w) { strokeWidth = w; }
        int currentColor() { return color; }
        float currentWidth() { return strokeWidth; }

        void undo() {
            if (!strokes.isEmpty()) strokes.remove(strokes.size() - 1);
            invalidate();
        }

        void clearAll() {
            strokes.clear();
            current = null;
            invalidate();
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            float x = event.getX();
            float y = event.getY();
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    // Stop the parent ScrollView stealing the gesture.
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true);
                    current = new Stroke(color, strokeWidth);
                    current.points.add(new PointF(x, y));
                    strokes.add(current);
                    invalidate();
                    return true;
                case MotionEvent.ACTION_MOVE:
                    if (current != null) {
                        current.points.add(new PointF(x, y));
                        invalidate();
                    }
                    return true;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    current = null;
                    if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(false);
                    return true;
                default:
                    return super.onTouchEvent(event);
            }
        }

        private void drawStroke(Canvas canvas, Stroke s, float scaleX, float scaleY) {
            if (s.points.isEmpty()) return;
            paint.setColor(s.color);
            paint.setStrokeWidth(s.width * Math.max(scaleX, scaleY));
            if (s.points.size() == 1) {
                PointF p = s.points.get(0);
                paint.setStyle(Paint.Style.FILL);
                canvas.drawCircle(p.x * scaleX, p.y * scaleY,
                        s.width * Math.max(scaleX, scaleY) / 2f, paint);
                paint.setStyle(Paint.Style.STROKE);
                return;
            }
            Path path = new Path();
            PointF first = s.points.get(0);
            path.moveTo(first.x * scaleX, first.y * scaleY);
            for (int i = 1; i < s.points.size(); i++) {
                PointF p = s.points.get(i);
                path.lineTo(p.x * scaleX, p.y * scaleY);
            }
            canvas.drawPath(path, paint);
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            for (Stroke s : strokes) drawStroke(canvas, s, 1f, 1f);
        }

        /** Renders the drawing on white at the given square-ish size. */
        Bitmap renderBitmap(int outWidth) {
            int vw = Math.max(1, getWidth());
            int vh = Math.max(1, getHeight());
            int outHeight = Math.max(1, Math.round(outWidth * vh / (float) vw));
            Bitmap bmp = Bitmap.createBitmap(outWidth, outHeight, Bitmap.Config.ARGB_8888);
            Canvas canvas = new Canvas(bmp);
            canvas.drawColor(Color.WHITE);
            float sx = outWidth / (float) vw;
            float sy = outHeight / (float) vh;
            for (Stroke s : strokes) drawStroke(canvas, s, sx, sy);
            return bmp;
        }
    }
}
