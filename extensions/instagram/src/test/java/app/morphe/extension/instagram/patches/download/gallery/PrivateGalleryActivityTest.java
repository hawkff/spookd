package app.morphe.extension.instagram.patches.download.gallery;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Robolectric;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class PrivateGalleryActivityTest {
    @Test
    public void theInstantsEntryStartsAccountScopedWithoutChangingTheGenericGalleryPreference() throws Exception {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        activity.getSharedPreferences("piko_gallery_view", Activity.MODE_PRIVATE)
                .edit().putBoolean("account_only", false).commit();
        activity.setIntent(new Intent().putExtra(PrivateGalleryActivity.EXTRA_SOURCE, "instants"));
        Class<?> controller = Class.forName(PrivateGalleryActivity.class.getName() + "$Controller");
        java.lang.reflect.Constructor<?> constructor = controller.getDeclaredConstructor(Activity.class);
        constructor.setAccessible(true);
        java.lang.reflect.Field scoped = controller.getDeclaredField("accountScopedEntry");
        scoped.setAccessible(true);
        assertTrue(scoped.getBoolean(constructor.newInstance(activity)));
        assertFalse(activity.getSharedPreferences("piko_gallery_view", Activity.MODE_PRIVATE).getBoolean("account_only", true));
        activity.setIntent(new Intent());
        assertFalse(scoped.getBoolean(constructor.newInstance(activity)));
        activity.finish();
    }

    @Test
    public void thumbnailsAreSampledDownOnlyWhileBothSidesStillCoverTheTile() {
        assertEquals(1, PrivateGalleryActivity.sampleSize(300, 300, 300));
        assertEquals(4, PrivateGalleryActivity.sampleSize(4000, 1200, 300));
        assertEquals(2, PrivateGalleryActivity.sampleSize(1200, 700, 300));
    }

    @Test
    public void aThumbnailOfASmallSourceIsAsLargeAsItCanBe() {
        assertEquals(200, PrivateGalleryActivity.bestShorterSide(400, 200, 300, true));
        assertEquals(300, PrivateGalleryActivity.bestShorterSide(1200, 600, 300, true));
        assertEquals(200, PrivateGalleryActivity.bestShorterSide(200, 400, 300, false));
        assertEquals(300, PrivateGalleryActivity.bestShorterSide(1920, 1080, 300, false));
        assertEquals(Integer.MAX_VALUE, PrivateGalleryActivity.bestShorterSide(0, 0, 300, true));
    }

    @Test
    public void scaledVideoFramesStillCoverTheTileOnTheirShorterSide() {
        assertEquals(300, PrivateGalleryActivity.frameBox(1080, 1080, 300));
        assertEquals(533, PrivateGalleryActivity.frameBox(1920, 1080, 300));
        assertEquals(533, PrivateGalleryActivity.frameBox(1080, 1920, 300));
        assertEquals(1200, PrivateGalleryActivity.frameBox(10000, 100, 300));
        assertEquals(0, PrivateGalleryActivity.frameBox(0, 1080, 300));
    }

    @Test
    public void pickModeListsPhotosAndOnlyOffersVideosWhenThePickerTakesThem() {
        assertTrue(PrivateGalleryActivity.pickable(GalleryItem.PHOTO, true));
        assertTrue(PrivateGalleryActivity.pickable(GalleryItem.PHOTO, false));
        assertTrue(PrivateGalleryActivity.pickable(GalleryItem.VIDEO, false));
        assertFalse(PrivateGalleryActivity.pickable(GalleryItem.VIDEO, true));
        assertFalse(PrivateGalleryActivity.pickable(GalleryItem.AUDIO, false));
        assertFalse(PrivateGalleryActivity.pickable("voice", false));
    }

    @Test
    public void aPickedItemReturnsItsUriWithAReadGrant() {
        Uri uri = Uri.parse("content://com.example.fileprovider/cache/piko_share/pick-1/a.jpg");

        Intent result = PrivateGalleryActivity.pickResult(uri);

        assertEquals(Activity.RESULT_OK, PrivateGalleryActivity.pickResultCode(uri));
        assertEquals(uri, result.getData());
        assertTrue((result.getFlags() & Intent.FLAG_GRANT_READ_URI_PERMISSION) != 0);
    }

    @Test
    public void cancellingReturnsNoData() {
        assertEquals(Activity.RESULT_CANCELED, PrivateGalleryActivity.pickResultCode(null));
        assertNull(PrivateGalleryActivity.pickResult(null));
    }
}
