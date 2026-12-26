/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */


package app.morphe.extension.instagram.patches.devFlags;

import org.json.JSONObject;
import java.util.Iterator;
import java.util.Map;
import java.util.HashMap;
import java.util.LinkedHashMap;

import app.morphe.extension.crimera.PikoUtils;
import app.morphe.extension.crimera.sharedPreference.BaseSharedPref;
import app.morphe.extension.instagram.settings.StringSetting;

import app.morphe.extension.instagram.constants.Constants;

public class FlagsSharedPref extends BaseSharedPref {

    private static final FlagsSharedPref INSTANCE = new FlagsSharedPref();

    public FlagsSharedPref() {
        super(Constants.REC_FLAGS);
    }

    // Static Wrapper Delegates
    public static String getStringPref(StringSetting setting) {
        return INSTANCE.getString(setting.key, setting.defaultValue);
    }

    public static Boolean setStringPref(String key, String val) {
        return INSTANCE.setString(key, val);
    }

    public static boolean flush() {
        return INSTANCE.flushPreferences();
    }

    /** Every choice in the store, which holds all flag types as text. */
    static Map<String, String> choices() {
        Map<String, String> choices = new LinkedHashMap<>();
        try {
            JSONObject flags = INSTANCE.all();
            boolean skippedEntry = false;
            for (Iterator<String> keys = flags.keys(); keys.hasNext(); ) {
                String key = keys.next();
                Object state = flags.opt(key);
                if (state instanceof String) choices.put(key, (String) state);
                else skippedEntry = true;
            }
            if (skippedEntry) PikoUtils.logger("Skipped non-string recommended flag overrides");
        } catch (Exception e) {
            PikoUtils.logger(e);
        }
        return choices;
    }

    static Map<String, Boolean> booleanOverrides(Map<String, String> choices) {
        Map<String, Boolean> outFlags = new HashMap<>();
        choices.forEach((key, state) -> {
            if (key.contains(",")) return;
            // All flag types share this store, so only explicit enable and disable choices override booleans.
            boolean enabled = state.equals(FlagState.ENABLE.toString());
            if (enabled || state.equals(FlagState.DISABLE.toString())) outFlags.put(key, enabled);
        });
        // A grouped choice takes precedence over older individual overrides, including Default.
        choices.forEach((key, state) -> {
            if (!key.contains(",")) return;
            boolean enabled = state.equals(FlagState.ENABLE.toString());
            for (String code : key.split(",")) {
                if (state.equals(FlagState.DEFAULT.toString())) outFlags.remove(code);
                else if (enabled || state.equals(FlagState.DISABLE.toString())) outFlags.put(code, enabled);
            }
        });
        return outFlags;
    }

    static Map<String, Object> extendedOverrides(Map<String, ?> choices) {
        Map<String, Object> overrides = new HashMap<>();
        for (Map.Entry<String, ?> entry : choices.entrySet()) {
            if (!(entry.getValue() instanceof String)) continue;
            String stored = (String) entry.getValue();
            String text = FlagType.stringOverride(stored);
            if (text != null) {
                overrides.put(entry.getKey(), text);
            } else {
                try {
                    Double number = FlagType.doubleOverride(entry.getKey(), stored);
                    if (number != null) overrides.put(entry.getKey(), number);
                } catch (NumberFormatException ignored) {
                    // Leave the app's value in effect for a corrupt preference.
                }
            }
        }
        return overrides;
    }

    static Map<String, Long> longOverrides(Map<String, String> choices) {
        Map<String, Long> outFlags = new HashMap<>();
        choices.forEach((key, state) -> {
            if (state.isEmpty() || Character.isLetter(state.charAt(0))) return;
            try {
                outFlags.put(key, Long.parseLong(state));
            } catch (NumberFormatException ignored) {
                // Ignore malformed or out-of-range numbers.
            }
        });
        return outFlags;
    }
}
