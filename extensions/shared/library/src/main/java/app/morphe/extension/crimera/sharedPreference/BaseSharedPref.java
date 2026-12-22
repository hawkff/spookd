/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
*/


package app.morphe.extension.crimera.sharedPreference;

import android.content.Context;
import java.util.Set;
import java.util.HashSet;
import java.util.function.Consumer;
import java.util.function.Function;
import org.json.JSONObject;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.crimera.settings.BooleanSetting;
import app.morphe.extension.crimera.settings.StringSetting;
import app.morphe.extension.shared.settings.preference.PikoSharedPrefCategory;

public abstract class BaseSharedPref {

    protected volatile PikoSharedPrefCategory sp;
    private final String sharedPrefName;

    protected BaseSharedPref(Context context, String sharedPrefName) {
        this.sharedPrefName = sharedPrefName;
        this.sp = (context != null)
                ? new PikoSharedPrefCategory(context, sharedPrefName)
                : null;
    }

    protected BaseSharedPref(String sharedPrefName) {
        this(null, sharedPrefName);
    }

    private PikoSharedPrefCategory preferences() {
        PikoSharedPrefCategory current = sp;
        if (current != null) {
            return current;
        }

        Context context = Utils.getContext();
        if (context == null) {
            return null;
        }

        synchronized (this) {
            if (sp == null) {
                sp = new PikoSharedPrefCategory(context, sharedPrefName);
            }
            return sp;
        }
    }

    /** What {@code use} returns, or {@code fallback} while there is no context yet or when it fails. */
    private <T> T withPreferences(T fallback, Function<PikoSharedPrefCategory, T> use) {
        try {
            PikoSharedPrefCategory preferences = preferences();
            if (preferences != null) {
                return use.apply(preferences);
            }
        } catch (Exception ex) {
            Utils.showToastShort(ex.toString());
        }
        return fallback;
    }

    private Boolean save(Consumer<PikoSharedPrefCategory> change) {
        return withPreferences(false, preferences -> {
            change.accept(preferences);
            return true;
        });
    }

    public Boolean getBoolean(BooleanSetting setting) {
        Boolean defaultValue = setting.defaultValue;
        PikoSharedPrefCategory preferences = preferences();
        if (preferences != null) {
            return preferences.getBoolean(setting.key, defaultValue);
        }
        return defaultValue;
    }

    public Boolean setBoolean(String key, Boolean val) {
        return save(preferences -> preferences.saveBoolean(key, val));
    }

    public Boolean setString(String key, String val) {
        return save(preferences -> preferences.saveString(key, val));
    }

    public String getString(String key, String defaultValue) {
        PikoSharedPrefCategory preferences = preferences();
        if (preferences == null)
            return defaultValue;

        String value = preferences.getString(key, defaultValue);
        if (value.isBlank())
            return defaultValue;
        return value;
    }

    public String getString(StringSetting setting) {
        return getString(setting.key, setting.defaultValue);
    }

    public Set<String> getSet(StringSetting stringSetting) {
        Set<String> defVal = new HashSet();
        PikoSharedPrefCategory preferences = preferences();
        if (preferences != null) {
            return preferences.getSet(stringSetting.key, defVal);
        }
        return defVal;
    }

    public Boolean setSet(String key, Set<String> value) {
        return save(preferences -> preferences.saveSet(key, value));
    }

    public boolean clear() {
        return withPreferences(false, PikoSharedPrefCategory::clearAll);
    }

    protected boolean flushPreferences() {
        return withPreferences(false, preferences -> preferences.preferences.edit().commit());
    }

    public JSONObject all() {
        return withPreferences(null, PikoSharedPrefCategory::getAll);
    }

}
