package app.morphe.extension.instagram.patches.distractionFree;

import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.instagram.utils.SafeHook;

public final class ReelsSocialContext {
    private ReelsSocialContext() {}

    public static boolean hide(Enum<?> type) {
        if (type == null || !SettingsStatus.hideReelsSocialContext) return false;
        String name = type.name();
        if (!"LIKED_BY".equals(name) && !"FOLLOWED_BY".equals(name)) return false;
        return SafeHook.decide("Failed to read Reels social context setting", false,
                () -> Pref.on(Settings.HIDE_REELS_SOCIAL_CONTEXT));
    }
}
