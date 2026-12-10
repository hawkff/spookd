package app.morphe.extension.instagram.patches.distractionFree;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;
import android.widget.FrameLayout;

import java.util.concurrent.atomic.AtomicBoolean;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public class CommentGiftsButtonTest {
    @Test
    public void onlyResolvedGiftIdsMatch() {
        int[] giftIds = {0x7f0b0d7c, 0, 0x7f0b22ac};
        assertTrue(DistractionFreeHides.isCommentGiftId(0x7f0b0d7c, giftIds));
        assertTrue(DistractionFreeHides.isCommentGiftId(0x7f0b22ac, giftIds));
        assertFalse(DistractionFreeHides.isCommentGiftId(0x7f0b0d81, giftIds));
        // An id that failed to resolve must not match views without an id.
        assertFalse(DistractionFreeHides.isCommentGiftId(0, giftIds));
        assertFalse(DistractionFreeHides.isCommentGiftId(View.NO_ID, giftIds));
    }

    @Test
    public void giftButtonShownAgainIsHiddenBeforeTheNextDraw() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout composer = new FrameLayout(activity);
        View gift = new View(activity);
        composer.addView(gift);
        DistractionFreeHides.keepGone(gift, () -> true);
        assertEquals(View.GONE, gift.getVisibility());

        // The guard follows the view when it is attached after the lookup.
        activity.setContentView(composer);

        gift.setVisibility(View.VISIBLE);
        gift.getViewTreeObserver().dispatchOnPreDraw();
        assertEquals(View.GONE, gift.getVisibility());
    }

    @Test
    public void turningTheSwitchOffLetsInstagramShowTheButtonAgain() {
        AtomicBoolean hidden = new AtomicBoolean(true);
        View gift = attachedGiftView();
        DistractionFreeHides.keepGone(gift, hidden::get);

        hidden.set(false);
        gift.setVisibility(View.VISIBLE);
        gift.getViewTreeObserver().dispatchOnPreDraw();
        assertEquals(View.VISIBLE, gift.getVisibility());

        // Instagram's own hide also stands while the switch is off.
        gift.setVisibility(View.INVISIBLE);
        gift.getViewTreeObserver().dispatchOnPreDraw();
        assertEquals(View.INVISIBLE, gift.getVisibility());
    }

    private static View attachedGiftView() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout composer = new FrameLayout(activity);
        View gift = new View(activity);
        composer.addView(gift);
        activity.setContentView(composer);
        return gift;
    }
}
