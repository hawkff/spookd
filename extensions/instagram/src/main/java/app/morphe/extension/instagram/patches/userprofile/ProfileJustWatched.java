package app.morphe.extension.instagram.patches.userprofile;

import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static app.morphe.extension.instagram.utils.IgStr.str;

import android.os.SystemClock;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.FrameLayout;

import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import java.util.function.ToIntFunction;

import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.instagram.utils.SafeHook;
import app.morphe.extension.shared.Utils;

@SuppressWarnings("unused")
public final class ProfileJustWatched implements Runnable, View.OnAttachStateChangeListener {
    private static final int MAX_PAGES = 5;
    private static final long POLL_MS = 250;
    private static final long PAGE_TIMEOUT_MS = 10_000;

    static final class Page {
        final Object fetcher;
        final String gridKey, cursor;
        final int count;
        final boolean loading, active;

        Page(Object fetcher, String gridKey, String cursor, int count, boolean loading, boolean active) {
            this.fetcher = fetcher;
            this.gridKey = gridKey;
            this.cursor = cursor;
            this.count = count;
            this.loading = loading;
            this.active = active;
        }
    }

    private final View grid;
    private final Button button;
    private final String key;
    private final ToIntFunction<String> position;
    private final IntConsumer scroll;
    private final Supplier<Page> page;
    private final Consumer<Object> request;
    private final View.OnLayoutChangeListener refresh = (v, l, t, r, b, oldL, oldT, oldR, oldB) -> refresh();
    private boolean loaded;
    private Page previous;
    private int requests;
    private long deadline;

    public static void onGridReady(View grid, String sourceMediaId, Object fragment) {
        try {
            if (sourceMediaId == null || !Pref.profileJustWatched()) return;
            attach(grid, sourceMediaId, key -> position(grid, key), index -> scroll(grid, index),
                    () -> Pref.profileJustWatched() ? currentPage(fragment, grid, sourceMediaId) : null,
                    ProfileJustWatched::nextPage);
        } catch (Throwable t) {
            SafeHook.logFailure("Cannot add Just watched", t);
        }
    }

    static void attach(View grid, String sourceMediaId, ToIntFunction<String> position, IntConsumer scroll,
                       Supplier<Page> page, Consumer<Object> request) {
        if (!(grid.getParent() instanceof FrameLayout parent)) return;
        int separator = sourceMediaId.indexOf('_');
        String key = separator < 0 ? sourceMediaId : sourceMediaId.substring(0, separator);
        if (key.isEmpty()) return;

        ProfileJustWatched action = new ProfileJustWatched(grid, key, position, scroll, page, request);
        parent.addView(action.button, new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        grid.addOnLayoutChangeListener(action.refresh);
        grid.addOnAttachStateChangeListener(action);
    }

    private ProfileJustWatched(View grid, String key, ToIntFunction<String> position, IntConsumer scroll,
                               Supplier<Page> page, Consumer<Object> request) {
        this.grid = grid;
        this.key = key;
        this.position = position;
        this.scroll = scroll;
        this.page = page;
        this.request = request;
        button = new Button(grid.getContext());
        button.setTag(this);
        button.setAllCaps(false);
        button.setVisibility(View.GONE);
        button.setOnClickListener(v -> {
            if (requests > 0) stop();
            else if (button.getVisibility() == View.VISIBLE) advance();
        });
    }

    private void refresh() {
        if (requests > 0) return;
        try {
            // Instagram may lay out a preloaded tab before activating it.
            previous = page.get();
            loaded = previous != null && position.applyAsInt(key) >= 0;
            if (loaded || (previous != null && !previous.loading && previous.cursor != null)) {
                String label = str(loaded ? "spookd_just_watched_button" : "spookd_find_reel");
                if (!label.contentEquals(button.getText())) button.setText(label);
                button.setVisibility(View.VISIBLE);
                return;
            }
        } catch (Throwable t) {
            SafeHook.logFailure("Cannot locate source reel", t);
        }
        button.setVisibility(View.GONE);
    }

    @Override public void run() {
        if (requests > 0) advance();
    }

    private void advance() {
        try {
            Page now = page.get();
            if (now == null || !now.active || !grid.isAttachedToWindow() || !grid.isShown()
                    || grid.getWindowVisibility() != View.VISIBLE || grid.getParent() != button.getParent()
                    || previous == null || previous.fetcher != now.fetcher || !previous.gridKey.equals(now.gridKey)) {
                stop();
                return;
            }
            if (requests > 0 && SystemClock.uptimeMillis() >= deadline) {
                stop();
                Utils.showToastShort(str("spookd_find_reel_timeout"));
                return;
            }
            int index = position.applyAsInt(key);
            if (index >= 0) {
                scroll.accept(index);
                requests = 0;
                grid.removeOnLayoutChangeListener(refresh);
                grid.removeOnAttachStateChangeListener(this);
                ((FrameLayout) button.getParent()).removeView(button);
                return;
            }
            // The fetcher can publish its cursor before the adapter commits the new rows.
            if (requests > 0 && (now.loading || (now.cursor != null
                    && (now.count <= previous.count || now.cursor.equals(previous.cursor))))) {
                grid.postDelayed(this, POLL_MS);
                return;
            }
            // A stale Just watched tap must not silently become a network request.
            if (loaded || now.loading || now.cursor == null || requests >= MAX_PAGES) {
                if (requests > 0) Utils.showToastShort(str("spookd_find_reel_no_match"));
                stop();
                return;
            }
            previous = now;
            requests++;
            deadline = SystemClock.uptimeMillis() + PAGE_TIMEOUT_MS;
            button.setText(str("spookd_cancel"));
            request.accept(now.fetcher);
            if (requests > 0) grid.postDelayed(this, POLL_MS);
        } catch (Throwable t) {
            stop();
            SafeHook.logFailure("Cannot jump to source reel", t);
        }
    }

    // A cached grid can leave and reenter the foreground between two page polls.
    public static void onTabHidden(View grid) {
        if (grid == null || !(grid.getParent() instanceof FrameLayout parent)) return;
        for (int i = 0; i < parent.getChildCount(); i++) {
            if (parent.getChildAt(i).getTag() instanceof ProfileJustWatched action
                    && action.grid == grid && action.requests > 0) action.stop();
        }
    }

    private void stop() {
        // Instagram owns any in-flight request. Cancel only our jump and further requests.
        grid.removeCallbacks(this);
        requests = 0;
        refresh();
    }

    @Override public void onViewAttachedToWindow(View view) { refresh(); }
    @Override public void onViewDetachedFromWindow(View view) {
        grid.removeCallbacks(this);
        requests = 0;
        previous = null;
        button.setVisibility(View.GONE);
    }

    // Replaced at patch time with the profile tab's native pagination and grid operations.
    public static Page currentPage(Object fragment, View grid, String sourceMediaId) { return null; }
    public static void nextPage(Object fetcher) { }
    public static int position(View grid, String key) { return -1; }
    public static void scroll(View grid, int position) { }
}
