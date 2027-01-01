package app.morphe.extension.instagram.patches.focusLock;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.AlertDialog;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.preference.Preference;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextUtils;
import android.view.View;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TextView;

import java.util.Arrays;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;
import app.morphe.extension.instagram.settings.preference.widgets.SwitchPref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

public final class ReelsScrollLockDialogs implements Preference.OnPreferenceChangeListener, Runnable {
    private final Preference.OnPreferenceChangeListener save;
    private Handler timer;
    private boolean saving;
    private final Context context;
    private final SwitchPref toggle;
    private final Preference button;
    private final Runnable updateDependencies;

    private ReelsScrollLockDialogs(SwitchPref toggle, Preference button, Runnable updateDependencies) {
        this.context = InstagramPreferenceStyle.dialogContext(toggle.getContext());
        this.save = toggle.getOnPreferenceChangeListener();
        this.toggle = toggle;
        this.button = button;
        this.updateDependencies = updateDependencies;
    }

    public static void bind(SwitchPref toggle, Preference button, Runnable updateDependencies) {
        ReelsScrollLockDialogs dialogs = new ReelsScrollLockDialogs(toggle, button, updateDependencies);
        toggle.setOnPreferenceChangeListener(dialogs);
        dialogs.refresh();
        if (button == null) return;
        button.setOnPreferenceClickListener(pref -> {
            dialogs.refresh();
            updateDependencies.run();
            ReelsScrollLock lock = ReelsScrollLock.current();
            if (button.isEnabled()) {
                if (lock == ReelsScrollLock.OFF) dialogs.choose(lock);
                else dialogs.status(lock);
            }
            return true;
        });
    }

    @Override public boolean onPreferenceChange(Preference pref, Object value) {
        if (saving || ReelsScrollLock.isActive() || FocusLock.isForced(Settings.DISABLE_REELS_SCROLLING)) return false;
        if (!save.onPreferenceChange(pref, value)) return false;
        if (button != null) button.setEnabled(Boolean.TRUE.equals(value));
        return true;
    }

    // Only schedule for a visible settings page, never a copy built for search.
    public static void setResumed(Preference row, boolean resumed) {
        if (row == null || !(row.getOnPreferenceChangeListener() instanceof ReelsScrollLockDialogs dialogs)) return;
        if (dialogs.timer != null) dialogs.timer.removeCallbacks(dialogs);
        dialogs.timer = resumed ? new Handler(Looper.getMainLooper()) : null;
        if (resumed) dialogs.run();
    }

    @Override public void run() {
        if (saving) return;
        refresh();
        updateDependencies.run();
    }

    private void refresh() {
        ReelsScrollLock lock = ReelsScrollLock.current();
        boolean active = lock != ReelsScrollLock.OFF;
        boolean focus = FocusLock.isForced(Settings.DISABLE_REELS_SCROLLING);
        boolean saved = SharedPref.getBooleanPref(Settings.DISABLE_REELS_SCROLLING);
        // Showing a forced value must not change the underlying per-account switch.
        toggle.setPersistent(false);
        toggle.setDefaultValue(active || focus || saved);
        toggle.setChecked(active || focus || saved);
        toggle.setPersistent(!active && !focus);
        toggle.setSwitchInteractionEnabled(!active && !focus);
        toggle.setSummary(str(focus ? "spookd_focus_lock_enforced" : active ? "spookd_reels_lock_enforced"
                : "spookd_disable_reels_scrolling_desc"));
        if (button != null) {
            button.setEnabled(active || saved);
            button.setSummary(summary(lock));
        }
        if (timer != null) {
            timer.removeCallbacks(this);
            long wait = lock.pending() ? lock.delayLeft() : lock.timerLeft();
            if (focus) {
                long left = Math.max(1, FocusLock.lockedUntil() - System.currentTimeMillis());
                if (wait == 0 || left < wait) wait = left;
            }
            if (wait > 0) timer.postDelayed(this, wait);
        }
    }

    private static String date(long remaining) {
        return FocusLock.formatDate(System.currentTimeMillis() + remaining);
    }

    private static String summary(ReelsScrollLock lock) {
        if (lock == ReelsScrollLock.OFF) return str("spookd_reels_lock_desc");
        if (lock == ReelsScrollLock.UNREADABLE) return str("spookd_reels_lock_unreadable");
        if (lock.permanent()) return str("spookd_reels_lock_permanent");
        if (lock.pending()) return str("spookd_reels_lock_pending", date(lock.delayLeft()));
        StringBuilder text = new StringBuilder();
        if (lock.timerLeft() > 0) text.append(str("spookd_reels_lock_until", date(lock.timerLeft()))).append('\n');
        if (lock.needsPasscode()) text.append(str("spookd_reels_lock_passcode")).append('\n');
        if (lock.delayed()) text.append(str("spookd_reels_lock_delay"));
        return text.toString().trim();
    }

    private AlertDialog.Builder dialog() {
        return new AlertDialog.Builder(context).setTitle(str("spookd_reels_lock"))
                .setNegativeButton(str("spookd_cancel"), null);
    }

    private void status(ReelsScrollLock lock) {
        AlertDialog.Builder dialog = dialog().setMessage(summary(lock));
        if (lock.permanent()) dialog.setMessage(str("spookd_reels_lock_warning"));
        if (!lock.permanent() && lock != ReelsScrollLock.UNREADABLE) {
            dialog.setNeutralButton(str("spookd_reels_lock_stricter"), (d, w) -> choose(lock));
            if (lock.pending()) {
                dialog.setPositiveButton(str("spookd_focus_lock_button_cancel_unlock"),
                        (d, w) -> save(lock::cancelRequest));
            } else if (lock.timerLeft() == 0) {
                dialog.setMessage(summary(lock) + "\n\n" + str("spookd_reels_lock_release"));
                if (lock.retryLeft() > 0) {
                    dialog.setMessage(str("spookd_reels_lock_retry", date(lock.retryLeft())));
                } else {
                    String action = lock.delayed() ? "spookd_focus_lock_button_request_unlock" : "spookd_focus_lock_button_unlock";
                    dialog.setPositiveButton(str(action), (d, w) -> {
                        if (lock.needsPasscode()) passcode(lock, false, 0, false);
                        else unlock(lock, null);
                    });
                }
            }
        }
        dialog.show();
    }

    private LinearLayout form() {
        LinearLayout form = new LinearLayout(context);
        int inset = InstagramPreferenceStyle.dp(context, 20);
        form.setPadding(inset, inset, inset, 0);
        form.setOrientation(LinearLayout.VERTICAL);
        return form;
    }

    private void label(LinearLayout form, String key) {
        TextView text = new TextView(context);
        text.setText(str(key));
        form.addView(text);
    }

    private CheckBox option(LinearLayout form, String key, boolean required) {
        CheckBox option = new CheckBox(context);
        option.setText(str(key));
        option.setChecked(required);
        option.setEnabled(!required);
        form.addView(option);
        return option;
    }

    private EditText number(LinearLayout form, String key, int digits) {
        EditText field = new EditText(context);
        field.setHint(str(key));
        field.setInputType(InputType.TYPE_CLASS_NUMBER);
        field.setFilters(new InputFilter[]{new InputFilter.LengthFilter(digits)});
        field.setSaveEnabled(false);
        field.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO);
        form.addView(field);
        return field;
    }

    private AlertDialog formDialog(LinearLayout form, String action) {
        ScrollView scroll = new ScrollView(context);
        scroll.addView(form);
        return dialog().setView(scroll).setPositiveButton(str(action), null).create();
    }

    private void choose(ReelsScrollLock lock) {
        LinearLayout form = form();
        label(form, "spookd_reels_lock_scope");
        Spinner duration = new Spinner(context);
        duration.setContentDescription(str("spookd_focus_lock_duration"));
        String[] lengths = {str(lock.timerLeft() > 0 ? "spookd_reels_lock_keep" : "spookd_reels_lock_none"),
                str("spookd_focus_lock_duration_1_day"), str("spookd_focus_lock_duration_1_week"),
                str("spookd_focus_lock_duration_1_month"), str("spookd_reels_lock_custom"),
                str("spookd_reels_lock_permanent")};
        duration.setAdapter(new ArrayAdapter<>(context, android.R.layout.simple_spinner_dropdown_item, lengths));
        duration.setSelection(lock == ReelsScrollLock.OFF ? 2 : 0);
        form.addView(duration);
        EditText days = number(form, "spookd_reels_lock_days", 3);
        EditText hours = number(form, "spookd_reels_lock_hours", 2);
        CheckBox friend = option(form, "spookd_reels_lock_passcode", lock.needsPasscode());
        CheckBox delay = option(form, "spookd_reels_lock_delay", lock.delayed());
        label(form, "spookd_reels_lock_timer");
        duration.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            @Override public void onNothingSelected(AdapterView<?> parent) {}
            @Override public void onItemSelected(AdapterView<?> parent, View view, int index, long id) {
                days.setVisibility(index == 4 ? View.VISIBLE : View.GONE);
                hours.setVisibility(days.getVisibility());
                friend.setEnabled(index != 5 && !lock.needsPasscode());
                delay.setEnabled(index != 5 && !lock.delayed());
            }
        });
        AlertDialog dialog = formDialog(form, "spookd_focus_lock_button_lock");
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int selected = duration.getSelectedItemPosition();
            if (selected == 5) {
                dialog.dismiss();
                dialog().setMessage(str("spookd_reels_lock_warning"))
                        .setPositiveButton(str("spookd_reels_lock_forever"), (d, w) -> save(lock::lockPermanently))
                        .show();
                return;
            }
            int length = switch (selected) {
                case 1 -> 24;
                case 2 -> 7 * 24;
                case 3 -> 30 * 24;
                case 4 -> customHours(days, hours);
                default -> 0;
            };
            boolean newCode = friend.isChecked() && !lock.needsPasscode();
            if (!lock.canTighten(length, delay.isChecked(), newCode)) {
                Utils.showToastShort(str("spookd_reels_lock_invalid"));
                return;
            }
            dialog.dismiss();
            boolean wait = delay.isChecked();
            if (newCode) passcode(lock, true, length, wait);
            else save(() -> lock.tighten(length, wait, null));
        });
    }

    private static int customHours(EditText days, EditText hours) {
        try {
            int d = days.length() == 0 ? 0 : Integer.parseInt(days.getText().toString());
            int h = hours.length() == 0 ? 0 : Integer.parseInt(hours.getText().toString());
            return d >= 0 && h >= 0 && h < 24 && d * 24 + h > 0 ? d * 24 + h : -1;
        } catch (NumberFormatException e) {
            return -1;
        }
    }

    private EditText passcodeField(LinearLayout form, String hint) {
        EditText field = number(form, hint, 4);
        field.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        return field;
    }

    private void passcode(ReelsScrollLock lock, boolean setup, int hours, boolean delay) {
        LinearLayout form = form();
        if (setup) label(form, "spookd_reels_lock_setup");
        EditText first = passcodeField(form, "spookd_reels_lock_enter");
        EditText repeat = setup ? passcodeField(form, "spookd_reels_lock_repeat") : null;
        AlertDialog dialog = formDialog(form, "spookd_ok");
        dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        dialog.setOnDismissListener(d -> {
            first.getText().clear();
            if (repeat != null) repeat.getText().clear();
        });
        dialog.show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            if (first.length() != 4 || (setup && !TextUtils.equals(first.getText(), repeat.getText()))) {
                first.setError(str(setup ? "spookd_reels_lock_mismatch" : "spookd_reels_lock_enter"));
                return;
            }
            char[] code = new char[4];
            first.getText().getChars(0, 4, code, 0);
            dialog.dismiss();
            if (setup) run(code, () -> lock.tighten(hours, delay, code)
                    ? ReelsScrollLock.Result.SAVED : ReelsScrollLock.Result.FAILED);
            else unlock(lock, code);
        });
    }

    private void unlock(ReelsScrollLock lock, char[] code) {
        run(code, () -> lock.requestUnlock(code));
    }

    private void save(BooleanSupplier save) {
        run(null, () -> save.getAsBoolean() ? ReelsScrollLock.Result.SAVED : ReelsScrollLock.Result.FAILED);
    }

    private void run(char[] code, Supplier<ReelsScrollLock.Result> action) {
        saving = true;
        button.setEnabled(false);
        toggle.setSwitchInteractionEnabled(false);
        Utils.runOnBackgroundThread(() -> {
            try {
                ReelsScrollLock.Result result = action.get();
                Utils.runOnMainThread(() -> finish(result));
            } catch (RuntimeException e) {
                Logger.printException(() -> "Could not update Reels lock", e);
                Utils.runOnMainThread(() -> finish(ReelsScrollLock.Result.FAILED));
            } finally {
                if (code != null) Arrays.fill(code, '\0');
            }
        });
    }

    private void finish(ReelsScrollLock.Result result) {
        saving = false;
        run();
        if (result == ReelsScrollLock.Result.FAILED) Utils.showToastShort(str("spookd_setting_save_failed"));
        if (result == ReelsScrollLock.Result.REJECTED) {
            long retry = ReelsScrollLock.current().retryLeft();
            Utils.showToastShort(retry > 0 ? str("spookd_reels_lock_retry", date(retry))
                    : str("spookd_reels_lock_wrong"));
        }
    }
}
