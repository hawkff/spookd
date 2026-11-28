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
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.findFreeRegister
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction

// Instagram's shared toast helper: context, log tag, string resource and duration.
private val TOAST_HELPER_PARAMETERS = listOf("Landroid/content/Context;", "Ljava/lang/String;", "I", "I")

// Reels' sound button on audio that is unavailable shows this tagged toast.
private object AudioUnavailableToastFingerprint : Fingerprint(
    filters = listOf(
        string("audio_unavailable_for_audio_control_button"),
        // The message's string resource.
        opcode(Opcode.CONST, location = MatchAfterImmediately()),
        methodCall(
            opcode = Opcode.INVOKE_STATIC,
            returnType = "Landroid/widget/Toast;",
            parameters = TOAST_HELPER_PARAMETERS,
            location = MatchAfterImmediately(),
        ),
    ),
)

@Suppress("unused")
val hideAudioUnavailableToastPatch =
    patch(
        name = "Hide audio unavailable toast",
        description = "Adds an option to hide the message that a reel's audio is unavailable.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            val call = AudioUnavailableToastFingerprint.matchAll(1..1).single()
            val message = call.instructionMatches[1].getInstruction<NarrowLiteralInstruction>().narrowLiteral
            val helper = call.instructionMatches.last().methodReference

            // Every caller of this message goes through the helper, so only that one resource is skipped there.
            Fingerprint(
                definingClass = helper.definingClass,
                name = helper.name,
                returnType = helper.returnType,
                parameters = TOAST_HELPER_PARAMETERS,
            ).method.apply {
                val free = findFreeRegister(0)
                addInstructionsWithLabels(
                    0,
                    """
                    const v$free, $message
                    if-ne p2, v$free, :spookd_toast
                    $PREF_CALL_DESCRIPTOR->hideAudioUnavailableToast()Z
                    move-result v$free
                    if-eqz v$free, :spookd_toast
                    const/4 v$free, 0x0
                    return-object v$free
                    """.trimIndent(),
                    ExternalLabel("spookd_toast", getInstruction(0)),
                )
            }

            enableSettings("hideAudioUnavailableToast")
        }
    }
