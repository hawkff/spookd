/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.settings.preference.widgets;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;
import android.view.View;

import app.morphe.extension.instagram.patches.navigation.NavigationBarPatch;
import app.morphe.extension.instagram.patches.navigation.NavigationBarPatch.Tab;

import java.util.List;

final class NavigationBarAdapter extends ReorderListAdapter<Tab> {
    private final NavigationBarEditorState state = NavigationBarEditorState.from(
            NavigationBarPatch.loadConfig()
    );

    NavigationBarAdapter(Context context) {
        super(context);
    }

    @Override
    List<Tab> items() {
        return state.order();
    }

    @Override
    View createRow(Tab tab) {
        boolean checked = state.visible().contains(tab);
        return InstagramPreferenceStyle.createNavigationCheckRow(
                context,
                str(tab.labelName()),
                tab.iconName(),
                checked
        );
    }

    @Override
    void move(Tab tab, int target) {
        state.move(tab, target);
    }

    void toggle(int position) {
        if (position < 0 || position >= getCount()) return;
        Tab tab = getItem(position);
        setVisible(tab, !state.visible().contains(tab));
    }

    private void setVisible(Tab tab, boolean visible) {
        state.setVisible(tab, visible);
        notifyDataSetChanged();
    }

    void reset() {
        cancelDragImmediately();
        state.reset();
        notifyDataSetChanged();
    }

    boolean needsSettingsLockoutWarning() {
        try {
            return !NavigationSettingsAccessPolicy.hasDirectAccess(state.visible());
        } catch (Throwable ignored) {
            return true;
        }
    }

    boolean save() {
        return NavigationBarPatch.saveConfig(
                state.order(),
                state.visible(),
                state.selectedStartup()
        );
    }
}
