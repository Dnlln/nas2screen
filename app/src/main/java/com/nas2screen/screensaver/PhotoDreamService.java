package com.nas2screen.screensaver;

import android.service.dreams.DreamService;
import android.view.KeyEvent;

import com.nas2screen.screensaver.slideshow.ScreenView;
import com.nas2screen.screensaver.slideshow.SlideshowEngine;

/**
 * The system dream (screensaver) of the TV. Chosen in the TV settings under
 * "Screensaver"; started by the system after the configured idle time.
 *
 * <p>The dream is interactive so the navigation ring of a Xiaomi remote can drive
 * the slideshow instead of dismissing it: left/right step through the photos,
 * down pauses and resumes. BACK still wakes the TV up (handled by DreamService),
 * which is the documented way out of an interactive dream.
 */
public class PhotoDreamService extends DreamService {

    private ScreenView screenView;
    private SlideshowEngine engine;
    private boolean hintShown;

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        // interactive: otherwise the first key press just wakes the TV up
        setInteractive(true);
        setFullscreen(true);
        setScreenBright(true);
        screenView = new ScreenView(this);
        setContentView(screenView);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        if (screenView == null) {
            return;
        }
        engine = new SlideshowEngine(this, screenView);
        engine.start();
        Diag.i("Dream", "dreaming started");
    }

    @Override
    public void onDreamingStopped() {
        stopEngine();
        super.onDreamingStopped();
        Diag.i("Dream", "dreaming stopped");
    }

    @Override
    public void onDetachedFromWindow() {
        stopEngine();
        super.onDetachedFromWindow();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent event) {
        int code = event.getKeyCode();
        if (isControlKey(code)) {
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                handleControlKey(code);
            }
            return true;
        }
        // BACK and everything else stay with the framework: BACK wakes the TV up
        return super.dispatchKeyEvent(event);
    }

    private static boolean isControlKey(int code) {
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_HEADSETHOOK:
                return true;
            default:
                return false;
        }
    }

    private void handleControlKey(int code) {
        if (engine == null) {
            return;
        }
        switch (code) {
            case KeyEvent.KEYCODE_DPAD_LEFT:
            case KeyEvent.KEYCODE_MEDIA_PREVIOUS:
                engine.showPrevious();
                break;
            case KeyEvent.KEYCODE_DPAD_RIGHT:
            case KeyEvent.KEYCODE_MEDIA_NEXT:
                engine.showNext();
                break;
            case KeyEvent.KEYCODE_DPAD_DOWN:
            case KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE:
            case KeyEvent.KEYCODE_HEADSETHOOK:
                engine.togglePause();
                break;
            default:
                break;
        }
        if (!hintShown && screenView != null) {
            hintShown = true;
            screenView.showHint(getString(R.string.controls_hint));
        }
    }

    private void stopEngine() {
        if (engine != null) {
            engine.stop();
            engine = null;
        }
    }
}
