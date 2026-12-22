/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.distractionFree

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.addMethod
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

private const val CLIPS_VIEWER_ACTION_BAR = "Linstagram/features/clips/viewer/actionbar/ClipsViewerActionBar;"
private const val HEADER_MODEL = "LX/0BB5;"

// Binds the Reels header to its viewer's model, which names the surface the viewer was opened from.
private object ReelsHeaderBindFingerprint : Fingerprint(
    definingClass = CLIPS_VIEWER_ACTION_BAR,
    returnType = "V",
    parameters = listOf("L", "Lcom/instagram/common/session/UserSession;", HEADER_MODEL),
    filters = listOf(
        fieldAccess(opcode = Opcode.IGET_OBJECT, definingClass = "this", type = HEADER_MODEL),
        fieldAccess(opcode = Opcode.IGET_OBJECT, definingClass = HEADER_MODEL, type = "Lcom/instagram/clips/intf/ClipsViewerSource;"),
    ),
)

@Suppress("unused")
val hideReelsTabHeaderPatch =
    patch(
        name = "Hide Reels tab header",
        description = "Adds an option to hide the header at the top of the Reels tab.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            ReelsHeaderBindFingerprint.matchAll(1..1).single().let {
                val header = it.instructionMatches[0].getInstruction<TwoRegisterInstruction>().registerB
                val sourceRead = it.instructionMatches[1]
                val source = sourceRead.getInstruction<TwoRegisterInstruction>().registerA
                if (header > 15 || source > 15) throw PatchException("Unexpected Reels header registers")
                it.method.addInstruction(
                    sourceRead.index + 1,
                    "invoke-static {v$header, v$source}, " +
                        "$DISTRACTION_FREE_HIDES->bindReelsHeader(Landroid/view/View;Ljava/lang/Object;)V",
                )
            }

            // Instagram shows and hides the header from several places, so the header itself keeps a hidden one hidden.
            if (classDefBy(CLIPS_VIEWER_ACTION_BAR).methods.any { it.name == "setVisibility" }) {
                throw PatchException("Reels header already overrides setVisibility")
            }
            addMethod(
                CLIPS_VIEWER_ACTION_BAR, "setVisibility", listOf("I"), "V", registers = 2,
                flags = AccessFlags.PUBLIC.value,
                instructions = """
                    invoke-static {p0, p1}, $DISTRACTION_FREE_HIDES->reelsHeaderVisibility(Landroid/view/View;I)I
                    move-result p1
                    invoke-super {p0, p1}, Landroid/widget/RelativeLayout;->setVisibility(I)V
                    return-void
                """,
            )

            enableSettings("hideReelsTabHeader")
        }
    }
