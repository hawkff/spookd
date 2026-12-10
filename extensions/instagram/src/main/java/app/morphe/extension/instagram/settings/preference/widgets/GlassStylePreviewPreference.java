/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.settings.preference.widgets;

import android.content.Context;
import android.preference.Preference;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;

import java.util.function.Supplier;

import app.morphe.extension.instagram.patches.navigation.GlassStyle;
import app.morphe.extension.instagram.patches.navigation.GlassTabBarPreview;

/** The glass tab bar preview at the top of the Glass style screen, showing the style the screen's controls hold. */
public final class GlassStylePreviewPreference extends Preference {
    private final Supplier<GlassStyle> style;
    private GlassTabBarPreview preview;

    public GlassStylePreviewPreference(Context context, Supplier<GlassStyle> style) {
        super(context);
        this.style = style;
        setPersistent(false);
        setSelectable(false);
    }

    @Override
    protected View onCreateView(ViewGroup parent) {
        Context context = getContext();
        FrameLayout row = new FrameLayout(context);
        int side = InstagramPreferenceStyle.dp(context, SpookdType.SPACE_L);
        int vertical = InstagramPreferenceStyle.dp(context, SpookdType.SPACE_M);
        row.setPadding(side, vertical, side, vertical);
        row.setBackgroundColor(InstagramPreferenceStyle.backgroundColor());
        preview = new GlassTabBarPreview(context);
        row.addView(preview, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT
        ));
        return row;
    }

    @Override
    protected void onBindView(View view) {
        super.onBindView(view);
        refresh();
    }

    /** Redraws the preview with the controls' current values; main thread. */
    public void refresh() {
        if (preview != null) preview.show(style.get());
    }
}
