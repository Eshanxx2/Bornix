package com.eshan.bornix;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.View;

import java.util.Random;

/**
 * Lightweight snowfall overlay. Touch-through (never consumes events),
 * animates only while attached and visible, stops on detach.
 */
public class SnowView extends View {
    private static final int FLAKES = 60;
    private final float[] x = new float[FLAKES];
    private final float[] y = new float[FLAKES];
    private final float[] speed = new float[FLAKES];
    private final float[] radius = new float[FLAKES];
    private final float[] sway = new float[FLAKES];
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Random rnd = new Random();
    private boolean seeded = false;
    private long lastFrame = 0;

    public SnowView(Context context) {
        super(context);
        setClickable(false);
        setFocusable(false);
        paint.setColor(0xFFFFFFFF);
        paint.setStyle(Paint.Style.FILL);
    }

    private void seed(int w, int h) {
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < FLAKES; i++) {
            x[i] = rnd.nextFloat() * Math.max(1, w);
            y[i] = rnd.nextFloat() * Math.max(1, h);
            speed[i] = (28f + rnd.nextFloat() * 55f) * d;      // px per second
            radius[i] = (1.2f + rnd.nextFloat() * 2.4f) * d;
            sway[i] = rnd.nextFloat() * (float) (Math.PI * 2);
        }
        seeded = true;
    }

    @Override protected void onSizeChanged(int w, int h, int oldw, int oldh) {
        super.onSizeChanged(w, h, oldw, oldh);
        if (w > 0 && h > 0) seed(w, h);
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;
        if (!seeded) seed(w, h);
        long now = System.nanoTime();
        float dt = lastFrame == 0 ? 0.016f : Math.min(0.05f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        float d = getResources().getDisplayMetrics().density;
        for (int i = 0; i < FLAKES; i++) {
            sway[i] += dt * 1.6f;
            y[i] += speed[i] * dt;
            x[i] += (float) Math.sin(sway[i]) * 14f * d * dt;
            if (y[i] - radius[i] > h) { y[i] = -radius[i]; x[i] = rnd.nextFloat() * w; }
            if (x[i] < -radius[i]) x[i] = w + radius[i];
            else if (x[i] > w + radius[i]) x[i] = -radius[i];
            paint.setAlpha(140 + (i * 37) % 110);
            canvas.drawCircle(x[i], y[i], radius[i], paint);
        }
        if (isAttachedToWindow() && getVisibility() == VISIBLE) postInvalidateOnAnimation();
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        lastFrame = 0;
        if (getVisibility() == VISIBLE) postInvalidateOnAnimation();
    }

    @Override protected void onDetachedFromWindow() {
        lastFrame = 0;
        super.onDetachedFromWindow(); // no further invalidations are posted
    }

    @Override protected void onVisibilityChanged(View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        if (visibility == VISIBLE && isAttachedToWindow()) {
            lastFrame = 0;
            postInvalidateOnAnimation();
        }
    }

    @Override public boolean onTouchEvent(android.view.MotionEvent event) {
        return false; // touch-through overlay
    }
}
