/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.navigation;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Outline;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.view.View;
import android.view.ViewOutlineProvider;
import android.widget.FrameLayout;

import app.morphe.extension.instagram.constants.UI;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;

/**
 * The Glass style screen's preview: the glass bar's own capsule over colored bands drawn in code, with five tabs and
 * the first one selected.
 */
public final class GlassTabBarPreview extends FrameLayout {
    private static final int HEIGHT_DP = 120;
    private static final int CORNER_DP = 12;
    private static final int PILL_HEIGHT_DP = 60;
    private static final int PILL_SIDE_DP = 20;
    // Room under the capsule for the bar's fade to the bottom edge.
    private static final int PILL_BOTTOM_DP = 16;
    private static final int ICON_DP = 24;
    private static final int BAND_DP = 28;
    private static final float BAND_ANGLE = -24f;
    private static final int[] BAND_COLORS = {0xfffeda75, 0xfffa7e1e, 0xffd62976, 0xff962fbf, 0xff4f5bd5};
    // Home first, as selected.
    private static final String[] TAB_ICONS = {"instagram_home_pano_filled_24", "instagram_reels_pano_outline_24",
            "instagram_direct_pano_outline_24", "instagram_search_pano_outline_24", "instagram_user_pano_outline_24"};

    private final boolean night = UI.isDarkMode();
    private final Rect insets;
    private final Bar bar;
    private final GlassTabBarDrawable glass;

    public GlassTabBarPreview(Context context) {
        super(context);
        insets = new Rect(dp(PILL_SIDE_DP), dp(HEIGHT_DP - PILL_HEIGHT_DP - PILL_BOTTOM_DP), dp(PILL_SIDE_DP),
                dp(PILL_BOTTOM_DP));
        Backdrop backdrop = new Backdrop(context);
        addView(backdrop, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
        bar = new Bar(context);
        glass = GlassTabBarDrawable.forPreview(bar, new ColorDrawable(Color.TRANSPARENT), insets);
        bar.setBackground(glass);
        addView(bar, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        backdrop.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        bar.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        setContentDescription(str("spookd_floating_tab_bar_glass_preview"));
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
        setOutlineProvider(new ViewOutlineProvider() {
            @Override
            public void getOutline(View view, Outline outline) {
                outline.setRoundRect(0, 0, view.getWidth(), view.getHeight(), dp(CORNER_DP));
            }
        });
        setClipToOutline(true);
    }

    /** Draws the bar with {@code style}; main thread. */
    public void show(GlassStyle style) {
        bar.setStyle(style);
        glass.update(night, style);
        bar.invalidate();
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        super.onMeasure(widthMeasureSpec, MeasureSpec.makeMeasureSpec(dp(HEIGHT_DP), MeasureSpec.EXACTLY));
    }

    /** The tab icons' color: white on dark glass, black on light glass, which Light glass makes it in dark mode too. */
    static int tabColor(boolean night, GlassStyle style) {
        return night && !style.light ? Color.WHITE : Color.BLACK;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    /** Colored bands with sharp edges, so the blur shows, darkening toward the bar. */
    private final class Backdrop extends View {
        private final Paint band = new Paint();
        private final Paint wash = new Paint();

        Backdrop(Context context) {
            super(context);
        }

        @Override
        protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            wash.setShader(new LinearGradient(0f, 0f, 0f, height, Color.TRANSPARENT, Color.argb(80, 0, 0, 0),
                    Shader.TileMode.CLAMP));
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int width = getWidth(), height = getHeight();
            // Long enough to cover the view at any rotation.
            float span = (float) Math.hypot(width, height);
            float top = (height - span) / 2f, bottom = (height + span) / 2f;
            canvas.save();
            canvas.rotate(BAND_ANGLE, width / 2f, height / 2f);
            int i = 0;
            for (float x = (width - span) / 2f; x < (width + span) / 2f; x += dp(BAND_DP), i++) {
                band.setColor(BAND_COLORS[i % BAND_COLORS.length]);
                canvas.drawRect(x, top, x + dp(BAND_DP), bottom, band);
            }
            canvas.restore();
            canvas.drawRect(0f, 0f, width, height, wash);
        }
    }

    /** The tabs over the capsule its background draws. */
    private final class Bar extends View {
        private final Drawable[] icons = new Drawable[TAB_ICONS.length];
        private final Paint highlight = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint dot = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF cell = new RectF();
        private GlassStyle style = GlassStyle.DEFAULT;

        Bar(Context context) {
            super(context);
            for (int i = 0; i < TAB_ICONS.length; i++) {
                icons[i] = icon(context, TAB_ICONS[i]);
            }
            setStyle(style);
        }

        void setStyle(GlassStyle style) {
            this.style = style;
            int color = tabColor(night, style);
            dot.setColor(color);
            for (Drawable icon : icons) {
                if (icon != null) icon.setTint(color);
            }
        }

        @Override
        protected void onDraw(Canvas canvas) {
            float left = insets.left, top = insets.top;
            float right = getWidth() - insets.right, bottom = getHeight() - insets.bottom;
            if (right <= left || bottom <= top) return;
            float width = (right - left) / icons.length;
            int highlightColor = GlassTabBarDrawable.activePillColor(night ? Color.BLACK : Color.WHITE, style);
            for (int i = 0; i < icons.length; i++) {
                cell.set(left + i * width, top, left + (i + 1) * width, bottom);
                if (i == 0 && highlightColor != Color.TRANSPARENT) {
                    highlight.setColor(highlightColor);
                    cell.inset(dp(4), dp(8));
                    canvas.drawRoundRect(cell, cell.height() / 2f, cell.height() / 2f, highlight);
                }
                int x = Math.round(cell.centerX()), y = Math.round(cell.centerY()), half = dp(ICON_DP) / 2;
                if (icons[i] != null) {
                    icons[i].setBounds(x - half, y - half, x + half, y + half);
                    icons[i].draw(canvas);
                } else {
                    canvas.drawCircle(x, y, half / 3f, dot);
                }
            }
        }
    }

    /** Instagram's tab icon by name, or null when it does not resolve, so a dot is drawn instead. */
    private static Drawable icon(Context context, String name) {
        try {
            int id = ResourceUtils.getIdentifier(context, ResourceType.DRAWABLE, name);
            if (id == 0) return null;
            return context.getDrawable(id).mutate();
        } catch (Throwable t) {
            Logger.printException(() -> "GlassTabBarPreview icon failed: " + name, t);
            return null;
        }
    }
}
