/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */
package app.morphe.extension.instagram.theme;

import android.app.UiModeManager;
import android.content.res.Configuration;

import java.util.Locale;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class MaterialYouState {
    // Include Unicode separators, such as the full-width space from Japanese keyboards.
    private static final Pattern SEED_COLOR_INPUT =
            Pattern.compile("[\\s\\p{Z}]*+(?:#?([0-9a-fA-F]{6}))?[\\s\\p{Z}]*");

    private MaterialYouState() {
    }

    static final class Seeds {
        final Integer light;
        final Integer dark;
        final boolean whiteBackground;

        Seeds(Integer light, Integer dark, boolean whiteBackground) {
            this.light = light;
            this.dark = dark;
            this.whiteBackground = whiteBackground;
        }

        boolean matches(Seeds other, boolean night) {
            return other != null && (night ? Objects.equals(dark, other.dark)
                    : Objects.equals(light, other.light) && whiteBackground == other.whiteBackground);
        }
    }

    static ThemeMode resolveMode(boolean materialYouEnabled, boolean amoledEnabled) {
        if (materialYouEnabled && amoledEnabled) {
            return ThemeMode.AMOLED_MATERIAL_YOU;
        }
        if (materialYouEnabled) {
            return ThemeMode.MATERIAL_YOU;
        }
        return amoledEnabled ? ThemeMode.AMOLED : ThemeMode.BASE;
    }

    static boolean hasMaterialYou(ThemeMode mode) {
        return mode == ThemeMode.MATERIAL_YOU
                || mode == ThemeMode.AMOLED_MATERIAL_YOU;
    }

    static boolean hasAmoled(ThemeMode mode) {
        return mode == ThemeMode.AMOLED
                || mode == ThemeMode.AMOLED_MATERIAL_YOU;
    }

    static int composePrismOverrideArgb(
            ThemeMode mode,
            int materialYouBackgroundArgb
    ) {
        if (hasAmoled(mode)) {
            return 0xff000000;
        }
        return hasMaterialYou(mode) ? materialYouBackgroundArgb : 0;
    }

    static int composeSearchRowOverrideArgb(
            ThemeMode mode,
            int materialYouBackgroundArgb
    ) {
        if (mode == ThemeMode.AMOLED_MATERIAL_YOU) {
            return 0xff000000;
        }
        return mode == ThemeMode.MATERIAL_YOU ? materialYouBackgroundArgb : 0;
    }

    static long composeSearchRowBackground(
            long nativePackedColor,
            int overrideArgb
    ) {
        if (overrideArgb == 0 || overrideArgb == Integer.MIN_VALUE) {
            return nativePackedColor;
        }
        return ((long) overrideArgb) << 32;
    }

    static ThemeMode availableRequestedModeOrFallback(
            ThemeMode requestedMode,
            boolean effectiveDark,
            boolean materialYouAvailable,
            boolean amoledAvailable,
            boolean combinedAvailable
    ) {
        boolean materialYou = hasMaterialYou(requestedMode) && materialYouAvailable;
        boolean amoled = hasAmoled(requestedMode) && amoledAvailable;
        if (effectiveDark && materialYou && amoled && !combinedAvailable) {
            materialYou = false;
        }
        return resolveMode(materialYou, amoled);
    }

    static ThemeMode modeForMaterialYouToggle(boolean enabled, ThemeMode currentMode) {
        return resolveMode(enabled, hasAmoled(currentMode));
    }

    static int targetNightMask(int nativeMode, int liveSystemNightMask) {
        switch (nativeMode) {
            case 1:
                return Configuration.UI_MODE_NIGHT_NO;
            case 2:
                return Configuration.UI_MODE_NIGHT_YES;
            case -1:
                return liveSystemNightMask & Configuration.UI_MODE_NIGHT_MASK;
            default:
                throw new IllegalArgumentException("Unsupported native theme mode: " + nativeMode);
        }
    }

    static boolean isEffectiveDark(int nativeMode, int liveSystemNightMask) {
        return targetNightMask(nativeMode, liveSystemNightMask)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    static boolean isActivityUiModeDark(int activityUiMode) {
        return (activityUiMode & Configuration.UI_MODE_NIGHT_MASK)
                == Configuration.UI_MODE_NIGHT_YES;
    }

    static Boolean updateObservedInstagramDark(
            Boolean observedInstagramDark,
            boolean spookdSettingsActivity,
            boolean activityDark
    ) {
        return spookdSettingsActivity ? observedInstagramDark : (Boolean) activityDark;
    }

    static boolean resolveInstagramDark(
            Boolean observedInstagramDark,
            int nativeMode,
            boolean nativeModeSynchronized,
            int systemNightMask
    ) {
        int sanitizedNativeMode = sanitizeNativeThemeMode(nativeMode);
        // Until Instagram's choice is synchronized, -1 is only the default, so what Instagram shows wins over it.
        if (sanitizedNativeMode == -1 && !nativeModeSynchronized && observedInstagramDark != null) {
            return observedInstagramDark;
        }
        return isEffectiveDark(sanitizedNativeMode, systemNightMask);
    }

    static int sanitizeNativeThemeMode(int nativeMode) {
        return nativeMode == -1 || nativeMode == 1 || nativeMode == 2
                ? nativeMode
                : -1;
    }

    static boolean shouldPersistObservedNativeMode(
            int currentNativeMode,
            int observedNativeMode,
            boolean nativeModeSynchronized
    ) {
        return currentNativeMode != observedNativeMode || !nativeModeSynchronized;
    }

    static int resolveSystemNightMask(int systemNightMode, int resourceNightMask) {
        switch (systemNightMode) {
            case UiModeManager.MODE_NIGHT_NO:
                return Configuration.UI_MODE_NIGHT_NO;
            case UiModeManager.MODE_NIGHT_YES:
                return Configuration.UI_MODE_NIGHT_YES;
            default:
                return resourceNightMask & Configuration.UI_MODE_NIGHT_MASK;
        }
    }

    static int resolveCachedSystemNightMask(
            int sdkInt,
            int cachedNightMask,
            int liveSystemNightMask
    ) {
        if (sdkInt < 31) {
            return cachedNightMask;
        }

        int normalizedLiveMask =
                liveSystemNightMask & Configuration.UI_MODE_NIGHT_MASK;
        if (normalizedLiveMask == Configuration.UI_MODE_NIGHT_NO
                || normalizedLiveMask == Configuration.UI_MODE_NIGHT_YES) {
            return normalizedLiveMask;
        }
        return cachedNightMask;
    }

    static boolean shouldSpookdRecreate(
            ThemeMode previousMode,
            ThemeMode requestedMode,
            boolean hasNativeAction,
            int currentNightMask,
            int targetNightMask
    ) {
        boolean overlayChanged = previousMode != requestedMode;
        boolean nativeConfigurationWillChange =
                hasNativeAction && currentNightMask != targetNightMask;
        return overlayChanged && !nativeConfigurationWillChange;
    }

    /** The theme mode of a legacy radio button; {@code packedIds} holds the light, dark and system ids, a byte each. */
    static Integer nativeModeForLegacySelection(int checkedId, int packedIds) {
        if (checkedId == (packedIds & 0xff)) return 1;
        if (checkedId == (packedIds >>> 8 & 0xff)) return 2;
        if (checkedId == (packedIds >>> 16 & 0xff)) return -1;
        return null;
    }

    static Integer nativeModeForLegacySelectionId(String selectedId, int packedIds) {
        if (selectedId == null) return null;
        try {
            return nativeModeForLegacySelection(Integer.parseInt(selectedId), packedIds);
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    static ThemeMode modeForAmoledToggle(boolean enabled, ThemeMode currentMode) {
        return resolveMode(hasMaterialYou(currentMode), enabled);
    }

    static ThemeMode modeForEffectiveTheme(ThemeMode currentMode, boolean effectiveDark) {
        return effectiveDark
                ? currentMode
                : modeForAmoledToggle(false, currentMode);
    }

    /**
     * Parses {@code #RRGGBB} or {@code RRGGBB}, case-insensitive, ignoring surrounding
     * whitespace. Returns the opaque ARGB seed, or null when the value is empty or invalid.
     */
    static Integer parseSeedColor(String value) {
        String stored = storedSeedColor(value);
        if (stored == null || stored.isEmpty()) {
            return null;
        }
        return 0xff000000 | Integer.parseInt(stored, 16);
    }

    static String storedSeedColor(String input) {
        if (input == null) {
            return null;
        }
        Matcher match = SEED_COLOR_INPUT.matcher(input);
        if (!match.matches()) return null;
        String value = match.group(1);
        return value == null ? "" : value.toLowerCase(Locale.ROOT);
    }
}
