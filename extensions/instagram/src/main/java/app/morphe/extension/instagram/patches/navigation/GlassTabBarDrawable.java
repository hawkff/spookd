/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.navigation;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RecordingCanvas;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.os.Build;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewStub;

import androidx.annotation.RequiresApi;

import java.util.Map;
import java.util.WeakHashMap;

import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ui.Dim;

/**
 * Draws the floating tab bar as glass in place of Instagram's pill. The pill stays wrapped with the same insets,
 * so Instagram's color updates still reach it, and it is drawn again if the glass fails.
 */
final class GlassTabBarDrawable extends InsetDrawable {
    private static final float SATURATION = 1.6f;
    private static final int DARK_TINT_ALPHA = 140;
    private static final int LIGHT_TINT_ALPHA = 166;
    private static final int OPAQUE_TINT_ALPHA = 224;
    private static final int FLAT_TINT_ALPHA = 190;
    private static final int DARK_ACTIVE_PILL = Color.argb(36, 255, 255, 255);
    private static final int LIGHT_ACTIVE_PILL = Color.argb(20, 0, 0, 0);
    private static final float RIM_WIDTH_DP = 1f;
    private static final int DARK_RIM_TOP_ALPHA = 72;
    private static final int DARK_RIM_BOTTOM_ALPHA = 16;
    private static final int LIGHT_RIM_TOP_ALPHA = 230;
    private static final int LIGHT_RIM_BOTTOM_ALPHA = 20;
    private static final float SHADOW_RADIUS_DP = 12f;
    private static final float SHADOW_OFFSET_DP = 3f;
    private static final int SHADOW_ALPHA = 56;

    private static final Rect scratch = new Rect();
    private static boolean blurFailed;
    // Selected-tab highlights with Instagram's color, repainted when the glass setting changes;
    // Instagram rebuilds them only when its own inputs change.
    private static final Map<GradientDrawable, Integer> activePills = new WeakHashMap<>();
    // The style for highlights Instagram adds after the bar was last watched.
    private static GlassStyle activePillStyle = GlassStyle.DEFAULT;

    /** Instagram's background, put back when the setting is turned off; null on a flat bar. */
    final InsetDrawable original;
    /** The flat bar background this capsule is drawn for, or null on the floating bar. */
    private final Flat flat;
    /** The view of the Glass style screen's preview this is the background of, or null on Instagram's bar. */
    private final View previewBar;
    private final Rect scrimRect = new Rect();
    private final Paint scrim = new Paint();
    private final Rect pill = new Rect();
    private final RectF pillRect = new RectF();
    private final RectF rimRect = new RectF();
    private final Path pillPath = new Path();
    private final Paint tint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint rim = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
    private float radius;
    private boolean night;
    private GlassStyle style = GlassStyle.DEFAULT;
    private boolean broken;
    private Blur blur;
    // The radius the blur was built with; -1 before the first update.
    private int blurDp = -1;

    /** Wraps the pill of Instagram's background with the same insets. */
    static GlassTabBarDrawable wrap(InsetDrawable original) {
        Drawable pill = original.getDrawable();
        // An inset background's padding is its insets plus the wrapped drawable's own padding.
        Rect insets = new Rect();
        original.getPadding(insets);
        if (pill.getPadding(scratch)) {
            insets.left -= scratch.left;
            insets.top -= scratch.top;
            insets.right -= scratch.right;
            insets.bottom -= scratch.bottom;
        }
        return new GlassTabBarDrawable(original, pill, insets, null, null);
    }

    /** The capsule for the preview, drawn around {@code pill}'s place inset in {@code bar}, blurring the views before it. */
    static GlassTabBarDrawable forPreview(View bar, Drawable pill, Rect insets) {
        return new GlassTabBarDrawable(null, pill, insets, null, bar);
    }

    /**
     * Wraps Instagram's flat bar color with the floating pill's side and bottom insets. Instagram lays the flat bar
     * out from the floating pill's top edge, so there is no top inset.
     */
    static Flat wrapFlat(ColorDrawable background, int sideInset, int bottomInset) {
        return new Flat(background.getColor(), new Rect(sideInset, 0, sideInset, bottomInset));
    }

    /**
     * The selected tab's highlight on glass: translucent white on dark glass, translucent black on light glass (which a
     * dark bar is too with Light glass on), or none when hidden.
     */
    static int activePillColor(int instagramColor, GlassStyle style) {
        if (style.hideHighlight) return Color.TRANSPARENT;
        return dark(instagramColor) && !style.light ? DARK_ACTIVE_PILL : LIGHT_ACTIVE_PILL;
    }

    /**
     * Colors the highlight in a layer Instagram just added to its state list, and keeps that live copy for later glass
     * changes; main thread.
     */
    static void paintActivePill(LayerDrawable layer, int instagramColor, boolean glass) {
        if (layer.getNumberOfLayers() == 0 || !(layer.getDrawable(0) instanceof GradientDrawable)) return;
        GradientDrawable pill = (GradientDrawable) layer.getDrawable(0);
        activePills.put(pill, instagramColor);
        pill.setColor(glass ? activePillColor(instagramColor, activePillStyle) : instagramColor);
    }

    /** Main thread; {@code style} is kept for the highlights Instagram adds later. */
    static void repaintActivePills(boolean glass, GlassStyle style) {
        activePillStyle = style;
        for (Map.Entry<GradientDrawable, Integer> entry : activePills.entrySet()) {
            int color = entry.getValue();
            entry.getKey().setColor(glass ? activePillColor(color, style) : color);
        }
    }

    private GlassTabBarDrawable(InsetDrawable original, Drawable pill, Rect insets, Flat flat, View previewBar) {
        super(pill, insets.left, insets.top, insets.right, insets.bottom);
        this.original = original;
        this.flat = flat;
        this.previewBar = previewBar;
        rim.setStyle(Paint.Style.STROKE);
        rim.setStrokeWidth(Dim.dp(RIM_WIDTH_DP));
        shadow.setColor(Color.BLACK);
        shadow.setShadowLayer(Dim.dp(SHADOW_RADIUS_DP), 0f, Dim.dp(SHADOW_OFFSET_DP),
                Color.argb(SHADOW_ALPHA, 0, 0, 0));
    }

    /** Main thread; called from the bar's layout check and the preview, so the style is never read while drawing. */
    void update(boolean night, GlassStyle style) {
        if (Build.VERSION.SDK_INT >= 31 && style.blurDp != blurDp && !blurFailed) {
            blurDp = style.blurDp;
            blur = null;
            try {
                if (blurDp > 0) blur = new Blur(Dim.dp(blurDp));
            } catch (Throwable t) {
                blurFailed = true;
                log("GlassTabBarDrawable blur setup failed, using the tint only", t);
            }
        }
        set(night, style);
    }

    // The style is a new object only when the settings were read again.
    private void set(boolean night, GlassStyle style) {
        if (night == this.night && style == this.style) return;
        this.night = night;
        this.style = style;
        build();
        invalidateSelf();
    }

    @Override
    protected void onBoundsChange(Rect bounds) {
        super.onBoundsChange(bounds);
        try {
            build();
        } catch (Throwable t) {
            broken = true;
            log("GlassTabBarDrawable layout failed, showing Instagram's bar", t);
        }
    }

    // Returning no padding keeps View.setBackground from replacing the padding Instagram set on the bar.
    @Override
    public boolean getPadding(Rect padding) {
        padding.setEmpty();
        return false;
    }

    @Override
    public void draw(Canvas canvas) {
        if (!drawCapsule(canvas)) super.draw(canvas);
    }

    /** Returns false when the glass is off or failed, so Instagram's own drawing is used. */
    private boolean drawCapsule(Canvas canvas) {
        int mode = GlassTabBarMode.OFF;
        int save = canvas.save();
        try {
            mode = GlassTabBarMode.choose(!broken, Build.VERSION.SDK_INT, canvas.isHardwareAccelerated(),
                    blurFailed, previewBar == null && FloatingTabBar.barAway(), flat != null);
            if (mode != GlassTabBarMode.OFF) drawGlass(canvas, mode);
        } catch (Throwable t) {
            broken = true;
            mode = GlassTabBarMode.OFF;
            log("GlassTabBarDrawable draw failed, showing Instagram's bar", t);
        } finally {
            canvas.restoreToCount(save);
        }
        return mode != GlassTabBarMode.OFF;
    }

    private void drawGlass(Canvas canvas, int mode) {
        if (pill.isEmpty()) return;

        if (!scrimRect.isEmpty()) canvas.drawRect(scrimRect, scrim);

        canvas.save();
        canvas.clipOutPath(pillPath);
        canvas.drawRoundRect(pillRect, radius, radius, shadow);
        canvas.restore();

        boolean blurred = mode == GlassTabBarMode.BLUR && Build.VERSION.SDK_INT >= 31 && drawBlur(canvas);
        tint.setColor(tintColor(blurred));
        canvas.drawRoundRect(pillRect, radius, radius, tint);
        canvas.drawRoundRect(rimRect, radius, radius, rim);
    }

    // Runs when the bounds or the night mode change, never from draw.
    private void build() {
        Rect bounds = getDrawable().getBounds();
        pill.set(bounds);
        if (bounds.isEmpty()) return;
        pillRect.set(bounds);
        radius = bounds.height() / 2f;
        pillPath.reset();
        pillPath.addRoundRect(pillRect, radius, radius, Path.Direction.CW);
        float half = rim.getStrokeWidth() / 2f;
        rimRect.set(pillRect);
        rimRect.inset(half, half);
        int top = Color.argb(style.rimAlpha(night ? DARK_RIM_TOP_ALPHA : LIGHT_RIM_TOP_ALPHA), 255, 255, 255);
        int bottom = night ? Color.argb(style.rimAlpha(DARK_RIM_BOTTOM_ALPHA), 255, 255, 255)
                : Color.argb(style.rimAlpha(LIGHT_RIM_BOTTOM_ALPHA), 0, 0, 0);
        rim.setShader(new LinearGradient(0f, pillRect.top, 0f, pillRect.bottom, top, bottom, Shader.TileMode.CLAMP));

        // Softens the feed showing under the pill, down to the screen's bottom edge; a flat bar is opaque there.
        Rect outer = getBounds();
        if (flat == null && outer.bottom > bounds.bottom) {
            scrimRect.set(outer.left, bounds.bottom, outer.right, outer.bottom);
            int edge = Color.argb(style.tintAlpha(night ? DARK_TINT_ALPHA : LIGHT_TINT_ALPHA), shade(), shade(), shade());
            scrim.setShader(new LinearGradient(0f, scrimRect.top, 0f, scrimRect.bottom,
                    edge & 0x00FFFFFF, edge, Shader.TileMode.CLAMP));
        } else {
            scrimRect.setEmpty();
        }
    }

    /** The capsule's tint over the blurred content behind it, or over nothing when {@code blurred} is false. */
    int tintColor(boolean blurred) {
        int alpha = style.tintAlpha(flat != null ? FLAT_TINT_ALPHA
                : !blurred ? OPAQUE_TINT_ALPHA : night ? DARK_TINT_ALPHA : LIGHT_TINT_ALPHA);
        return Color.argb(alpha, shade(), shade(), shade());
    }

    private int shade() {
        return night && !style.light ? 0 : 255;
    }

    private static boolean dark(int color) {
        return Color.luminance(color) < 0.5f;
    }

    /** Returns false when nothing behind the bar was drawn, so the caller uses the opaque tint. */
    @RequiresApi(31)
    private boolean drawBlur(Canvas canvas) {
        View bar = previewBar != null ? previewBar : FloatingTabBar.glassBar(this);
        if (blur == null || bar == null || !(bar.getParent() instanceof ViewGroup)) return false;
        try {
            if (!blur.record(bar, (ViewGroup) bar.getParent(), pill)) return false;
            canvas.save();
            canvas.clipPath(pillPath);
            canvas.drawRenderNode(blur.node);
            canvas.restore();
            return true;
        } catch (Throwable t) {
            blurFailed = true;
            log("GlassTabBarDrawable blur failed, using the tint only", t);
            return false;
        }
    }

    private static void log(String message, Throwable t) {
        try {
            Logger.printException(() -> message, t);
        } catch (Throwable ignored) {
            // Logging must never throw into Instagram.
        }
    }

    /**
     * Instagram's flat Reels bar with the capsule drawn over it. It stays a color drawable, so Instagram's color
     * changes through setBackgroundColor reach it instead of replacing it.
     */
    static final class Flat extends ColorDrawable {
        final GlassTabBarDrawable glass;
        final int sideInset, bottomInset;

        private Flat(int color, Rect insets) {
            super(color);
            sideInset = insets.left;
            bottomInset = insets.bottom;
            glass = new GlassTabBarDrawable(null, new ColorDrawable(Color.TRANSPARENT), insets, this, null);
            glass.set(dark(color), glass.style);
        }

        /** Main thread. */
        void setStyle(GlassStyle style) {
            if (style == glass.style) return;
            glass.set(glass.night, style);
            // The capsule has no callback of its own; the bar redraws through this drawable.
            invalidateSelf();
        }

        boolean hasInsets(int side, int bottom) {
            return sideInset == side && bottomInset == bottom;
        }

        // Instagram's Reels bar keeps its own color in both themes, so the capsule's shade follows that color.
        @Override
        public void setColor(int color) {
            super.setColor(color);
            // Runs from the super constructor too, before the capsule exists.
            if (glass != null) glass.set(dark(color), glass.style);
        }

        @Override
        protected void onBoundsChange(Rect bounds) {
            super.onBoundsChange(bounds);
            glass.setBounds(bounds);
        }

        @Override
        public void draw(Canvas canvas) {
            super.draw(canvas);
            glass.drawCapsule(canvas);
        }
    }

    @RequiresApi(31)
    private static final class Blur {
        final RenderNode node = new RenderNode("GlassTabBar");

        Blur(float radius) {
            ColorMatrix saturation = new ColorMatrix();
            saturation.setSaturation(SATURATION);
            node.setRenderEffect(RenderEffect.createBlurEffect(radius, radius,
                    RenderEffect.createColorFilterEffect(new ColorMatrixColorFilter(saturation)),
                    Shader.TileMode.CLAMP));
        }

        /** Records the bar's earlier siblings, lined up with the pill; never the bar or a view holding it. */
        boolean record(View bar, ViewGroup parent, Rect pill) {
            node.setPosition(pill);
            float originX = bar.getLeft() + bar.getTranslationX() + pill.left;
            float originY = bar.getTop() + bar.getTranslationY() + pill.top;
            int end = parent.indexOfChild(bar);
            boolean recorded = false;
            RecordingCanvas canvas = node.beginRecording();
            try {
                for (int i = 0; i < end; i++) {
                    View view = parent.getChildAt(i);
                    if (view.getVisibility() != View.VISIBLE || view.getAlpha() == 0f || view instanceof ViewStub) continue;
                    // Applies what the parent applies when it draws the child: position, transform and alpha.
                    int save = canvas.save();
                    canvas.translate(view.getLeft() - originX, view.getTop() - originY);
                    Matrix matrix = view.getMatrix();
                    if (!matrix.isIdentity()) canvas.concat(matrix);
                    float alpha = view.getAlpha();
                    if (alpha < 1f) {
                        canvas.saveLayerAlpha(0f, 0f, view.getWidth(), view.getHeight(), Math.round(alpha * 255f));
                    }
                    canvas.translate(-view.getScrollX(), -view.getScrollY());
                    view.draw(canvas);
                    canvas.restoreToCount(save);
                    recorded = true;
                }
            } finally {
                node.endRecording();
            }
            return recorded;
        }
    }
}
