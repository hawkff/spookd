package app.morphe.extension.instagram.patches.dm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;

import com.instagram.common.session.UserSession;
import com.instagram.model.direct.DirectThreadKey;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.util.ReflectionHelpers;

import java.util.List;
import java.util.Map;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.entity.DirectItem;
import app.morphe.extension.instagram.settings.AccountSettings;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.shared.Utils;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30, manifest = Config.NONE)
public class ChatPreviewTest {
    private enum Button { DETAILS, NFB_SETTINGS, SET_REMINDER, UNLOCKED_CHAT }
    private final UserSession session = new UserSession("me");
    private final DirectThreadKey key = new DirectThreadKey();

    @Before public void setUp() {
        Utils.setContext(RuntimeEnvironment.getApplication());
        key.A00 = "42";
        key.A02 = List.of("friend");
        ChatPreview.onCurrentSession(session);
        SharedPref.setStringPref(AccountSettings.OWNER_KEY, "me");
        SharedPref.setBooleanPref(Settings.CHAT_PREVIEW.key, true);
        SettingsStatus.chatPreview = true;
    }

    @After public void tearDown() {
        ChatPreview.onCurrentSession(null);
        SettingsStatus.chatPreview = false;
        ReflectionHelpers.setStaticField(InboxLock.class, "initialized", false);
        ReflectionHelpers.setStaticField(InboxLock.class, "unlocked", false);
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(SharedPref.class, "INSTANCE"), "sp", null);
        ReflectionHelpers.setField(ReflectionHelpers.getStaticField(HiddenChatsPref.class, "INSTANCE"), "sp", null);
        ReflectionHelpers.<Map<?, ?>>getStaticField(HiddenChatsPref.class, "idsByUser").clear();
        ReflectionHelpers.<Map<?, ?>>getStaticField(HiddenChatsPref.class, "usersByAccount").clear();
    }

    @Test public void menuPreservesNativeButtonsAndConsumesAStalePreviewWithoutOpeningAnything() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        List<Button> nativeButtons = List.of(Button.DETAILS, Button.NFB_SETTINGS);
        SettingsStatus.chatPreview = false;
        assertSame(nativeButtons, ChatPreview.menuOpening(nativeButtons, activity, session, key));
        SettingsStatus.chatPreview = true;
        SharedPref.setBooleanPref(Settings.CHAT_PREVIEW.key, false);
        assertSame(nativeButtons, ChatPreview.menuOpening(nativeButtons, activity, session, key));
        SharedPref.setBooleanPref(Settings.CHAT_PREVIEW.key, true);
        List<Button> locked = List.of(Button.UNLOCKED_CHAT);
        assertSame(locked, ChatPreview.menuOpening(locked, activity, session, key));
        assertEquals(List.of(Button.DETAILS, Button.NFB_SETTINGS, Button.SET_REMINDER),
                ChatPreview.menuOpening(nativeButtons, activity, session, key));
        assertFalse(ChatPreview.onMenuButton(session, Button.NFB_SETTINGS, key));
        ChatPreview.onCurrentSession(new UserSession("other"));
        assertFalse(ChatPreview.allowed(session, key));
        assertTrue(ChatPreview.onMenuButton(session, Button.SET_REMINDER, key));
        assertNull(ReflectionHelpers.getStaticField(ChatPreview.class, "active"));
    }

    @Test public void ownerHiddenChatAndPendingPersonAreCheckedBeforeReading() {
        HiddenChatsPref.add("other", "42");
        assertTrue(ChatPreview.allowed(session, key));
        SharedPref.setStringPref(AccountSettings.OWNER_KEY, "other");
        assertFalse(ChatPreview.allowed(session, key));
        SharedPref.setStringPref(AccountSettings.OWNER_KEY, "me");
        HiddenChatsPref.add("me", "42");
        assertFalse(ChatPreview.allowed(session, key));
        HiddenChatsPref.remove("me", "42");
        HiddenChatsPref.addPerson("me", "friend");
        assertFalse(ChatPreview.allowed(session, key));
        key.A02 = null;
        assertFalse(ChatPreview.allowed(session, key));
    }

    @Test public void savedInboxLockFailsClosedUntilInitializedAndUnlocked() {
        SharedPref.setBooleanPref(Settings.INBOX_LOCK.key, true);
        assertFalse(ChatPreview.allowed(session, key));
        ReflectionHelpers.setStaticField(InboxLock.class, "initialized", true);
        assertFalse(ChatPreview.allowed(session, key));
        ReflectionHelpers.setStaticField(InboxLock.class, "unlocked", true);
        assertTrue(ChatPreview.allowed(session, key));
    }

    @Test public void onlyVisibleTextFromTheSelectedEntryIsRead() {
        class Item extends DirectItem {
            String type = "text", thread = "42";
            boolean hidden;
            Item() { super(null); }
            @Override public String getThreadId() { return thread; }
            @Override public boolean isHideInThread() { return hidden; }
            @Override public String getItemType() { return type; }
            @Override public String getText() { return "hello"; }
            @Override public String getItemId() { return "123"; }
            @Override public boolean isSentByViewer() { return true; }
        }
        Item item = new Item();
        ChatPreview.Row row = ChatPreview.text("42", item);
        assertEquals("hello", row.text);
        assertEquals("123", row.id);
        assertTrue(row.mine);
        assertNull(ChatPreview.text("43", item));
        item.hidden = true;
        assertNull(ChatPreview.text("42", item));
        item.hidden = false;
        item.type = "visual_media";
        assertNull(ChatPreview.text("42", item));
    }

    @Test public void sizesAndScrollControlTheMessageHandedToThePackageLocalChatLink() {
        assertEquals(300, ChatPreview.previewHeight(1000, "small"));
        assertEquals(450, ChatPreview.previewHeight(1000, "medium"));
        assertEquals(620, ChatPreview.previewHeight(1000, "large"));
        assertEquals(620, ChatPreview.previewHeight(1000, "unknown"));
        for (boolean scroll : new boolean[]{true, false}) {
            LinearLayout rows = new LinearLayout(RuntimeEnvironment.getApplication());
            rows.setOrientation(LinearLayout.VERTICAL);
            for (int i = 0; i < 6; i++) {
                View row = new View(rows.getContext());
                row.setTag("id&" + i);
                rows.addView(row, 100, 40);
            }
            ScrollView viewport = ChatPreview.viewport(rows, scroll);
            int spec = View.MeasureSpec.makeMeasureSpec(100, View.MeasureSpec.EXACTLY);
            viewport.measure(spec, spec);
            viewport.layout(0, 0, 100, 100);
            assertEquals(140, viewport.getScrollY());
            assertNull(ChatPreview.chatIntent("42", viewport).getData().getQueryParameter("scroll_to_message_id"));
            viewport.scrollTo(0, 0);
            Intent intent = ChatPreview.chatIntent("42", viewport);
            assertEquals(rows.getContext().getPackageName(), intent.getPackage());
            assertEquals("42", intent.getData().getQueryParameter("thread_id"));
            assertEquals(scroll ? "id&1" : null, intent.getData().getQueryParameter("scroll_to_message_id"));
        }
    }
}
