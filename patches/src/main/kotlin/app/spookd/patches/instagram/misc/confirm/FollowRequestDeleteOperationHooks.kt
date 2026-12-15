/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */
package app.spookd.patches.instagram.misc.confirm

import app.spookd.patches.instagram.entity.decoder.USER_MODEL_CLASS_NAME as USER
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.registersUsed
import app.morphe.patcher.util.smali.ExternalLabel
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

private const val OBJECT = "Ljava/lang/Object;"
private const val STRING = "Ljava/lang/String;"
private const val CAPTURE = "$FOLLOW_REQUEST_CONFIRM->captureDeleteContinuation($OBJECT)V"
private const val INHERIT = "$FOLLOW_REQUEST_CONFIRM->inheritDeleteContinuation($OBJECT$OBJECT)V"

internal fun installFollowRequestDeleteOperationHooks() {
    // The legacy review dialog outlives both its click and its delayed Runnable.
    val legacyClick = mutableClassDefBy("LX/0byx;").methods.single { it.name == "onClick" }
    val timer = legacyClick.deleteOperationSite("LX/0qwV;-><init>(${USER}LX/0SO2;LX/0SIq;I)V")
    if ((legacyClick.getInstruction(timer) as FiveRegisterInstruction).registerC != 4) {
        throw PatchException("Unexpected legacy delete timer")
    }
    legacyClick.addInstructions(timer + 1, "invoke-static {v4}, $CAPTURE")
    val review = mutableClassDefBy("LX/0qwV;").methods.single { it.name == "run" }
    val reviewCallbacks = review.implementation!!.instructions.withIndex().filter { (_, instruction) ->
        instruction.opcode == Opcode.IPUT_OBJECT && (instruction as ReferenceInstruction).reference.toString() in
            listOf("LX/0SgD;->A00:Lkotlin/jvm/functions/Function0;", "LX/0SgD;->A01:Lkotlin/jvm/functions/Function0;")
    }
    if (reviewCallbacks.size != 2) throw PatchException("Missing legacy delete review callbacks")
    for ((index, instruction) in reviewCallbacks.asReversed()) {
        val callback = (instruction as TwoRegisterInstruction).registerA
        review.addInstructions(index, "invoke-static {p0, v$callback}, $INHERIT")
    }
    val positive = mutableClassDefBy("LX/0rov;").methods.single { it.name == "invoke" }
    val confirm = positive.deleteOperationSite("LX/0SIq;->A00(${USER}LX/0SIq;I)V")
    val confirmArgs = (positive.getInstruction(confirm) as FiveRegisterInstruction)
    if (confirmArgs.registerC != 1 || confirmArgs.registerD != 2 || confirmArgs.registerE != 0 ||
        positive.implementation!!.registerCount != 11
    ) throw PatchException("Unexpected legacy delete positive")
    positive.replaceInstruction(confirm,
        "invoke-static {p0, v1, v2, v0}, $FOLLOW_REQUEST_CONFIRM->dispatchDeleteCallback($OBJECT$OBJECT${OBJECT}I)V")
    val launch = mutableClassDefBy("LX/0J58;").methods.single { it.name == "A00" }
    val coroutine = launch.deleteOperationSite("LX/0J58;-><init>($OBJECT${OBJECT}LX/0LhE;I)V")
    launch.addInstructions(coroutine + 1,
        "invoke-static {v1, p3}, $FOLLOW_REQUEST_CONFIRM->captureLegacyDeleteContinuation(${OBJECT}I)V")
    inheritDeleteCreate("LX/0J58;")

    // Immediate deletes and undo-delayed deletes use different coroutine families.
    val immediate = mutableClassDefBy("LX/0aVw;").methods.single { it.name == "A03" }
    val immediateCoroutine = immediate.deleteOperationSite("LX/0ium;-><init>($OBJECT${STRING}LX/0LhE;IZ)V")
    immediate.addInstructions(immediateCoroutine + 1, "invoke-static {v1}, $CAPTURE")
    inheritDeleteCreate("LX/0ium;")
    val listClick = mutableClassDefBy("LX/0Yk3;").methods.single { it.name == "Fgk" }
    val undoTimer = listClick.deleteOperationSite("LX/0iA9;-><init>(LX/0Yk3;LX/0RgZ;${STRING}IZ)V")
    listClick.addInstructions(undoTimer + 1, """
        invoke-static {v8}, $CAPTURE
        invoke-static {v8}, $FOLLOW_REQUEST_CONFIRM->startCapturedDelete($OBJECT)V
    """.trimIndent())
    val delayed = mutableClassDefBy("LX/0iA9;").methods.single { it.name == "run" }
    val delayedCoroutine = delayed.deleteOperationSite("LX/0jAE;-><init>($OBJECT$OBJECT${STRING}LX/0LhE;IZ)V")
    delayed.addInstructions(delayedCoroutine + 1, "invoke-static {p0, v2}, $INHERIT")
    inheritDeleteCreate("LX/0jAE;")
    val dispatch = mutableClassDefBy("LX/0jAE;").methods.single { it.name == "invokeSuspend" }
    val send = dispatch.deleteOperationSite("LX/05MC;->A0E($STRING${STRING}LX/0LhE;)$OBJECT")
    // The failure path also calls A0P, but restores the row instead of deleting it.
    val body = dispatch.implementation!!.instructions
    val render = (0 until send).singleOrNull { index ->
        (body[index] as? ReferenceInstruction)?.reference.toString() == "LX/05MC;->A0P(LX/0RgZ;ZZ)V" &&
            body[index].registersUsed == listOf(5, 3, 2, 1)
    } ?: throw PatchException("Expected one delayed delete update")
    if (dispatch.implementation!!.registerCount != 19 || body[send].registersUsed != listOf(3, 2, 1, 0)) {
        throw PatchException("Unexpected delayed delete frame")
    }
    dispatch.addInstructions(send, """
        iget-object v8, v3, LX/05MC;->A02:$USER_SESSION_CLASS
        iget-object v9, v0, LX/0jAE;->A01:$OBJECT
        invoke-static {v0, v8, v2, v9}, $FOLLOW_REQUEST_CONFIRM->allowDeleteService($OBJECT$OBJECT$STRING$OBJECT)Z
        move-result v8
        if-nez v8, :delete_send
        sget-object v8, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
        return-object v8
    """.trimIndent(), ExternalLabel("delete_send", dispatch.getInstruction(send)))
    dispatch.addInstructions(render, """
        iget-object v8, v5, LX/05MC;->A02:$USER_SESSION_CLASS
        iget-object v9, v0, LX/0jAE;->A03:$STRING
        invoke-static {v0, v8, v9}, $FOLLOW_REQUEST_CONFIRM->continueDelete($OBJECT$OBJECT$STRING)Z
        move-result v8
        if-nez v8, :delete_render
        sget-object v8, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
        return-object v8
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
