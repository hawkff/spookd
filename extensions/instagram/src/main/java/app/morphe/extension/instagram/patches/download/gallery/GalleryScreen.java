package app.morphe.extension.instagram.patches.download.gallery;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.function.Function;

import app.morphe.extension.instagram.patches.dm.InboxLock;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;
import app.morphe.extension.instagram.settings.preference.widgets.SpookdType;
import app.morphe.extension.instagram.ui.InstagramUi;
import app.morphe.extension.shared.Logger;

/** A screen of saved media built in code inside the app's modal activity, behind the screen lock. Main thread. */
abstract class GalleryScreen {
    final Activity activity;
    private final float density;

    GalleryScreen(Activity activity) {
        this.activity = activity;
        density = activity.getResources().getDisplayMetrics().density;
    }

    /**
     * Fails closed: below Android 11 or without a secure screen lock only the screen-lock notice shows;
     * otherwise one credential prompt, and cancelling it closes the screen.
     */
    static void open(Activity activity, Function<Activity, GalleryScreen> create) {
        try {
            activity.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            GalleryScreen screen = create.apply(activity);
            if (!Gallery.canOpen(activity)) {
                screen.showNotice();
                return;
            }
            InboxLock.confirmViewerWithCredential(activity, () -> {
                try {
                    if (!activity.isFinishing() && !activity.isDestroyed()) screen.setup();
                } catch (Exception e) {
                    Logger.printException(() -> "Gallery screen setup failed", e);
                    activity.finish();
                }
            });
        } catch (Exception e) {
            Logger.printException(() -> "Gallery screen cannot open", e);
            activity.finish();
        }
    }

    abstract String title();

    /** Shows what was saved; only called once the credential was confirmed. */
    abstract void setup();

    /** Drops everything shown; may run more than once. */
    abstract void close();

    void onResumed() {
    }

    void onPaused() {
    }

    void onBack() {
        activity.finish();
    }

    void showNotice() {
        buildRoot().addView(message(str("spookd_vault_needs_screen_lock")), filling());
    }

    /** Toolbar, insets and back handling; sets the content view and returns the column to fill. */
    final LinearLayout buildRoot(View... toolbarActions) {
        LinearLayout root = new LinearLayout(activity);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(InstagramPreferenceStyle.backgroundColor());
        InstagramPreferenceStyle.applySystemBarStyle(activity);

        LinearLayout toolbar = new LinearLayout(activity);
        toolbar.setBaselineAligned(false);
        toolbar.setBackgroundColor(InstagramPreferenceStyle.backgroundColor());
        ImageView back = new ImageView(activity);
        InstagramUi.setThemedIcon(back, InstagramUi.DRAWABLE_ARROW_BACK);
        back.setOnClickListener(v -> onBack());
        back.setContentDescription(str("spookd_back"));
        TextView title = new TextView(activity);
        title.setText(title());
        title.setTextColor(InstagramPreferenceStyle.primaryTextColor());
        InstagramPreferenceStyle.applyToolbarLayout(activity, toolbar, back, title);
        toolbar.addView(back);
        toolbar.addView(title);
        for (View action : toolbarActions) toolbar.addView(action);
        root.addView(toolbar);

        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });
        if (activity instanceof androidx.activity.ComponentActivity) {
            try {
                ((androidx.activity.ComponentActivity) activity).getOnBackPressedDispatcher().addCallback(
                        (androidx.lifecycle.LifecycleOwner) activity,
                        new androidx.activity.OnBackPressedCallback(true) {
                            @Override
                            public void handleOnBackPressed() {
                                onBack();
                            }
                        });
            } catch (Throwable ignored) {
            }
        }
        activity.setContentView(root);
        return root;
    }

    /** Leaving the app or the screen ends it, so nothing shown outlives a stop; a rotation keeps it. */
    final void watchLifecycle() {
        Application app = activity.getApplication();
        app.registerActivityLifecycleCallbacks(new Application.ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(Activity a, Bundle b) {}
            @Override public void onActivityStarted(Activity a) {}
            @Override public void onActivitySaveInstanceState(Activity a, Bundle b) {}

            @Override
            public void onActivityResumed(Activity a) {
                if (a == activity) onResumed();
            }

            @Override
            public void onActivityPaused(Activity a) {
                if (a == activity) onPaused();
            }

            @Override
            public void onActivityStopped(Activity a) {
                if (a != activity || a.isChangingConfigurations()) return;
                close();
                a.finish();
            }

            @Override
            public void onActivityDestroyed(Activity a) {
                if (a != activity) return;
                app.unregisterActivityLifecycleCallbacks(this);
                close();
            }
        });
    }

    final TextView text(CharSequence text, int role, int color) {
        TextView view = new TextView(activity);
        view.setText(text);
        SpookdType.apply(view, role);
        view.setTextColor(color);
        return view;
    }

    final TextView message(CharSequence text) {
        TextView view = text(text, SpookdType.BODY, InstagramPreferenceStyle.secondaryTextColor());
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(24), dp(24), dp(24), dp(24));
        return view;
    }

    /** As wide as the row leaves. */
    static LinearLayout.LayoutParams weighted() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
    }

    /** As high as the column leaves. */
    static LinearLayout.LayoutParams filling() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1);
    }

    final int dp(int value) {
        return (int) (value * density);
    }
}
