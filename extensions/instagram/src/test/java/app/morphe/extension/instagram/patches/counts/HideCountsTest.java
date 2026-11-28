package app.morphe.extension.instagram.patches.counts;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class HideCountsTest {
    // Like, comment, repost, save and share text view ids, in the order HideCounts resolves them.
    private static final int[] IDS = {11, 12, 13, 14, 15};

    enum SocialType { FOLLOWED_BY, LIKED_BY }

    static final class SocialLine {
        final String text = "alice";
        final SocialType type;

        SocialLine(SocialType type) {
            this.type = type;
        }
    }

    static final class OtherSocialLine {
        final SocialType kind;

        OtherSocialLine(SocialType kind) {
            this.kind = kind;
        }
    }

    @Test
    public void reelRailTextsMapToTheirCounts() {
        assertEquals(HideCounts.LIKES, HideCounts.reelCountKind(IDS, 11, false));
        assertEquals(HideCounts.LIKES, HideCounts.reelCountKind(IDS, 11, true));
        assertEquals(HideCounts.COMMENTS, HideCounts.reelCountKind(IDS, 12, false));
        assertEquals(HideCounts.REPOSTS, HideCounts.reelCountKind(IDS, 13, false));
        assertEquals(HideCounts.SAVES, HideCounts.reelCountKind(IDS, 14, false));
        assertEquals(HideCounts.SHARES, HideCounts.reelCountKind(IDS, 15, false));
    }

    @Test
    public void truncatedLabelThatSharesTheShareCountIdIsKept() {
        assertNull(HideCounts.reelCountKind(IDS, 15, true));
    }

    @Test
    public void otherAndUnresolvedViewsAreKept() {
        assertNull(HideCounts.reelCountKind(IDS, 99, false));
        assertNull(HideCounts.reelCountKind(new int[IDS.length], 0, false));
    }

    @Test
    public void onlyLikedByLinesAreLikedBy() throws Exception {
        assertTrue(HideCounts.isLikedBy(new SocialLine(SocialType.LIKED_BY)));
        assertFalse(HideCounts.isLikedBy(new SocialLine(SocialType.FOLLOWED_BY)));
        assertFalse(HideCounts.isLikedBy(new SocialLine(null)));
        // A second model class is inspected on its own.
        assertTrue(HideCounts.isLikedBy(new OtherSocialLine(SocialType.LIKED_BY)));
        assertFalse(HideCounts.isLikedBy(new SocialLine(SocialType.FOLLOWED_BY)));
    }
}
