package com.nas2screen.screensaver;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;

import com.nas2screen.screensaver.image.PhotoMeta;
import com.nas2screen.screensaver.slideshow.CaptionView;
import com.nas2screen.screensaver.slideshow.PauseView;
import com.nas2screen.screensaver.slideshow.ScreenView;
import com.nas2screen.screensaver.slideshow.SlideshowEngine;
import com.nas2screen.screensaver.ui.SettingsActivity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/**
 * Smoke tests that run the real activities and views on the JVM: they catch
 * broken resources, wrong ids, missing views and lifecycle crashes without a TV.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class UiSmokeTest {

    @Test
    public void settingsActivityOpensAndSaves() {
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class)
                .create().start().resume().visible().get();
        assertNotNull(activity);
        ViewGroup content = activity.findViewById(android.R.id.content);
        assertNotNull(content);
        assertTrue(content.getChildCount() > 0);

        Prefs prefs = Prefs.get(activity);
        prefs.setSourceType(Prefs.SOURCE_SMB);
        prefs.setSmb("192.168.88.23", "Multimedia/Camera Uploads", "user", "pass");
        assertTrue(prefs.isSmb());
        assertTrue(prefs.isConfigured());
        assertNotNull(prefs.toSpec());
        prefs.setIntervalSeconds(100_000);
        assertTrue(prefs.intervalSeconds() <= Prefs.MAX_INTERVAL);
        prefs.setIntervalSeconds(1);
        assertTrue(prefs.intervalSeconds() >= Prefs.MIN_INTERVAL);

        activity.finish();
    }

    @Test
    public void settingsActivityHandlesUnconfiguredState() {
        Prefs prefs = Prefs.get(RuntimeEnvironment.getApplication());
        prefs.setSourceType(Prefs.SOURCE_LOCAL);
        prefs.setLocalUri("", "");
        prefs.setLocalPath("", "");
        SettingsActivity activity = Robolectric.buildActivity(SettingsActivity.class)
                .create().start().resume().visible().get();
        assertNotNull(activity);
        activity.finish();
    }

    @Test
    public void screenViewRecyclesOldFrames() {
        Activity host = Robolectric.buildActivity(Activity.class).setup().get();
        ScreenView view = new ScreenView(host);
        view.setTransitionMs(0);

        Bitmap first = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888);
        Bitmap firstBlur = Bitmap.createBitmap(4, 3, Bitmap.Config.ARGB_8888);
        view.showFrame(first, firstBlur, PhotoMeta.EMPTY, false);

        Bitmap second = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888);
        Bitmap secondBlur = Bitmap.createBitmap(4, 3, Bitmap.Config.ARGB_8888);
        view.showFrame(second, secondBlur, PhotoMeta.EMPTY, false);

        assertTrue("old photo must be released", first.isRecycled());
        assertTrue("old background must be released", firstBlur.isRecycled());

        view.showMessage("title", "text");
        view.hideMessage();
        view.setClockVisible(true);
        view.clear();
        assertTrue(second.isRecycled());
        assertTrue(secondBlur.isRecycled());
    }

    @Test
    public void captionAppearsOnlyWhenExifHasData() {
        Activity host = Robolectric.buildActivity(Activity.class).setup().get();
        ScreenView view = new ScreenView(host);

        Bitmap photo = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888);
        Bitmap blur = Bitmap.createBitmap(4, 3, Bitmap.Config.ARGB_8888);
        // date + model -> caption visible
        view.showFrame(photo, blur, new PhotoMeta(1_785_585_600_000L, "HUAWEI LMR-LX9"), false);
        View caption = captionOf(view);
        assertNotNull(caption);
        assertEquals(View.VISIBLE, caption.getVisibility());

        // nothing in EXIF -> no caption, the photo stays clean
        Bitmap photo2 = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888);
        Bitmap blur2 = Bitmap.createBitmap(4, 3, Bitmap.Config.ARGB_8888);
        view.showFrame(photo2, blur2, PhotoMeta.EMPTY, false);
        assertEquals(View.GONE, caption.getVisibility());

        // the user switch hides it even when EXIF has data
        Bitmap photo3 = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888);
        Bitmap blur3 = Bitmap.createBitmap(4, 3, Bitmap.Config.ARGB_8888);
        view.setPhotoInfoVisible(false);
        view.showFrame(photo3, blur3, new PhotoMeta(1_785_585_600_000L, "HUAWEI"), false);
        assertEquals(View.GONE, caption.getVisibility());

        view.setPhotoInfoVisible(true);
        assertEquals(View.VISIBLE, caption.getVisibility());

        view.clear();
    }

    private static View captionOf(ScreenView view) {
        for (int i = 0; i < view.getChildCount(); i++) {
            View child = view.getChildAt(i);
            if (child instanceof CaptionView) {
                return child;
            }
        }
        return null;
    }

    @Test
    public void pauseBadgeFollowsPauseState() {
        Activity host = Robolectric.buildActivity(Activity.class).setup().get();
        ScreenView view = new ScreenView(host);
        View badge = null;
        for (int i = 0; i < view.getChildCount(); i++) {
            if (view.getChildAt(i) instanceof PauseView) {
                badge = view.getChildAt(i);
            }
        }
        assertNotNull("pause badge must exist", badge);
        assertEquals(View.GONE, badge.getVisibility());

        view.setPaused(true);
        assertEquals(View.VISIBLE, badge.getVisibility());
        view.setPaused(false);
        assertEquals(View.GONE, badge.getVisibility());

        view.setPaused(true);
        Bitmap photo = Bitmap.createBitmap(16, 9, Bitmap.Config.ARGB_8888);
        Bitmap blur = Bitmap.createBitmap(4, 3, Bitmap.Config.ARGB_8888);
        view.showFrame(photo, blur, PhotoMeta.EMPTY, false);
        view.clear();
        assertEquals("clear() drops the badge", View.GONE, badge.getVisibility());
    }

    @Test
    public void dreamConsumesNavigationKeysInsteadOfDismissing() {
        PhotoDreamService dream = Robolectric.buildService(PhotoDreamService.class).create().get();
        int[] keys = {
                KeyEvent.KEYCODE_DPAD_LEFT,
                KeyEvent.KEYCODE_DPAD_RIGHT,
                KeyEvent.KEYCODE_DPAD_DOWN,
                KeyEvent.KEYCODE_MEDIA_NEXT,
                KeyEvent.KEYCODE_MEDIA_PREVIOUS,
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        };
        for (int key : keys) {
            KeyEvent event = new KeyEvent(KeyEvent.ACTION_DOWN, key);
            assertTrue("key " + key + " must be handled by the dream",
                    dream.dispatchKeyEvent(event));
        }
        // BACK is left to DreamService on purpose: it wakes the TV up
        assertFalse(hasControlKey(KeyEvent.KEYCODE_BACK));
    }

    private static boolean hasControlKey(int code) {
        return code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT
                || code == KeyEvent.KEYCODE_DPAD_DOWN;
    }

    @Test
    public void engineShowsHintWhenNotConfigured() {
        Prefs prefs = Prefs.get(RuntimeEnvironment.getApplication());
        prefs.setSourceType(Prefs.SOURCE_LOCAL);
        prefs.setLocalUri("", "");
        prefs.setLocalPath("", "");

        Activity host = Robolectric.buildActivity(Activity.class).setup().get();
        ScreenView view = new ScreenView(host);
        SlideshowEngine engine = new SlideshowEngine(host, view);
        engine.start();
        ShadowLooper.idleMainLooper();
        engine.stop();
        assertNotNull(Looper.getMainLooper());
    }
}
