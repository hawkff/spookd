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
import app.spookd.patches.instagram.utils.typeReference
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

// Reels side buttons: the visual search button is built only when its UI state is the visible one.
private object ReelsVisualSearchButtonFingerprint : Fingerprint(
    definingClass = "LX/0JxE;",
    parameters = listOf("LX/02l3;"),
    returnType = "LX/07x4;",
    strings = listOf("clips_ufi_more_button_component", "ufi_count"),
    filters = listOf(
        methodCall(smali = "LX/0TA7;->Dzy()LX/0Qdj;", opcode = Opcode.INVOKE_INTERFACE_RANGE),
        opcode(Opcode.MOVE_RESULT_OBJECT, location = MatchAfterImmediately()),
        opcode(Opcode.INSTANCE_OF, location = MatchAfterImmediately()),
        opcode(Opcode.IF_EQZ, location = MatchAfterImmediately()),
        methodCall(smali = "LX/0hG8;-><init>(LX/0Dv0;LX/0Jz5;J)V"),
    ),
)

@Suppress("unused")
val hideReelsVisualSearchPatch =
    patch(
        name = "Hide Reels visual search button",
        description = "Adds an option to hide the visual search button on Reels.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            ReelsVisualSearchButtonFingerprint.matchAll(1..1).single().let {
                val state = it.instructionMatches[1].getInstruction<OneRegisterInstruction>().registerA
                val check = it.instructionMatches[2]
                val test = check.getInstruction<TwoRegisterInstruction>()
                val scratch = test.registerA
                val branch = it.instructionMatches[3].getInstruction<OneRegisterInstruction>()
                if (state != test.registerB || state == scratch || branch.registerA != scratch ||
                    check.typeReference != it.instructionMatches.last().methodReference.parameterTypes[1].toString()
                ) throw PatchException("Unexpected Reels visual search state")
                it.method.apply {
                    // Without a state the button is skipped, as Instagram does when it is unavailable.
                    addInstructions(
                        check.index,
                        """
                        $PREF_CALL_DESCRIPTOR->hideReelsVisualSearch()Z
                        move-result v$scratch
                        if-eqz v$scratch, :spookd
                        const/16 v$state, 0x0
                        """.trimIndent(),
                        ExternalLabel("spookd", getInstruction(check.index)),
                    )
                }
            }

            enableSettings("hideReelsVisualSearch")
        }
    }
