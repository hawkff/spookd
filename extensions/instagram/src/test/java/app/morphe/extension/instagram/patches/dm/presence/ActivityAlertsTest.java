package app.morphe.extension.instagram.patches.dm.presence;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import app.morphe.extension.instagram.patches.dm.ChatMenuEntry;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Map;

import org.junit.Test;

public class ActivityAlertsTest {
    private static final long MINUTE = 60 * 1000L;

    @Test
    public void theFirstKnownStateIsNotAChange() {
        ActivityAlerts.Tracker tracker = new ActivityAlerts.Tracker();
        assertFalse(tracker.changed("a:1", true, 0));
        assertTrue(tracker.changed("a:1", false, 10 * MINUTE));
        assertFalse(tracker.changed("a:1", false, 11 * MINUTE));
    }

    @Test
    public void togglesWithinTwoMinutesOfTheLastAreIgnored() {
        ActivityAlerts.Tracker tracker = new ActivityAlerts.Tracker();
        tracker.changed("a:1", false, 0);
        assertTrue(tracker.changed("a:1", true, MINUTE));
        assertFalse(tracker.changed("a:1", false, MINUTE + 30_000));
        assertFalse(tracker.changed("a:1", true, 2 * MINUTE));
        assertTrue(tracker.changed("a:1", false, 5 * MINUTE));
    }

    @Test
    public void missingPresenceOnlyEndsAKnownActiveState() {
        ActivityAlerts.Tracker tracker = new ActivityAlerts.Tracker();
        assertFalse(tracker.changed("a:1", null, 0));
        assertFalse(tracker.changed("a:1", true, MINUTE));
        assertTrue(tracker.changed("a:1", null, 10 * MINUTE));
        assertFalse(tracker.changed("a:1", null, 20 * MINUTE));
        // A person never seen stays unknown, so their first known state is still not a change.
        assertFalse(tracker.changed("a:2", null, 0));
        assertFalse(tracker.changed("a:2", true, MINUTE));
    }

    @Test
    public void anEmptyReplacementEndsAnActiveStateAndAllowsTheNextComeback() {
        ActivityAlerts.Tracker tracker = new ActivityAlerts.Tracker();
        tracker.changed("a:1", true, 0);
        // Nobody is active in the new snapshot, so the person has no presence.
        assertTrue(tracker.changed("a:1", null, 10 * MINUTE));
        assertTrue(tracker.changed("a:1", true, 20 * MINUTE));
    }

    @Test
    public void aSessionEndForgetsOnlyThatAccount() {
        ActivityAlerts.Tracker tracker = new ActivityAlerts.Tracker();
        tracker.changed("a:1", true, 0);
        tracker.changed("b:1", true, 0);
        tracker.forget("a:", MINUTE);
        assertFalse(tracker.changed("a:1", false, 10 * MINUTE));
        assertTrue(tracker.changed("b:1", false, 10 * MINUTE));
    }

    @Test
    public void switchingAccountsDoesNotShortenPresenceOrReadCooldowns() {
        ActivityAlerts.Tracker tracker = new ActivityAlerts.Tracker();
        assertFalse(tracker.changed("a:1", false, 0));
        assertTrue(tracker.changed("a:1", true, 1));
        assertTrue(tracker.due("a:1:read", 0));
        tracker.forget("a:", MINUTE);
        assertFalse(tracker.changed("a:1", false, MINUTE));
        assertFalse(tracker.changed("a:1", true, MINUTE + 1));
        assertFalse(tracker.due("a:1:read", MINUTE));
        assertTrue(tracker.due("b:1:read", MINUTE));
        assertTrue(tracker.due("a:1:read", 2 * MINUTE));
        assertTrue(tracker.changed("a:1", false, 3 * MINUTE + 1));
    }

    @Test
    public void typingAndReadNotifyOncePerTwoMinutesPerKey() {
        ActivityAlerts.Tracker tracker = new ActivityAlerts.Tracker();
        assertTrue(tracker.due("a:1:typing", 0));
        assertFalse(tracker.due("a:1:typing", MINUTE));
        assertTrue(tracker.due("a:1:read", MINUTE));
        assertTrue(tracker.due("a:1:typing", 2 * MINUTE));
    }

    @Test
    public void onlyActivitiesThatInstagramShowsAsIndicatorsStartTyping() {
        for (int activity : new int[]{-100, 1, 2, 5, 6, 7}) assertTrue(ActivityAlerts.typingIndicator(activity));
        for (int activity : new int[]{-1, 0, 3, 4, 8}) assertFalse(ActivityAlerts.typingIndicator(activity));
    }

    @Test
    public void typingStartsOncePerBurstAndSeparatelyInEachChatAndAccount() {
        ActivityAlerts.Tracker tracker = new ActivityAlerts.Tracker();
        String direct = ActivityAlerts.tag("1", "2", "3");
        String group = ActivityAlerts.tag("1", "2", "4");
        String other = ActivityAlerts.tag("10", "2", "4");
        assertTrue(tracker.startedTyping(direct, true));
        assertFalse(tracker.startedTyping(direct, true));
        assertTrue(tracker.startedTyping(group, true));
        assertTrue(tracker.startedTyping(other, true));
        assertFalse(tracker.startedTyping(direct, false));
        assertTrue(tracker.startedTyping(direct, true));
        assertFalse(tracker.startedTyping(group, true));
        assertTrue(tracker.due(direct, 0));
        assertTrue(tracker.due(group, 0));
        tracker.forget("spookd_activity:1:", MINUTE);
        assertTrue(tracker.startedTyping(group, true));
        assertFalse(tracker.due(group, MINUTE));
        assertTrue(tracker.due(group, 2 * MINUTE));
        assertFalse(tracker.startedTyping(other, true));
    }

    @Test
    public void groupEventsUseTheListedPersonNotAnUnrelatedSender() {
        Map<String, String> people = Collections.singletonMap("22:33", "Name");
        assertEquals("22:33", ActivityAlerts.listedPerson(people, "22", "33"));
        assertEquals("22:33", ActivityAlerts.listedPerson(people, "22", "44"));
        assertNull(ActivityAlerts.listedPerson(people, "2", "44"));
        assertNull(ActivityAlerts.listedPerson(people, "22", ""));
        assertNull(ActivityAlerts.listedPerson(people, null, "44"));
        assertNull(ActivityAlerts.listedPerson(Collections.singletonMap("22:", "Name"), "22", "44"));
    }

    @Test
    public void onlyUnlockedUnmutedThreadsCanNotify() {
        assertTrue(ActivityAlerts.canNotify(0, false));
        assertFalse(ActivityAlerts.canNotify(0, true));
        assertFalse(ActivityAlerts.canNotify(1, false));
        assertFalse(ActivityAlerts.canNotify(-1, false));
    }

    @Test
    public void hidingTheGroupOrThePersonSilencesGroupAlerts() {
        assertTrue(ActivityAlerts.hidden("2", "4", "3", Collections.singleton("4"), Collections.emptyMap()));
        assertTrue(ActivityAlerts.hidden("2", "4", "3", Collections.singleton("3"), Collections.emptyMap()));
        assertTrue(ActivityAlerts.hidden("2", "4", "3", Collections.emptySet(), Collections.singletonMap("person:2", "2")));
        assertFalse(ActivityAlerts.hidden("2", "4", "3", Collections.singleton("5"), Collections.singletonMap("5", "22")));
    }

    @Test
    public void groupReceiptsRequireOurMessageAndReplayedReadsNeverAdvance() {
        assertTrue(ActivityAlerts.readOfOwnMessage("1", true, "1"));
        assertFalse(ActivityAlerts.readOfOwnMessage("1", true, "2"));
        assertFalse(ActivityAlerts.readOfOwnMessage("1", true, null));
        assertTrue(ActivityAlerts.readOfOwnMessage("1", false, null));
        assertFalse(ActivityAlerts.readOfOwnMessage("1", false, "2"));
        ActivityAlerts.Tracker tracker = new ActivityAlerts.Tracker();
        assertFalse(tracker.newRead("a:2:3", 110, ActivityAlerts.readOfOwnMessage("1", true, "2")));
        assertTrue(tracker.newRead("a:2:3", 100, ActivityAlerts.readOfOwnMessage("1", true, "1")));
        assertFalse(tracker.newRead("a:2:3", 100, true));
        assertFalse(tracker.newRead("a:2:3", 99, true));
        assertTrue(tracker.newRead("a:2:4", 99, true));
        assertTrue(tracker.newRead("a:2:3", 101, true));
        tracker.forget("a:", MINUTE);
        assertTrue(tracker.newRead("a:2:3", 100, true));
    }

    @Test
    public void onlyRecentReadsCount() {
        long now = 1_700_000_000_000L;
        assertTrue(ActivityAlerts.recent(String.valueOf(now - MINUTE), now));
        assertFalse(ActivityAlerts.recent(String.valueOf(now - 6 * MINUTE), now));
        assertTrue(ActivityAlerts.recent(String.valueOf(now + 5_000), now));
        assertFalse(ActivityAlerts.recent(String.valueOf(now + 5_001), now));
        assertFalse(ActivityAlerts.recent(String.valueOf(Long.MIN_VALUE), now));
        assertFalse(ActivityAlerts.recent("", now));
        assertFalse(ActivityAlerts.recent(null, now));
    }

    @Test
    public void refreshIntervalIsInstagramsUnlessMinutesArePicked() {
        assertEquals(30_000L, ActivityAlerts.refreshMs("default", 30_000L));
        assertEquals(5 * MINUTE, ActivityAlerts.refreshMs("5", 30_000L));
        assertEquals(30_000L, ActivityAlerts.refreshMs("0", 30_000L));
        assertEquals(30_000L, ActivityAlerts.refreshMs(null, 30_000L));
        assertEquals(15 * MINUTE, ActivityAlerts.refreshMs("15", 30_000L));
        assertEquals(30_000L, ActivityAlerts.refreshMs("2", 30_000L));
        assertEquals(30_000L, ActivityAlerts.refreshMs(String.valueOf(Long.MAX_VALUE), 30_000L));
    }

    @Test
    public void entriesHoldThePersonAndTheChat() {
        String entry = ActivityAlerts.entry("12", "3400");
        assertEquals("12", ActivityAlerts.userOf(entry));
        assertEquals("3400", ActivityAlerts.chatOf(entry));
        assertNull(ActivityAlerts.userOf("broken"));
    }

    @Test
    public void anAccountChangeRemovesOnlyOtherAccountsActivityNotifications() {
        assertEquals("spookd_activity:12:34", ActivityAlerts.tag("12", "34"));
        assertTrue(ActivityAlerts.isOtherAccountsTag(ActivityAlerts.tag("12", "34"), "1"));
        assertFalse(ActivityAlerts.isOtherAccountsTag(ActivityAlerts.tag("12", "34"), "12"));
        assertFalse(ActivityAlerts.isOtherAccountsTag("other_tag", "1"));
        assertFalse(ActivityAlerts.isOtherAccountsTag(null, "1"));
    }

    @Test
    public void onlyOneToOneChatsHaveAPerson() {
        assertEquals("2", ActivityAlerts.otherUser(Arrays.asList("1", "2"), "1"));
        assertEquals("2", ActivityAlerts.otherUser(Collections.singletonList("2"), "1"));
        assertNull(ActivityAlerts.otherUser(Arrays.asList("1", "2", "3"), "1"));
        assertNull(ActivityAlerts.otherUser(Arrays.asList("1", "2"), null));
    }

    @Test
    public void theMenuEntryUsesAButtonNoOtherEntryBorrows() {
        assertEquals("LAUNCH_INTEROP_UPGRADE_FLOW", ChatMenuEntry.freeButton(new HashSet<>(
                Arrays.asList("THREAD_LEVEL_DEBUG", "DETAILS", "REPLAY_VISUAL_MESSAGE")), ActivityAlerts.MENU_BUTTONS));
        assertEquals("MUTE_NOTIFICATIONS", ChatMenuEntry.freeButton(new HashSet<>(
                Collections.singletonList("LAUNCH_INTEROP_UPGRADE_FLOW")), ActivityAlerts.MENU_BUTTONS));
        assertNull(ChatMenuEntry.freeButton(new HashSet<>(Arrays.asList(ActivityAlerts.MENU_BUTTONS)), ActivityAlerts.MENU_BUTTONS));
    }
}
