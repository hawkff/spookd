/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.settings.preference.widgets;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.AlertDialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.preference.Preference;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.List;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.ui.InstagramUi;
import app.morphe.extension.instagram.patches.actionbutton.ActionMenuConfig;
import app.morphe.extension.instagram.patches.actionbutton.ActionMenuConfig.Item;
import app.morphe.extension.instagram.patches.actionbutton.ActionMenuConfig.Section;
import app.morphe.extension.instagram.settings.Settings;

/**
 * Edits the action menu: sections are reordered by their handle and shown or hidden by their check box; a tap
 * edits a section's name, icon and actions. Saved as one JSON setting on OK.
 */
public class ActionMenuEditorPreference extends Preference {
    public ActionMenuEditorPreference(Context context) {
        super(context);
        setPersistent(false);
        setKey("spookd_action_button_actions");
    }

    @Override
    protected void onClick() {
        Context dialogContext = InstagramPreferenceStyle.dialogContext(getContext());
        SectionsAdapter adapter = new SectionsAdapter(dialogContext,
                ActionMenuConfig.parse(SharedPref.getStringPref(Settings.ACTION_BUTTON_ACTIONS)));
        AlertDialog dialog = new AlertDialog.Builder(dialogContext)
                .setTitle(getTitle())
                .setAdapter(adapter, null)
                .setNeutralButton(str("spookd_reset"), null)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, null)
                .create();
        dialog.setOnShowListener(ignored -> {
            ListView list = dialog.getListView();
            adapter.attachListView(list);
            list.setOnTouchListener(adapter::onListTouch);
            list.setOnItemClickListener((parent, view, position, id) ->
                    editSection(dialogContext, adapter, position));
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(view -> {
                adapter.cancelDragImmediately();
                adapter.config = ActionMenuConfig.defaults();
                adapter.notifyDataSetChanged();
            });
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
                if (SharedPref.setStringPref(Settings.ACTION_BUTTON_ACTIONS.key, adapter.config.toJson())) {
                    dialog.dismiss();
                }
            });
        });
        dialog.show();
    }

    @Override
    protected View onCreateView(ViewGroup parent) {
        return InstagramPreferenceStyle.createPreferenceView(getContext(), InstagramPreferenceStyle.TRAILING_CHEVRON);
    }

    @Override
    protected void onBindView(View view) {
        InstagramPreferenceStyle.bindText(this, view);
    }

    static String displayName(Section section) {
        return section.name.isEmpty() ? str(section.kind.labelKey()) : section.name;
    }

    /** The row's check box, which the editor makes a control of its own. */
    private static CheckBox checkBox(View row) {
        ViewGroup group = (ViewGroup) row;
        for (int i = 0; i < group.getChildCount(); i++) {
            if (group.getChildAt(i) instanceof CheckBox) return (CheckBox) group.getChildAt(i);
        }
        throw new IllegalStateException("Check row without a check box");
    }

    private static final class SectionsAdapter extends ReorderListAdapter<Section> {
        ActionMenuConfig config;

        SectionsAdapter(Context context, ActionMenuConfig config) {
            super(context);
            this.config = config;
        }

        @Override
        List<Section> items() {
            return config.sections;
        }

        @Override
        View createRow(Section section) {
            String name = displayName(section);
            View row = InstagramPreferenceStyle.createNavigationCheckRow(context, name, section.iconName(),
                    section.visible);
            // A tap edits the section; showing or hiding it is the check box's job.
            InstagramPreferenceStyle.setCheckRowEditsOnTap(row, str("spookd_action_section_edit"));
            CheckBox visible = checkBox(row);
            // Clickable but not focusable: a focusable child stops the list from handing row taps to the editor.
            visible.setClickable(true);
            visible.setFocusable(false);
            visible.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
            visible.setContentDescription(str("spookd_action_section_show", name));
            visible.setOnClickListener(v -> {
                section.visible = visible.isChecked();
                notifyDataSetChanged();
            });
            return row;
        }

        @Override
        void move(Section section, int target) {
            config.sections.remove(section);
            config.sections.add(target, section);
        }
    }

    private static final class ActionsAdapter extends ReorderListAdapter<Item> {
        final Section section;

        ActionsAdapter(Context context, Section section) {
            super(context);
            this.section = section;
        }

        @Override
        List<Item> items() {
            return section.items;
        }

        @Override
        View createRow(Item item) {
            return InstagramPreferenceStyle.createNavigationCheckRow(context, str(item.action.labelKey()), null,
                    item.enabled);
        }

        @Override
        void move(Item item, int target) {
            section.items.remove(item);
            section.items.add(target, item);
        }
    }

    /** Edits a copy of the section at {@code position}; OK puts it in place of the original. */
    private static void editSection(Context context, SectionsAdapter sections, int position) {
        Section original = sections.getItem(position);
        Section edited = original.copy();
        String defaultName = str(edited.kind.labelKey());
        int padding = InstagramPreferenceStyle.dp(context, SpookdType.SPACE_XL);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.VERTICAL);
        header.setPadding(padding, padding, padding, 0);

        header.addView(label(context, str("spookd_action_section_name")));
        EditText name = new EditText(context);
        name.setSingleLine(true);
        name.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        name.setHint(defaultName);
        name.setText(edited.name);
        SpookdType.applyDialogInput(name);
        header.addView(name);

        header.addView(label(context, str("spookd_action_section_icon")));
        LinearLayout icons = new LinearLayout(context);
        String[] chosen = {edited.iconName()};
        int size = InstagramPreferenceStyle.dp(context, SpookdType.MIN_TOUCH);
        int inset = InstagramPreferenceStyle.dp(context, SpookdType.SPACE_M);
        for (int i = 0; i < ActionMenuConfig.ICONS.size(); i++) {
            String icon = ActionMenuConfig.ICONS.get(i);
            ImageView option = new ImageView(context);
            InstagramUi.setThemedIcon(option, icon);
            option.setPadding(inset, inset, inset, inset);
            option.setContentDescription(str("spookd_action_section_icon_choice", i + 1));
            option.setTag(icon);
            option.setOnClickListener(v -> {
                chosen[0] = icon;
                markChosen(icons, icon);
            });
            icons.addView(option, new LinearLayout.LayoutParams(size, size));
        }
        markChosen(icons, chosen[0]);
        HorizontalScrollView iconScroll = new HorizontalScrollView(context);
        iconScroll.setHorizontalScrollBarEnabled(false);
        iconScroll.addView(icons);
        header.addView(iconScroll);

        header.addView(label(context, str("spookd_action_section_actions")));

        ActionsAdapter actions = new ActionsAdapter(context, edited);
        AlertDialog dialog = new AlertDialog.Builder(context)
                .setCustomTitle(header)
                .setAdapter(actions, null)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(android.R.string.ok, (d, which) -> {
                    String typed = ActionMenuConfig.cleanName(name.getText().toString());
                    edited.name = typed.equals(defaultName) ? "" : typed;
                    edited.icon = chosen[0].equals(edited.kind.defaultIcon) ? "" : chosen[0];
                    int index = sections.config.sections.indexOf(original);
                    if (index >= 0) sections.config.sections.set(index, edited);
                    sections.notifyDataSetChanged();
                })
                .create();
        dialog.setOnShowListener(ignored -> {
            // The name field is in the title, so the dialog blocks the keyboard unless told otherwise.
            dialog.getWindow().clearFlags(WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM
                    | WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE);
            dialog.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
            ListView list = dialog.getListView();
            actions.attachListView(list);
            list.setOnTouchListener(actions::onListTouch);
            list.setOnItemClickListener((parent, view, index, id) -> {
                Item item = actions.getItem(index);
                item.enabled = !item.enabled;
                actions.notifyDataSetChanged();
            });
        });
        dialog.show();
    }

    private static void markChosen(LinearLayout icons, String chosen) {
        for (int i = 0; i < icons.getChildCount(); i++) {
            View option = icons.getChildAt(i);
            boolean selected = chosen.equals(option.getTag());
            option.setSelected(selected);
            if (selected) {
                GradientDrawable ring = new GradientDrawable();
                ring.setShape(GradientDrawable.OVAL);
                ring.setStroke(InstagramPreferenceStyle.dp(option.getContext(), 2),
                        InstagramPreferenceStyle.selectionColor());
                ring.setColor(Color.TRANSPARENT);
                option.setBackground(ring);
            } else {
                option.setBackground(null);
            }
        }
    }

    private static TextView label(Context context, String text) {
        TextView view = new TextView(context);
        view.setText(text);
        SpookdType.apply(view, SpookdType.SECONDARY);
        view.setTextColor(InstagramPreferenceStyle.secondaryTextColor());
        view.setGravity(Gravity.CENTER_VERTICAL);
        view.setPadding(0, InstagramPreferenceStyle.dp(context, SpookdType.SPACE_M), 0,
                InstagramPreferenceStyle.dp(context, SpookdType.SPACE_XS));
        return view;
    }
}
