package app.morphe.extension.instagram.patches.story;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.os.Looper;
import android.widget.FrameLayout;
import android.widget.ImageView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.LooperMode;
import org.robolectric.util.ReflectionHelpers;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
@LooperMode(LooperMode.Mode.PAUSED)
public class StorySeenButtonTest {
    @Test
    public void queuedFailureCannotRestoreThePreviousStorysClickListener() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout row = new FrameLayout(activity);
        ImageView eye = new ImageView(activity);
        eye.setImageDrawable(new ColorDrawable());
        eye.setTag(ReflectionHelpers.getStaticField(StorySeenButtonView.class, "BUTTON_TAG"));
        row.addView(eye);
        activity.setContentView(row);
        StorySeenKey key = StorySeenKey.from("viewer", "story");
        StorySeenButton.bindButton(new StorySeenButton.CapturedStory(null, new Object(), null, null), eye, key);
        assertTrue(eye.hasOnClickListeners());

        StorySeenBindingUpdates updates = ReflectionHelpers.getStaticField(StorySeenButton.class, "BINDING_UPDATES");
        eye.setEnabled(false);
        updates.fail(key);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(eye.isEnabled());

        updates.fail(key);
        StorySeenButtonView.deactivate(row);
        shadowOf(Looper.getMainLooper()).idle();

        assertFalse(eye.isEnabled());
        assertFalse(eye.hasOnClickListeners());
    }
}
