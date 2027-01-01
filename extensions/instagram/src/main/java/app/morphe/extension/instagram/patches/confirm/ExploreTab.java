package app.morphe.extension.instagram.patches.confirm;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.View;

import java.lang.ref.WeakReference;
import java.lang.reflect.Method;

import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.instagram.utils.SafeHook;

/** Main-thread hooks for the Explore tab and its grid's pull-to-refresh callback. */
@SuppressWarnings("unused")
public final class ExploreTab {
    static final int NATIVE = 0, SCROLL = 1, SEARCH = -1;
    private static boolean retap;
    private static WeakReference<Activity> pending;
    private static boolean keyboard = true;
    private static boolean asking;
    private static Object replay;

    private ExploreTab() {}

    public static void onTabClick(Activity activity, Object tab, boolean selected) {
        pending = null;
        retap = false;
        if (!(tab instanceof Enum<?>) || !"SEARCH".equals(((Enum<?>) tab).name())) return;
        try {
            if (!enabled()) return;
            retap = selected;
            if (!selected && Pref.on(Settings.EXPLORE_TAB_SEARCH_FROM_OTHER_TABS)) {
                WeakReference<Activity> request = new WeakReference<>(activity);
                pending = request;
                // A restored child screen may never resume the grid. Don't open search on a later Back.
                activity.getWindow().getDecorView().postDelayed(() -> {
                    if (pending == request) pending = null;
                }, 5000);
            }
        } catch (Throwable t) {
            pending = null;
            SafeHook.logFailure("Explore tab click failed", t);
        }
    }

    public static void endRetap() {
        retap = false;
    }

    private static boolean enabled() {
        return SettingsStatus.exploreTab && !Pref.disableExplore();
    }

    public static void onResume(View grid, Object search, String open) {
        WeakReference<Activity> request = pending;
        if (request == null || grid == null || search == null) return;
        try {
            Activity activity = request.get();
            if (activity == null || activity != ActionConfirm.activityOf(grid.getContext())) return;
            // Wait for the tab transaction to finish before pushing the search fragment.
            activity.getWindow().getDecorView().post(() -> {
                if (pending != request) return;
                pending = null;
                SafeHook.decide("Explore search failed", false, () -> {
                    if (!grid.isShown() || !grid.hasWindowFocus() || !enabled()
                            || !Pref.on(Settings.EXPLORE_TAB_SEARCH_FROM_OTHER_TABS)) return false;
                    openSearch(search, open);
                    return true;
                });
            });
        } catch (Throwable t) {
            pending = null;
            SafeHook.logFailure("Explore resume failed", t);
        }
    }

    public static int onRetap(View grid, Object search, String open) {
        if (!retap || grid == null) return NATIVE;
        try {
            String mode = Pref.value(Settings.EXPLORE_TAB_TAP_ACTION);
            if ("scroll_top".equals(mode) || ("scroll_then_search".equals(mode) && grid.canScrollVertically(-1))) {
                return SCROLL;
            }
            if (search != null && ("search".equals(mode) || "scroll_then_search".equals(mode))) {
                openSearch(search, open);
                return SEARCH;
            }
        } catch (Throwable t) {
            SafeHook.logFailure("Explore re-tap failed", t);
        }
        return NATIVE;
    }

    // Both touch and accessibility use this method. Calling it directly leaves their listeners intact.
    private static void openSearch(Object search, String open) throws ReflectiveOperationException {
        Method launch = search.getClass().getDeclaredMethod(open);
        launch.setAccessible(true);
        keyboard = Pref.on(Settings.EXPLORE_TAP_SEARCH_KEYBOARD);
        try {
            launch.invoke(search);
        } finally {
            keyboard = true;
        }
    }

    public static boolean showKeyboard() {
        return keyboard;
    }

    /** The tab reaches this gate only after Instagram's cooldown. Only a pull has a spinner to stop. */
    public static boolean allowRefresh(Object handler, String refresh, View grid, Object spinner, String setLoading) {
        return SafeHook.decide("Explore confirmation failed", true, () -> {
            if (handler == replay || (spinner == null && !retap) || grid == null || !enabled()
                    || !Pref.on(Settings.EXPLORE_CONFIRM_REFRESH)) return true;
            if (asking) return false;
            Activity activity = ActionConfirm.activityOf(grid.getContext());
            if (activity == null || activity.isFinishing() || !grid.isAttachedToWindow()) return true;
            Method run = handler.getClass().getMethod(refresh);
            Method loading = spinner == null ? null : spinner.getClass().getMethod(setLoading, boolean.class);
            boolean[] done = {false};
            AlertDialog dialog = new AlertDialog.Builder(InstagramPreferenceStyle.dialogContext(activity))
                    .setTitle(str("spookd_confirm_refresh_title"))
                    .setNegativeButton(str("spookd_cancel"), null)
                    .setPositiveButton(str("spookd_confirm_refresh_action"), (shown, which) -> {
                        if (!grid.isShown()) return;
                        replay = handler;
                        try {
                            run.invoke(handler);
                            done[0] = true;
                        } catch (Throwable t) {
                            SafeHook.logFailure("Explore refresh failed", t);
                        } finally {
                            replay = null;
                        }
                    }).create();
            ActionConfirm.showUntilPaused(activity, dialog, () -> {
                asking = false;
                if (done[0] || loading == null || !grid.isAttachedToWindow()) return;
                try {
                    loading.invoke(spinner, false);
                } catch (Throwable t) {
                    SafeHook.logFailure("Explore spinner cleanup failed", t);
                }
            });
            asking = true;
            return false;
        });
    }
}
