package app.morphe.extension.instagram.patches.distractionFree;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.List;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public final class SearchSuggestionsTest {
    private static final class Keyword {}
    private static final class Account {}
    private static final class Hashtag {}

    @After
    public void reset() {
        SettingsStatus.hideSearchSuggestions = false;
        SharedPref.setBooleanPref(Settings.HIDE_SEARCH_SUGGESTIONS.key, false);
    }

    @Test
    public void onlyRemovesKeywordRowsWhenThePatchAndSwitchAreOn() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        Account account = new Account();
        Hashtag hashtag = new Hashtag();
        Object other = new Object();
        List<?> kept = List.of(account, hashtag, other);
        List<?> rows = List.of(new Keyword(), account, new Keyword(), hashtag, other);
        SettingsStatus.hideSearchSuggestions = true;
        assertSame(rows, SearchSuggestions.filter(rows, Keyword.class));

        SharedPref.setBooleanPref(Settings.HIDE_SEARCH_SUGGESTIONS.key, true);
        assertEquals(kept, SearchSuggestions.filter(rows, Keyword.class));
        assertEquals(5, rows.size());
        assertSame(kept, SearchSuggestions.filter(kept, Keyword.class));
        assertEquals(List.of(), SearchSuggestions.filter(List.of(new Keyword()), Keyword.class));

        SettingsStatus.hideSearchSuggestions = false;
        assertSame(rows, SearchSuggestions.filter(rows, Keyword.class));
    }
}
