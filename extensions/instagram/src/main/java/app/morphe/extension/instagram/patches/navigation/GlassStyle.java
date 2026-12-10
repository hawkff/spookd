/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.navigation;

import app.morphe.extension.instagram.utils.Pref;

/** The glass tab bar's look from the Glass style screen; its defaults draw the bar as it was before the screen existed. */
public final class GlassStyle {
    public static final int MAX_PERCENT = 100;
    public static final int MAX_BLUR_DP = 32;
    /** The opacity and rim percent that keep each of the bar's own alphas. */
    static final int NEUTRAL_PERCENT = 50;
    static final int DEFAULT_BLUR_DP = 16;
    static final GlassStyle DEFAULT = new GlassStyle(NEUTRAL_PERCENT, DEFAULT_BLUR_DP, NEUTRAL_PERCENT, false, false);

    final int opacity;
    /** 0 draws no blur. */
    final int blurDp;
    final int rim;
    /** A white tint in dark mode too. */
    final boolean light;
    /** No highlight behind the selected tab. */
    final boolean hideHighlight;

    public GlassStyle(int opacity, int blurDp, int rim, boolean light, boolean hideHighlight) {
        this.opacity = opacity;
        this.blurDp = blurDp;
        this.rim = rim;
        this.light = light;
        this.hideHighlight = hideHighlight;
    }

    /** The saved style, or the default one while features are off; reads preferences. */
    static GlassStyle saved() {
        return new GlassStyle(Pref.floatingTabBarGlassOpacity(), Pref.floatingTabBarGlassBlur(),
                Pref.floatingTabBarGlassRim(), Pref.floatingTabBarGlassLight(),
                Pref.floatingTabBarGlassHideHighlight());
    }

    int tintAlpha(int base) {
        return scale(base, opacity);
    }

    int rimAlpha(int base) {
        return scale(base, rim);
    }

    /** 0 percent is transparent, the neutral percent keeps {@code base}, and 100 is opaque, linear in between. */
    static int scale(int base, int percent) {
        if (percent <= NEUTRAL_PERCENT) return Math.round(base * percent / (float) NEUTRAL_PERCENT);
        return base + Math.round((255 - base) * (percent - NEUTRAL_PERCENT) / (float) (MAX_PERCENT - NEUTRAL_PERCENT));
    }
}
