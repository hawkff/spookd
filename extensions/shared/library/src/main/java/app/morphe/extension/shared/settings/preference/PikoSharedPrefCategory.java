package app.morphe.extension.shared.settings.preference;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.PreferenceFragment;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;
import org.json.JSONObject;
import java.util.*;

/**
 * Shared categories, and helper methods.
 *
 * The various save methods store numbers as Strings,
 * which is required if using {@link PreferenceFragment}.
 *
 * If saved numbers will not be used with a preference fragment,
 * then store the primitive numbers using the {@link #preferences} itself.
 */
public class PikoSharedPrefCategory {
    @NonNull
    public final SharedPreferences preferences;

    public PikoSharedPrefCategory(@NonNull Context context, @NonNull String name) {
        preferences = context.getSharedPreferences(name, Context.MODE_PRIVATE);
    }

    private void removeConflictingPreferenceKeyValue(@NonNull String key) {
        Logger.printException(() -> "Found conflicting preference: " + key);
        preferences.edit().remove(key).apply();
    }

    public Set<String> getSet(@NonNull String key, Set<String> _default) {
        try {
            return preferences.getStringSet(key, _default);
        } catch (ClassCastException ex) {
            // Value stored is a completely different type (should never happen).
            removeConflictingPreferenceKeyValue(key);
            return _default;
        }
    }

    public JSONObject getAll(){
        try{
            Map<String, ?> allEntries = preferences.getAll();
            return new JSONObject(allEntries);
        }catch (Exception ex){
            return new JSONObject();
        }
    }

    public boolean clearAll(){
        try{
            return preferences.edit().clear().commit();
        }catch(Exception e){
            Utils.showToastShort(e.toString());
            return false;
        }
    }

    public void saveBoolean(@NonNull String key, boolean value) {
        preferences.edit().putBoolean(key, value).apply();
    }

    public void saveSet(@NonNull String key, Set<String> value) {
        preferences.edit().putStringSet(key, value).apply();
    }

    /**
     * @param value a NULL parameter removes the value from the preferences
     */
    public void saveString(@NonNull String key, @Nullable String value) {
        preferences.edit().putString(key, value).apply();
    }

    @NonNull
    public String getString(@NonNull String key, @NonNull String _default) {
        Objects.requireNonNull(_default);
        try {
            return preferences.getString(key, _default);
        } catch (ClassCastException ex) {
            // Value stored is a completely different type (should never happen).
            removeConflictingPreferenceKeyValue(key);
            return _default;
        }
    }

    public boolean getBoolean(@NonNull String key, boolean _default) {
        try {
            return preferences.getBoolean(key, _default);
        } catch (ClassCastException ex) {
            // Value stored is a completely different type (should never happen).
            removeConflictingPreferenceKeyValue(key);
            return _default;
        }
    }
}
