/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.confirm

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private object FeedHeartTapFingerprint : Fingerprint(
    definingClass = "LX/00v0;", name = "ELE", returnType = "Z",
    parameters = listOf("LX/0IA4;", "LX/04n8;", "LX/0Gnm;", "Lkotlin/jvm/functions/Function0;"),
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
        val preAction = "$owner->A00(LX/04n8;)V"
        val split = method.implementation!!.instructions.indices.singleOrNull {
            (method.implementation!!.instructions[it] as? ReferenceInstruction)?.reference.toString() == preAction
        } ?: throw PatchException("Expected one feed heart pre-action")
        val handler = mutableClassDefBy(owner)
        if (handler.methods.any { it.name == "spookdFeedLikeTail" }) throw PatchException("Duplicate feed continuation")
        val parameters = method.parameterTypes.map { it.toString() } + "LX/0024;"
        handler.methods.add(ImmutableMethod(
            owner, "spookdFeedLikeTail", parameters.map { ImmutableMethodParameter(it, emptySet(), null) }, "V",
            AccessFlags.PUBLIC.value, null, null, MutableMethodImplementation(12),
        ).toMutable().apply {
            addInstructions(0, """
                invoke-direct {p0, p2}, $preAction
                move-object v0, p3
                iget-object v1, p2, LX/04n8;->A07:Lcom/instagram/feed/media/Media;
                move-object v2, p5
                invoke-interface {p1}, LX/0M0b;->getModuleName()Ljava/lang/String;
                move-result-object v3
                move-object v4, p4
                iget v5, p5, LX/0024;->A0E:I
                invoke-static {v1}, $ACTION_CONFIRM->requireCapturedPostStillValid(Ljava/lang/Object;)V
                invoke-interface/range {v0 .. v5}, LX/0Gnm;->FxF(Lcom/instagram/feed/media/Media;LX/0024;Ljava/lang/String;Lkotlin/jvm/functions/Function0;I)V
                return-void
            """.trimIndent())
        })
        val prepare = handler.methods.single { it.name == "A00" && it.parameterTypes == listOf("LX/04n8;") }
        val stateRead = prepare.implementation!!.instructions.indices.singleOrNull {
            (prepare.implementation!!.instructions[it] as? ReferenceInstruction)?.reference.toString() == "LX/04n8;->A08:LX/0024;"
        } ?: throw PatchException("Expected one feed pre-action state read")
        val state = (prepare.getInstruction(stateRead) as TwoRegisterInstruction).registerA
        prepare.addInstructions(stateRead + 1, """
            invoke-static {v$state}, $ACTION_CONFIRM->capturedFeedState(Ljava/lang/Object;)Ljava/lang/Object;
            move-result-object v$state
            check-cast v$state, LX/0024;
        """.trimIndent())
        // Replace the boundary instruction so native branches also enter the gate.
        method.replaceInstruction(split, "filled-new-array/range {p0 .. p4}, [Ljava/lang/Object;")
        method.addInstructions(split + 1, "invoke-direct {p0, p2}, $preAction")
        method.addInstructionsWithLabels(split + 1, """
            move-result-object v0
            invoke-static {v0}, $ACTION_CONFIRM->allowCapturedFeedLike([Ljava/lang/Object;)Z
            move-result v0
            if-nez v0, :feed_allowed
            return v0
        """.trimIndent(), ExternalLabel("feed_allowed", method.getInstruction(split + 1)))
        val action = Fingerprint(definingClass = "LX/04p1;", name = "FxF", returnType = "V",
            parameters = listOf("Lcom/instagram/feed/media/Media;", "LX/0024;", "Ljava/lang/String;",
                "Lkotlin/jvm/functions/Function0;", "I")).matchAll(1..1).single().method
        val dispatch = action.implementation!!.instructions.indices.singleOrNull {
            val reference = (action.implementation!!.instructions[it] as? ReferenceInstruction)?.reference as? MethodReference
            reference != null && reference.definingClass == "LX/0BYa;" && reference.name == "A02"
        } ?: throw PatchException("Expected one feed heart dispatch")
        val dispatchCall = action.getInstruction(dispatch) as? RegisterRangeInstruction
            ?: throw PatchException("Expected a range feed heart dispatch")
        if (dispatchCall.registerCount != 26) throw PatchException("Unexpected feed heart dispatch arguments")
        val media = dispatchCall.startRegister + 6
        action.addInstructions(dispatch, "invoke-static/range {v$media .. v$media}, $ACTION_CONFIRM->requireCapturedPostStillValid(Ljava/lang/Object;)V")
        val accessible = Fingerprint(definingClass = "LX/07t9;", name = "invoke",
            parameters = listOf("Ljava/lang/Object;")).matchAll(1..1).single().method
        val accessibleTap = accessible.implementation!!.instructions.indices.singleOrNull {
            (accessible.implementation!!.instructions[it] as? ReferenceInstruction)?.reference.toString() ==
                "LX/0Hfl;->ELE(LX/0IA4;LX/04n8;LX/0Gnm;Lkotlin/jvm/functions/Function0;)Z"
        } ?: throw PatchException("Expected one accessible feed heart")
        accessible.addInstructions(accessibleTap + 2, "invoke-static {}, $ACTION_CONFIRM->clearFeedAccessibility()V")
        accessible.addInstructions(accessibleTap, "invoke-static/range {p1 .. p1}, $ACTION_CONFIRM->stageFeedAccessibility(Ljava/lang/Object;)V")
        enableSettings("confirmFeedLike")
    }
}
