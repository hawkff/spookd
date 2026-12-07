package app.morphe.extension.instagram.patches.confirm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.widget.Button;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE, shadows = {
        CapturedAccountActionTestSupport.PlatformDialogStyle.class,
        CapturedAccountActionTestSupport.CurrentActivity.class,
        CapturedAccountActionTestSupport.Strings.class
})
@LooperMode(LooperMode.Mode.PAUSED)
public class CapturedPostConfirmDialogTest extends CapturedAccountActionTestSupport {
    @Test
    public void queuedPositiveAfterDismissCannotApplyOptimismOrDispatch() {
        for (String action : List.of(ActionConfirm.LIKE, ActionConfirm.REPOST)) {
            AtomicInteger optimistic = new AtomicInteger();
            AtomicInteger dispatch = new AtomicInteger();
            CapturedPostConfirm.Pending pending = new CapturedPostConfirm.Pending(new Object(),
                    () -> true, optimistic::incrementAndGet, dispatch::incrementAndGet);
            assertTrue(ActionConfirm.askCapturedPost(action, "Confirm", "Account: A\nPost: fixed", pending));
            AlertDialog shown = dialog();
            shown.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
            shown.dismiss();
            assertFalse(shown.isShowing());
            AtomicBoolean consumed = ReflectionHelpers.getField(pending, "consumed");
            assertFalse(consumed.get());
            idle();
            assertEquals(0, optimistic.get());
            assertEquals(0, dispatch.get());
            assertFalse(pending.approve());
        }
    }

    @Test
    public void ordinaryPositiveAppliesOptimismAndDispatchExactlyOnce() {
        for (String action : List.of(ActionConfirm.LIKE, ActionConfirm.REPOST)) {
            AtomicInteger optimistic = new AtomicInteger();
            AtomicInteger dispatch = new AtomicInteger();
            CapturedPostConfirm.Pending pending = new CapturedPostConfirm.Pending(new Object(),
                    () -> true, optimistic::incrementAndGet, dispatch::incrementAndGet);
            assertTrue(ActionConfirm.askCapturedPost(action, "Confirm", "Account: A\nPost: fixed", pending));
            Button positive = dialog().getButton(AlertDialog.BUTTON_POSITIVE);
            positive.performClick();
            positive.performClick();
            idle();
            assertEquals(1, optimistic.get());
            assertEquals(1, dispatch.get());
            assertFalse(pending.approve());
        }
    }
}
