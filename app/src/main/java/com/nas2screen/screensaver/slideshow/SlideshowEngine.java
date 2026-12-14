package com.nas2screen.screensaver.slideshow;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;

import com.nas2screen.screensaver.Diag;
import com.nas2screen.screensaver.Prefs;
import com.nas2screen.screensaver.R;
import com.nas2screen.screensaver.image.PhotoDecoder;
import com.nas2screen.screensaver.image.ScaledCache;
import com.nas2screen.screensaver.source.PhotoRef;
import com.nas2screen.screensaver.source.PhotoSource;
import com.nas2screen.screensaver.source.Playlist;
import com.nas2screen.screensaver.source.SlideHistory;
import com.nas2screen.screensaver.source.SourceException;
import com.nas2screen.screensaver.source.SourceFactory;
import com.nas2screen.screensaver.source.SourceSpec;

import java.util.List;
import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Runs the infinite slideshow: keeps at most two decoded frames in memory, one
 * photo preloaded ahead, retries the source every 30 seconds when it fails.
 *
 * <p>Exactly one photo at a time is requested for display ({@link #presentTarget}).
 * A decode that finishes for a different photo is thrown away, so stepping back
 * always shows the requested frame instead of silently buffering it.
 *
 * <p>The remote controls the same engine: {@link #showNext()} / {@link #showPrevious()}
 * step through the photos that were already shown and then continue with new ones,
 * {@link #togglePause()} stops the timer and shows the pause badge.
 */
public final class SlideshowEngine {

    /** Decodes one photo; swapped in tests so navigation can be verified without files. */
    interface FrameLoader {
        PhotoDecoder.Frame load(PhotoSource source, PhotoRef ref) throws SourceException;
    }

    private static final String TAG = "Slideshow";
    private static final long RETRY_DELAY_MS = 30_000L;
    private static final int MAX_CONSECUTIVE_FAILURES = 8;
    private static final int TRANSITION_MS = 500;

    private final Context context;
    private final ScreenView view;
    private final FrameLoader loader;
    private final Handler main = new Handler(Looper.getMainLooper());

    private ScaledCache cache;
    private ExecutorService io;
    private PhotoSource source;
    private PhotoDecoder decoder;
    private SlideHistory<PhotoRef> history;

    private PhotoDecoder.Frame pending;
    private PhotoRef pendingRef;
    /** Photo that must be shown as soon as its frame is decoded. */
    private PhotoRef presentTarget;
    private PhotoRef lastFailedRef;
    private PhotoRef displayedRef;

    private boolean decoding;
    private boolean shownAnything;
    private boolean running;
    private boolean paused;
    private boolean sourceBroken;
    private int failures;
    private int intervalMs;

    private final Runnable advanceRunnable = this::advance;
    private final Runnable retryRunnable = this::retry;

    public SlideshowEngine(Context context, ScreenView view) {
        this(context, view, null);
    }

    SlideshowEngine(Context context, ScreenView view, FrameLoader loader) {
        this.context = context.getApplicationContext();
        this.view = view;
        this.loader = loader != null ? loader : this::decodeFrame;
    }

    public void start() {
        if (running) {
            return;
        }
        running = true;
        shownAnything = false;
        paused = false;
        sourceBroken = false;
        failures = 0;
        decoding = false;
        pending = null;
        pendingRef = null;
        presentTarget = null;
        displayedRef = null;
        lastFailedRef = null;

        Prefs prefs = Prefs.get(context);
        intervalMs = prefs.intervalSeconds() * 1000;
        view.setTransitionMs(TRANSITION_MS);
        view.setClockVisible(prefs.clock());
        view.setPhotoInfoVisible(prefs.photoInfo());
        view.setPaused(false);
        cache = new ScaledCache(context);
        io = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "slideshow-io");
            thread.setPriority(Thread.NORM_PRIORITY - 1);
            return thread;
        });

        if (!prefs.isConfigured()) {
            view.showMessage(context.getString(R.string.msg_choose_source),
                    context.getString(R.string.msg_choose_source_hint));
            return;
        }
        connect();
    }

    public void stop() {
        running = false;
        paused = false;
        main.removeCallbacksAndMessages(null);
        presentTarget = null;
        displayedRef = null;
        recyclePending();
        releaseSource();
        if (io != null) {
            io.shutdownNow();
            io = null;
        }
        if (view != null) {
            view.setPaused(false);
            view.clear();
        }
        Diag.i(TAG, "stopped");
    }

    // ------------------------------------------------------------- remote keys

    /** Right arrow: the next photo, shown for the configured interval. */
    public void showNext() {
        if (!running || history == null) {
            return;
        }
        Diag.i(TAG, "next (remote)");
        stepForward();
    }

    /** Left arrow: the photo that was shown before the current one. */
    public void showPrevious() {
        if (!running || history == null) {
            return;
        }
        PhotoRef ref = history.backTarget();
        if (ref == null) {
            scheduleAdvance();
            return;
        }
        Diag.i(TAG, "previous (remote)");
        history.commitBack();
        presentRequest(ref);
    }

    /** Down arrow: freeze the slideshow and show the pause badge, or resume it. */
    public void togglePause() {
        if (!running) {
            return;
        }
        paused = !paused;
        view.setPaused(paused);
        Diag.i(TAG, paused ? "paused (remote)" : "resumed (remote)");
        if (paused) {
            main.removeCallbacks(advanceRunnable);
        } else {
            scheduleAdvance();
            preload();
        }
    }

    public boolean isPaused() {
        return paused;
    }

    /** Photo currently on screen, for diagnostics and tests. */
    PhotoRef currentRef() {
        return displayedRef;
    }

    // ------------------------------------------------------------------ source

    private void connect() {
        Prefs prefs = Prefs.get(context);
        final SourceSpec spec = prefs.toSpec();
        if (spec == null) {
            view.showMessage(context.getString(R.string.msg_choose_source),
                    context.getString(R.string.msg_choose_source_hint));
            return;
        }
        view.showMessage(context.getString(R.string.msg_loading), null);
        final ExecutorService executor = io;
        if (executor == null) {
            return;
        }
        executor.execute(() -> {
            PhotoSource created = null;
            try {
                created = SourceFactory.create(context, spec);
                List<PhotoRef> photos = created.list();
                final PhotoSource ready = created;
                created = null;
                main.post(() -> onListed(ready, photos));
            } catch (SourceException e) {
                Diag.w(TAG, "source failed: " + e.getMessage());
                main.post(() -> onSourceError(e.localized(context), e.getMessage()));
            } catch (Throwable t) {
                Diag.e(TAG, "source crashed", t);
                main.post(() -> onSourceError(
                        context.getString(R.string.err_source_unavailable),
                        t.getClass().getSimpleName() + ": " + t.getMessage()));
            } finally {
                if (created != null) {
                    created.close();
                }
            }
        });
    }

    private void onListed(PhotoSource listed, List<PhotoRef> photos) {
        if (!running) {
            listed.close();
            return;
        }
        releaseSource();
        source = listed;
        sourceBroken = false;
        recyclePending();
        Prefs prefs = Prefs.get(context);
        Playlist<PhotoRef> playlist = new Playlist<>(photos, prefs.shuffle(), new Random());
        history = new SlideHistory<>(playlist);
        if (photos.isEmpty()) {
            onSourceError(context.getString(R.string.err_no_files), null);
            return;
        }
        failures = 0;
        Diag.i(TAG, "ready, " + photos.size() + " photos, interval " + (intervalMs / 1000) + "s, shuffle="
                + prefs.shuffle());
        ensureDecoder();
        view.hideMessage();
        stepForward();
    }

    private void releaseSource() {
        if (source != null) {
            source.close();
            source = null;
        }
    }

    // ------------------------------------------------------------------ frames

    private void ensureDecoder() {
        int width = view.getWidth();
        int height = view.getHeight();
        if (width <= 0 || height <= 0) {
            DisplayMetrics metrics = context.getResources().getDisplayMetrics();
            width = metrics.widthPixels;
            height = metrics.heightPixels;
        }
        if (decoder == null || decoder.boxWidth() != width || decoder.boxHeight() != height) {
            decoder = new PhotoDecoder(context, cache, width, height);
            Diag.i(TAG, "decoder for " + width + "x" + height);
        }
    }

    private PhotoDecoder.Frame decodeFrame(PhotoSource source, PhotoRef ref) throws SourceException {
        PhotoDecoder current = decoder;
        if (current == null) {
            throw new SourceException(SourceException.Reason.IO, "decoder is not ready");
        }
        return current.decode(source, ref);
    }

    /**
     * Moves the history one photo forward and shows it. Returns {@code false} when
     * the source has no photo to offer.
     */
    private boolean stepForward() {
        if (history == null) {
            return false;
        }
        PhotoRef ref = nextTarget();
        if (ref == null) {
            return false;
        }
        history.commitForward();
        presentRequest(ref);
        return true;
    }

    /** Forward target, skipping a photo that just failed to decode. */
    private PhotoRef nextTarget() {
        if (history == null) {
            return null;
        }
        PhotoRef ref = history.forwardTarget();
        int guard = 0;
        while (ref != null && lastFailedRef != null && ref.id.equals(lastFailedRef.id) && guard++ < 4) {
            history.commitForward();
            ref = history.forwardTarget();
        }
        return ref;
    }

    /**
     * Asks for {@code ref} to be shown. Uses the preloaded frame when it is the
     * right one, otherwise decodes exactly this photo and presents it on arrival.
     */
    private void presentRequest(PhotoRef ref) {
        if (ref == null) {
            return;
        }
        if (pending != null && pendingRef != null && pendingRef.id.equals(ref.id)) {
            PhotoDecoder.Frame frame = pending;
            pending = null;
            pendingRef = null;
            presentTarget = null;
            present(frame);
            return;
        }
        recyclePending();
        presentTarget = ref;
        if (!decoding) {
            startDecode(ref);
        }
    }

    private void preload() {
        if (!running || paused || decoding || presentTarget != null || pending != null || sourceBroken) {
            return;
        }
        if (source == null || decoder == null || io == null) {
            return;
        }
        PhotoRef ref = nextTarget();
        if (ref == null) {
            return;
        }
        startDecode(ref);
    }

    private void startDecode(PhotoRef ref) {
        if (ref == null || source == null || io == null) {
            return;
        }
        final PhotoSource currentSource = source;
        final FrameLoader currentLoader = loader;
        decoding = true;
        io.execute(() -> {
            PhotoDecoder.Frame frame = null;
            try {
                frame = currentLoader.load(currentSource, ref);
            } catch (SourceException e) {
                Diag.w(TAG, "skip " + ref.name + ": " + e.getMessage());
            } catch (OutOfMemoryError e) {
                Diag.e(TAG, "out of memory while decoding " + ref.name, e);
            } catch (Throwable t) {
                Diag.e(TAG, "decode crashed for " + ref.name, t);
            }
            final PhotoDecoder.Frame result = frame;
            main.post(() -> onFrame(ref, result));
        });
    }

    private void onFrame(PhotoRef ref, PhotoDecoder.Frame frame) {
        decoding = false;
        if (!running || sourceBroken) {
            recycle(frame);
            return;
        }

        // A photo is waiting to be shown: show it, or keep asking for exactly it.
        if (presentTarget != null) {
            boolean wanted = ref.id.equals(presentTarget.id);
            if (frame != null && wanted) {
                presentTarget = null;
                failures = 0;
                lastFailedRef = null;
                present(frame);
                return;
            }
            recycle(frame);
            if (wanted) {
                presentTarget = null;
                onPresentFailure(ref);
            } else {
                startDecode(presentTarget);
            }
            return;
        }

        if (frame == null) {
            onPreloadFailure(ref);
            return;
        }

        failures = 0;
        PhotoRef forward = history == null ? null : history.forwardTarget();
        if (forward != null && ref.id.equals(forward.id)) {
            recyclePending();
            pending = frame;
            pendingRef = ref;
        } else {
            // the user moved somewhere else while this photo was loading
            frame.recycle();
            preload();
        }
    }

    private void present(PhotoDecoder.Frame frame) {
        displayedRef = frame.ref;
        view.hideMessage();
        view.showFrame(frame.main, frame.blur, frame.meta, shownAnything);
        shownAnything = true;
        scheduleAdvance();
        preload();
    }

    private void scheduleAdvance() {
        main.removeCallbacks(advanceRunnable);
        if (!running || paused) {
            return;
        }
        main.postDelayed(advanceRunnable, Math.max(1000, intervalMs));
    }

    private void advance() {
        if (!running || paused) {
            return;
        }
        if (!stepForward()) {
            // nothing to show right now (empty source or everything failed)
            main.removeCallbacks(advanceRunnable);
            main.postDelayed(advanceRunnable, 10_000L);
        }
    }

    private void recyclePending() {
        if (pending != null) {
            pending.recycle();
            pending = null;
        }
        pendingRef = null;
    }

    private static void recycle(PhotoDecoder.Frame frame) {
        if (frame != null) {
            frame.recycle();
        }
    }

    // ------------------------------------------------------------------ errors

    private void onPresentFailure(PhotoRef failed) {
        failures++;
        lastFailedRef = failed;
        Diag.w(TAG, "cannot show " + failed.name + " (" + failures + "/" + MAX_CONSECUTIVE_FAILURES + ")");
        if (failures >= MAX_CONSECUTIVE_FAILURES) {
            onSourceError(context.getString(R.string.err_source_unavailable), failed.name);
            return;
        }
        PhotoRef ref = nextTarget();
        if (ref == null) {
            preload();
            return;
        }
        if (history != null) {
            history.commitForward();
        }
        presentRequest(ref);
    }

    private void onPreloadFailure(PhotoRef failed) {
        failures++;
        lastFailedRef = failed;
        Diag.w(TAG, "cannot decode " + failed.name + " (" + failures + "/" + MAX_CONSECUTIVE_FAILURES + ")");
        if (failures >= MAX_CONSECUTIVE_FAILURES) {
            onSourceError(context.getString(R.string.err_source_unavailable), failed.name);
            return;
        }
        if (history != null) {
            PhotoRef forward = history.forwardTarget();
            if (forward != null && forward.id.equals(failed.id)) {
                history.commitForward();
            }
        }
        preload();
    }

    private void onSourceError(String message, String detail) {
        if (!running) {
            return;
        }
        sourceBroken = true;
        presentTarget = null;
        recyclePending();
        String reason = message;
        if (detail != null && !detail.isEmpty() && !detail.equals(message)) {
            reason = message + "\n" + detail;
        }
        view.showMessage(context.getString(R.string.err_source_unavailable),
                reason + "\n" + context.getString(R.string.retry_in, (int) (RETRY_DELAY_MS / 1000)));
        Prefs.get(context).setLastError(message + (detail == null || detail.isEmpty() ? "" : " / " + detail));
        Diag.w(TAG, "source error: " + message + " / " + detail);
        releaseSource();
        main.removeCallbacks(retryRunnable);
        main.postDelayed(retryRunnable, RETRY_DELAY_MS);
    }

    private void retry() {
        if (!running) {
            return;
        }
        Diag.i(TAG, "retrying source");
        connect();
    }
}
