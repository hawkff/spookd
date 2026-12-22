/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.dm;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.content.res.TypedArray;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.view.Gravity;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;

import androidx.annotation.RequiresApi;

import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;
import app.morphe.extension.instagram.settings.preference.widgets.SpookdType;
import app.morphe.extension.instagram.ui.InstagramUi;
import app.morphe.extension.shared.ui.SelectionCheck;

/**
 * The toolbar and delete button of a screen with saved items: back and the title, or, while items are
 * selected, All, the selection's title and Cancel. Main thread.
 */
public final class SelectionToolbar {
    /** The screen whose items are selected. */
    public interface Screen {
        boolean isSelecting();

        void cancelSelection();

        /** Selects every item, or none when all are selected. */
        void toggleAll();

        void confirmDeleteSelected();
    }

    public final LinearLayout view;
    public final SelectionCheck allCheck;
    public final Button delete;
    private final Activity activity;
    private final Screen screen;
    private final String title;
    private final int selectingStartPadding;
    private final ImageView back;
    private final View all;
    private final TextView titleView;
    private final View cancel;
    private boolean selectingLayout;

    /** {@code selectingStartPadding} is the space in dp before All while items are selected. */
    public SelectionToolbar(Activity activity, String title, int selectingStartPadding, Screen screen) {
        this.activity = activity;
        this.screen = screen;
        this.title = title;
        this.selectingStartPadding = selectingStartPadding;

        view = new LinearLayout(activity);
        view.setBaselineAligned(false);
        view.setBackgroundColor(InstagramPreferenceStyle.backgroundColor());

        back = new ImageView(activity);
        InstagramUi.setThemedIcon(back, InstagramUi.DRAWABLE_ARROW_BACK);
        back.setOnClickListener(v -> handleBack());

        titleView = new TextView(activity);
        titleView.setTextColor(InstagramPreferenceStyle.primaryTextColor());
        InstagramPreferenceStyle.applyToolbarLayout(activity, view, back, titleView);

        allCheck = newCheck(activity);
        all = buildAll();
        cancel = buildCancel();
        delete = buildDelete();

        view.addView(back);
        view.addView(all);
        view.addView(titleView);
        view.addView(cancel, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(48)));
        update(title, false, false);
    }

    private int dp(int value) {
        return InstagramPreferenceStyle.dp(activity, value);
    }

    private View buildAll() {
        LinearLayout column = new LinearLayout(activity);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER);
        column.setContentDescription(str("spookd_all"));
        column.addView(allCheck, new LinearLayout.LayoutParams(dp(48), dp(48)));

        TextView label = new TextView(activity);
        label.setText(str("spookd_all"));
        SpookdType.apply(label, SpookdType.CAPTION);
        label.setTextColor(InstagramPreferenceStyle.primaryTextColor());
        LinearLayout.LayoutParams labelParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        labelParams.topMargin = -dp(10);
        column.addView(label, labelParams);

        column.setOnClickListener(v -> screen.toggleAll());
        bindAccessibility(column, allCheck);
        return column;
    }

    private View buildCancel() {
        TextView button = new TextView(activity);
        button.setText(str("spookd_cancel"));
        SpookdType.apply(button, SpookdType.BODY);
        button.setTextColor(InstagramPreferenceStyle.primaryTextColor());
        button.setGravity(Gravity.CENTER);
        button.setMinWidth(dp(48));
        button.setPadding(dp(8), 0, dp(8), 0);
        button.setOnClickListener(v -> screen.cancelSelection());
        return button;
    }

    private Button buildDelete() {
        Button button = new Button(activity);
        button.setText(str("spookd_delete"));
        SpookdType.apply(button, SpookdType.LABEL);
        button.setAllCaps(false);
        button.setTextColor(InstagramUi.getThemedColor("igds_color_error_or_destructive"));
        button.setBackgroundTintList(null);
        GradientDrawable background = new GradientDrawable();
        background.setColor(InstagramPreferenceStyle.pressedBackgroundColor());
        background.setCornerRadius(dp(24));
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(
                InstagramPreferenceStyle.secondaryTextColor() & 0x00ffffff | 0x24000000), background, null));
        button.setStateListAnimator(null);
        button.setElevation(0);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setOnClickListener(v -> screen.confirmDeleteSelected());
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMargins(dp(16), dp(8), dp(16), dp(12));
        button.setLayoutParams(params);
        return button;
    }

    /** Shows the screen's selection state; {@code selectionTitle} replaces the title while items are selected. */
    public void update(String selectionTitle, boolean allSelected, boolean canDelete) {
        boolean selecting = screen.isSelecting();
        if (selectingLayout != selecting) {
            applyLayout(selecting);
            selectingLayout = selecting;
        }
        titleView.setText(selecting ? selectionTitle : title);
        allCheck.setChecked(allSelected);
        int whileSelecting = selecting ? View.VISIBLE : View.GONE;
        back.setVisibility(selecting ? View.GONE : View.VISIBLE);
        all.setVisibility(whileSelecting);
        cancel.setVisibility(whileSelecting);
        delete.setVisibility(whileSelecting);
        delete.setEnabled(canDelete);
        delete.setAlpha(canDelete ? 1f : 0.5f);
    }

    private void applyLayout(boolean selecting) {
        if (!selecting) {
            view.setMinimumHeight(0);
            InstagramPreferenceStyle.applyToolbarLayout(activity, view, back, titleView);
            return;
        }
        view.setGravity(Gravity.TOP);
        // Keeps the 48dp actions centered where the normal toolbar centers its row.
        view.setPadding(dp(selectingStartPadding), dp(4), dp(16), 0);
        view.setMinimumHeight(dp(SpookdType.TOOLBAR_HEIGHT));
        view.getLayoutParams().height = LinearLayout.LayoutParams.WRAP_CONTENT;
        view.requestLayout();
        LinearLayout.LayoutParams titleParams = (LinearLayout.LayoutParams) titleView.getLayoutParams();
        titleParams.height = dp(48);
        titleParams.gravity = Gravity.TOP;
        titleParams.leftMargin = dp(10);
        titleView.setGravity(Gravity.CENTER_VERTICAL);
        titleView.setLayoutParams(titleParams);
    }

    /** Ends the selection, or closes the screen when nothing is being selected. */
    private void handleBack() {
        if (screen.isSelecting()) screen.cancelSelection();
        else activity.finish();
    }

    /** Sends the system's Back to {@link #handleBack}. */
    public void registerBack() {
        if (activity instanceof androidx.activity.ComponentActivity) {
            try {
                ((androidx.activity.ComponentActivity) activity).getOnBackPressedDispatcher().addCallback(
                        (androidx.lifecycle.LifecycleOwner) activity,
                        new androidx.activity.OnBackPressedCallback(true) {
                            @Override
                            public void handleOnBackPressed() {
                                handleBack();
                            }
                        }
                );
                return;
            } catch (Throwable ignored) {
            }
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) Api33BackHelper.register(activity, this::handleBack);
    }

    @RequiresApi(Build.VERSION_CODES.TIRAMISU)
    private static class Api33BackHelper {
        static void register(Activity activity, Runnable onBack) {
            try {
                activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                        OnBackInvokedDispatcher.PRIORITY_DEFAULT,
                        onBack::run
                );
            } catch (Throwable ignored) {
            }
        }
    }

    /** A check mark with the platform's multiple choice look. */
    public static SelectionCheck newCheck(Activity activity) {
        TypedArray attributes = InstagramPreferenceStyle.dialogContext(activity)
                .obtainStyledAttributes(new int[]{android.R.attr.listChoiceIndicatorMultiple});
        try {
            return new SelectionCheck(InstagramPreferenceStyle.dialogContext(activity), attributes.getDrawable(0));
        } finally {
            attributes.recycle();
        }
    }

    /** Makes screen readers describe {@code item} as a check box while items are selected. */
    public void bindAccessibility(View item, SelectionCheck check) {
        item.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                boolean selecting = screen.isSelecting();
                if (selecting) info.setClassName("android.widget.CheckBox");
                info.setCheckable(selecting);
                info.setChecked(selecting && check.isChecked());
            }
        });
    }

    /** Asks {@code message} and runs {@code onDelete} once Delete is chosen. */
    public static void confirmDelete(Activity activity, String message, Runnable onDelete) {
        new AlertDialog.Builder(InstagramPreferenceStyle.dialogContext(activity))
                .setMessage(message)
                .setPositiveButton(str("spookd_delete"), (dialog, which) -> onDelete.run())
                .setNegativeButton(str("spookd_cancel"), null)
                .show();
    }
}
