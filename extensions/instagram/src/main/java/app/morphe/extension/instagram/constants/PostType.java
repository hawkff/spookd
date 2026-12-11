/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.constants;

public enum PostType {
    POST,
    REEL,
    STORY,
    CAROUSEL,
    // Only a gallery tab hint for media saved from a DM; Instagram's own post types never read this.
    DM,
}