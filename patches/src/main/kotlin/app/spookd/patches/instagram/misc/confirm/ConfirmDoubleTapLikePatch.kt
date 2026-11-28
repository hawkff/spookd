/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.confirm

import app.spookd.patches.instagram.misc.distractionFree.doubleTap.PostOnSingleTapConfirmedFingerprint
import app.spookd.patches.instagram.misc.distractionFree.doubleTap.ReelOnDoubleTapFingerprint
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.misc.story.uniqueMatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags

private const val DOUBLE_TAP_LISTENER = "Landroid/view/GestureDetector\$OnDoubleTapListener;"
private const val MOTION_EVENT = "Landroid/view/MotionEvent;"

/**
 * Asks ActionConfirm's [entry] first in an onDoubleTap(MotionEvent)Z; a held back tap counts as handled.
 * False when the method is not one, or has no local register to use.
 */
private fun MutableMethod.addDoubleTapGate(entry: String): Boolean {
    if (AccessFlags.STATIC.isSet(accessFlags) || returnType != "Z" ||
        parameterTypes.map(CharSequence::toString) != listOf(MOTION_EVENT) ||
        (implementation?.registerCount ?: 0) < 3
    ) {
        return false
    }
    addInstructionsWithLabels(
        0,
        """
        invoke-static/range {p0 .. p1}, $ACTION_CONFIRM->$entry($DOUBLE_TAP_LISTENER$MOTION_EVENT)Z
        move-result v0
        if-nez v0, :confirm_allowed
        const/4 v0, 0x1
        return v0
        """.trimIndent(),
        ExternalLabel("confirm_allowed", getInstruction(0)),
    )
    return true
}

@Suppress("unused")
val confirmDoubleTapLikePatch =
    patch(
        name = "Confirm double-tap likes",
        description = "Adds an option to ask before a double tap likes a post or Reel.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            // The same gestures Disable double tap like blocks, each only when it is the one match; a blocked one is not asked.
            val post = PostOnSingleTapConfirmedFingerprint.uniqueMatch()?.originalClassDef?.type?.let {
                Fingerprint(definingClass = it, name = "onDoubleTap", parameters = listOf(MOTION_EVENT), returnType = "Z")
                    .uniqueMatch()?.method
            }
            val reel = ReelOnDoubleTapFingerprint.uniqueMatch()?.method
            val added = listOf(post to "allowPostDoubleTap", reel to "allowReelDoubleTap")
                .count { (method, entry) -> method?.addDoubleTapGate(entry) == true }
            if (added > 0) enableSettings("confirmDoubleTapLike")
        }
    }
