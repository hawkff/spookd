/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.disableVideoAutoplay

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PREF_CALL_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.smali.ExternalLabel

object DisableVideoAutoplayMethodFingerprint : Fingerprint(
    isStatic = true,
    parameters = listOf(USER_SESSION_CLASS),
    returnType = "Z",
    filters = listOf(string("ig_olympus_disable_video_autoplay"), string("ig_disable_video_autoplay")),
)

// Credits to MyInsta
@Suppress("unused")
val disableVideoAutoplayPatch =
    patch(
        name = "Disable video autoplay",
    ) {
        dependsOn(settingsPatch)
        compatibleWith(COMPATIBILITY_INSTAGRAM)

        execute {
            DisableVideoAutoplayMethodFingerprint.method.apply {
                addInstructionsWithLabels(
                    0,
                    """
                    $PREF_CALL_DESCRIPTOR->disableVideoAutoplay()Z
                    move-result v0
                    if-eqz v0, :spookd
                    return v0
                    """.trimIndent(),
                    ExternalLabel("spookd", getInstruction(0)),
                )
                enableSettings("disableVideoAutoplay")
            }
        }
    }
