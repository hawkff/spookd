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
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import app.spookd.patches.instagram.misc.download.reserveFreeRegisters
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod

private const val BUTTON = "LX/06Xg;"
private const val CLICK = "LX/06Yd;"
private const val MODEL = "LX/06Ya;"
private const val STATUS = "LX/05lR;"
private const val PRIVACY = "LX/02df;"
private const val RELATIONSHIP = "LX/0Kdc;"
private const val STRING = "Ljava/lang/String;"
private const val OBJECT = "Ljava/lang/Object;"
private const val UNFOLLOW_CLICK = "$PATCHES_DESCRIPTOR/confirm/UnfollowClick;"
private const val STOCK_ACTION = "$BUTTON->A03(LX/03E8;$USER_SESSION_CLASS$BUTTON$MODEL)V"
private const val NATIVE_RELATIONSHIP = "$BUTTON->A00($STATUS$USER_SESSION_CLASS$MODEL)$RELATIONSHIP"
private const val SELECTOR = "LX/05MC;"
private const val FOLLOW_ACTION = "LX/0I37;"

internal fun installUnfollowClickHooks() {
    installCapturedAccountActionHooks()
    val helper = mutableClassDefBy(UNFOLLOW_CLICK)
    fun bridge(name: String, locals: Int, code: String) =
        helper.methods.single { it.name == name }.installAccountBridge(locals, code)
    bridge("target", 2, """
        check-cast p0, $MODEL
        iget-object v0, p0, LX/07v9;->A01:LX/0Tad;
        const/16 v1, 0xd1b
        invoke-interface {v0, v1}, LX/0Tad;->DBn(I)$STRING
        move-result-object v0
        return-object v0
    """)
    bridge("relationship", 2, """
        check-cast p0, $USER_SESSION_CLASS
        check-cast p1, $MODEL
        const/4 v0, 0x0
        invoke-static {v0, p0, p1}, $NATIVE_RELATIONSHIP
        move-result-object v0
        iget-object v1, v0, $RELATIONSHIP->A01:$PRIVACY
        iget-object v0, v0, $RELATIONSHIP->A00:$STATUS
        filled-new-array {v0, v1}, [Ljava/lang/Object;
        move-result-object v0
        return-object v0
    """)
    bridge("controllerTarget", 1, """
        check-cast p0, $BUTTON
        iget-object v0, p0, $BUTTON->A0J:$STRING
        return-object v0
    """)
    bridge("controllerCallback", 1, """
        check-cast p0, $BUTTON
        iget-object v0, p0, $BUTTON->A0R:Lkotlin/jvm/functions/Function0;
        return-object v0
    """)
    val checkedAction = installUnfollowNativeHandoff()
    bridge("dispatch", 4, """
        const/4 v0, 0x0
        aget-object v0, p0, v0
        check-cast v0, LX/03E8;
        const/4 v1, 0x1
        aget-object v1, p0, v1
        check-cast v1, $USER_SESSION_CLASS
        const/4 v2, 0x2
        aget-object v2, p0, v2
        check-cast v2, $BUTTON
        const/4 v3, 0x3
        aget-object v3, p0, v3
        check-cast v3, $MODEL
        invoke-static {v0, v1, v2, v3}, $checkedAction
        return-void
    """)
    val delegates = listOf("LX/0Npy;->FyF()V", "LX/0NqA;->FyN()V", "LX/0Npz;->FyM()V")
    bridge("dispatchTail", 1, """
        if-eqz p0, :done
        const/4 v0, 0x1
        if-eq p1, v0, :first
        const/4 v0, 0x2
        if-eq p1, v0, :second
        const/4 v0, 0x3
        if-ne p1, v0, :done
        check-cast p0, LX/0Npz;
        invoke-interface {p0}, ${delegates[2]}
        return-void
        :second
        check-cast p0, LX/0NqA;
        invoke-interface {p0}, ${delegates[1]}
        return-void
        :first
        check-cast p0, LX/0Npy;
        invoke-interface {p0}, ${delegates[0]}
        :done
        return-void
    """)

    val click = mutableClassDefBy(CLICK).methods.single { it.name == "onClick" }
    val body = click.implementation!!.instructions.toList()
    val nativeTargets = body.filterIsInstance<BuilderOffsetInstruction>().map { branch ->
        branch to body[branch.target.location.index]
    }
    val sites = body.indices.filter { body[it].hasReference(Opcode.INVOKE_STATIC, STOCK_ACTION) }
    val inputs = listOf(listOf(8, 13, 0, 4), listOf(8, 13, 0, 4), listOf(6, 7, 0, 4), listOf(2, 4, 0, 3))
    val tails = listOf("A0A:LX/0Npy;", "A0D:LX/0NqA;", "A0C:LX/0Npz;")
    if (click.implementation!!.registerCount != 26 || sites.size != 4 || sites.map { body[it].registers() } != inputs ||
        delegates.withIndex().any { (route, call) ->
            !body[sites[route] + 1].hasReference(Opcode.IGET_OBJECT, "$BUTTON->${tails[route]}") ||
                !body[sites[route] + 3].hasReference(Opcode.INVOKE_INTERFACE, call)
        }
    ) throw PatchException("Unexpected 458 unfollow click tails")
    for ((route, site) in sites.withIndex().reversed()) {
        val args = inputs[route].joinToString { "v$it" }
        // v12 carries null/String through the shared telemetry join, including paths that skip A03.
        val reserved = inputs[route] + listOf(0, 1, 2, 3, 10, 12) + (16 until 26).toList()
        val (array, tail, kind) = click.reserveFreeRegisters(site, 3, 15, reserved)
        if (click.implementation!!.registerCount != 26) throw PatchException("Unfollow gate changed the native frame")
        val readTail = if (route < 3) "iget-object v$tail, v0, $BUTTON->${tails[route]}" else "const/4 v$tail, 0x0"
        click.addInstructions(site, """
            filled-new-array {$args}, [Ljava/lang/Object;
            move-result-object v$array
            $readTail
            const/4 v$kind, ${route + 1}
            invoke-static {v$array, v$tail, v$kind}, $UNFOLLOW_CLICK->hold([Ljava/lang/Object;${OBJECT}I)Z
            move-result v$tail
            if-eqz v$tail, :stock
            return-void
        """.trimIndent(), ExternalLabel("stock", click.getInstruction(site)))
    }
    if (nativeTargets.any { (branch, target) -> click.getInstruction(branch.target.location.index) !== target }) {
        throw PatchException("Unfollow gate moved a native branch target")
    }
}

// Only the approved branch uses these copies; unrelated native reentry keeps its original call graph.
private fun installUnfollowNativeHandoff(): String {
    val controller = mutableClassDefBy(BUTTON)
    val action = mutableClassDefBy(FOLLOW_ACTION)
    val selector = mutableClassDefBy(SELECTOR)
    val a03 = controller.methods.unfollowNativeMethod("A03", "V", 32, true)
    val a09 = controller.methods.unfollowNativeMethod("A09", "V", 42, false)
    val buttonAction = controller.methods.unfollowNativeMethod("A01", "V", 57, true)
    val actionEntry = action.methods.unfollowNativeMethod("A01", STATUS, 35, true)
    val resolveUser = action.methods.unfollowNativeMethod("A00", STATUS, 64, true)
    val chooseOperation = selector.methods.unfollowNativeMethod("A0B", STATUS, 81, false)
    val a03Check = a03.unfollowCopy("spookdUnfollowAfterCallback").also(controller.methods::add)
    val a09Check = a09.unfollowCopy("spookdUnfollowBeforeUpdate").also(controller.methods::add)
    val buttonCheck = buttonAction.unfollowCopy("spookdUnfollowButtonAction").also(controller.methods::add)
    val entryCheck = actionEntry.unfollowCopy("spookdUnfollowActionEntry").also(action.methods::add)
    val userCheck = resolveUser.unfollowCopy("spookdUnfollowResolveUser").also(action.methods::add)
    val operationCheck = chooseOperation.unfollowCopy("spookdUnfollowChooseOperation").also(selector.methods::add)

    val callbackRead = a03Check.unfollowSite(Opcode.IGET_OBJECT, "$BUTTON->A0R:Lkotlin/jvm/functions/Function0;")
    a03Check.replaceInstruction(callbackRead, "invoke-static {}, $UNFOLLOW_CLICK->capturedCallback()$OBJECT")
    a03Check.addInstructions(callbackRead + 1, "move-result-object v0\ncheck-cast v0, Lkotlin/jvm/functions/Function0;")
    val callback = a03Check.unfollowSite(Opcode.INVOKE_INTERFACE, "Lkotlin/jvm/functions/Function0;->invoke()$OBJECT")
    a03Check.addInstructionsAtControlFlowLabel(callback + 1, relationshipCheck(12, 9, 11, 7, 8))
    a03Check.unfollowPass(a09, a09Check, Opcode.INVOKE_VIRTUAL_RANGE, 16, 10, 2)

    val a09Body = a09Check.implementation!!.instructions
    val renderCall = "LX/0Nvd;->Gun($STATUS)V"
    val render = a09Check.unfollowSite(Opcode.INVOKE_INTERFACE, renderCall)
    val lookup = (0 until render).singleOrNull {
        a09Body[it].hasReference(Opcode.INVOKE_STATIC, NATIVE_RELATIONSHIP) && a09Body[it].registers() == listOf(11, 7, 10)
    } ?: throw PatchException("Expected pre-render unfollow relationship read")
    a09Check.addInstructions(render, """
        invoke-static {v8}, $UNFOLLOW_CLICK->renderAllowed($OBJECT)Z
        move-result v1
        if-nez v1, :render
        goto :after_render
        :render
        nop
    """.trimIndent(), ExternalLabel("after_render", a09Check.getInstruction(render + 1)))
    a09Check.addInstructions(lookup + 4, """
        iget-object v1, v0, $RELATIONSHIP->A01:$PRIVACY
        ${relationshipCheck(8, 7, 10, 9, 1)}
    """.trimIndent())
    a09Check.unfollowPass(buttonAction, buttonCheck, Opcode.INVOKE_STATIC_RANGE, 19, 13)

    val nativeAction = buttonCheck.unfollowSite(Opcode.INVOKE_STATIC_RANGE, actionEntry.unfollowDescriptor())
    // The remaining body only renders/announces the result; a rebound button belongs to another target.
    buttonCheck.addInstructions(nativeAction + 3, """
        invoke-static {v5}, $UNFOLLOW_CLICK->renderAllowed($OBJECT)Z
        move-result v12
        if-nez v12, :render
        return-void
    """.trimIndent(), ExternalLabel("render", buttonCheck.getInstruction(nativeAction + 3)))
    buttonCheck.unfollowPass(actionEntry, entryCheck, Opcode.INVOKE_STATIC_RANGE, 18, 24)
    entryCheck.unfollowPass(resolveUser, userCheck, Opcode.INVOKE_STATIC_RANGE, 0, 30)
    userCheck.unfollowPass(chooseOperation, operationCheck, Opcode.INVOKE_VIRTUAL_RANGE, 7, 29)

    val nativeRead = operationCheck.unfollowSite(Opcode.INVOKE_VIRTUAL, "LX/03iC;->A0V($STATUS$PRIVACY$STRING)$STATUS")
    val nativeBody = operationCheck.implementation!!.instructions
    if (nativeBody[nativeRead].registers() != listOf(12, 0, 2, 8) ||
        nativeBody[nativeRead + 1].opcode != Opcode.MOVE_RESULT_OBJECT ||
        !nativeBody[nativeRead + 2].hasReference(Opcode.INVOKE_VIRTUAL, "Ljava/lang/Enum;->ordinal()I") ||
        nativeBody[nativeRead + 2].registers() != listOf(8)
    ) throw PatchException("Missing unfollow final ordinal")
    operationCheck.addInstructions(nativeRead + 2, """
        move-object/from16 v16, v5
        move-object/from16 v17, v15
        invoke-virtual {v6}, $USER->CRF()$STRING
        move-result-object v18
        invoke-virtual {v6}, $USER->A09()$STRING
        move-result-object v19
        move-object/from16 v20, v8
        move-object/from16 v21, v2
        invoke-static/range {v16 .. v21}, $UNFOLLOW_CLICK->checkFinalRelationship($OBJECT$STRING$STRING$STRING$OBJECT$OBJECT)V
    """.trimIndent())
    operationCheck.addInstructionsAtControlFlowLabel(nativeRead, "move-object/from16 v15, v8")
    val operation = operationCheck.unfollowSite(Opcode.INVOKE_STATIC, "LX/09Tc;->A00($STATUS)Ljava/lang/Integer;")
    operationCheck.addInstructionsAtControlFlowLabel(operation, "invoke-static {v2}, $UNFOLLOW_CLICK->checkOperation($OBJECT)V")
    return a03Check.unfollowDescriptor()
}

private fun relationshipCheck(controller: Int, session: Int, model: Int, status: Int, privacy: Int) = """
    move-object/from16 v16, v$controller
    move-object/from16 v17, v$session
    move-object/from16 v18, v$model
    iget-object v15, v$model, LX/07v9;->A01:LX/0Tad;
    const/16 v14, 0xd1b
    invoke-interface {v15, v14}, LX/0Tad;->DBn(I)$STRING
    move-result-object v19
    move-object/from16 v20, v$status
    move-object/from16 v21, v$privacy
    invoke-static/range {v16 .. v21}, $UNFOLLOW_CLICK->checkRelationship($OBJECT$OBJECT$OBJECT$STRING$OBJECT$OBJECT)V
""".trimIndent()

private fun Collection<MutableMethod>.unfollowNativeMethod(name: String, result: String, registers: Int, static: Boolean) =
    singleOrNull { it.name == name && it.returnType == result && AccessFlags.STATIC.isSet(it.accessFlags) == static &&
        it.implementation?.registerCount == registers
    } ?: throw PatchException("Missing native unfollow method $name")

private fun MutableMethod.unfollowDescriptor() = "$definingClass->$name(${parameterTypes.joinToString("")})$returnType"

private fun MutableMethod.unfollowSite(opcode: Opcode, descriptor: String): Int =
    implementation!!.instructions.withIndex().singleOrNull { it.value.hasReference(opcode, descriptor) }?.index
        ?: throw PatchException("Missing unfollow site $name: $descriptor")

private fun MutableMethod.unfollowCopy(name: String): MutableMethod =
    ImmutableMethod(definingClass, name, parameters, returnType, accessFlags or AccessFlags.SYNTHETIC.value,
        annotations, null, implementation).toMutable()

private fun MutableMethod.unfollowPass(stock: MutableMethod, checked: MutableMethod, opcode: Opcode, start: Int,
                                       count: Int, sites: Int = 1) {
    val calls = implementation!!.instructions.withIndex().filter { it.value.hasReference(opcode, stock.unfollowDescriptor()) }
    if (calls.size != sites || calls.any { (_, instruction) ->
            instruction !is RegisterRangeInstruction || instruction.startRegister != start || instruction.registerCount != count
        }) throw PatchException("Unexpected unfollow handoff $name -> ${stock.name}")
    val invoke = if (opcode == Opcode.INVOKE_STATIC_RANGE) "invoke-static/range" else "invoke-virtual/range"
    for ((index, _) in calls.asReversed()) {
        replaceInstruction(index, "$invoke {v$start .. v${start + count - 1}}, ${checked.unfollowDescriptor()}")
    }
}

private fun Instruction.hasReference(opcode: Opcode, descriptor: String) =
    this.opcode == opcode && (this as? ReferenceInstruction)?.reference?.toString() == descriptor

private fun Instruction.registers(): List<Int> {
    val invoke = this as? FiveRegisterInstruction ?: throw PatchException("Unexpected unfollow invocation")
    return listOf(invoke.registerC, invoke.registerD, invoke.registerE, invoke.registerF, invoke.registerG).take(invoke.registerCount)
}
