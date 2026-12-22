/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.story;

import android.content.Context;
import android.icu.text.MeasureFormat;
import android.icu.util.Measure;
import android.icu.util.MeasureUnit;
import android.text.format.DateFormat;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

public class StoryTimestamp {
    private static String CUSTOMISE_STORY_TIMESTAMP;

    static {
        CUSTOMISE_STORY_TIMESTAMP = Pref.customiseStoryTimestamp();
    }

    public static String customiseStoryTimestamp(long postedTS) {
        try {
            Context context = Utils.getContext();
            if (context == null) return null;
            Locale locale = context.getResources().getConfiguration().getLocales().get(0);
            long postedMillis = postedTS * 1000;
            switch (CUSTOMISE_STORY_TIMESTAMP) {
                case "detailed":
                    return postedAt(context, locale, "EEEEMMMMd", postedMillis);
                case "posttime":
                    return postedAt(context, locale, "", postedMillis);
                case "timeleft":
                    return timeLeft(locale, postedMillis + 86400000L - System.currentTimeMillis()); // +24 hours
                default:
                    return null;
            }
        } catch (Exception e) {
            Logger.printException(() -> "customiseStoryTimestamp failure", e);
            return null;
        }
    }

    private static String postedAt(Context context, Locale locale, String dateSkeleton, long millis) {
        String skeleton = dateSkeleton + (DateFormat.is24HourFormat(context) ? "Hms" : "hms");
        return new SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale)
                .format(new Date(millis));
    }

    private static String timeLeft(Locale locale, long millis) {
        MeasureFormat format = MeasureFormat.getInstance(locale, MeasureFormat.FormatWidth.SHORT);
        if (millis <= 0) return format.formatMeasures(new Measure(0, MeasureUnit.SECOND));
        long seconds = millis / 1000;
        return format.formatMeasures(
                new Measure(seconds / 3600, MeasureUnit.HOUR),
                new Measure(seconds % 3600 / 60, MeasureUnit.MINUTE),
                new Measure(seconds % 60, MeasureUnit.SECOND));
    }
}
