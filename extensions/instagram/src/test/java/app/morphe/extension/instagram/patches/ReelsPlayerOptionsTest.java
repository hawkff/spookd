package app.morphe.extension.instagram.patches;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ReelsPlayerOptionsTest {
    private enum Source { FEED_TIMELINE, FEED_TIMELINE_POST_TAP, CLIPS_TAB, FEED_CONTEXTUAL_PROFILE }

    @Test
    public void onlyHomeFeedSourcesCountAsExpandedFeedVideos() {
        assertTrue(ReelsPlayerOptions.isHomeFeedSource(Source.FEED_TIMELINE));
        assertTrue(ReelsPlayerOptions.isHomeFeedSource(Source.FEED_TIMELINE_POST_TAP));
        assertFalse(ReelsPlayerOptions.isHomeFeedSource(Source.CLIPS_TAB));
        assertFalse(ReelsPlayerOptions.isHomeFeedSource(Source.FEED_CONTEXTUAL_PROFILE));
        assertFalse(ReelsPlayerOptions.isHomeFeedSource("FEED_TIMELINE"));
        assertFalse(ReelsPlayerOptions.isHomeFeedSource(null));
    }

    @Test
    public void anExpandedFeedViewerIsMutedOnlyOnItsFirstSoundCheck() {
        Object viewer = new Object();

        assertTrue(ReelsPlayerOptions.firstSoundCheck(viewer));
        assertFalse(ReelsPlayerOptions.firstSoundCheck(viewer));
        assertTrue(ReelsPlayerOptions.firstSoundCheck(new Object()));
        assertFalse(ReelsPlayerOptions.firstSoundCheck(null));
    }

    @Test
    public void failedSeekLeavesTheSameRequestEligibleForOneSuccessfulRetry() {
        Object player = new Object();
        Object ended = new String("same Reel");
        ReelsPlayerOptions.markEnded(player, ended);

        assertFalse(ReelsPlayerOptions.finishEndedReelSeek(ended, false, true));
        assertFalse(ReelsPlayerOptions.finishEndedReelSeek(new String("same Reel"), true, true));
        assertFalse(ReelsPlayerOptions.finishEndedReelSeek(null, true, true));
        assertTrue(ReelsPlayerOptions.finishEndedReelSeek(ended, true, true));
        assertFalse(ReelsPlayerOptions.finishEndedReelSeek(ended, true, true));
    }

    @Test
    public void onlyStartingThePlayerThatEndedClearsItsRequest() {
        Object player = new Object();
        Object ended = new Object();
        ReelsPlayerOptions.markEnded(player, ended);

        ReelsPlayerOptions.onReelStarted(new Object());
        ReelsPlayerOptions.onReelStarted(null);
        assertTrue(ReelsPlayerOptions.finishEndedReelSeek(ended, true, true));

        ReelsPlayerOptions.markEnded(player, ended);
        ReelsPlayerOptions.onReelStarted(player);
        assertFalse(ReelsPlayerOptions.finishEndedReelSeek(ended, false, true));
        assertFalse(ReelsPlayerOptions.finishEndedReelSeek(ended, true, true));
    }

    @Test
    public void aFailedSeekCannotRestoreAnEarlierRequestOverALaterEnd() {
        Object player = new Object();
        Object first = new Object();
        Object second = new Object();
        ReelsPlayerOptions.markEnded(player, first);
        ReelsPlayerOptions.markEnded(player, second);
        ReelsPlayerOptions.markEnded(player, null);

        assertFalse(ReelsPlayerOptions.finishEndedReelSeek(first, false, true));
        assertFalse(ReelsPlayerOptions.finishEndedReelSeek(first, true, true));
        assertTrue(ReelsPlayerOptions.finishEndedReelSeek(second, true, true));
    }

    @Test
    public void turningStopLoopingOffDropsTheEndedRequest() {
        Object player = new Object();
        Object ended = new Object();
        ReelsPlayerOptions.markEnded(player, ended);

        assertFalse(ReelsPlayerOptions.finishEndedReelSeek(ended, true, false));
        assertFalse(ReelsPlayerOptions.finishEndedReelSeek(ended, true, true));
    }
}
