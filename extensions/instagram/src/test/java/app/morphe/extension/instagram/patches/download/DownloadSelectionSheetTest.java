package app.morphe.extension.instagram.patches.download;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.Arrays;
import java.util.Collections;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class DownloadSelectionSheetTest {

    @Test
    public void linkLinesPutsOneViewableLinkPerLineInOrderAndLeavesOutMissingOnes() {
        assertEquals("https://scontent.cdninstagram.com/v/a.jpg?stp=1\nhttps://x.fbcdn.net/b.mp4",
                DownloadSelectionSheet.linkLines(Arrays.asList(
                        "https://scontent.cdninstagram.com/v/a.jpg?stp=1&dl=1", null, " ", " https://x.fbcdn.net/b.mp4 ")));
    }

    @Test
    public void linkLinesOfNoLinksIsEmpty() {
        assertEquals("", DownloadSelectionSheet.linkLines(Collections.emptyList()));
        assertEquals("", DownloadSelectionSheet.linkLines(Arrays.asList(null, "")));
    }
}
