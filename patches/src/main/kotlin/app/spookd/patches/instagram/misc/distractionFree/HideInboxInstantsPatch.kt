/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.distractionFree

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.registersUsed
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

// Shows or hides the inbox Instants stack; inflates and binds it the first time it is shown.
private object InboxInstantsVisibilityFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf("Landroid/view/View;", "Z"),
    // Only this method marks the stack "recreated".
    filters = listOf(string("recreated")),
)

@Suppress("unused")
val hideInboxInstantsPatch =
    patch(
        name = "Hide Instants in inbox",
        description = "Adds an option to hide the Instants stack and tile in the inbox.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            // p2 is whether to show the stack; false is what Instagram passes when there is nothing to show.
            InboxInstantsVisibilityFingerprint.method.addInstructions(
                0,
                """
                invoke-static/range {p2 .. p2}, $DISTRACTION_FREE_HIDES->showInboxInstants(Z)Z
                move-result p2
                """.trimIndent(),
            )

            // Use the native gate so the Instants tile and its move-to-front logic are skipped together.
            val tray = FriendAppsRegistrationsFingerprint.method
            val code = tray.instructions
            val gate = code.indices.single {
                code[it].getReference<MethodReference>()?.toString() == "Ljava/lang/Boolean;->booleanValue()Z"
            } + 1
            require(code[gate].opcode == Opcode.MOVE_RESULT && code[gate + 1].opcode == Opcode.IF_EQZ)
            val show = code[gate].registersUsed.single()
            val skip = code[gate + 1] as BuilderOffsetInstruction
            require(skip.registersUsed.single() == show && (gate + 2 until skip.target.location.index).any {
                code[it].getReference<MethodReference>()?.definingClass == "LX/0D3a;"
            }) { "Expected the Instants registration inside its visibility branch" }
            tray.addInstructions(
                gate + 1,
                """
                invoke-static/range {v$show .. v$show}, $DISTRACTION_FREE_HIDES->showInboxInstants(Z)Z
                move-result v$show
                """.trimIndent(),
            )
            enableSettings("hideInboxInstants")
        }
    }
