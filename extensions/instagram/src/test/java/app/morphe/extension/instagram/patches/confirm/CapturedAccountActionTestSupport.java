package app.morphe.extension.instagram.patches.confirm;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.os.Looper;
import android.view.ContextThemeWrapper;
import android.view.View;

import org.junit.After;
import org.junit.Before;
import org.robolectric.Robolectric;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.util.ReflectionHelpers;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.SafeStartup;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;
import app.morphe.extension.instagram.utils.IgStr;

import static org.robolectric.Shadows.shadowOf;

public abstract class CapturedAccountActionTestSupport {
    static Activity activity;
    static Object active;
    static Looper dialogLooper;
    final Object session = new Object();
    View button;
    private Class<?> utils;
    private ActivityController<Activity> controller;
    private Object savedContext;
    private Object savedOff;
    private boolean savedRequest;
    private boolean savedUnfollow;

    @Implements(value = CapturedAccountAction.class, isInAndroidSdk = false)
    public static class AccountReader {
        @Implementation protected static Object currentSession() { return active; }
        @Implementation protected static String accountId(Object session) { return "account-A"; }
    }

    @Implements(className = "app.morphe.extension.shared.Utils", isInAndroidSdk = false)
    public static class CurrentActivity {
        @Implementation protected static Activity getActivity() { return activity; }
    }

    @Implements(value = InstagramPreferenceStyle.class, isInAndroidSdk = false)
    public static class PlatformDialogStyle {
        @Implementation protected static Context dialogContext(Context base) {
            dialogLooper = Looper.myLooper();
            return new ContextThemeWrapper(base, android.R.style.Theme_DeviceDefault_Light);
        }
    }

    @Implements(value = IgStr.class, isInAndroidSdk = false)
    public static class Strings {
        @Implementation protected static String str(String key, Object... args) {
            return "spookd_confirm_account_target".equals(key)
                    ? "Account: " + args[0] + "\nTarget: " + args[1] : key;
        }
    }

    @Before public void setupDialog() throws ClassNotFoundException {
        utils = Class.forName("app.morphe.extension.shared.Utils");
        savedContext = ReflectionHelpers.getStaticField(utils, "context");
        savedOff = ReflectionHelpers.getStaticField(SafeStartup.class, "featuresOff");
        ReflectionHelpers.setStaticField(utils, "context", RuntimeEnvironment.getApplication());
        ReflectionHelpers.setStaticField(SafeStartup.class, "featuresOff", false);
        savedRequest = SharedPref.getBooleanPref(Settings.CONFIRM_FOLLOW_REQUEST);
        savedUnfollow = SharedPref.getBooleanPref(Settings.CONFIRM_UNFOLLOW);
        SharedPref.setBooleanPref(Settings.CONFIRM_FOLLOW_REQUEST.key, true);
        SharedPref.setBooleanPref(Settings.CONFIRM_UNFOLLOW.key, true);
        active = session;
        dialogLooper = null;
        controller = Robolectric.buildActivity(Activity.class).setup();
        activity = controller.get();
        button = new View(activity);
        activity.setContentView(button);
    }

    @After public void restoreDialog() {
        if (utils == null) return;
        try {
            AlertDialog dialog = ShadowAlertDialog.getLatestAlertDialog();
            if (dialog != null) dialog.dismiss();
            idle();
            if (controller != null) controller.pause().stop().destroy();
            idle();
        } finally {
            SharedPref.setBooleanPref(Settings.CONFIRM_FOLLOW_REQUEST.key, savedRequest);
            SharedPref.setBooleanPref(Settings.CONFIRM_UNFOLLOW.key, savedUnfollow);
            ReflectionHelpers.setStaticField(SafeStartup.class, "featuresOff", savedOff);
            ReflectionHelpers.setStaticField(utils, "context", savedContext);
            active = null;
            activity = null;
            controller = null;
        }
    }

    static AlertDialog dialog() { return ShadowAlertDialog.getLatestAlertDialog(); }
    static void idle() { shadowOf(Looper.getMainLooper()).idle(); }
    static void approve() { dialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick(); idle(); }
    static void cancel() { dialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick(); idle(); }
}
