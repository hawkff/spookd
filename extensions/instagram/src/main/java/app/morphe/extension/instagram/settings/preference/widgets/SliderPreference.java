/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.settings.preference.widgets;

import android.content.Context;

import java.util.function.IntFunction;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.StringSetting;
import app.morphe.extension.instagram.utils.Pref;

/**
 * A whole number from 0 to a maximum, as a slider in the screen. The value is saved when the slider settles; while it
 * is dragged, {@link #value()} already returns the new value.
 */
public final class SliderPreference extends SliderRowPreference {
    private final StringSetting setting;
    private final int max;

    /** {@code onChange} runs on every move of the slider, also before the value is saved. */
    public SliderPreference(Context context, StringSetting setting, int max, IntFunction<CharSequence> label,
            Runnable onChange) {
        super(context, max, label, onChange);
        this.setting = setting;
        this.max = max;
        setKey(setting.key);
    }

    @Override
    int saved() {
        return Pref.wholeNumber(SharedPref.getStringPref(setting), max, setting);
    }

    @Override
    void save(int value) {
        SharedPref.setStringPref(setting.key, String.valueOf(value));
    }

    /** Saves the setting's default and moves the slider there. */
    public void reset() {
        SharedPref.setStringPref(setting.key, setting.defaultValue);
        notifyChanged();
    }
}
