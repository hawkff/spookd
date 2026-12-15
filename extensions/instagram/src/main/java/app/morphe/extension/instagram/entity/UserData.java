/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */


package app.morphe.extension.instagram.entity;

import com.instagram.common.session.UserSession;
import com.instagram.common.typedurl.ImageUrl;

import app.morphe.extension.instagram.utils.MediaUrls;

public class UserData extends Entity {
    public UserData(Object obj) {
        super(obj);
    }

    public Boolean isVerified() throws Exception {
        return (Boolean) modelValue("is_verified");
    }

    public String getUsername() throws Exception {
        return (String) modelValue("username");
    }

    public String getFullName() throws Exception {
        String name = getRawFullName();
        return name == null || name.isEmpty() ? getUsername() : name;
    }

    public String getBio() throws Exception {
        return (String) modelValue("biography");
    }

    public String getProfilePictureUrl() throws Exception {
        Object profilePicObject = modelValue("hd_profile_pic_url_info");
        if(profilePicObject!=null){
            Entity profilePicEntity = new Entity(profilePicObject);
            return (String) profilePicEntity.getMethod("getUrl");
        }
        return "";
    }

    public String refreshProfilePictureUrl(UserSession session) throws Exception {
        String userId = getUserId();
        if (session == null || userId == null || userId.isEmpty()) return null;
        Object result = fetchProfileUser(session, userId);
        if (result == null) return null;
        UserData refreshed = new UserData(result);
        return userId.equals(refreshed.getUserId()) ? refreshed.getProfilePictureUrl() : null;
    }

    /** The user Instagram's profile request returns for this id, or null; call off the main thread. */
    public static UserData fetchProfile(UserSession session, String userId) throws Exception {
        if (session == null || userId == null || userId.isEmpty()) return null;
        Object result = new UserData(null).fetchProfileUser(session, userId);
        if (result == null) return null;
        UserData user = new UserData(result);
        return userId.equals(user.getUserId()) ? user : null;
    }

    private Object fetchProfileUser(UserSession session, String userId) {
        // Replaced with Instagram's synchronous profile request. Called on the image worker.
        return null;
    }

    /** The ordinary profile picture link, else the HD one; null when neither is set. */
    public String getAvatarUrl() {
        String ordinary = null;
        try {
            ordinary = getLowResProfilePictureUrl();
        } catch (Exception ignored) {
        }
        String hd = null;
        try {
            hd = getProfilePictureUrl();
        } catch (Exception ignored) {
        }
        return MediaUrls.avatar(ordinary, hd);
    }

    private String getLowResProfilePictureUrl() throws Exception {
        return (String) modelValue("profile_pic_url");
    }

    public ImageUrl getLowResProfilePicture() throws Exception {
        String url = getLowResProfilePictureUrl();
        if (url == null || url.isEmpty()) return null;
        return (ImageUrl) construct("com.instagram.common.typedurl.SimpleImageUrl",
                new Class<?>[]{String.class}, url).getObject();
    }

    /** The public permalink of this profile: what "share" and "copy link" both hand out. */
    public String getProfileLink() throws Exception {
        return "https://www.instagram.com/" + getUsername() + "/";
    }

    public String getUserId() throws Exception {
        return (String) modelValue("id");
    }

    /** The full name as the profile reports it, without the username fallback; null or empty when unset. */
    public String getRawFullName() throws Exception {
        return (String) modelValue("full_name");
    }

    public Integer getFollowerCount() throws Exception {
        return count(modelValue("follower_count"));
    }

    public Integer getFollowingCount() throws Exception {
        return count(modelValue("following_count"));
    }

    private static Integer count(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : null;
    }

    public String getProfilePicId() throws Exception {
        return (String) modelValue("profile_pic_id");
    }

    public UserFriendshipStatus getUserFriendshipStatus() throws Exception {
        return new UserFriendshipStatus(modelValue("friendship_status"));
    }
}
