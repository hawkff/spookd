package app.morphe.extension.instagram.patches.download;

import static org.junit.Assert.assertEquals;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import app.morphe.extension.crimera.legacydownloader.DownloadRequest.ConflictPolicy;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class DownloadDuplicatesTest {

    @Test
    public void mediaWithAKnownIdIsNeverSkippedForATakenName() {
        assertEquals(ConflictPolicy.RENAME, DownloadDuplicates.namePolicy(DownloadDuplicates.SKIP_DOWNLOADED, "22"));
    }

    @Test
    public void mediaWithoutAnIdFallsBackToTheNameRule() {
        assertEquals(ConflictPolicy.SKIP, DownloadDuplicates.namePolicy(DownloadDuplicates.SKIP_DOWNLOADED, null));
        assertEquals(ConflictPolicy.SKIP, DownloadDuplicates.namePolicy(DownloadDuplicates.SKIP_DOWNLOADED, ""));
    }

    @Test
    public void theOtherSettingsKeepTheirNameRules() {
        assertEquals(ConflictPolicy.SKIP, DownloadDuplicates.namePolicy("skip", "22"));
        assertEquals(ConflictPolicy.OVERWRITE, DownloadDuplicates.namePolicy("overwrite", "22"));
        assertEquals(ConflictPolicy.RENAME, DownloadDuplicates.namePolicy("rename", "22"));
        assertEquals(ConflictPolicy.RENAME, DownloadDuplicates.namePolicy(null, null));
    }
}
