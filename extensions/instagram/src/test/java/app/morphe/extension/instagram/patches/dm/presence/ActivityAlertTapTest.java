package app.morphe.extension.instagram.patches.dm.presence;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Application;
import android.content.Intent;
import android.net.Uri;

import com.instagram.common.session.UserSession;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.patches.dm.HiddenChatsPref;
import app.morphe.extension.instagram.patches.dm.InboxLock;
import app.morphe.extension.instagram.patches.story.StoryUserList;
import app.morphe.extension.instagram.settings.AccountSettings;
import app.morphe.extension.instagram.settings.ActivityHook;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public class ActivityAlertTapTest {
    private Application app;
    private final UserSession owner = new UserSession("1");
    private Intent group;

    @Before
    public void setUp() {
        app = RuntimeEnvironment.getApplication();
        Utils.setContext(app);
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
        SharedPref.setStringPref(AccountSettings.OWNER_KEY, "1");
        SharedPref.setBooleanPref(Settings.HIDDEN_CHATS.key, true);
        SharedPref.setBooleanPref(Settings.HIDDEN_CHATS_MUTE.key, false);
        Pref.invalidateCaches();
        StoryUserList.ACTIVITY_ALERTS.add("1", "2:3", "Name");
        group = ActivityAlerts.tapIntent(app, "1", "2:3", "4");
    }

    @After
    public void tearDown() {
        ReflectionHelpers.setStaticField(InboxLock.class, "initialized", false);
        ReflectionHelpers.setStaticField(InboxLock.class, "unlocked", false);
        ReflectionHelpers.setStaticField(InboxLock.class, "prompting", false);
        HiddenChatsPref.remove("1", "4");
        StoryUserList.ACTIVITY_ALERTS.remove("1", "2:3");
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(HiddenChatsPref.class, "INSTANCE"), "sp", null);
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
        Pref.invalidateCaches();
    }

    @Test
    public void privateTapsHaveDistinctIdentitiesAndOpenTheEventChatOnlyInThisPackage() {
        Intent direct = ActivityAlerts.tapIntent(app, "1", "2:3", "3");
        assertTrue(ActivityHook.isSpookdIntent(group));
        assertEquals("com.instagram.modal.ModalActivity", group.getComponent().getClassName());
        assertFalse(group.filterEquals(direct));
        assertFalse(group.filterEquals(ActivityAlerts.tapIntent(app, "5", "2:3", "4")));
        Intent open = ActivityAlerts.chatIntent(app, group.getData(), owner);
        assertEquals(app.getPackageName(), open.getPackage());
        assertEquals("instagram://direct-thread?thread_id=4", open.getDataString());
        assertEquals("instagram://direct-thread?thread_id=3", ActivityAlerts.chatIntent(app, direct.getData(), owner).getDataString());
    }

    @Test
    public void savedInboxLockBlocksTapsUntilInitializedAndUnlocked() {
        SharedPref.setBooleanPref(Settings.INBOX_LOCK.key, true);
        assertNull(ActivityAlerts.chatIntent(app, group.getData(), owner));
        ReflectionHelpers.setStaticField(InboxLock.class, "initialized", true);
        assertNull(ActivityAlerts.chatIntent(app, group.getData(), owner));
        ReflectionHelpers.setStaticField(InboxLock.class, "unlocked", true);
        ReflectionHelpers.setStaticField(InboxLock.class, "prompting", true);
        assertNull(ActivityAlerts.chatIntent(app, group.getData(), owner));
        ReflectionHelpers.setStaticField(InboxLock.class, "prompting", false);
        assertEquals("instagram://direct-thread?thread_id=4", ActivityAlerts.chatIntent(app, group.getData(), owner).getDataString());
    }

    @Test
    public void loggedOutSwitchedAndUnlistedTapsAreDropped() {
        assertNull(ActivityAlerts.chatIntent(app, group.getData(), null));
        assertNull(ActivityAlerts.chatIntent(app, group.getData(), new UserSession("5")));
        SharedPref.setStringPref(AccountSettings.OWNER_KEY, "5");
        assertNull(ActivityAlerts.chatIntent(app, group.getData(), owner));
        SharedPref.setStringPref(AccountSettings.OWNER_KEY, "1");
        StoryUserList.ACTIVITY_ALERTS.remove("1", "2:3");
        assertNull(ActivityAlerts.chatIntent(app, group.getData(), owner));
    }

    @Test
    public void hidingAfterPostingBlocksTheTapEvenWithNativeNotificationMutingOff() {
        HiddenChatsPref.add("1", "4");
        assertNull(ActivityAlerts.chatIntent(app, group.getData(), owner));
    }

    @Test
    public void linksAreNeverForwardedFromAnIncomingIntent() {
        assertNull(ActivityAlerts.chatIntent(app, Uri.parse("https://example.com/1/2:3/4"), owner));
        assertNull(ActivityAlerts.chatIntent(app, Uri.parse("spookd-activity://chat/1/2:3"), owner));
        Uri target = ActivityAlerts.tapIntent(app, "1", "2:3", "4&sender_id=5").getData();
        Uri link = ActivityAlerts.chatIntent(app, target, owner).getData();
        assertEquals("4&sender_id=5", link.getQueryParameter("thread_id"));
        assertNull(link.getQueryParameter("sender_id"));
    }
}
