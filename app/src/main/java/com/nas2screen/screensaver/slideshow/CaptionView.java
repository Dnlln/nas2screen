package com.nas2screen.screensaver.slideshow;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.View;

/**
 * Caption in the bottom left corner: when the photo was taken and which phone
 * camera produced it (both from EXIF). The block drifts with the same slow
 * movement as the clock, so neither of them burns into the panel.
 */
public final class CaptionView extends View {

    /** The drift is slow, so five second steps are invisible and much cheaper. */
    private static final long TICK_MS = 5000L;

    private final Paint datePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint modelPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint backgroundPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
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

    private String dateText = "";
    private String modelText = "";
    private boolean enabled = true;

    public CaptionView(Context context) {
        super(context);
        setWillNotDraw(false);
        setClickable(false);
        setFocusable(false);

        float density = getResources().getDisplayMetrics().density;
        driftAmplitude = ScreenDrift.amplitude(density);
        cornerRadius = density * 8f;
        float shadow = density * 3f;

        datePaint.setColor(0xFFFFFFFF);
        datePaint.setFakeBoldText(true);
        datePaint.setShadowLayer(shadow, 0f, density * 1.5f, 0xB0000000);

        modelPaint.setColor(0xFFD3DCE3);
        modelPaint.setShadowLayer(shadow, 0f, density * 1.5f, 0xB0000000);

        backgroundPaint.setColor(0x4D000000);
    }

    /** Sets both lines; an empty string hides that line. */
    public void setCaption(String date, String model) {
        String newDate = date == null ? "" : date;
        String newModel = model == null ? "" : model;
        if (!newDate.equals(dateText) || !newModel.equals(modelText)) {
            dateText = newDate;
            modelText = newModel;
            invalidate();
        }
        updateVisibility();
    }

    public void setCaptionVisible(boolean visible) {
        enabled = visible;
        updateVisibility();
    }

    public void stopTicking() {
        handler.removeCallbacks(tick);
    }

    private void updateVisibility() {
        boolean show = enabled && (!dateText.isEmpty() || !modelText.isEmpty());
        setVisibility(show ? VISIBLE : GONE);
        handler.removeCallbacks(tick);
        if (show) {
            handler.post(tick);
        }
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        if (getVisibility() == VISIBLE) {
            handler.post(tick);
        }
    }

    @Override
    protected void onDetachedFromWindow() {
        handler.removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
        super.onSizeChanged(width, height, oldWidth, oldHeight);
        // a bit smaller than the clock: the photo stays the main thing
        datePaint.setTextSize(Math.max(18f, height * 0.028f));
        modelPaint.setTextSize(Math.max(14f, height * 0.021f));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        int width = getWidth();
        int height = getHeight();
        boolean hasDate = !dateText.isEmpty();
        boolean hasModel = !modelText.isEmpty();
        if (width <= 0 || height <= 0 || (!hasDate && !hasModel)) {
            return;
        }

        float margin = width * 0.035f;
        float left = margin;
        float bottomLimit = height - margin;

        Paint.FontMetrics dateMetrics = datePaint.getFontMetrics();
        Paint.FontMetrics modelMetrics = modelPaint.getFontMetrics();

        float modelBaseline = 0f;
        float dateBaseline = 0f;
        if (hasModel) {
            modelBaseline = bottomLimit - modelMetrics.descent;
        }
        if (hasDate && hasModel) {
            float gap = (modelMetrics.descent - modelMetrics.ascent) * 0.30f;
            dateBaseline = modelBaseline + modelMetrics.ascent - gap - dateMetrics.descent;
        } else if (hasDate) {
            dateBaseline = bottomLimit - dateMetrics.descent;
        }

        float textWidth = 0f;
        if (hasDate) {
            textWidth = datePaint.measureText(dateText);
        }
        if (hasModel) {
            textWidth = Math.max(textWidth, modelPaint.measureText(modelText));
        }

        float top = Float.MAX_VALUE;
        float bottom = -Float.MAX_VALUE;
        if (hasDate) {
            top = Math.min(top, dateBaseline + dateMetrics.ascent);
            bottom = Math.max(bottom, dateBaseline + dateMetrics.descent);
        }
        if (hasModel) {
            top = Math.min(top, modelBaseline + modelMetrics.ascent);
            bottom = Math.max(bottom, modelBaseline + modelMetrics.descent);
        }
        if (bottom <= top) {
            return;
        }

        float padX = (bottom - top) * 0.28f;
        float padY = (bottom - top) * 0.16f;

        long time = System.currentTimeMillis();
        canvas.save();
        canvas.translate(ScreenDrift.dx(time, driftAmplitude), ScreenDrift.dy(time, driftAmplitude));

        box.set(left - padX, top - padY, left + textWidth + padX, bottom + padY);
        canvas.drawRoundRect(box, cornerRadius, cornerRadius, backgroundPaint);
        if (hasDate) {
            canvas.drawText(dateText, left, dateBaseline, datePaint);
        }
        if (hasModel) {
            canvas.drawText(modelText, left, modelBaseline, modelPaint);
        }

        canvas.restore();
    }
}
