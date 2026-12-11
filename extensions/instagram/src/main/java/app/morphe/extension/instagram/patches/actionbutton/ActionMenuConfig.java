/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.actionbutton;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * The action menu's sections and actions in the user's order, shared by every surface, stored as versioned JSON.
 * Parsing never throws: unknown ids are skipped, actions and sections the stored JSON lacks are added in their
 * default place at the end, and anything unreadable gives the defaults.
 */
public final class ActionMenuConfig {
    static final int VERSION = 1;
    static final int MAX_NAME_LENGTH = 40;

    public enum Action {
        OPEN_PROFILE("open_profile"),
        COPY_USERNAME("copy_username"),
        STORY_MENTIONS("story_mentions"),
        STORY_GHOST_LIST("story_ghost_list"),
        STORY_AUTO_SAVE_LIST("story_auto_save_list"),
        SPEED_AND_SEEK("speed_and_seek"),
        EXTERNAL_DOWNLOADER("external_downloader"),
        DOWNLOAD_AUDIO("download_audio"),
        OPEN_AUDIO_PAGE("open_audio_page"),
        COPY_AUDIO_LINK("copy_audio_link"),
        EXPAND("expand"),
        COPY_LINK("copy_link"),
        COPY_CAPTION("copy_caption"),
        COPY_MEDIA_LINK("copy_media_link"),
        DOWNLOAD("download"),
        DOWNLOAD_AS_IMAGE("download_as_image"),
        CHOOSE_QUALITY("choose_quality"),
        SHARE("share"),
        DOWNLOAD_ALL("download_all"),
        COPY_ALL_LINKS("copy_all_links"),
        SELECT_MEDIA("select_media");

        public final String id;

        Action(String id) {
            this.id = id;
        }

        /** The label's string resource name. */
        public String labelKey() {
            return "spookd_action_" + id;
        }
    }

    public enum Kind {
        MORE("more", "instagram_more_horizontal_pano_outline_24", Action.OPEN_PROFILE, Action.COPY_USERNAME,
                Action.STORY_MENTIONS, Action.STORY_GHOST_LIST, Action.STORY_AUTO_SAVE_LIST, Action.SPEED_AND_SEEK,
                Action.EXTERNAL_DOWNLOADER),
        AUDIO("audio", "instagram_music_pano_outline_24", Action.DOWNLOAD_AUDIO, Action.OPEN_AUDIO_PAGE,
                Action.COPY_AUDIO_LINK),
        ZOOM("zoom", "instagram_fullscreen_pano_outline_24", Action.EXPAND),
        // Copy username shows here only when More does not already show it.
        COPY("copy", "instagram_copy_pano_outline_24", Action.COPY_LINK, Action.COPY_CAPTION, Action.COPY_MEDIA_LINK,
                Action.COPY_USERNAME),
        DOWNLOAD("download", "instagram_download_pano_outline_24", Action.DOWNLOAD, Action.DOWNLOAD_AS_IMAGE,
                Action.CHOOSE_QUALITY, Action.SHARE),
        BULK("bulk", "instagram_carousel_outline_24", Action.DOWNLOAD_ALL, Action.COPY_ALL_LINKS, Action.SELECT_MEDIA);

        public final String id;
        public final String defaultIcon;
        public final List<Action> actions;

        Kind(String id, String defaultIcon, Action... actions) {
            this.id = id;
            this.defaultIcon = defaultIcon;
            this.actions = Collections.unmodifiableList(Arrays.asList(actions));
        }

        /** The default name's string resource name. */
        public String labelKey() {
            return "spookd_action_section_" + id;
        }
    }

    /** The Instagram outline icons a section can show, by drawable name. */
    public static final List<String> ICONS = Collections.unmodifiableList(Arrays.asList(
            "instagram_more_horizontal_pano_outline_24",
            "instagram_music_pano_outline_24",
            "instagram_fullscreen_pano_outline_24",
            "instagram_zoom_pano_outline_24",
            "instagram_copy_pano_outline_24",
            "instagram_link_pano_outline_24",
            "instagram_download_pano_outline_24",
            "instagram_share_pano_outline_24",
            "instagram_carousel_outline_24",
            "instagram_photo_grid_pano_outline_24",
            "instagram_user_pano_outline_24",
            "instagram_info_outline_24"
    ));

    public static final class Item {
        public final Action action;
        public boolean enabled;

        Item(Action action, boolean enabled) {
            this.action = action;
            this.enabled = enabled;
        }
    }

    public static final class Section {
        public final Kind kind;
        /** The user's name, empty for the default one. */
        public String name;
        /** One of {@link #ICONS}, empty for the default one. */
        public String icon;
        public boolean visible;
        public final List<Item> items;

        Section(Kind kind, String name, String icon, boolean visible, List<Item> items) {
            this.kind = kind;
            this.name = name;
            this.icon = icon;
            this.visible = visible;
            this.items = items;
        }

        public String iconName() {
            return icon.isEmpty() ? kind.defaultIcon : icon;
        }

        public Section copy() {
            List<Item> copies = new ArrayList<>();
            for (Item item : items) copies.add(new Item(item.action, item.enabled));
            return new Section(kind, name, icon, visible, copies);
        }
    }

    public final List<Section> sections;

    private ActionMenuConfig(List<Section> sections) {
        this.sections = sections;
    }

    public static ActionMenuConfig defaults() {
        List<Section> sections = new ArrayList<>();
        for (Kind kind : Kind.values()) sections.add(defaultSection(kind));
        return new ActionMenuConfig(sections);
    }

    private static Section defaultSection(Kind kind) {
        List<Item> items = new ArrayList<>();
        for (Action action : kind.actions) items.add(new Item(action, true));
        return new Section(kind, "", "", true, items);
    }

    public ActionMenuConfig copy() {
        List<Section> copies = new ArrayList<>();
        for (Section section : sections) copies.add(section.copy());
        return new ActionMenuConfig(copies);
    }

    /** A section the menu shows, with the actions it shows in order. */
    public static final class Shown {
        public final Section section;
        public final List<Action> actions;

        Shown(Section section, List<Action> actions) {
            this.section = section;
            this.actions = actions;
        }
    }

    /**
     * The visible sections with their enabled actions that {@code applies} accepts. An action shows once, in the
     * first section that shows it; a section left without actions is not shown.
     */
    public List<Shown> shown(Predicate<Action> applies) {
        List<Shown> shown = new ArrayList<>();
        Set<Action> placed = EnumSet.noneOf(Action.class);
        for (Section section : sections) {
            if (!section.visible) continue;
            List<Action> actions = new ArrayList<>();
            for (Item item : section.items) {
                if (item.enabled && !placed.contains(item.action) && applies.test(item.action)) {
                    placed.add(item.action);
                    actions.add(item.action);
                }
            }
            if (!actions.isEmpty()) shown.add(new Shown(section, actions));
        }
        return shown;
    }

    public static ActionMenuConfig parse(String json) {
        if (json == null || json.trim().isEmpty()) return defaults();
        try {
            JSONArray stored = new JSONObject(json).getJSONArray("sections");
            List<Section> sections = new ArrayList<>();
            Set<Kind> seen = EnumSet.noneOf(Kind.class);
            for (int i = 0; i < stored.length(); i++) {
                JSONObject object = stored.optJSONObject(i);
                Kind kind = object == null ? null : kind(object.optString("id"));
                if (kind == null || !seen.add(kind)) continue;
                sections.add(section(kind, object));
            }
            for (Kind kind : Kind.values()) {
                if (!seen.contains(kind)) sections.add(defaultSection(kind));
            }
            return new ActionMenuConfig(sections);
        } catch (JSONException | RuntimeException e) {
            return defaults();
        }
    }

    private static Section section(Kind kind, JSONObject object) {
        List<Item> items = new ArrayList<>();
        Set<Action> seen = EnumSet.noneOf(Action.class);
        JSONArray stored = object.optJSONArray("actions");
        for (int i = 0; stored != null && i < stored.length(); i++) {
            JSONObject item = stored.optJSONObject(i);
            Action action = item == null ? null : action(item.optString("id"));
            if (action == null || !kind.actions.contains(action) || !seen.add(action)) continue;
            items.add(new Item(action, item.optBoolean("on", true)));
        }
        for (Action action : kind.actions) {
            if (!seen.contains(action)) items.add(new Item(action, true));
        }
        String icon = object.optString("icon");
        return new Section(kind, cleanName(object.optString("name")), ICONS.contains(icon) ? icon : "",
                object.optBoolean("on", true), items);
    }

    public static String cleanName(String name) {
        String trimmed = name == null ? "" : name.trim().replaceAll("\\s+", " ");
        if (trimmed.length() <= MAX_NAME_LENGTH) return trimmed;
        int end = MAX_NAME_LENGTH;
        // Never keep half of a character outside the Basic Multilingual Plane, such as an emoji.
        if (Character.isHighSurrogate(trimmed.charAt(end - 1))) end--;
        return trimmed.substring(0, end).trim();
    }

    private static Kind kind(String id) {
        for (Kind kind : Kind.values()) if (kind.id.equals(id)) return kind;
        return null;
    }

    private static Action action(String id) {
        for (Action action : Action.values()) if (action.id.equals(id)) return action;
        return null;
    }

    public String toJson() {
        try {
            JSONArray sections = new JSONArray();
            for (Section section : this.sections) {
                JSONArray items = new JSONArray();
                for (Item item : section.items) {
                    items.put(new JSONObject().put("id", item.action.id).put("on", item.enabled));
                }
                sections.put(new JSONObject().put("id", section.kind.id).put("name", section.name)
                        .put("icon", section.icon).put("on", section.visible).put("actions", items));
            }
            return new JSONObject().put("v", VERSION).put("sections", sections).toString();
        } catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }
}
