package app.morphe.extension.instagram.patches.story;

import android.widget.TextView;

import java.lang.reflect.Field;
import java.text.NumberFormat;

import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;

/**
 * Adds each option's vote count next to the percentage on story poll stickers.
 * Instagram turns the poll's vote tallies into percentages right before it shows them,
 * on the same thread, so the counts of that step are kept here until the labels are built.
 */
@SuppressWarnings("unused")
public final class StoryPollVoteCounts {
    private static final class State {
        int[] lastCounts;
        int[] labelCounts;
        int nextLabel;
    }

    private static final ThreadLocal<State> STATE = ThreadLocal.withInitial(State::new);

    private StoryPollVoteCounts() {
    }

    /** Called with the per-option vote counts Instagram just read from a poll's tallies. */
    public static void rememberCounts(int[] counts) {
        STATE.get().lastCounts = counts;
    }

    /** Called when the two-option poll drawable gets its percentages, before it builds the labels. */
    public static void startLabels(int[] percents) {
        try {
            State state = STATE.get();
            int[] counts = state.lastCounts;
            state.lastCounts = null;
            state.labelCounts = counts != null && percents != null && counts.length == percents.length ? counts : null;
            state.nextLabel = 0;
        } catch (Throwable throwable) {
            Logger.printException(() -> "Failed to read poll vote counts", throwable);
        }
    }

    /** Returns the next percentage label of the two-option poll with its vote count added. */
    public static String label(String percentLabel) {
        try {
            State state = STATE.get();
            int[] counts = state.labelCounts;
            if (counts == null || state.nextLabel >= counts.length) return percentLabel;
            int count = counts[state.nextLabel++];
            if (percentLabel == null || !Pref.storyPollVoteCounts()) return percentLabel;
            return withCount(percentLabel, count);
        } catch (Throwable throwable) {
            Logger.printException(() -> "Failed to add a poll vote count", throwable);
            return percentLabel;
        }
    }

    /** Called after Instagram set an option row of a multi-option poll to its result percentage. */
    public static void showOptionCount(Object optionRow, int index) {
        try {
            int[] counts = STATE.get().lastCounts;
            if (optionRow == null || counts == null || index < 0 || index >= counts.length) return;
            if (!Pref.storyPollVoteCounts()) return;
            // The row has two copies of the percent sign (over the filled and the empty bar); both get the count.
            for (Field field : optionRow.getClass().getDeclaredFields()) {
                if (field.getType() != TextView.class) continue;
                field.setAccessible(true);
                TextView view = (TextView) field.get(optionRow);
                if (view != null && "%".contentEquals(view.getText())) {
                    view.setText(withCount("%", counts[index]));
                }
            }
        } catch (Throwable throwable) {
            Logger.printException(() -> "Failed to add a poll vote count", throwable);
        }
    }

    static String withCount(String label, int count) {
        return label + " · " + NumberFormat.getIntegerInstance().format(count);
    }
}
