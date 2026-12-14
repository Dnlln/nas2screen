package com.nas2screen.screensaver.source;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Remembers the photos that were actually shown, so the remote can step back and
 * forward through them.
 *
 * <p>Forward walks through the remembered list first and only then asks the
 * {@link Playlist} for a new photo, so "left, right" returns to the same picture.
 * The history is bounded: a screensaver that runs for days must not grow.
 */
public final class SlideHistory<T> {

    public static final int DEFAULT_MAX_HISTORY = 64;

    private final Playlist<T> playlist;
    private final int maxHistory;
    private final List<T> shown = new ArrayList<>();
    private int cursor = -1;
    private T upcoming;

    public SlideHistory(Playlist<T> playlist) {
        this(playlist, DEFAULT_MAX_HISTORY);
    }

    public SlideHistory(Playlist<T> playlist, int maxHistory) {
        this.playlist = playlist;
        this.maxHistory = Math.max(2, maxHistory);
    }

    public boolean isEmpty() {
        return shown.isEmpty();
    }

    public int size() {
        return shown.size();
    }

    /** Index of the currently shown photo, -1 when nothing was shown yet. */
    public int position() {
        return cursor;
    }

    public T current() {
        return cursor >= 0 && cursor < shown.size() ? shown.get(cursor) : null;
    }

    /** Photo shown before the current one, or {@code null} on the first one. */
    public T backTarget() {
        return cursor > 0 ? shown.get(cursor - 1) : null;
    }

    public void commitBack() {
        if (cursor > 0) {
            cursor--;
        }
    }

    /** Photo the next "forward" shows; asks the playlist for a new one if needed. */
    public T forwardTarget() {
        if (cursor + 1 < shown.size()) {
            return shown.get(cursor + 1);
        }
        if (upcoming == null) {
            upcoming = playlist.next();
        }
        return upcoming;
    }

    public void commitForward() {
        if (cursor + 1 < shown.size()) {
            cursor++;
            return;
        }
        if (upcoming == null) {
            upcoming = playlist.next();
        }
        if (upcoming == null) {
            return;
        }
        shown.add(upcoming);
        if (shown.size() > maxHistory) {
            shown.remove(0);
        }
        cursor = shown.size() - 1;
        upcoming = null;
    }

    /** Copy of the remembered photos, oldest first - for tests and diagnostics. */
    public List<T> snapshot() {
        return Collections.unmodifiableList(new ArrayList<>(shown));
    }
}
