package app.morphe.extension.instagram.patches;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.settings.BooleanSetting;
import app.morphe.extension.instagram.settings.RestartPolicy;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.instagram.utils.SafeHook;

public final class ExploreFeed {
    private static final BooleanSetting LAST_NON_PERSONALIZED = new BooleanSetting(
            "explore_saved_non_personalized", false, RestartPolicy.NOT_REQUIRED);
    private static final Pref.Cached<Boolean> DISABLE_AUTOPLAY = new Pref.Cached<>(
            () -> Pref.on(Settings.EXPLORE_DISABLE_AUTOPLAY), Settings.EXPLORE_DISABLE_AUTOPLAY.key);
    private static final Pref.Cached<Boolean> CAROUSEL_BADGE = new Pref.Cached<>(
            () -> Pref.on(Settings.EXPLORE_CAROUSEL_BADGE), Settings.EXPLORE_CAROUSEL_BADGE.key);

    private ExploreFeed() {}

    private static String mode() {
        return SettingsStatus.exploreFeed && !Pref.disableExplore()
                ? Pref.value(Settings.EXPLORE_FEED_MODE) : "default";
    }

    public static boolean holdFeed() {
        return SafeHook.decide("Failed to read the Explore feed mode", false, () -> {
            String mode = mode();
            return "non_personalized".equals(mode) || "remember".equals(mode);
        });
    }

    public static boolean startNonPersonalized() {
        return SafeHook.decide("Failed to restore the Explore feed", false, () -> {
            String mode = mode();
            return "non_personalized".equals(mode) || "remember".equals(mode) && Pref.on(LAST_NON_PERSONALIZED);
        });
    }

    public static void onSelection(boolean forYou) {
        try {
            boolean nonPersonalized = !forYou;
            if ("remember".equals(mode()) && Pref.on(LAST_NON_PERSONALIZED) != nonPersonalized) {
                SharedPref.setBooleanPref(LAST_NON_PERSONALIZED.key, nonPersonalized);
            }
        } catch (Throwable t) {
            SafeHook.logFailure("Failed to save the Explore feed", t);
        }
    }

    public static boolean disableAutoplay() {
        return SettingsStatus.exploreFeed && SafeHook.decide("Failed to read Explore autoplay", false,
                () -> DISABLE_AUTOPLAY.get());
    }

    // Zero leaves Instagram's binding alone. Only an album icon can be removed.
    public static int carouselBadge() {
        if (!disableAutoplay()) return 0;
        try {
            return CAROUSEL_BADGE.get() ? 1 : -1;
        } catch (Throwable t) {
            SafeHook.logFailure("Failed to read the Explore carousel badge", t);
            return 0;
        }
    }
}
