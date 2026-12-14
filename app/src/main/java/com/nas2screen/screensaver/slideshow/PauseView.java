package com.nas2screen.screensaver.slideshow;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

/**
 * Pause badge shown in the bottom center while the slideshow is paused: two
 * rounded bars in a translucent pill, drifting like the other overlays.
 */
public final class PauseView extends View {

    private static final long TICK_MS = 5000L;

    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final RectF leftBar = new RectF();
    private final RectF rightBar = new RectF();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            invalidate();
            if (isShown()) {
                handler.postDelayed(this, TICK_MS);
            }
        }
    };

    private final float driftAmplitude;
    private final float cornerRadius;
    private boolean paused;

    public PauseView(Context context) {
        super(context);
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);
        setVisibility(GONE);

        float density = getResources().getDisplayMetrics().density;
        driftAmplitude = ScreenDrift.amplitude(density);
        cornerRadius = density * 8f;

        barPaint.setColor(0xFFFFFFFF);
        backgroundPaint.setColor(0x66000000);
    }

    public void setPaused(boolean value) {
        if (paused == value) {
            return;
        }
        paused = value;
        setVisibility(paused ? VISIBLE : GONE);
        handler.removeCallbacks(tick);
        if (paused) {
            handler.post(tick);
            invalidate();
        }
    }

    public void stopTicking() {
        handler.removeCallbacks(tick);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (paused) {
            handler.post(tick);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        if (!paused || width <= 0 || height <= 0) {
            return;
        }

        float barHeight = height * 0.058f;
        float barWidth = barHeight * 0.34f;
        float gap = barHeight * 0.32f;
        float radius = barWidth * 0.45f;
        float padX = barHeight * 0.55f;
        float padY = barHeight * 0.34f;

        float margin = width * 0.035f;
        float bottom = height - margin;
        float top = bottom - barHeight;
        float totalWidth = barWidth * 2 + gap;
        float left = (width - totalWidth) / 2f;

        box.set(left - padX, top - padY, left + totalWidth + padX, bottom + padY);
        leftBar.set(left, top, left + barWidth, bottom);
        rightBar.set(left + barWidth + gap, top, left + totalWidth, bottom);

        long time = System.currentTimeMillis();
        canvas.save();
        canvas.translate(ScreenDrift.dx(time, driftAmplitude), ScreenDrift.dy(time, driftAmplitude));
        canvas.drawRoundRect(box, cornerRadius, cornerRadius, backgroundPaint);
        canvas.drawRoundRect(leftBar, radius, radius, barPaint);
        canvas.drawRoundRect(rightBar, radius, radius, barPaint);
        canvas.restore();
    }
}
