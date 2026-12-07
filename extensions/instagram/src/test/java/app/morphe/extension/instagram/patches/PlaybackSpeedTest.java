package app.morphe.extension.instagram.patches;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.lang.ref.Reference;

import org.junit.Test;

public class PlaybackSpeedTest {
    @Test
    public void parsesStoredSpeedsAndFallsBackToNormal() {
        assertEquals(1.5f, PlaybackSpeed.parseSpeed("1.5"), 0f);
        assertEquals(2f, PlaybackSpeed.parseSpeed("2"), 0f);
        assertEquals(1f, PlaybackSpeed.parseSpeed(null), 0f);
        assertEquals(1f, PlaybackSpeed.parseSpeed("fast"), 0f);
        assertEquals(1f, PlaybackSpeed.parseSpeed("NaN"), 0f);
        assertEquals(1f, PlaybackSpeed.parseSpeed("0.1"), 0f);
        assertEquals(1f, PlaybackSpeed.parseSpeed("5"), 0f);
    }

    @Test
    public void defaultReplacesOnlyInstagramsUnpickedOneX() {
        float defaultSpeed = 1.5f;
        // Untouched Reel: Instagram restores 1x, which becomes the default.
        assertEquals(Float.valueOf(1.5f), PlaybackSpeed.resolveReelSpeed(1f, null, false, defaultSpeed));
        // Any other speed Instagram restores is left alone.
        assertEquals(Float.valueOf(2f), PlaybackSpeed.resolveReelSpeed(2f, null, false, defaultSpeed));
        assertEquals(Float.valueOf(2f), PlaybackSpeed.resolveReelSpeed(2f, null, true, defaultSpeed));
        // A Reel with an explicit 1x pick in Instagram's menu is left at 1x.
        assertEquals(Float.valueOf(1f), PlaybackSpeed.resolveReelSpeed(1f, null, true, defaultSpeed));
        // A panel pick applies to its Reel only and wins on resume.
        assertEquals(Float.valueOf(1.25f), PlaybackSpeed.resolveReelSpeed(1f, 1.25f, false, defaultSpeed));
        // Nothing is applied where Instagram applies nothing, and a 1x default changes nothing.
        assertNull(PlaybackSpeed.resolveReelSpeed(null, 1.25f, false, defaultSpeed));
        assertEquals(Float.valueOf(1f), PlaybackSpeed.resolveReelSpeed(1f, null, false, 1f));
    }

    @Test
    public void labelsSpeedsWithoutTrailingZeros() {
        assertEquals("1x", PlaybackSpeed.speedLabel(1f));
        assertEquals("0.5x", PlaybackSpeed.speedLabel(0.5f));
        assertEquals("1.25x", PlaybackSpeed.speedLabel(1.25f));
        assertEquals("2x", PlaybackSpeed.speedLabel(2f));
    }

    @Test
    public void formatsMinutesAndHours() {
        assertEquals("0:00", PlaybackSpeed.formatTime(-5));
        assertEquals("0:09", PlaybackSpeed.formatTime(9_999));
        assertEquals("1:05", PlaybackSpeed.formatTime(65_000));
        assertEquals("1:01:01", PlaybackSpeed.formatTime(3_661_000));
    }

    @Test
    public void skipsStayInsideTheVideo() {
        assertEquals(15_000, PlaybackSpeed.seekTarget(5_000, 10_000, 60_000));
        assertEquals(0, PlaybackSpeed.seekTarget(4_000, -10_000, 60_000));
        assertEquals(59_999, PlaybackSpeed.seekTarget(55_000, 10_000, 60_000));
    }

    @Test
    public void menuReplacesOnlyTheMatchingMediaPanelPickEvenWhenNativeSpeedWasAlreadyOneX() {
        String media = new String("reel-media");
        String replayMedia = new String(media);
        Object otherMedia = new Object();
        PlaybackSpeed.rememberPanelPick(media, 2f);
        PlaybackSpeed.rememberPanelPick(otherMedia, 1.25f);
        assertEquals(2f, PlaybackSpeed.resolvePreparedSpeed(replayMedia, 1.5f), 0f);
        assertEquals(Float.valueOf(2f), PlaybackSpeed.resolveMediaSpeed(1f, replayMedia, 1.5f));

        assertTrue(PlaybackSpeed.rememberMenuPick(replayMedia));
        assertFalse(PlaybackSpeed.rememberMenuPick(replayMedia));
        assertEquals(Float.valueOf(1f), PlaybackSpeed.resolveMediaSpeed(1f, media, 1.5f));
        assertEquals(0f, PlaybackSpeed.resolvePreparedSpeed(media, 1.5f), 0f);
        assertEquals(Float.valueOf(1.25f), PlaybackSpeed.resolveMediaSpeed(1f, otherMedia, 1.5f));
        assertEquals(0f, PlaybackSpeed.resolvePreparedSpeed(new Object(), 1f), 0f);
        assertEquals(1.5f, PlaybackSpeed.resolvePreparedSpeed(new Object(), 1.5f), 0f);
        Reference.reachabilityFence(replayMedia);
    }
}
