package com.nas2screen.screensaver.image;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/** EXIF date/model handling, including the caption format used on screen. */
public class PhotoMetaTest {

    private static String format(long millis, Locale locale) {
        SimpleDateFormat format = new SimpleDateFormat("d MMMM yyyy", locale);
        format.setTimeZone(TimeZone.getDefault());
        return format.format(new Date(millis));
    }

    @Test
    public void parsesExifTimestampAndFormatsItAsOnScreen() {
        long millis = PhotoMeta.parseExifDate("2026:08:01 12:34:56");
        assertTrue(millis > 0L);
        assertEquals("1 августа 2026", format(millis, new Locale("ru")));
        assertEquals("1 August 2026", format(millis, Locale.ENGLISH));
    }

    @Test
    public void parsesAnotherMonth() {
        long millis = PhotoMeta.parseExifDate("2024:04:14 09:05:00");
        assertEquals("14 апреля 2024", format(millis, new Locale("ru")));
    }

    @Test
    public void rejectsBrokenOrMissingTimestamps() {
        assertEquals(0L, PhotoMeta.parseExifDate(null));
        assertEquals(0L, PhotoMeta.parseExifDate(""));
        assertEquals(0L, PhotoMeta.parseExifDate("0000:00:00 00:00:00"));
        assertEquals(0L, PhotoMeta.parseExifDate("not a date"));
        assertEquals(0L, PhotoMeta.parseExifDate("2026:13:45 99:99:99"));
        assertEquals(0L, PhotoMeta.parseExifDate("1899:01:01 00:00:00"));
    }

    @Test
    public void combinesMakeAndModelWithoutDuplicates() {
        assertEquals("HUAWEI LMR-LX9", PhotoMeta.cleanModel("HUAWEI", "LMR-LX9"));
        assertEquals("HUAWEI LMR-LX9", PhotoMeta.cleanModel("HUAWEI", "HUAWEI LMR-LX9"));
        assertEquals("Pixel 6", PhotoMeta.cleanModel("", "Pixel 6"));
        assertEquals("Google", PhotoMeta.cleanModel("Google", ""));
        assertEquals("", PhotoMeta.cleanModel(null, null));
        assertEquals("Pixel 6", PhotoMeta.cleanModel(null, "  Pixel 6  "));
    }

    @Test
    public void metaIsEmptyOnlyWhenBothPartsAreMissing() {
        assertTrue(PhotoMeta.EMPTY.isEmpty());
        assertFalse(new PhotoMeta(1_785_585_600_000L, "").isEmpty());
        assertFalse(new PhotoMeta(0L, "Pixel 6").isEmpty());
        assertTrue(new PhotoMeta(0L, "").isEmpty());
    }

    @Test
    public void cacheSidecarRoundTrips() {
        PhotoMeta original = new PhotoMeta(1_785_585_600_000L, "HUAWEI LMR-LX9");
        PhotoMeta restored = PhotoMeta.decode(original.encode());
        assertEquals(original.takenAtMillis, restored.takenAtMillis);
        assertEquals(original.model, restored.model);

        PhotoMeta empty = PhotoMeta.decode(PhotoMeta.EMPTY.encode());
        assertTrue(empty.isEmpty());

        assertTrue(PhotoMeta.decode(null).isEmpty());
        assertTrue(PhotoMeta.decode("broken").isEmpty());

        PhotoMeta withBar = new PhotoMeta(5L, "A|B");
        assertEquals("A B", PhotoMeta.decode(withBar.encode()).model);
    }
}
