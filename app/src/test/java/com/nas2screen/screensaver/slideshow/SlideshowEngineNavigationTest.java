package com.nas2screen.screensaver.slideshow;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.Bitmap;
import android.os.Looper;

import com.nas2screen.screensaver.Prefs;
import com.nas2screen.screensaver.image.PhotoDecoder;
import com.nas2screen.screensaver.image.PhotoMeta;
import com.nas2screen.screensaver.source.PhotoRef;
import com.nas2screen.screensaver.source.PhotoSource;
import com.nas2screen.screensaver.source.SourceException;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Regression test for remote navigation: every request must actually end up on
 * screen, including "previous" while a preload of the next photo is in flight.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class SlideshowEngineNavigationTest {

    private static final long TIMEOUT_MS = 5000L;

    private Activity host;
    private ScreenView view;
    private SlideshowEngine engine;
    private File dir;
    private final List<String> loaded = new CopyOnWriteArrayList<>();

    @Before
    public void setUp() throws IOException {
        host = Robolectric.buildActivity(Activity.class).setup().get();
        view = new ScreenView(host);

        dir = new File(RuntimeEnvironment.getApplication().getCacheDir(), "nav-test");
        //noinspection ResultOfMethodCallIgnored
        dir.mkdirs();
        for (String name : new String[]{"a.jpg", "b.jpg", "c.jpg"}) {
            File file = new File(dir, name);
            if (!file.exists()) {
                assertTrue(file.createNewFile());
            }
        }

        Prefs prefs = Prefs.get(RuntimeEnvironment.getApplication());
        prefs.setSourceType(Prefs.SOURCE_LOCAL);
        prefs.setLocalPath(dir.getAbsolutePath(), "test");
        prefs.setShuffle(false);
        prefs.setIntervalSeconds(3600);
        prefs.setClock(false);
        prefs.setPhotoInfo(false);

        SlideshowEngine.FrameLoader loader = this::fakeFrame;
        engine = new SlideshowEngine(host, view, loader);
    }

    @After
    public void tearDown() {
        if (engine != null) {
            engine.stop();
        }
    }

    /** No file access: navigation logic is what is under test here. */
    private PhotoDecoder.Frame fakeFrame(PhotoSource source, PhotoRef ref) throws SourceException {
        loaded.add(ref.name);
        Bitmap main = Bitmap.createBitmap(8, 6, Bitmap.Config.ARGB_8888);
        Bitmap blur = Bitmap.createBitmap(2, 2, Bitmap.Config.ARGB_8888);
        return PhotoDecoder.Frame.of(ref, main, blur, PhotoMeta.EMPTY);
    }

    private void pumpUntilShown(String expectedName) {
        ShadowLooper looper = shadowOf(Looper.getMainLooper());
        long deadline = System.currentTimeMillis() + TIMEOUT_MS;
        while (System.currentTimeMillis() < deadline) {
            looper.idle();
            PhotoRef current = engine.currentRef();
            if (current != null && expectedName.equals(current.name)) {
                return;
            }
            sleep(10);
        }
        PhotoRef current = engine.currentRef();
        fail("expected " + expectedName + " on screen, but it is "
                + (current == null ? "nothing" : current.name) + "; decoded so far: " + loaded);
    }

    private static void sleep(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    @Test
    public void previousIsShownImmediatelyAndForwardReturnsToTheSamePhoto() {
        assertNull("nothing on screen before start", engine.currentRef());
        engine.start();
        pumpUntilShown("a.jpg");

        engine.showNext();
        pumpUntilShown("b.jpg");
        engine.showNext();
        pumpUntilShown("c.jpg");

        // the bug: "back" moved the cursor but never displayed the decoded photo
        engine.showPrevious();
        pumpUntilShown("b.jpg");
        engine.showPrevious();
        pumpUntilShown("a.jpg");

        // going forward again returns to the photo we came from, not a new one
        engine.showNext();
        pumpUntilShown("b.jpg");
        engine.showNext();
        pumpUntilShown("c.jpg");
    }

    @Test
    public void backAfterTimerAdvanceShowsPreviousPhoto() {
        engine.start();
        pumpUntilShown("a.jpg");

        engine.showNext();
        pumpUntilShown("b.jpg");

        // advance the virtual clock so the automatic step happens too
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(3601));
        pumpUntilShown("c.jpg");

        engine.showPrevious();
        pumpUntilShown("b.jpg");
    }

    @Test
    public void navigationWorksWhilePaused() {
        engine.start();
        pumpUntilShown("a.jpg");
        engine.showNext();
        pumpUntilShown("b.jpg");

        engine.togglePause();
        assertTrue(engine.isPaused());

        engine.showPrevious();
        pumpUntilShown("a.jpg");
        engine.showNext();
        pumpUntilShown("b.jpg");
        assertTrue("pause must survive navigation", engine.isPaused());

        engine.togglePause();
        assertFalse(engine.isPaused());
        assertNotNull(engine.currentRef());
        assertEquals("b.jpg", engine.currentRef().name);
    }
}
