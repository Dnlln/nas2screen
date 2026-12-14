package com.nas2screen.screensaver.source;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/** Remote navigation: forward, back, and returning to the same photo. */
public class SlideHistoryTest {

    private static List<String> items(int count) {
        List<String> list = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            list.add("photo" + i);
        }
        return list;
    }

    private static SlideHistory<String> sequential(int count) {
        return new SlideHistory<>(new Playlist<>(items(count), false, new Random(1)));
    }

    @Test
    public void forwardWalksTheWholeList() {
        SlideHistory<String> history = sequential(3);
        assertNull(history.current());

        assertEquals("photo0", history.forwardTarget());
        history.commitForward();
        assertEquals("photo0", history.current());

        assertEquals("photo1", history.forwardTarget());
        history.commitForward();
        assertEquals("photo1", history.current());
    }

    @Test
    public void backReturnsToThePreviousPhoto() {
        SlideHistory<String> history = sequential(3);
        history.commitForward();   // photo0
        history.commitForward();   // photo1
        history.commitForward();   // photo2
        assertEquals("photo2", history.current());

        assertEquals("photo1", history.backTarget());
        history.commitBack();
        assertEquals("photo1", history.current());

        assertEquals("photo0", history.backTarget());
        history.commitBack();
        assertEquals("photo0", history.current());
        assertNull("nothing before the first photo", history.backTarget());
    }

    @Test
    public void backThenForwardReturnsToTheSamePhoto() {
        SlideHistory<String> history = sequential(4);
        history.commitForward();   // photo0
        history.commitForward();   // photo1
        history.commitForward();   // photo2

        history.commitBack();      // photo1
        assertEquals("photo1", history.current());
        assertEquals("photo2", history.forwardTarget());
        history.commitForward();
        assertEquals("photo2", history.current());
        assertTrue("revisiting must not append", history.size() == 3);
    }

    @Test
    public void forwardPastTheEndContinuesWithNewPhotos() {
        SlideHistory<String> history = sequential(2);
        history.commitForward();   // photo0
        history.commitForward();   // photo1
        assertEquals("photo0", history.forwardTarget());
        history.commitForward();
        assertEquals("photo0", history.current());
        assertEquals(3, history.size());
    }

    @Test
    public void historyIsBounded() {
        SlideHistory<String> history = new SlideHistory<>(
                new Playlist<>(items(20), false, new Random(1)), 4);
        for (int i = 0; i < 12; i++) {
            history.commitForward();
        }
        assertEquals(4, history.size());
        assertEquals(history.size() - 1, history.position());
        assertEquals("photo11", history.current());
        assertEquals("photo10", history.backTarget());
    }

    @Test
    public void shuffleIsKeptWhenSteppingForward() {
        SlideHistory<String> history = new SlideHistory<>(
                new Playlist<>(items(5), true, new Random(42)), 16);
        String previous = null;
        for (int i = 0; i < 40; i++) {
            String ref = history.forwardTarget();
            assertNotNull(ref);
            assertFalse("two identical photos in a row: " + ref, ref.equals(previous));
            history.commitForward();
            previous = history.current();
        }
    }

    @Test
    public void emptyPlaylistGivesNoTarget() {
        SlideHistory<String> history = sequential(0);
        assertNull(history.forwardTarget());
        history.commitForward();
        assertNull(history.current());
        assertTrue(history.isEmpty());
    }
}
