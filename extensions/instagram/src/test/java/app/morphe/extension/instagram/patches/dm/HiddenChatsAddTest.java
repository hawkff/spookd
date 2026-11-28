package app.morphe.extension.instagram.patches.dm;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class HiddenChatsAddTest {
    @Test
    public void onlyAnAtUsernameOrABareUsernameIsTaken() {
        assertEquals("friend.name", HiddenChatsAdd.username(" @Friend.Name "));
        assertEquals("friend_name", HiddenChatsAdd.username("friend_name"));
        assertNull(HiddenChatsAdd.username("https://www.instagram.com/friend/"));
        assertNull(HiddenChatsAdd.username("@.friend"));
        assertNull(HiddenChatsAdd.username(""));
        assertNull(HiddenChatsAdd.username(null));
    }

    @Test
    public void aPersonWaitsForTheirChatUnlessItIsHiddenAlready() {
        Map<String, String> users = HiddenChatsPref.withPerson(Collections.emptyMap(), "42");
        assertEquals(Collections.singletonMap("person:42", "42"), users);
        assertNull(HiddenChatsPref.withPerson(users, "42"));
        assertNull(HiddenChatsPref.withPerson(Collections.singletonMap("chat", "42"), "42"));
    }

    @Test
    public void aSeenChatTakesThePlaceOfTheWaitingPerson() {
        Map<String, String> waiting = new HashMap<>();
        waiting.put("person:42", "42");
        waiting.put("other chat", "7");
        Map<String, String> expected = new HashMap<>();
        expected.put("chat", "42");
        expected.put("other chat", "7");

        assertEquals(expected, HiddenChatsPref.withSeenChat(waiting, "chat", "42"));
        assertNull(HiddenChatsPref.withSeenChat(waiting, "chat", "7"));
    }
}
