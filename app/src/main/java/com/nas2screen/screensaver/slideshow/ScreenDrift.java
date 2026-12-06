package com.nas2screen.screensaver.slideshow;

/**
 * The slow drift shared by every overlay on the screensaver.
 *
 * <p>Two incommensurate periods (5 and 7 minutes) move the text inside a box of
 * about +/-20 px, so nothing stays on the same pixels long enough to burn into
 * the panel. Clock and photo caption use the same phase, so they move together.
 */
public final class ScreenDrift {

    public static final long PERIOD_X_MS = 300_000L;
    public static final long PERIOD_Y_MS = 420_000L;

    private ScreenDrift() {
    }

    public static float amplitude(float density) {
        return Math.max(20f, 14f * density);
    }

    public static float dx(long timeMillis, float amplitude) {
        double phase = 2 * Math.PI * (timeMillis % PERIOD_X_MS) / PERIOD_X_MS;
        return amplitude * (float) Math.sin(phase);
    }

    public static float dy(long timeMillis, float amplitude) {
        double phase = 2 * Math.PI * (timeMillis % PERIOD_Y_MS) / PERIOD_Y_MS;
        return amplitude * (float) Math.cos(phase);
    }
}
