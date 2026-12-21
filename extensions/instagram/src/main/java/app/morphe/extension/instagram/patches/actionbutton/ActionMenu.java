/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.actionbutton;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Rect;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TextView;

import java.util.List;
import java.util.function.Consumer;

import app.morphe.extension.instagram.ui.InstagramUi;
import app.morphe.extension.instagram.patches.actionbutton.ActionMenuConfig.Action;
import app.morphe.extension.instagram.patches.actionbutton.ActionMenuConfig.Shown;
import app.morphe.extension.instagram.patches.dm.vault.VaultViewer;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;
import app.morphe.extension.instagram.settings.preference.widgets.SpookdType;

/**
 * The action menu card, anchored above the button, or below it when there is more room there. Sections expand
 * inline; a section with one action runs it. Main thread only.
 */
public final class ActionMenu {
    private static final long EXPAND_MS = 200;
    // Material standard easing.
    private static final PathInterpolator STANDARD = new PathInterpolator(0.2f, 0f, 0f, 1f);
    private static final int MAX_WIDTH_DP = 280;
    private static final int MARGIN_DP = 8;
    private static final int CHEVRON_DP = 16;

    private final Context context;
    private final int primary = InstagramPreferenceStyle.primaryTextColor();
    private final int secondary = InstagramPreferenceStyle.secondaryTextColor();
    private PopupWindow popup;
    // A chosen action takes over what happens when the menu is gone.
    private boolean chosen;

    private ActionMenu(Context context) {
        this.context = context;
    }

    /**
     * Shows the menu over {@code anchor}'s window, or at the bottom of {@code activity}'s without an anchor. {@code run}
     * gets the tapped action after the menu closed; {@code onDismiss} runs when it closes without an action.
     */
    public static void show(Activity activity, View anchor, String header, List<Shown> sections, String bulkSuffix,
                            Consumer<Action> run, Runnable onDismiss) {
        new ActionMenu(anchor != null ? anchor.getContext() : activity)
                .open(activity, anchor, header, sections, bulkSuffix, run, onDismiss);
    }

    private void open(Activity activity, View anchor, String header, List<Shown> sections, String bulkSuffix,
                      Consumer<Action> run, Runnable onDismiss) {
        View parent = anchor != null ? anchor : activity.getWindow().getDecorView();
        Rect frame = new Rect();
        parent.getWindowVisibleDisplayFrame(frame);
        int margin = dp(MARGIN_DP);
        int width = Math.min(dp(MAX_WIDTH_DP), frame.width() - 2 * margin);

        LinearLayout list = new LinearLayout(context);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(0, dp(SpookdType.SPACE_S), 0, dp(SpookdType.SPACE_S));
        if (header != null) list.addView(header(header));
        for (Shown shown : sections) addSection(list, shown, bulkSuffix, run);

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(true);
        scroll.addView(list);
        GradientDrawable card = new GradientDrawable();
        card.setCornerRadius(dp(16));
        int surface = InstagramPreferenceStyle.dialogSurfaceColor();
        card.setColor(surface != 0 ? surface : Color.WHITE);
        scroll.setBackground(card);
        scroll.setClipToOutline(true);
        scroll.setElevation(dp(8));

        // The window covers the free side of the anchor; the card grows from the anchor's edge inside it.
        int windowTop;
        int windowHeight;
        int cardGravity;
        int cardLeft;
        if (anchor == null) {
            windowTop = frame.top;
            windowHeight = frame.height();
            cardGravity = Gravity.BOTTOM;
            cardLeft = frame.left + (frame.width() - width) / 2;
        } else {
            int[] location = new int[2];
            anchor.getLocationOnScreen(location);
            int above = location[1] - frame.top;
            int below = frame.bottom - (location[1] + anchor.getHeight());
            if (above >= below) {
                windowTop = frame.top;
                windowHeight = above;
                cardGravity = Gravity.BOTTOM;
            } else {
                windowTop = location[1] + anchor.getHeight();
                windowHeight = below;
                cardGravity = Gravity.TOP;
            }
            int center = location[0] + anchor.getWidth() / 2;
            cardLeft = Math.max(frame.left + margin, Math.min(center - width / 2, frame.right - margin - width));
        }

        FrameLayout root = new FrameLayout(context);
        FrameLayout.LayoutParams params = new FrameLayout.LayoutParams(width, ViewGroup.LayoutParams.WRAP_CONTENT,
                cardGravity | Gravity.LEFT);
        params.leftMargin = cardLeft - frame.left;
        params.topMargin = margin;
        params.bottomMargin = margin;
        root.addView(scroll, params);
        // The free area belongs to the window, so a tap there closes the menu like a tap outside it.
        root.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) dismiss();
            return true;
        });

        popup = new PopupWindow(root, frame.width(), Math.max(0, windowHeight), true);
        popup.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popup.setOutsideTouchable(true);
        // Instagram's activity can go while the menu is up; the menu and its pause go with it.
        Application.ActivityLifecycleCallbacks lifecycle = new VaultViewer.DestroyListener(activity, this::dismiss);
        activity.getApplication().registerActivityLifecycleCallbacks(lifecycle);
        popup.setOnDismissListener(() -> {
            activity.getApplication().unregisterActivityLifecycleCallbacks(lifecycle);
            if (!chosen) onDismiss.run();
        });
        // Instagram's windows are edge to edge, so their coordinates are the screen's.
        try {
            popup.showAtLocation(parent, Gravity.TOP | Gravity.LEFT, frame.left, windowTop);
        } catch (RuntimeException e) {
            activity.getApplication().unregisterActivityLifecycleCallbacks(lifecycle);
            throw e;
        }
    }

    private void dismiss() {
        if (popup != null) popup.dismiss();
    }

    private TextView header(String text) {
        TextView view = text(text, secondary, SpookdType.SECONDARY);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(SpookdType.MIN_TOUCH));
        return view;
    }

    private void addSection(LinearLayout list, Shown shown, String bulkSuffix, Consumer<Action> run) {
        ActionMenuConfig.Section section = shown.section;
        String baseName = section.name.isEmpty() ? str(section.kind.labelKey()) : section.name;
        String name = section.kind == ActionMenuConfig.Kind.BULK && bulkSuffix != null
                ? baseName + " · " + bulkSuffix : baseName;
        boolean single = shown.actions.size() == 1;

        LinearLayout row = row();
        boolean rtl = context.getResources().getConfiguration().getLayoutDirection() == View.LAYOUT_DIRECTION_RTL;
        ImageView chevron = icon(rtl ? InstagramUi.DRAWABLE_CHEVRON_RIGHT_RTL : InstagramUi.DRAWABLE_CHEVRON_RIGHT, CHEVRON_DP);
        // A section that runs its action directly has nothing to expand.
        chevron.setVisibility(single ? View.INVISIBLE : View.VISIBLE);
        row.addView(chevron);
        // A section left with one action runs it, so the row names that action.
        String label = single ? str(shown.actions.get(0).labelKey()) : name;
        TextView title = text(label, primary, SpookdType.BODY);
        LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        titleParams.setMarginStart(dp(SpookdType.SPACE_M));
        titleParams.setMarginEnd(dp(SpookdType.SPACE_M));
        row.addView(title, titleParams);
        row.addView(icon(section.iconName(), 24));
        list.addView(row);

        if (single) {
            Action action = shown.actions.get(0);
            row.setContentDescription(label);
            row.setOnClickListener(v -> choose(run, action));
            return;
        }

        LinearLayout actions = new LinearLayout(context);
        actions.setOrientation(LinearLayout.VERTICAL);
        for (Action action : shown.actions) {
            LinearLayout actionRow = row();
            // Lines the label up under the section name.
            actionRow.setPaddingRelative(dp(SpookdType.SPACE_L + CHEVRON_DP + SpookdType.SPACE_M), 0, dp(SpookdType.SPACE_L), 0);
            actionRow.addView(text(str(action.labelKey()), primary, SpookdType.BODY));
            actionRow.setOnClickListener(v -> choose(run, action));
            actions.addView(actionRow);
        }
        actions.setVisibility(View.GONE);
        list.addView(actions, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0));
        describe(row, name, false);
        boolean[] expanded = {false};
        row.setOnClickListener(v -> {
            boolean expand = expanded[0] = !expanded[0];
            describe(row, name, expand);
            chevron.animate().rotation(expand ? (rtl ? -90 : 90) : 0).setDuration(EXPAND_MS).setInterpolator(STANDARD);
            animateHeight(actions, expand);
        });
    }

    private void describe(View row, String name, boolean expanded) {
        row.setContentDescription(str(expanded ? "spookd_action_menu_expanded" : "spookd_action_menu_collapsed", name));
    }

    /** ValueAnimator follows the system animator scale, and jumps to the end when animations are off. */
    private void animateHeight(View view, boolean expand) {
        Object running = view.getTag();
        if (running instanceof ValueAnimator) ((ValueAnimator) running).cancel();
        view.setVisibility(View.VISIBLE);
        view.measure(View.MeasureSpec.makeMeasureSpec(((View) view.getParent()).getWidth(), View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED));
        int start = view.getLayoutParams().height;
        int end = expand ? view.getMeasuredHeight() : 0;
        ValueAnimator animator = ValueAnimator.ofInt(start, end);
        animator.setDuration(EXPAND_MS);
        animator.setInterpolator(STANDARD);
        animator.addUpdateListener(animation -> {
            view.getLayoutParams().height = (int) animation.getAnimatedValue();
            view.requestLayout();
            if (animation.getAnimatedFraction() >= 1f && !expand) view.setVisibility(View.GONE);
        });
        view.setTag(animator);
        animator.start();
    }

    private void choose(Consumer<Action> run, Action action) {
        chosen = true;
        dismiss();
        run.accept(action);
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(dp(SpookdType.MIN_TOUCH));
        row.setPaddingRelative(dp(SpookdType.SPACE_L), 0, dp(SpookdType.SPACE_L), 0);
        int pressed = Color.argb(31, Color.red(primary), Color.green(primary), Color.blue(primary));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(pressed), null, new ColorDrawable(Color.WHITE)));
        row.setClickable(true);
        return row;
    }

    private TextView text(String text, int color, int role) {
        TextView view = new TextView(context);
        view.setText(text);
        SpookdType.apply(view, role);
        view.setTextColor(color);
        return view;
    }

    private ImageView icon(String name, int sizeDp) {
        ImageView view = new ImageView(context);
        InstagramUi.setThemedIcon(view, name);
        view.setScaleType(ImageView.ScaleType.FIT_CENTER);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        view.setLayoutParams(new LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)));
        return view;
    }

    private int dp(float value) {
        return InstagramPreferenceStyle.dp(context, value);
    }
}
