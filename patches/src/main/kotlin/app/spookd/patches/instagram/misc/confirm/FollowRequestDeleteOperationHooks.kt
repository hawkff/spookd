/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */
package app.spookd.patches.instagram.misc.confirm

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

private const val OBJECT = "Ljava/lang/Object;"
private const val STRING = "Ljava/lang/String;"
private const val USER = "Lcom/instagram/user/model/User;"
private const val CAPTURE = "$FOLLOW_REQUEST_CONFIRM->captureDeleteContinuation($OBJECT)V"
private const val INHERIT = "$FOLLOW_REQUEST_CONFIRM->inheritDeleteContinuation($OBJECT$OBJECT)V"

internal fun installFollowRequestDeleteOperationHooks() {
    // The legacy review dialog outlives both its click and its delayed Runnable.
    val legacyClick = mutableClassDefBy("LX/0Ok8;").methods.single { it.name == "onClick" }
    val timer = legacyClick.deleteOperationSite("LX/0Sgh;-><init>(${USER}LX/0CtI;LX/0CSu;I)V")
    if ((legacyClick.getInstruction(timer) as FiveRegisterInstruction).registerC != 4) {
        throw PatchException("Unexpected legacy delete timer")
    }
    legacyClick.addInstructions(timer + 1, "invoke-static {v4}, $CAPTURE")
    val review = mutableClassDefBy("LX/0Sgh;").methods.single { it.name == "run" }
    val reviewCallbacks = review.implementation!!.instructions.withIndex().filter { (_, instruction) ->
        instruction.opcode == Opcode.IPUT_OBJECT && (instruction as ReferenceInstruction).reference.toString() in
            listOf("LX/0NYJ;->A00:Lkotlin/jvm/functions/Function0;", "LX/0NYJ;->A01:Lkotlin/jvm/functions/Function0;")
    }
    if (reviewCallbacks.size != 2) throw PatchException("Missing legacy delete review callbacks")
    for ((index, instruction) in reviewCallbacks.asReversed()) {
        val callback = (instruction as TwoRegisterInstruction).registerA
        review.addInstructions(index, "invoke-static {p0, v$callback}, $INHERIT")
    }
    val positive = mutableClassDefBy("LX/0lps;").methods.single { it.name == "invoke" }
    val confirm = positive.deleteOperationSite("LX/0CSu;->A00(${USER}LX/0CSu;I)V")
    val confirmArgs = (positive.getInstruction(confirm) as FiveRegisterInstruction)
    if (confirmArgs.registerC != 1 || confirmArgs.registerD != 2 || confirmArgs.registerE != 0 ||
        positive.implementation!!.registerCount != 12
    ) throw PatchException("Unexpected legacy delete positive")
    positive.replaceInstruction(confirm,
        "invoke-static {p0, v1, v2, v0}, $FOLLOW_REQUEST_CONFIRM->dispatchDeleteCallback($OBJECT$OBJECT${OBJECT}I)V")
    val launch = mutableClassDefBy("LX/0AvE;").methods.single { it.name == "A00" }
    val coroutine = launch.deleteOperationSite("LX/0AvE;-><init>($OBJECT${OBJECT}LX/0Yza;I)V")
    launch.addInstructions(coroutine + 1,
        "invoke-static {v1, p3}, $FOLLOW_REQUEST_CONFIRM->captureLegacyDeleteContinuation(${OBJECT}I)V")
    inheritDeleteCreate("LX/0AvE;")

    // Immediate deletes and undo-delayed deletes use different coroutine families.
    val immediate = mutableClassDefBy("LX/0UZs;").methods.single { it.name == "A03" }
    val immediateCoroutine = immediate.deleteOperationSite("LX/0aEo;-><init>($OBJECT${STRING}LX/0Yza;IZ)V")
    immediate.addInstructions(immediateCoroutine + 1, "invoke-static {v1}, $CAPTURE")
    inheritDeleteCreate("LX/0aEo;")
    val listClick = mutableClassDefBy("LX/0RT1;").methods.single { it.name == "Frl" }
    val undoTimer = listClick.deleteOperationSite("LX/0a6p;-><init>(LX/0RT1;LX/0GL1;${STRING}IZ)V")
    listClick.addInstructions(undoTimer + 1, """
        invoke-static {v7}, $CAPTURE
        invoke-static {v7}, $FOLLOW_REQUEST_CONFIRM->startCapturedDelete($OBJECT)V
    """.trimIndent())
    val delayed = mutableClassDefBy("LX/0a6p;").methods.single { it.name == "run" }
    val delayedCoroutine = delayed.deleteOperationSite("LX/0aEt;-><init>($OBJECT$OBJECT${STRING}LX/0Yza;IZ)V")
    delayed.addInstructions(delayedCoroutine + 1, "invoke-static {p0, v3}, $INHERIT")
    inheritDeleteCreate("LX/0aEt;")
    val dispatch = mutableClassDefBy("LX/0aEt;").methods.single { it.name == "invokeSuspend" }
    val send = dispatch.deleteOperationSite("LX/04WI;->A0D($STRING${STRING}LX/0Yza;)$OBJECT")
    val render = (0 until send).last { index ->
        (dispatch.implementation!!.instructions[index] as? ReferenceInstruction)?.reference.toString() ==
            "LX/04WI;->A0O(LX/0GL1;ZZ)V"
    }
    if (dispatch.implementation!!.registerCount != 10) throw PatchException("Unexpected delayed delete frame")
    dispatch.addInstructionsWithLabels(send, """
        iget-object p1, v2, LX/04WI;->A01:$USER_SESSION_CLASS
        iget-object v7, p0, LX/0aEt;->A01:$OBJECT
        invoke-static {p0, p1, v1, v7}, $FOLLOW_REQUEST_CONFIRM->allowDeleteService($OBJECT$OBJECT$STRING$OBJECT)Z
        move-result p1
        if-nez p1, :delete_send
        sget-object p1, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
        return-object p1
    """.trimIndent(), ExternalLabel("delete_send", dispatch.getInstruction(send)))
    dispatch.addInstructionsWithLabels(render, """
        iget-object p1, v3, LX/04WI;->A01:$USER_SESSION_CLASS
        iget-object v7, p0, LX/0aEt;->A03:$STRING
        invoke-static {p0, p1, v7}, $FOLLOW_REQUEST_CONFIRM->continueDelete($OBJECT$OBJECT$STRING)Z
        move-result p1
        if-nez p1, :delete_render
        sget-object p1, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
        return-object p1
    """.trimIndent(), ExternalLabel("delete_render", dispatch.getInstruction(render)))
}

private fun inheritDeleteCreate(type: String) {
    val create = mutableClassDefBy(type).methods.single { it.name == "create" }
    if (create.implementation!!.registerCount > 16) throw PatchException("Unexpected delete coroutine create frame: $type")
    val returns = create.implementation!!.instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_OBJECT }
    if (returns.isEmpty()) throw PatchException("Missing delete coroutine create result: $type")
    for ((index, instruction) in returns.asReversed()) {
        val child = (instruction as OneRegisterInstruction).registerA
        create.addInstructions(index, "invoke-static {p0, v$child}, $INHERIT")
    }
}

private fun MutableMethod.deleteOperationSite(reference: String): Int =
    implementation!!.instructions.withIndex().singleOrNull { (_, instruction) ->
        (instruction as? ReferenceInstruction)?.reference.toString() == reference
    }?.index ?: throw PatchException("Missing delete operation handoff $definingClass->$name: $reference")
