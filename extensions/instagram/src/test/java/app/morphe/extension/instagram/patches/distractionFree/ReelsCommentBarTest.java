package app.morphe.extension.instagram.patches.distractionFree;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.content.Context;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class ReelsCommentBarTest {
    @Test
    public void removePromptCollapsesItsRowAndKeepsTheAdjacentControl() {
        Context context = RuntimeEnvironment.getApplication();
        FrameLayout root = new FrameLayout(context);
        FrameLayout frame = new FrameLayout(context);
        FrameLayout row = new FrameLayout(context);
        View prompt = new View(context);
        View adjacentControl = new View(context);
        root.addView(frame, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 100));
        frame.addView(row);
        frame.addView(adjacentControl);
        row.addView(prompt);

        // The second call receives the already detached prompt and must leave the hierarchy alone.
        for (int call = 0; call < 2; call++) {
            ReelsCommentBar.removePrompt(prompt);

            assertNull(prompt.getParent());
            assertEquals(0, row.getChildCount());
            assertEquals(View.GONE, row.getVisibility());
            assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, frame.getLayoutParams().height);
            assertEquals(2, frame.getChildCount());
            assertSame(row, frame.getChildAt(0));
            assertSame(adjacentControl, frame.getChildAt(1));
            assertEquals(View.VISIBLE, adjacentControl.getVisibility());
        }
    }
}
