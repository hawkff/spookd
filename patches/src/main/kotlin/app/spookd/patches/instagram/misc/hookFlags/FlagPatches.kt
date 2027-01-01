/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.hookFlags

import app.spookd.patches.instagram.misc.distractionFree.hideFriendAppsMap
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.addFlags
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.patch.PatchDefinition
import app.morphe.patcher.patch.patch

/** The body of a patch that only sets Instagram's own feature flags, in HookFlags of the extension. */
private fun PatchDefinition.setFlags(addCalls: () -> Unit) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch, hookFlagsPatch)
    execute { addCalls() }
}

@Suppress("unused")
val limitTrackingPatch =
    patch(
        name = "Limit tracking",
        description = "Limits ad ID lookups and logging of installed apps, SIM carrier, in-app links and Story metadata. " +
            "Instagram can still record activity on its servers.",
        default = true,
    ) {
        setFlags { enableSettings("limitTracking") }
    }

@Suppress("unused")
val hideChatBlendButtonPatch =
    patch(
        name = "Hide Blend button in chats",
        description = "Adds an option to turn off Blend and its button in chat headers.",
    ) {
        setFlags {
            addFlags("hideChatBlendButtonFlags")
            enableSettings("hideChatBlendButton")
        }
    }

@Suppress("unused")
val hideFriendsMapPatch =
    patch(
        name = "Hide Friends Map",
        description = "Adds an option to turn off the Friends Map and its entry in the inbox notes tray.",
    ) {
        setFlags {
            hideFriendAppsMap()
            addFlags("hideFriendsMapFlags")
            enableSettings("hideFriendsMap")
        }
    }

@Suppress("unused")
val hideProfileNotesBubblePatch =
    patch(
        name = "Hide profile notes bubble",
        description = "Adds an option to hide the note bubble on profile pictures.",
    ) {
        setFlags {
            addFlags("hideProfileNotesBubbleFlags")
            enableSettings("hideProfileNotesBubble")
        }
    }

@Suppress("unused")
val hideThreadsButtonPatch =
    patch(
        name = "Hide Threads button",
        description = "Adds an option to hide the Threads button in the profile header.",
    ) {
        setFlags {
            addFlags("hideThreadsButtonFlags")
            enableSettings("hideThreadsButton")
        }
    }

@Suppress("unused")
val squareExploreGridPatch =
    patch(
        name = "Classic Explore grid",
        description = "Adds an option to use Instagram's older, mostly square Explore layout instead of the tall 3:4 grid.",
    ) {
        setFlags {
            addFlags("squareExploreGridFlags")
            enableSettings("squareExploreGrid")
        }
    }

@Suppress("unused")
val feedLongPressPreviewPatch =
    patch(
        name = "Long press to preview feed photos",
        description = "Adds an option to turn on Instagram's own long-press preview for feed photos and carousel photos.",
    ) {
        setFlags {
            addFlags("feedLongPressPreviewFlags")
            enableSettings("feedLongPressPreview")
        }
    }

@Suppress("unused")
val hideMetaAiPatch =
    patch(
        name = "Hide Meta AI",
        description = "Hides Meta AI prompts in search, the Meta AI entry in messages and the Reels menu, and AI suggestions.",
        default = true,
    ) {
        setFlags {
            addFlags("hideMetaAiFlags")
            enableSettings("hideMetaAi")
        }
    }

@Suppress("unused")
val playbackSpeedPatch =
    patch(
        name = "Playback speed",
        description = "Turns on Instagram's own speed controls: hold the edge of a feed video for 2x, and a Speed row in the Reels menus.",
        default = true,
    ) {
        setFlags {
            addFlags("playbackSpeedFlags")
            enableSettings("playbackSpeedControls")
        }
    }

@Suppress("unused")
val holdToPauseReelsPatch =
    patch(
        name = "Hold to pause Reels",
        description = "Adds an option to pause a Reel while you hold it instead of opening the long-press menu.",
    ) {
        setFlags {
            addFlags("reelsHoldToPauseFlags")
            enableSettings("reelsHoldToPause")
        }
    }

@Suppress("unused")
val keepHomeFeedOnPostLinksPatch =
    patch(
        name = "Keep Home feed on post links",
        description = "Opening a post or Reel link inside the app, such as from the gallery or deleted messages, no longer refreshes the Home feed back to the top.",
    ) {
        setFlags {
            addFlags("keepHomeFeedOnPostLinksFlags")
        }
    }

@Suppress("unused")
val restoreAccountSearchPatch =
    patch(
        name = "Restore account search",
        description = "Adds an option to show accounts you follow or searched before above search suggestions while you type.",
    ) {
        setFlags {
            addFlags("restoreAccountSearchFlags")
            enableSettings("restoreAccountSearch")
        }
    }

@Suppress("unused")
val hideStoryMidcardsPatch =
    patch(
        name = "Hide story promo cards",
        description = "Adds an option to turn off the Add Yours, music, trending and suggested account cards between stories.",
    ) {
        setFlags {
            addFlags("hideStoryMidcardsFlags")
            enableSettings("hideStoryMidcards")
        }
    }
