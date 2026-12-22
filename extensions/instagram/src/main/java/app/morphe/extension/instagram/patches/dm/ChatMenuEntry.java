/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.dm;

import static app.morphe.extension.instagram.utils.IgStr.str;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import app.morphe.extension.shared.Logger;

/**
 * One entry added to a chat's long-press menu in the inbox. The menu can only list buttons Instagram already has,
 * so the entry borrows one the menu lacks and nothing Instagram shows is taken over. Used on the main thread,
 * where menus open and are pressed; it describes the menu opened last.
 */
public final class ChatMenuEntry {
    private String button;
    private boolean adds;
    private boolean labelPending;

    /** Forgets the entry of the menu before. */
    public void reset() {
        button = null;
        labelPending = false;
    }

    /**
     * The menu's buttons with the first free one of {@code borrowed} added, or the same list when all are taken.
     * A copy, because Instagram's list can be read-only. {@code adds} is what a press does: add the chat, or remove it.
     */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public List addTo(List buttons, boolean adds, String... borrowed) {
        Set<String> present = new HashSet<>();
        for (Object listed : buttons) present.add(String.valueOf(listed));
        String free = freeButton(present, borrowed);
        if (free == null) return buttons;
        Class<? extends Enum> type = ((Enum) buttons.get(0)).getDeclaringClass();
        List extended = new ArrayList(buttons);
        extended.add(Enum.valueOf(type, free));
        button = free;
        this.adds = adds;
        labelPending = true;
        return extended;
    }

    /** The first button the menu does not list yet, or null when all are taken. */
    public static String freeButton(Set<String> present, String... borrowed) {
        for (String candidate : borrowed) {
            if (!present.contains(candidate)) return candidate;
        }
        return null;
    }

    /** Whether {@code pressed} is this entry. */
    public boolean owns(Object pressed) {
        return button != null && button.equals(String.valueOf(pressed));
    }

    public boolean adds() {
        return adds;
    }

    /** Names the entry among the labels Instagram made for the menu's buttons, by what a press does. */
    @SuppressWarnings("rawtypes")
    public String[] label(List buttons, String[] labels, String addKey, String removeKey) {
        try {
            if (!labelPending || button == null || buttons == null || labels == null) return labels;
            labelPending = false;
            for (int i = 0; i < buttons.size() && i < labels.length; i++) {
                if (owns(buttons.get(i))) labels[i] = str(adds ? addKey : removeKey);
            }
        } catch (Throwable t) {
            Logger.printException(() -> "ChatMenuEntry.label failed", t);
        }
        return labels;
    }
}
