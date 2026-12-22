/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.settings.preference.widgets;

import android.content.Context;
import android.graphics.PorterDuff;
import android.preference.Preference;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import java.util.function.IntFunction;

/** A row with a title, the value from 0 to a maximum, and a slider that saves the value once it settles. */
abstract class SliderRowPreference extends Preference {
    private static final String TAG_TITLE = "slider_title";
    private static final String TAG_VALUE = "slider_value";
    private static final String TAG_SUMMARY = "slider_summary";
    private static final String TAG_SEEK_BAR = "slider_seek_bar";

    private final int max;
    private final IntFunction<CharSequence> label;
    private final Runnable onChange;
    private TextView titleView;
    private TextView valueView;
    private TextView summaryView;
    private SeekBar seekBar;
    /** True between a touch going down and coming up, so a drag writes once at the end. */
    private boolean dragging;
    private final SeekBar.OnSeekBarChangeListener listener = new SeekBar.OnSeekBarChangeListener() {
        @Override
        public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
            if (!fromUser) return;
            showValue(progress);
            // Accessibility actions and keyboard input move the slider without a touch, so
            // they never reach onStopTrackingTouch and have to be written here.
            if (!dragging) save(progress);
            onChange.run();
        }

        @Override
        public void onStartTrackingTouch(SeekBar bar) {
            dragging = true;
        }

        @Override
        public void onStopTrackingTouch(SeekBar bar) {
            // A drag writes once it settles, rather than on every step it passes.
            dragging = false;
            save(bar.getProgress());
            showValue(bar.getProgress());
            onChange.run();
        }
    };

    /** {@code onChange} runs on every move of the slider, also before the value is saved. */
    SliderRowPreference(Context context, int max, IntFunction<CharSequence> label, Runnable onChange) {
        super(context);
        this.max = max;
        this.label = label;
        this.onChange = onChange;
        // The value is written here when the slider settles, not by the preference itself.
        setPersistent(false);
        setSelectable(false);
    }

    abstract int saved();

    abstract void save(int value);

    /** The value shown, which is the saved one unless the slider is being dragged. */
    public final int value() {
        return dragging && seekBar != null ? seekBar.getProgress() : saved();
    }

    @Override
    protected View onCreateView(ViewGroup parent) {
        Context context = getContext();

        LinearLayout row = new LinearLayout(context);
        row.setOrientation(LinearLayout.VERTICAL);
        row.setPadding(
                InstagramPreferenceStyle.dp(context, SpookdType.SPACE_L),
                InstagramPreferenceStyle.dp(context, SpookdType.SPACE_M),
                InstagramPreferenceStyle.dp(context, SpookdType.SPACE_L),
                InstagramPreferenceStyle.dp(context, SpookdType.SPACE_M)
        );
        row.setBackgroundColor(InstagramPreferenceStyle.backgroundColor());
        row.setLayoutParams(new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
        ));

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(header, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        TextView titleView = new TextView(context);
        titleView.setTag(TAG_TITLE);
        SpookdType.apply(titleView, SpookdType.BODY);
        header.addView(titleView, new LinearLayout.LayoutParams(
                0,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                1f
        ));

        TextView valueView = new TextView(context);
        valueView.setTag(TAG_VALUE);
        SpookdType.apply(valueView, SpookdType.BODY);
        header.addView(valueView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        TextView summaryView = new TextView(context);
        summaryView.setTag(TAG_SUMMARY);
        SpookdType.apply(summaryView, SpookdType.SECONDARY);
        row.addView(summaryView, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        SeekBar seekBar = new SeekBar(context);
        seekBar.setTag(TAG_SEEK_BAR);
        seekBar.setPadding(
                seekBar.getPaddingLeft(),
                InstagramPreferenceStyle.dp(context, SpookdType.SPACE_S),
                seekBar.getPaddingRight(),
                0
        );
        row.addView(seekBar, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        ));

        return row;
    }

    private void showValue(int value) {
        if (valueView != null) valueView.setText(label.apply(value));
    }

    // The list can hand this row a view another slider created, so the children, range and listener are all set here.
    @Override
    protected void onBindView(View view) {
        super.onBindView(view);
        titleView = view.findViewWithTag(TAG_TITLE);
        valueView = view.findViewWithTag(TAG_VALUE);
        summaryView = view.findViewWithTag(TAG_SUMMARY);
        seekBar = view.findViewWithTag(TAG_SEEK_BAR);

        boolean enabled = isEnabled();
        int titleColor = enabled
                ? InstagramPreferenceStyle.primaryTextColor()
                : InstagramPreferenceStyle.disabledTextColor();
        int valueColor = enabled
                ? InstagramPreferenceStyle.selectionColor()
                : InstagramPreferenceStyle.disabledTextColor();

        if (titleView != null) {
            titleView.setText(getTitle());
            titleView.setTextColor(titleColor);
        }
        if (valueView != null) {
            valueView.setTextColor(valueColor);
        }
        if (summaryView != null) {
            CharSequence summary = getSummary();
            summaryView.setText(summary);
            summaryView.setTextColor(InstagramPreferenceStyle.secondaryTextColor());
            summaryView.setVisibility(TextUtils.isEmpty(summary) ? View.GONE : View.VISIBLE);
        }
        if (seekBar != null) {
            seekBar.setOnSeekBarChangeListener(null);
            seekBar.setMax(max);
            seekBar.setEnabled(enabled);
            seekBar.setContentDescription(getTitle());
            if (!dragging) seekBar.setProgress(saved());
            seekBar.setOnSeekBarChangeListener(listener);
            seekBar.getProgressDrawable().setColorFilter(
                    valueColor, PorterDuff.Mode.SRC_IN
            );
            if (seekBar.getThumb() != null) {
                seekBar.getThumb().setColorFilter(valueColor, PorterDuff.Mode.SRC_IN);
            }
            showValue(seekBar.getProgress());
        }
        view.setEnabled(enabled);
    }
}
