/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.distractionFree

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PREF_CALL_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import app.spookd.patches.instagram.utils.returnVoidIf
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string

private object StoryTrayRowsFingerprint : Fingerprint(
    name = "buildRowViewTypes",
    returnType = "V",
    filters = listOf(string("MainFeedStoryTrayBinderGroup.buildRowViewTypes")),
)

private object FloatingStoryTrayFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("Landroid/view/View;", "Landroid/view/View;", "Ljava/lang/String;", "I"),
    filters = listOf(string("floating_tray_overlay_container")),
)

@Suppress("unused")
val hideStoriesTrayPatch =
    patch(
        name = "Hide stories tray",
        description = "Hides stories tray from main feed.",
    ) {
        dependsOn(settingsPatch)
        compatibleWith(COMPATIBILITY_INSTAGRAM)

        execute {
            listOf(StoryTrayRowsFingerprint.method, FloatingStoryTrayFingerprint.method).forEach { method ->
                method.returnVoidIf("$PREF_CALL_DESCRIPTOR->hideStoriesTray()Z", "t0", "show_tray")
            }
            enableSettings("hideStoriesTray")
        }
    }
