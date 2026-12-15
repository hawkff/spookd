/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.confirm

import app.spookd.patches.instagram.entity.decoder.MEDIA_CLASS_NAME
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.removeInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod

private object FeedHeartTapFingerprint : Fingerprint(
    definingClass = "LX/04fH;", name = "E6M", returnType = "Z",
    parameters = listOf("LX/0Nxw;", "LX/04Sx;", "LX/0Nqn;", "Lkotlin/jvm/functions/Function0;"),
)

@Suppress("unused")
val confirmFeedLikePatch = patch(
    name = "Confirm feed likes",
    description = "Adds an option to ask before liking a post with its heart in the feed and post viewers.",
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch)

    execute {
        val method = FeedHeartTapFingerprint.matchAll(1..1).single().method
        val owner = method.definingClass
        val code = method.implementation!!.instructions
        val split = code.indices.singleOrNull {
            (code[it] as? ReferenceInstruction)?.reference.toString() == "LX/06li;->A01:LX/06li;"
        } ?: throw PatchException("Expected one feed heart pre-action")
        val intercept = (0 until split).singleOrNull { code[it].opcode == Opcode.IF_EQZ }
            ?: throw PatchException("Expected one feed heart interceptor")
        if (code[split].opcode != Opcode.SGET_OBJECT || code[split - 1].opcode != Opcode.RETURN ||
            code[intercept - 1].opcode != Opcode.MOVE_OBJECT_FROM16 || method.implementation!!.registerCount != 28) {
            throw PatchException("Unexpected feed heart pre-action layout")
        }
        val handler = mutableClassDefBy(owner)
        if (handler.methods.any { it.name == "spookdFeedLikeTail" }) throw PatchException("Duplicate feed continuation")
        // Keep the native interaction, conditional pre-actions and dispatch, but don't intercept a second time.
        val tail = ImmutableMethod(owner, "spookdFeedLikeTail", method.parameters, method.returnType,
            method.accessFlags, null, null, method.implementation).toMutable()
        tail.removeInstructions(intercept, split - intercept)
        val prepare = handler.methods.single { it.name == "A01" && it.parameterTypes == listOf("LX/04Sx;") }
        for (part in listOf(tail, prepare)) {
            val body = part.implementation!!.instructions
            val reads = body.indices.filter {
                (body[it] as? ReferenceInstruction)?.reference.toString() == "LX/04Sx;->A08:LX/01u1;"
            }
            if (reads.size != (if (part == tail) 2 else 1)) throw PatchException("Unexpected feed state reads")
            for (read in reads.asReversed()) {
                val state = (body[read] as TwoRegisterInstruction).registerA
                part.addInstructions(read + 1, """
                    invoke-static {v$state}, $ACTION_CONFIRM->capturedFeedState(Ljava/lang/Object;)Ljava/lang/Object;
                    move-result-object v$state
                    check-cast v$state, LX/01u1;
                """.trimIndent())
            }
        }
        val tailCode = tail.implementation!!.instructions
        val handoff = tailCode.indices.singleOrNull {
            (tailCode[it] as? ReferenceInstruction)?.reference.toString() ==
                "LX/0Nqn;->FmH(${MEDIA_CLASS_NAME}LX/01u1;Ljava/lang/String;Lkotlin/jvm/functions/Function0;I)V"
        } ?: throw PatchException("Expected one feed heart handoff")
        val handoffMedia = (tailCode[handoff] as RegisterRangeInstruction).startRegister + 1
        tail.addInstructions(handoff, "invoke-static/range {v$handoffMedia .. v$handoffMedia}, $ACTION_CONFIRM->requireCapturedPostStillValid(Ljava/lang/Object;)V")
        handler.methods.add(tail)
        // Replace the boundary instruction so native branches also enter the gate.
        val marker = (code[split] as OneRegisterInstruction).registerA
        method.replaceInstruction(split, "filled-new-array/range {p0 .. p4}, [Ljava/lang/Object;")
        method.addInstructions(split + 1, "sget-object v$marker, LX/06li;->A01:LX/06li;")
        method.addInstructions(split + 1, """
            move-result-object v0
            invoke-static {v0}, $ACTION_CONFIRM->allowCapturedFeedLike([Ljava/lang/Object;)Z
            move-result v0
            if-nez v0, :feed_allowed
            return v0
        """.trimIndent(), ExternalLabel("feed_allowed", method.getInstruction(split + 1)))
        val action = Fingerprint(definingClass = "LX/04m5;", name = "FmH", returnType = "V",
            parameters = listOf(MEDIA_CLASS_NAME, "LX/01u1;", "Ljava/lang/String;",
                "Lkotlin/jvm/functions/Function0;", "I")).matchAll(1..1).single().method
        val dispatch = action.implementation!!.instructions.indices.singleOrNull {
            val reference = (action.implementation!!.instructions[it] as? ReferenceInstruction)?.reference as? MethodReference
            reference != null && reference.definingClass == "LX/0enX;" && reference.name == "A03"
        } ?: throw PatchException("Expected one feed heart dispatch")
        val dispatchCall = action.getInstruction(dispatch) as? RegisterRangeInstruction
            ?: throw PatchException("Expected a range feed heart dispatch")
        if (dispatchCall.registerCount != 26) throw PatchException("Unexpected feed heart dispatch arguments")
        val media = dispatchCall.startRegister + 6
        action.addInstructions(dispatch, "invoke-static/range {v$media .. v$media}, $ACTION_CONFIRM->requireCapturedPostStillValid(Ljava/lang/Object;)V")
        val accessible = Fingerprint(definingClass = "LX/08yZ;", name = "A00",
            parameters = listOf("I", "Ljava/lang/Object;", "Ljava/lang/Object;")).matchAll(1..1).single().method
        val accessibleTap = accessible.implementation!!.instructions.indices.singleOrNull {
            (accessible.implementation!!.instructions[it] as? ReferenceInstruction)?.reference.toString() ==
                "LX/0Nvw;->E6M(LX/0Nxw;LX/04Sx;LX/0Nqn;Lkotlin/jvm/functions/Function0;)Z"
        } ?: throw PatchException("Expected one accessible feed heart")
        accessible.addInstructions(accessibleTap + 2, "invoke-static {}, $ACTION_CONFIRM->clearFeedAccessibility()V")
        accessible.addInstructions(accessibleTap, "invoke-static/range {p2 .. p2}, $ACTION_CONFIRM->stageFeedAccessibility(Ljava/lang/Object;)V")
        enableSettings("confirmFeedLike")
    }
}
