package app.morphe.extension.instagram.patches.counts;

import android.text.TextUtils;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;

/**
 * Hides the numbers next to the action buttons of feed posts and Reels, and the liked-by lines, while the
 * buttons keep working. Every entry point runs while Instagram builds a post's or Reel's action row or
 * social line, on the main thread, reads only the cached setting, and keeps Instagram's value on any failure.
 */
@SuppressWarnings("unused")
public final class HideCounts {
    static final String LIKES = "likes";
    static final String COMMENTS = "comments";
    static final String REPOSTS = "reposts";
    static final String SHARES = "shares";
    static final String SAVES = "saves";

    // View ids of the Reels count texts, resolved on first use; same order as REEL_COUNT_KINDS.
    private static final String[] REEL_COUNT_VIEWS = {"like_count", "comment_count", "repost_count", "save_count", "ufi_text_component"};
    private static final String[] REEL_COUNT_KINDS = {LIKES, COMMENTS, REPOSTS, SAVES, SHARES};
    private static int[] reelCountIds;
    // The social line model's enum fields, found once for its class.
    private static Class<?> socialContextClass;
    private static Field[] socialContextTypes;

    private HideCounts() {
    }

    /** From the feed action row state builder: Instagram's "show the like count" flag. */
    public static boolean showFeedLikeCount(boolean show) {
        return shows(show, LIKES);
    }

    /** From the feed action row state builder: Instagram's "show the comment count" flag. */
    public static boolean showFeedCommentCount(boolean show) {
        return shows(show, COMMENTS);
    }

    /** From the feed action row state builder: Instagram's "show the share count" flag. */
    public static boolean showFeedShareCount(boolean show) {
        return shows(show, SHARES);
    }

    /** From the feed action row state builder: Instagram's "show the repost count" flag. */
    public static boolean showFeedRepostCount(boolean show) {
        return shows(show, REPOSTS);
    }

    /** From the feed post's summary row once it picked its likes line; true leaves the row out. */
    public static boolean hideLikedBy() {
        return hides(LIKES);
    }

    /** From the feed's views line, which appends the likers when there are any. */
    public static List<?> likers(List<?> likers) {
        return hides(LIKES) ? Collections.emptyList() : likers;
    }

    /** From the Reels action rail's text builder; true leaves the text out. */
    public static boolean hideReelCount(TextUtils.TruncateAt truncate, int viewId) {
        try {
            Set<String> hidden = Pref.hideCounts();
            return !hidden.isEmpty() && hidden.contains(reelCountKind(reelCountIds(), viewId, truncate != null));
        } catch (Throwable t) {
            Logger.printException(() -> "hideReelCount failure", t);
            return false;
        }
    }

    /** From the Reels social line builder's returns: null instead of a liked-by line. */
    public static Object reelSocialContext(Object context) {
        try {
            if (context != null && hides(LIKES) && isLikedBy(context)) return null;
        } catch (Throwable t) {
            Logger.printException(() -> "reelSocialContext failure", t);
        }
        return context;
    }

    /** The count a Reels rail text with {@code viewId} shows, or null when it shows none. */
    static String reelCountKind(int[] ids, int viewId, boolean truncated) {
        if (viewId == 0) return null;
        for (int i = 0; i < ids.length; i++) {
            if (ids[i] != viewId) continue;
            // The share count shares its view id with a label that Instagram truncates.
            return SHARES.equals(REEL_COUNT_KINDS[i]) && truncated ? null : REEL_COUNT_KINDS[i];
        }
        return null;
    }

    static boolean isLikedBy(Object context) throws IllegalAccessException {
        Class<?> type = context.getClass();
        if (type != socialContextClass) {
            List<Field> enums = new ArrayList<>();
            for (Field field : type.getDeclaredFields()) {
                if (!Enum.class.isAssignableFrom(field.getType())) continue;
                field.setAccessible(true);
                enums.add(field);
            }
            socialContextTypes = enums.toArray(new Field[0]);
            socialContextClass = type;
        }
        for (Field field : socialContextTypes) {
            Object value = field.get(context);
            if (value instanceof Enum && "LIKED_BY".equals(((Enum<?>) value).name())) return true;
        }
        return false;
    }

    private static int[] reelCountIds() {
        int[] ids = reelCountIds;
        if (ids != null) return ids;
        ids = new int[REEL_COUNT_VIEWS.length];
        for (int i = 0; i < ids.length; i++) {
            ids[i] = ResourceUtils.getIdentifier(ResourceType.ID, REEL_COUNT_VIEWS[i]);
        }
        // Without a context every id is 0, so they are looked up again next time.
        if (ids[0] != 0) reelCountIds = ids;
        return ids;
    }

    private static boolean shows(boolean show, String kind) {
        return show && !hides(kind);
    }

    private static boolean hides(String kind) {
        try {
            return Pref.hideCounts().contains(kind);
        } catch (Throwable t) {
            Logger.printException(() -> "HideCounts failure", t);
            return false;
        }
    }
}
