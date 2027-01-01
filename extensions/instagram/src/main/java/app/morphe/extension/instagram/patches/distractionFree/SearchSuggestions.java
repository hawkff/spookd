package app.morphe.extension.instagram.patches.distractionFree;

import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.instagram.utils.SafeHook;

public final class SearchSuggestions {
    private SearchSuggestions() {}

    public static List<?> filter(List<?> rows, Class<?> keywordRow) {
        try {
            if (!SettingsStatus.hideSearchSuggestions || rows.isEmpty() || !Pref.on(Settings.HIDE_SEARCH_SUGGESTIONS)) {
                return rows;
            }
            ArrayList<?> kept = new ArrayList<>(rows);
            return kept.removeIf(keywordRow::isInstance) ? kept : rows;
        } catch (Throwable t) {
            SafeHook.logFailure("Could not filter search suggestions", t);
            return rows;
        }
    }
}
