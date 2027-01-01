package app.morphe.extension.instagram.patches.userprofile;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static app.morphe.extension.instagram.utils.IgStr.str;

import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;

import java.util.function.IntConsumer;
import java.util.function.ToIntFunction;

import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.instagram.utils.SafeHook;

@SuppressWarnings("unused")
public final class ProfileJustWatched {
    private ProfileJustWatched() {
    }

    public static void onGridReady(View grid, String sourceMediaId) {
        try {
            if (sourceMediaId == null || !Pref.profileJustWatched()) return;
            attach(grid, sourceMediaId, key -> position(grid, key), index -> scroll(grid, index));
        } catch (Throwable t) {
            SafeHook.logFailure("Cannot add Just watched", t);
        }
    }

    static void attach(View grid, String sourceMediaId, ToIntFunction<String> position, IntConsumer scroll) {
        if (!(grid.getParent() instanceof FrameLayout parent)) return;
        int separator = sourceMediaId.indexOf('_');
        String key = separator < 0 ? sourceMediaId : sourceMediaId.substring(0, separator);
        if (key.isEmpty()) return;

        Button button = new Button(grid.getContext());
        button.setText(str("spookd_just_watched_button"));
        button.setAllCaps(false);
        button.setVisibility(View.GONE);
        View.OnLayoutChangeListener refresh = (v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            boolean loaded = SafeHook.decide("Cannot locate source reel", false, () -> position.applyAsInt(key) >= 0);
            button.setVisibility(loaded ? View.VISIBLE : View.GONE);
        };
        button.setOnClickListener(v -> {
            try {
                // The sort or loaded pages may have changed since the last layout.
                int index = position.applyAsInt(key);
                if (index >= 0) scroll.accept(index);
                grid.removeOnLayoutChangeListener(refresh);
                parent.removeView(button);
            } catch (Throwable t) {
                SafeHook.logFailure("Cannot jump to source reel", t);
            }
        });
        parent.addView(button, new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        grid.addOnLayoutChangeListener(refresh);
    }

    // Replaced at patch time with the grid adapter's key lookup and RecyclerView.scrollToPosition.
    public static int position(View grid, String key) {
        return -1;
    }

    public static void scroll(View grid, int position) {
    }
}
