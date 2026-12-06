package com.nas2screen.screensaver.image;

import android.media.ExifInterface;

import com.nas2screen.screensaver.Diag;

import java.io.File;
import java.text.ParsePosition;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * What a photo says about itself in EXIF: when it was taken and which phone took
 * it. Both fields are optional; a photo without EXIF simply shows no caption.
 */
public final class PhotoMeta {

    public static final PhotoMeta EMPTY = new PhotoMeta(0L, "");

    private static final String TAG = "PhotoMeta";
    private static final String EXIF_DATE_PATTERN = "yyyy:MM:dd HH:mm:ss";

    /** 1990-01-01 and 2100-01-01: anything outside is a broken EXIF timestamp. */
    private static final long MIN_PLAUSIBLE_MILLIS = 631_152_000_000L;
    private static final long MAX_PLAUSIBLE_MILLIS = 4_102_444_800_000L;

    public final long takenAtMillis;
    public final String model;

    public PhotoMeta(long takenAtMillis, String model) {
        this.takenAtMillis = takenAtMillis;
        this.model = model == null ? "" : model;
    }

    public boolean hasDate() {
        return takenAtMillis > 0L;
    }

    public boolean hasModel() {
        return !model.isEmpty();
    }

    public boolean isEmpty() {
        return !hasDate() && !hasModel();
    }

    /** Reads the EXIF block of a local file. Never throws. */
    public static PhotoMeta read(File file) {
        long taken = 0L;
        String model = "";
        try {
            ExifInterface exif = new ExifInterface(file.getAbsolutePath());
            taken = parseExifDate(exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL));
            if (taken == 0L) {
                taken = parseExifDate(exif.getAttribute(ExifInterface.TAG_DATETIME));
            }
            model = cleanModel(exif.getAttribute(ExifInterface.TAG_MAKE),
                    exif.getAttribute(ExifInterface.TAG_MODEL));
        } catch (Throwable t) {
            Diag.w(TAG, "cannot read EXIF from " + file.getName() + ": " + t);
        }
        return new PhotoMeta(taken, model);
    }

    /** Parses {@code yyyy:MM:dd HH:mm:ss} (local time, as cameras write it). */
    static long parseExifDate(String value) {
        if (value == null) {
            return 0L;
        }
        String text = value.trim();
        if (text.length() < 19 || text.startsWith("0000")) {
            return 0L;
        }
        SimpleDateFormat format = new SimpleDateFormat(EXIF_DATE_PATTERN, Locale.US);
        format.setLenient(false);
        format.setTimeZone(TimeZone.getDefault());
        Date date = format.parse(text.substring(0, 19), new ParsePosition(0));
        if (date == null) {
            return 0L;
        }
        long millis = date.getTime();
        if (millis < MIN_PLAUSIBLE_MILLIS || millis > MAX_PLAUSIBLE_MILLIS) {
            return 0L;
        }
        return millis;
    }

    /** {@code HUAWEI} + {@code LMR-LX9} -> {@code HUAWEI LMR-LX9}, without duplicates. */
    static String cleanModel(String make, String model) {
        String name = model == null ? "" : model.trim();
        String brand = make == null ? "" : make.trim();
        if (name.isEmpty()) {
            return brand;
        }
        if (brand.isEmpty()) {
            return name;
        }
        if (name.regionMatches(true, 0, brand, 0, brand.length())) {
            return name;
        }
        return brand + " " + name;
    }

    /** Compact text form kept next to the cached image: {@code takenMillis|model}. */
    public String encode() {
        return takenAtMillis + "|" + model.replace('|', ' ').replace('\n', ' ').replace('\r', ' ');
    }

    public static PhotoMeta decode(String raw) {
        if (raw == null || raw.isEmpty()) {
            return EMPTY;
        }
        int bar = raw.indexOf('|');
        if (bar < 0) {
            return EMPTY;
        }
        long taken;
        try {
            taken = Long.parseLong(raw.substring(0, bar).trim());
        } catch (NumberFormatException e) {
            taken = 0L;
        }
        String model = raw.substring(bar + 1).trim();
        return new PhotoMeta(taken, model);
    }
}
