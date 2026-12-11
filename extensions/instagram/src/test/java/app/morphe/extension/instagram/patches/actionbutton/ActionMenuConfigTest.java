/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.actionbutton;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import app.morphe.extension.instagram.patches.actionbutton.ActionMenuConfig.Action;
import app.morphe.extension.instagram.patches.actionbutton.ActionMenuConfig.Kind;
import app.morphe.extension.instagram.patches.actionbutton.ActionMenuConfig.Section;
import app.morphe.extension.instagram.patches.actionbutton.ActionMenuConfig.Shown;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public final class ActionMenuConfigTest {
    @Test
    public void defaultsListEverySectionAndActionTurnedOn() {
        ActionMenuConfig config = ActionMenuConfig.defaults();
        assertEquals(Arrays.asList(Kind.values()), kinds(config));
        for (Section section : config.sections) {
            assertTrue(section.visible);
            assertEquals("", section.name);
            assertEquals(section.kind.defaultIcon, section.iconName());
            assertEquals(section.kind.actions, actions(section));
            for (ActionMenuConfig.Item item : section.items) assertTrue(item.action.id, item.enabled);
        }
    }

    @Test
    public void emptyOrCorruptJsonGivesTheDefaults() {
        String defaults = ActionMenuConfig.defaults().toJson();
        for (String json : new String[]{null, "", "  ", "{", "[]", "{\"v\":1}", "{\"sections\":5}"}) {
            assertEquals(String.valueOf(json), defaults, ActionMenuConfig.parse(json).toJson());
        }
    }

    @Test
    public void editsSurviveARoundTrip() {
        ActionMenuConfig config = ActionMenuConfig.defaults();
        Section copy = config.sections.remove(3);
        config.sections.add(0, copy);
        copy.name = "Clipboard";
        copy.icon = "instagram_link_pano_outline_24";
        copy.items.add(0, copy.items.remove(2));
        copy.items.get(1).enabled = false;
        config.sections.get(1).visible = false;

        assertEquals(config.toJson(), ActionMenuConfig.parse(config.toJson()).toJson());
    }

    @Test
    public void unknownIdsFromALaterVersionAreSkippedAndMissingOnesAdded() {
        String json = "{\"v\":7,\"future\":true,\"sections\":["
                + "{\"id\":\"teleport\",\"actions\":[{\"id\":\"beam\"}]},"
                + "{\"id\":\"zoom\",\"on\":false,\"name\":\"  Look   closer \",\"icon\":\"not_an_icon\","
                + "\"actions\":[{\"id\":\"rotate\",\"on\":true},{\"id\":\"expand\",\"on\":false}]},"
                + "{\"id\":\"copy\",\"actions\":[{\"id\":\"copy_caption\",\"on\":false},{\"id\":\"download\"},"
                + "{\"id\":\"copy_caption\",\"on\":true}]},"
                + "{\"id\":\"zoom\"}]}";
        ActionMenuConfig config = ActionMenuConfig.parse(json);

        List<Kind> expected = new ArrayList<>(Arrays.asList(Kind.ZOOM, Kind.COPY));
        for (Kind kind : Kind.values()) if (!expected.contains(kind)) expected.add(kind);
        assertEquals(expected, kinds(config));

        Section zoom = config.sections.get(0);
        assertFalse(zoom.visible);
        assertEquals("Look closer", zoom.name);
        assertEquals(Kind.ZOOM.defaultIcon, zoom.iconName());
        assertEquals(Arrays.asList(Action.EXPAND), actions(zoom));
        assertFalse(zoom.items.get(0).enabled);

        // Another section's action and the duplicate are dropped; the missing actions follow in default order.
        Section copy = config.sections.get(1);
        assertEquals(Arrays.asList(Action.COPY_CAPTION, Action.COPY_LINK, Action.COPY_MEDIA_LINK,
                Action.COPY_USERNAME), actions(copy));
        assertFalse(copy.items.get(0).enabled);
        assertTrue(copy.items.get(1).enabled);
    }

    @Test
    public void cuttingANameNeverSplitsAnEmoji() {
        String name = new String(new char[ActionMenuConfig.MAX_NAME_LENGTH - 1]).replace('\0', 'a') + "\uD83D\uDC7B";
        String cut = ActionMenuConfig.cleanName(name);
        assertEquals(ActionMenuConfig.MAX_NAME_LENGTH - 1, cut.length());
        assertFalse(Character.isHighSurrogate(cut.charAt(cut.length() - 1)));
    }

    @Test
    public void longNamesAreCut() {
        String name = new String(new char[60]).replace('\0', 'a');
        assertEquals(ActionMenuConfig.MAX_NAME_LENGTH, ActionMenuConfig.cleanName(name).length());
    }

    @Test
    public void menuShowsEachActionOnceAndDropsEmptyAndHiddenSections() {
        ActionMenuConfig config = ActionMenuConfig.defaults();
        config.sections.get(Kind.AUDIO.ordinal()).visible = false;
        List<Shown> shown = config.shown(action -> action != Action.EXPAND);

        List<Kind> kinds = new ArrayList<>();
        for (Shown section : shown) kinds.add(section.section.kind);
        assertEquals(Arrays.asList(Kind.MORE, Kind.COPY, Kind.DOWNLOAD, Kind.BULK), kinds);
        assertTrue(shown.get(0).actions.contains(Action.COPY_USERNAME));
        assertFalse(shown.get(1).actions.contains(Action.COPY_USERNAME));

        // With More's copy turned off, Copy shows it.
        config.sections.get(0).items.get(1).enabled = false;
        assertTrue(config.shown(action -> true).get(2).actions.contains(Action.COPY_USERNAME));
    }

    private static List<Kind> kinds(ActionMenuConfig config) {
        List<Kind> kinds = new ArrayList<>();
        for (Section section : config.sections) kinds.add(section.kind);
        return kinds;
    }

    private static List<Action> actions(Section section) {
        List<Action> actions = new ArrayList<>();
        for (ActionMenuConfig.Item item : section.items) actions.add(item.action);
        return actions;
    }
}
