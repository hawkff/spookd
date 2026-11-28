package app.morphe.extension.instagram.patches.dm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import com.instagram.common.session.UserSession;
import com.instagram.model.direct.DirectThreadKey;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.function.BiFunction;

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

    /** A share target or a stored chat, which makes its key on demand like Instagram's. */
    public static final class Keyed {
        private final DirectThreadKey key;

        Keyed(DirectThreadKey key) {
            this.key = key;
        }

        public DirectThreadKey key() {
            return key;
        }
    }

    @Test
    public void aShareTargetNamingOnlyItsChatIsLookedUpInTheChatStore() {
        DirectThreadKey stored = key("pending chat", "me", "42");
        BiFunction<UserSession, String, Object> original = HiddenChatsShare.threadLookup;
        HiddenChatsShare.threadLookup = (session, chatId) -> "pending chat".equals(chatId) ? new Keyed(stored) : null;
        try {
            // Instagram's thread share targets make DirectThreadKey(chatId, null, null).
            DirectThreadKey idOnly = key("pending chat");
            idOnly.A02 = null;
            DirectThreadKey shared = HiddenChatsShare.keyOf(new Keyed(idOnly));
            DirectThreadKey resolved = HiddenChatsShare.withPeople(shared, new UserSession());

            assertSame(stored, resolved);
            assertEquals("42", HiddenChatsShare.pendingPerson(resolved, "me", WAITING));
            // Without the lookup the shared key names nobody, which used to let the chat through.
            assertNull(HiddenChatsShare.pendingPerson(shared, "me", WAITING));
            DirectThreadKey unknown = key("unknown chat");
            unknown.A02 = null;
            assertSame(unknown, HiddenChatsShare.withPeople(unknown, new UserSession()));
        } finally {
            HiddenChatsShare.threadLookup = original;
        }
    }

    private static DirectThreadKey idOnly(String chatId) {
        DirectThreadKey key = key(chatId);
        key.A02 = null;
        return key;
    }

    @Test
    public void aGroupSharedByTwoAccountsIsReadForEachAccountAndAfterItsPeopleChange() {
        UserSession a = new UserSession();
        UserSession b = new UserSession();
        Map<String, String> bWaitsForP = Collections.singletonMap("person:P", "P");
        DirectThreadKey[] groupForB = {key("group", "A", "P")};
        BiFunction<UserSession, String, Object> original = HiddenChatsShare.threadLookup;
        HiddenChatsShare.threadLookup = (session, chatId) -> {
            if ("direct".equals(chatId)) return new Keyed(key("direct", "P"));
            if (!"group".equals(chatId)) return null;
            return new Keyed(session == a ? key("group", "B", "P") : groupForB[0]);
        };
        try {
            // A's view of the group names B and P; read for B it must name A and P, so it is not P's chat.
            assertEquals("P", HiddenChatsShare.otherUser(HiddenChatsShare.withPeople(idOnly("group"), a).A02, "B"));
            assertNull(HiddenChatsShare.pendingPerson(HiddenChatsShare.withPeople(idOnly("group"), b), "B", bWaitsForP));
            assertEquals("P", HiddenChatsShare.pendingPerson(HiddenChatsShare.withPeople(idOnly("direct"), b), "B", bWaitsForP));

            // A group that shrinks to B and P reads as their chat only once its people change.
            assertNull(HiddenChatsShare.pendingPerson(HiddenChatsShare.withPeople(idOnly("group"), b), "B", bWaitsForP));
            groupForB[0] = key("group", "P");
            assertEquals("P", HiddenChatsShare.pendingPerson(HiddenChatsShare.withPeople(idOnly("group"), b), "B", bWaitsForP));
        } finally {
            HiddenChatsShare.threadLookup = original;
        }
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
    public void aWaitingPersonCanBeRemovedAndAddedAgain() {
        Map<String, String> removed = HiddenChatsPref.withoutPerson(WAITING, "42");
        assertEquals(Collections.emptyMap(), removed);
        assertNull(HiddenChatsPref.withoutPerson(removed, "42"));
        assertEquals(WAITING, HiddenChatsPref.withPerson(removed, "42"));
        // A person whose chat was already seen is not waited for, so unhiding stays in that chat's menu.
        assertNull(HiddenChatsPref.withoutPerson(Collections.singletonMap("chat", "42"), "42"));
    }

    @Test
    public void aPushNamesItsChatWithOrWithoutTheAccount() {
        assertEquals("chat", HiddenChats.chatIdOf("me;thread_id:chat"));
        assertEquals("chat", HiddenChats.chatIdOf("chat"));
    }
}
