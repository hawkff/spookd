package app.morphe.extension.instagram.patches.story;

import static org.junit.Assert.assertEquals;

import android.widget.TextView;

import java.lang.reflect.Field;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.SafeStartup;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.utils.Pref;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public class StoryPollVoteCountsTest {
    private final boolean savedStatus = SettingsStatus.storyPollVoteCounts;
    private boolean switched;
    private Object savedFeaturesOff;
    private Object savedContext;

    /** Stands in for Instagram's option row: the number, then the percent sign over each bar. */
    @SuppressWarnings("unused")
    private static final class OptionRow {
        final TextView number = new TextView(RuntimeEnvironment.getApplication());
        final TextView percentFilled = new TextView(RuntimeEnvironment.getApplication());
        final TextView percentEmpty = new TextView(RuntimeEnvironment.getApplication());

        OptionRow(int percent) {
            number.setText(String.valueOf(percent));
            percentFilled.setText("%");
            percentEmpty.setText("%");
        }
    }

    @After
    public void restore() throws Exception {
        SettingsStatus.storyPollVoteCounts = savedStatus;
        StoryPollVoteCounts.startLabels(null);
        if (!switched) return;
        SharedPref.setBooleanPref(Settings.STORY_POLL_VOTE_COUNTS.key, false);
        Pref.invalidateCaches();
        field(SafeStartup.class, "featuresOff").set(null, savedFeaturesOff);
        field(Class.forName("app.morphe.extension.shared.Utils"), "context").set(null, savedContext);
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private void setSwitch(boolean on) throws Exception {
        Field featuresOff = field(SafeStartup.class, "featuresOff");
        Field context = field(Class.forName("app.morphe.extension.shared.Utils"), "context");
        if (!switched) {
            savedFeaturesOff = featuresOff.get(null);
            savedContext = context.get(null);
        }
        switched = true;
        featuresOff.set(null, Boolean.FALSE);
        context.set(null, RuntimeEnvironment.getApplication());
        SettingsStatus.storyPollVoteCounts = true;
        SharedPref.setBooleanPref(Settings.STORY_POLL_VOTE_COUNTS.key, on);
        Pref.invalidateCaches();
        assertEquals(on, Pref.storyPollVoteCounts());
    }

    @Test
    public void twoOptionLabelsGetTheirCountsInOrder() throws Exception {
        setSwitch(true);
        StoryPollVoteCounts.rememberCounts(new int[]{1203, 401});
        StoryPollVoteCounts.startLabels(new int[]{75, 25});

        assertEquals("75% · 1,203", StoryPollVoteCounts.label("75%"));
        assertEquals("25% · 401", StoryPollVoteCounts.label("25%"));
        // Labels built later for the same drawable stay as Instagram made them.
        assertEquals("25%", StoryPollVoteCounts.label("25%"));
    }

    @Test
    public void countsAreUsedForOneSetOfPercentagesOnly() throws Exception {
        setSwitch(true);
        StoryPollVoteCounts.rememberCounts(new int[]{3, 1});
        StoryPollVoteCounts.startLabels(new int[]{75, 25});
        StoryPollVoteCounts.label("75%");
        StoryPollVoteCounts.label("25%");

        // Percentages that did not come with fresh counts get no count.
        StoryPollVoteCounts.startLabels(new int[]{50, 50});
        assertEquals("50%", StoryPollVoteCounts.label("50%"));

        // Counts for a poll with a different number of options are not used.
        StoryPollVoteCounts.rememberCounts(new int[]{1, 2, 3});
        StoryPollVoteCounts.startLabels(new int[]{40, 60});
        assertEquals("40%", StoryPollVoteCounts.label("40%"));
    }

    @Test
    public void switchOffKeepsInstagramsLabels() throws Exception {
        setSwitch(false);
        StoryPollVoteCounts.rememberCounts(new int[]{3, 1});
        StoryPollVoteCounts.startLabels(new int[]{75, 25});
        assertEquals("75%", StoryPollVoteCounts.label("75%"));

        OptionRow row = new OptionRow(75);
        StoryPollVoteCounts.showOptionCount(row, 0, 75);
        assertEquals("%", row.percentFilled.getText().toString());
    }

    @Test
    public void multiOptionRowGetsItsCountAfterThePercentSign() throws Exception {
        setSwitch(true);
        StoryPollVoteCounts.rememberCounts(new int[]{2, 5, 3});
        OptionRow row = new OptionRow(50);

        StoryPollVoteCounts.showOptionCount(row, 1, 50);

        assertEquals("50", row.number.getText().toString());
        assertEquals("% · 5", row.percentFilled.getText().toString());
        assertEquals("% · 5", row.percentEmpty.getText().toString());

        // An index past the counts changes nothing.
        OptionRow other = new OptionRow(10);
        StoryPollVoteCounts.showOptionCount(other, 3, 10);
        assertEquals("%", other.percentFilled.getText().toString());
    }

    @Test
    public void reopenedVotedPollGetsItsCountsAgain() throws Exception {
        setSwitch(true);
        // Right after the vote.
        StoryPollVoteCounts.rememberCounts(new int[]{2, 5, 3});
        OptionRow[] rows = {new OptionRow(20), new OptionRow(50), new OptionRow(30)};
        int[] percents = {20, 50, 30};
        for (int i = 0; i < rows.length; i++) StoryPollVoteCounts.showOptionCount(rows[i], i, percents[i]);

        // Reopening the story binds the rows again: Instagram resets each percent sign, then the hook runs again.
        StoryPollVoteCounts.rememberCounts(new int[]{2, 6, 3});
        int[] reopened = {18, 55, 27};
        for (int i = 0; i < rows.length; i++) {
            rows[i].percentFilled.setText("%");
            rows[i].percentEmpty.setText("%");
            StoryPollVoteCounts.showOptionCount(rows[i], i, reopened[i]);
        }

        assertEquals("% · 2", rows[0].percentFilled.getText().toString());
        assertEquals("% · 6", rows[1].percentEmpty.getText().toString());
        assertEquals("% · 3", rows[2].percentFilled.getText().toString());
    }

    @Test
    public void countsOfAnotherPollAreNotShown() throws Exception {
        setSwitch(true);
        StoryPollVoteCounts.rememberCounts(new int[]{2, 5, 3});
        OptionRow row = new OptionRow(40);

        // 40% is not what these counts give for the first option, so they belong to another poll.
        StoryPollVoteCounts.showOptionCount(row, 0, 40);
        assertEquals("%", row.percentFilled.getText().toString());

        // The same holds for the two-option labels.
        StoryPollVoteCounts.rememberCounts(new int[]{3, 1});
        StoryPollVoteCounts.startLabels(new int[]{50, 50});
        assertEquals("50%", StoryPollVoteCounts.label("50%"));
    }

    @Test
    public void percentagesFollowInstagramsRounding() {
        int[] counts = {1, 1, 1};
        assertEquals(33, StoryPollVoteCounts.percentFor(counts, 0));
        assertEquals(33, StoryPollVoteCounts.percentFor(counts, 1));
        // The last option takes the rest of 100.
        assertEquals(34, StoryPollVoteCounts.percentFor(counts, 2));
        // An option nobody picked stays at 0, even when it is last.
        assertEquals(0, StoryPollVoteCounts.percentFor(new int[]{4, 0}, 1));
        // With no votes Instagram shows the raw zeros.
        assertEquals(0, StoryPollVoteCounts.percentFor(new int[]{0, 0}, 0));
    }
}
