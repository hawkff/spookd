package app.morphe.extension.instagram.patches.dm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import com.instagram.model.direct.DirectThreadKey;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class HiddenChatsPendingTest {
    private static final Map<String, String> WAITING = Collections.singletonMap("person:42", "42");

    private static DirectThreadKey key(String chatId, String... people) {
        DirectThreadKey key = new DirectThreadKey();
        key.A00 = chatId;
        key.A02 = Arrays.asList((Object[]) people);
        return key;
    }

    @Test
    public void aChatIdTargetOrPushedChatOfAWaitingPersonIsTheirChat() {
        assertEquals("42", HiddenChatsShare.pendingPerson(key("chat", "me", "42"), "me", WAITING));
        assertEquals("42", HiddenChatsShare.pendingPerson(key("chat", "42"), "me", WAITING));
    }

    @Test
    public void groupsUnknownPeopleAndKeysWithoutAChatAreNot() {
        assertNull(HiddenChatsShare.pendingPerson(key("group", "me", "42", "7"), "me", WAITING));
        assertNull(HiddenChatsShare.pendingPerson(key("chat", "me", "7"), "me", WAITING));
        assertNull(HiddenChatsShare.pendingPerson(key(null, "me", "42"), "me", WAITING));
        // A known hidden person is matched by their chat id, not their name, as before.
        assertNull(HiddenChatsShare.pendingPerson(key("other", "me", "42"), "me", Collections.singletonMap("chat", "42")));
    }

    @Test
    public void aPushNamesItsChatWithOrWithoutTheAccount() {
        assertEquals("chat", HiddenChats.chatIdOf("me;thread_id:chat"));
        assertEquals("chat", HiddenChats.chatIdOf("chat"));
    }
}
