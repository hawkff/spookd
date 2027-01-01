package app.morphe.extension.instagram.patches.focusLock;

import static app.morphe.extension.instagram.patches.focusLock.ReelsScrollLock.Result.REJECTED;
import static app.morphe.extension.instagram.patches.focusLock.ReelsScrollLock.Result.SAVED;
import static app.morphe.extension.instagram.patches.focusLock.ReelsScrollLock.current;
import static java.util.concurrent.TimeUnit.HOURS;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Looper;
import android.os.SystemClock;
import android.preference.Preference;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Spinner;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAlertDialog;
import org.robolectric.util.ReflectionHelpers;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.settings.AccountSettings;
import app.morphe.extension.instagram.settings.SafeStartup;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsBackup;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.settings.preference.PreferenceHelper;
import app.morphe.extension.instagram.settings.preference.widgets.SwitchPref;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public class ReelsScrollLockTest {
    private final Context context = RuntimeEnvironment.getApplication();
    private final SharedPreferences prefs = context.getSharedPreferences(Constants.SPOOKD_SETTINGS, 0);
    private final Path record = context.getNoBackupFilesDir().toPath().resolve("spookd_reels_lock");
    private final String key = Settings.DISABLE_REELS_SCROLLING.key;

    @Before public void setUp() {
        Utils.setContext(context);
        resetCache();
        SettingsStatus.disableReelsScrolling = true;
        prefs.edit().putString(AccountSettings.OWNER_KEY, "alice").putBoolean(key, true).commit();
    }

    @After public void tearDown() throws Exception {
        SettingsStatus.disableReelsScrolling = false;
        ReflectionHelpers.setStaticField(SafeStartup.class, "featuresOff", null);
        Files.deleteIfExists(record);
        resetCache();
    }

    private static void resetCache() {
        ReflectionHelpers.setStaticField(ReelsScrollLock.class, "cached", null);
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(FocusLock.class, "LOCKED_UNTIL"), "listening", false);
        Pref.invalidateCaches();
    }

    @Test public void timerOnlyLeavesSwitchOnAndCannotBeShortenedOrUnlockedEarly() {
        assertFalse(ReelsScrollLock.isActive());
        assertFalse(current().tighten(0, false, null));
        assertFalse(current().tighten(ReelsScrollLock.MAX_HOURS + 1, false, null));
        assertTrue(current().tighten(2, false, null));
        assertFalse(current().tighten(1, false, null));
        SystemClock.sleep(HOURS.toMillis(1));
        resetCache();
        assertEquals(HOURS.toMillis(1), current().timerLeft());
        assertEquals(REJECTED, current().requestUnlock(null));
        prefs.edit().putBoolean(key, false).commit();
        assertTrue(Pref.disableReelsScrolling());
        SystemClock.sleep(HOURS.toMillis(1));
        assertFalse(ReelsScrollLock.isActive());
        assertTrue(prefs.getBoolean(key, false));
    }

    @Test public void friendCodeThenWaitOnlyAfterTimerAndNoPlaintextInRecordOrBackup() throws Exception {
        char[] code = "0379".toCharArray();
        assertFalse(current().tighten(0, false, "123".toCharArray()));
        assertTrue(current().tighten(1, true, code));
        assertFalse(new String(Files.readAllBytes(record), StandardCharsets.ISO_8859_1).contains("0379"));
        ByteArrayOutputStream backup = new ByteArrayOutputStream();
        SettingsBackup.write(context, backup);
        assertFalse(backup.toString("UTF-8").contains("0379"));
        assertEquals(REJECTED, current().requestUnlock(code));
        SystemClock.sleep(HOURS.toMillis(1));
        resetCache();
        assertFalse(current().tighten(1, false, "0000".toCharArray()));
        assertEquals(REJECTED, current().requestUnlock(null));
        assertEquals(REJECTED, current().requestUnlock("0000".toCharArray()));
        assertEquals(SAVED, current().requestUnlock(code));
        assertTrue(current().pending());
        assertTrue(current().cancelRequest());
        assertEquals(REJECTED, current().requestUnlock(null));
        assertEquals(SAVED, current().requestUnlock(code));
        SystemClock.sleep(HOURS.toMillis(24) - 1);
        resetCache();
        assertTrue(Pref.disableReelsScrolling());
        SystemClock.sleep(1);
        assertFalse(Pref.disableReelsScrolling());
        assertFalse(ReelsScrollLock.isActive());
        assertFalse(prefs.getBoolean(key, true));
    }

    @Test public void repeatedWrongCodesThrottleEvenAfterRestart() {
        char[] code = "4056".toCharArray();
        assertTrue(current().tighten(0, false, code));
        for (int i = 0; i < 5; i++) assertEquals(REJECTED, current().requestUnlock("1234".toCharArray()));
        resetCache();
        assertEquals(60_000L, current().retryLeft());
        assertEquals(REJECTED, current().requestUnlock(code));
        SystemClock.sleep(60_000);
        assertEquals(SAVED, current().requestUnlock(code));
        assertFalse(ReelsScrollLock.isActive());
    }

    @Test public void tighteningCancelsPendingReleaseAndCannotBeReversedByAnOldDialog() {
        assertTrue(current().tighten(0, true, null));
        ReelsScrollLock original = current();
        assertEquals(SAVED, original.requestUnlock(null));
        assertTrue(current().tighten(48, false, null));
        assertFalse(current().pending());
        assertTrue(current().delayed());
        assertFalse(original.tighten(1, false, null));
        SystemClock.sleep(HOURS.toMillis(24));
        assertTrue(ReelsScrollLock.isActive());
        assertEquals(REJECTED, current().requestUnlock(null));
    }

    @Test public void permanentSurvivesImportResetAndDisableAllButCannotBeImported() throws Exception {
        assertTrue(current().lockPermanently());
        assertFalse(current().tighten(1, true, null));
        assertEquals(REJECTED, current().requestUnlock(null));
        ByteArrayOutputStream backup = new ByteArrayOutputStream();
        SettingsBackup.write(context, backup);
        SettingsBackup.restore(context, new ByteArrayInputStream("<map/>".getBytes(StandardCharsets.UTF_8)));
        assertTrue(Pref.disableReelsScrolling());
        SettingsBackup.reset(context);
        resetCache();
        ReflectionHelpers.setStaticField(SafeStartup.class, "featuresOff", true);
        assertTrue(current().permanent());
        assertTrue(Pref.disableReelsScrolling());
        assertTrue(Pref.strictReelsLimit());
        assertTrue(Pref.reelsAutoScrollOff());
        Files.delete(record);
        resetCache();
        SettingsBackup.restore(context, new ByteArrayInputStream(backup.toByteArray()));
        assertFalse(ReelsScrollLock.isActive());
    }

    @Test public void releaseDoesNotChangeAnotherAccountsSwitchOrDropFocusLock() {
        assertTrue(current().tighten(0, true, null));
        assertEquals(SAVED, current().requestUnlock(null));
        prefs.edit().putString(AccountSettings.OWNER_KEY, "bob").commit();
        SystemClock.sleep(HOURS.toMillis(24));
        assertFalse(ReelsScrollLock.isActive());
        assertTrue(prefs.getBoolean(key, false));

        prefs.edit().putString(Settings.FOCUS_LOCK_FORMAT.key, "2")
                .putBoolean(FocusLock.SELECTION_PREFIX + key, true)
                .putString(Settings.FOCUS_LOCK_UNTIL.key, Long.toString(Long.MAX_VALUE)).commit();
        assertTrue(current().tighten(0, true, null));
        assertEquals(SAVED, current().requestUnlock(null));
        SystemClock.sleep(HOURS.toMillis(24));
        assertFalse(ReelsScrollLock.isActive());
        assertFalse(prefs.getBoolean(key, true));
        assertTrue(FocusLock.isForced(Settings.DISABLE_REELS_SCROLLING));
        assertTrue(Pref.disableReelsScrolling());
    }

    @Test public void unreadableRecordDoesNotAllowReplacement() throws Exception {
        Files.write(record, new byte[]{1, 2});
        assertSame(ReelsScrollLock.UNREADABLE, current());
        assertTrue(ReelsScrollLock.isActive());
        assertFalse(current().tighten(1, false, null));
        assertEquals(REJECTED, current().requestUnlock(null));
    }

    @Test public void forcedSwitchCannotBeEditedAndDoesNotPersistAValueAfterReset() throws Exception {
        assertTrue(current().tighten(0, true, null));
        SettingsBackup.reset(context);
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        PreferenceHelper helper = new PreferenceHelper(activity);
        SwitchPref toggle = helper.switchPreference("Scrolling", "", Settings.DISABLE_REELS_SCROLLING);
        Preference button = helper.buttonPreference("Lock", "", "spookd_reels_lock");
        ReelsScrollLockDialogs.bind(toggle, button, () -> {});
        assertTrue(toggle.isChecked());
        assertFalse(toggle.isSwitchInteractionEnabled());
        assertFalse(toggle.getOnPreferenceChangeListener().onPreferenceChange(toggle, false));
        assertTrue(button.isEnabled());
        assertFalse(prefs.contains(key));
    }

    @Test public void expiryRefreshesBothVisibleSwitchesAndTheLockSummaryWithoutAnotherTap() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        PreferenceHelper helper = new PreferenceHelper(activity);
        SwitchPref limits = helper.switchPreference("Scrolling", "", Settings.DISABLE_REELS_SCROLLING);
        SwitchPref distractions = helper.switchPreference("Scrolling", "", Settings.DISABLE_REELS_SCROLLING);
        Preference lock = helper.buttonPreference("Lock", "", "spookd_reels_lock");
        assertTrue(current().tighten(1, false, null));
        SystemClock.sleep(HOURS.toMillis(1) - 2000);
        ReelsScrollLockDialogs.bind(limits, lock, () -> {});
        ReelsScrollLockDialogs.bind(distractions, null, () -> {});
        ReelsScrollLockDialogs.setResumed(limits, true);
        ReelsScrollLockDialogs.setResumed(distractions, true);
        CharSequence summary = lock.getSummary();
        assertFalse(limits.isSwitchInteractionEnabled());
        assertFalse(distractions.isSwitchInteractionEnabled());
        shadowOf(Looper.getMainLooper()).idleFor(3, java.util.concurrent.TimeUnit.SECONDS);
        assertTrue(limits.isSwitchInteractionEnabled());
        assertTrue(distractions.isSwitchInteractionEnabled());
        assertFalse(summary.equals(lock.getSummary()));
        assertTrue(prefs.getBoolean(key, false));
        ReelsScrollLockDialogs.setResumed(limits, false);
        ReelsScrollLockDialogs.setResumed(distractions, false);
    }

    @Test public void choosingPermanentRequiresSeparateConfirmation() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        PreferenceHelper helper = new PreferenceHelper(activity);
        SwitchPref toggle = helper.switchPreference("Scrolling", "", Settings.DISABLE_REELS_SCROLLING);
        Preference button = helper.buttonPreference("Lock", "", "spookd_reels_lock");
        ReelsScrollLockDialogs.bind(toggle, button, () -> {});
        button.getOnPreferenceClickListener().onPreferenceClick(button);
        AlertDialog choices = ShadowAlertDialog.getLatestAlertDialog();
        Spinner duration = spinner(choices.getWindow().getDecorView());
        duration.setSelection(duration.getCount() - 1);
        choices.getButton(AlertDialog.BUTTON_POSITIVE).performClick();
        AlertDialog confirm = ShadowAlertDialog.getLatestAlertDialog();
        assertNotSame(choices, confirm);
        assertTrue(confirm.isShowing());
        assertFalse(ReelsScrollLock.isActive());
        confirm.cancel();
        assertFalse(ReelsScrollLock.isActive());
    }

    private static Spinner spinner(View root) {
        if (root instanceof Spinner spinner) return spinner;
        if (root instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) {
                Spinner spinner = spinner(group.getChildAt(i));
                if (spinner != null) return spinner;
            }
        }
        return null;
    }
}
