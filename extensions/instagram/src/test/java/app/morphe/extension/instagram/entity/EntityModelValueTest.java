package app.morphe.extension.instagram.entity;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.HashMap;
import java.util.Map;

import org.junit.Test;

public final class EntityModelValueTest {
    private static final class Model {
        final Map<Integer, Object> values = new HashMap<>();

        Object modelAccessor(int key) {
            return values.get(key);
        }
    }

    @Test
    public void profileFieldsKeepRawNamesAndMissingCountsDistinctFromDisplayDefaults() throws Exception {
        Model profile = new Model();
        profile.values.put("id".hashCode(), "123");
        profile.values.put("username".hashCode(), "jane");
        profile.values.put("profile_pic_id".hashCode(), "photo_123");
        profile.values.put("profile_pic_url".hashCode(), "https://example.com/avatar.jpg");
        UserData user = new UserData(profile);
        assertEquals("123", user.getUserId());
        assertNull(user.getRawFullName());
        assertEquals("jane", user.getFullName());
        assertNull(user.getFollowerCount());
        assertNull(user.getFollowingCount());
        assertEquals("photo_123", user.getProfilePicId());
        assertEquals("https://example.com/avatar.jpg", user.getAvatarUrl());

        profile.values.put("full_name".hashCode(), "Jane Doe");
        profile.values.put("follower_count".hashCode(), 42L);
        profile.values.put("following_count".hashCode(), 0);
        assertEquals("Jane Doe", user.getRawFullName());
        assertEquals("Jane Doe", user.getFullName());
        assertEquals(Integer.valueOf(42), user.getFollowerCount());
        assertEquals(Integer.valueOf(0), user.getFollowingCount());
    }

    @Test
    public void captionReadsTheNestedTextFromTheCurrentMedia() throws Exception {
        Model post = new Model();
        MediaData media = new MediaData(post);
        assertNull(media.getDescriptionText());
        Model caption = new Model();
        post.values.put("caption".hashCode(), caption);
        caption.values.put("text".hashCode(), "The full caption");
        assertEquals("The full caption", media.getDescriptionText());
        caption.values.remove("text".hashCode());
        assertNull(media.getDescriptionText());
    }
}
