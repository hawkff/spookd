package app.morphe.extension.crimera.settings;

import java.util.Objects;


// Instagram sometimes loads their preference even before initializing their context.
// So we can't extend the morphe settings as it initializes morphe settings preferences
// that uses context. Hence this class is required to remove Context dependency.

public abstract class Setting<T> {

    /**
     * The key used to store the value in the shared preferences.
     */
    public final String key;

    /**
     * The default value of the setting.
     */
    public final T defaultValue;

    /**
     * A setting backed by a shared preference.
     *
     * @param key          The key used to store the value in the shared preferences.
     * @param defaultValue The default value of the setting.
     */
    public Setting(String key, T defaultValue) {
        this.key = Objects.requireNonNull(key);
        this.defaultValue = Objects.requireNonNull(defaultValue);
    }

}