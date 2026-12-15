/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.confirm

import app.spookd.patches.instagram.entity.decoder.USER_MODEL_CLASS_NAME as REQUEST_USER
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableClass
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val STRING = "Ljava/lang/String;"
private const val REQUEST_ROW_BINDER = "LX/0BUI;"
private const val REQUEST_ROW_MODEL = "LX/0aPd;"
private const val REQUEST_ROW_ACCEPT = "LX/0Slb;"
private const val REQUEST_ROW_DELETE = "LX/0SlR;"
private const val LEGACY_REQUEST_LIST = "LX/0SIq;"
private const val LEGACY_REQUEST_ACTIONS = "LX/0IrV;"
private const val REQUEST_VIEW = "Landroid/view/View;"
private const val REQUEST_CLICK = "Landroid/view/View\$OnClickListener;"
private const val SET_REQUEST_CLICK = "LX/01vR;->A00($REQUEST_CLICK$REQUEST_VIEW)V"
private const val WRAP_REQUEST_CLICK = "$FOLLOW_REQUEST_CONFIRM->bindClick($REQUEST_VIEW${REQUEST_CLICK}Ljava/lang/Object;${STRING}Ljava/lang/Object;Z)$REQUEST_CLICK"

private fun MutableClass.addRequestBindBridge(name: String, parameters: List<String>, locals: Int, code: String) {
    if (methods.any { it.name == name }) throw PatchException("Follow request binder already has $name")
    methods.add(ImmutableMethod(
        type, name, parameters.map { ImmutableMethodParameter(it, emptySet(), null) }, "V",
        AccessFlags.PRIVATE.value or AccessFlags.STATIC.value, null, null,
        MutableMethodImplementation(locals + parameters.size),
    ).toMutable().apply { addInstructions(0, code.trimIndent()) })
}

internal fun installFollowRequestListGates() {
    val binder = mutableClassDefBy(REQUEST_ROW_BINDER)
    val bind = binder.requestBindMethod("bindView", listOf("I", REQUEST_VIEW, "Ljava/lang/Object;", "Ljava/lang/Object;"), 33)
    val listAccept = listOf(0x1b, 0x1d, 0x1e).map { mode ->
        bind.requestBindSite(mode, "$REQUEST_ROW_ACCEPT->A01(${REQUEST_VIEW}ILjava/lang/Object;Ljava/lang/Object;)V")
    }
    val deleteBind = "$REQUEST_ROW_DELETE->A01(${REQUEST_VIEW}Ljava/lang/Object;Ljava/lang/Object;II)V"
    // Modes 2 and 3 share the delete delegate with mode 5; mode 4 is a different action.
    val listDelete = listOf(bind.requestBindSite(deleteBind, listOf(12, 7, 9, 4, 10))) + listOf(2, 3).map { mode ->
        bind.requestBindSite(mode, deleteBind).also { (_, registers) ->
            if (registers != listOf(11, 7, 1, 4, 9)) throw PatchException("Unexpected follow request delete inputs")
        }
    }
    val legacy = mutableClassDefBy(LEGACY_REQUEST_LIST)
    val legacyBind = legacy.requestBindMethod("A0e", listOf("LX/07s8;", "I"), 37)
    val legacyTargets = listOf(
        legacyBind.requestBindSite("LX/0bxO;-><init>(ILjava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Object;)V", (7..12).toList()),
        legacyBind.requestBindSite(0xe, "LX/0byx;-><init>(${REQUEST_USER}LX/0SO2;${LEGACY_REQUEST_LIST}I)V"),
    ).map { (index, _) -> legacyBind.requestBindSite(index + 1, SET_REQUEST_CLICK, listOf(1, 4)) }

    val acceptParameters = listOf(REQUEST_VIEW, "I", "Ljava/lang/Object;", REQUEST_ROW_MODEL, REQUEST_ROW_BINDER)
    val deleteParameters = listOf(REQUEST_CLICK, REQUEST_VIEW, REQUEST_ROW_MODEL, REQUEST_ROW_BINDER)
    val legacyParameters = listOf(REQUEST_CLICK, REQUEST_VIEW, REQUEST_USER, LEGACY_REQUEST_ACTIONS, "Z")
    val bindAccept = "spookdBindFollowRequestAccept"
    val bindDelete = "spookdBindFollowRequestDelete"
    val bindLegacy = "spookdBindLegacyFollowRequest"
    fun checkListDelegate(delegate: String) = """
        instance-of v2, $delegate, LX/0Yk3;
        if-nez v2, :follow_requests_list
        instance-of v2, $delegate, LX/0I84;
        if-eqz v2, :stock
        :follow_requests_list
    """.trimIndent()
    binder.addRequestBindBridge(bindAccept, acceptParameters, 6, """
        new-instance v0, $REQUEST_ROW_ACCEPT
        invoke-direct {v0, p2, p3, p1}, $REQUEST_ROW_ACCEPT-><init>(Ljava/lang/Object;Ljava/lang/Object;I)V
        ${checkListDelegate("p2")}
        move-object v1, v0
        move-object v0, p0
        iget-object v2, p4, $REQUEST_ROW_BINDER->A01:$USER_SESSION_CLASS
        iget-object v3, p3, $REQUEST_ROW_MODEL->A0D:$STRING
        iget-object v4, p3, $REQUEST_ROW_MODEL->A01:$REQUEST_USER
        const/4 v5, 0x0
        invoke-static/range {v0 .. v5}, $WRAP_REQUEST_CLICK
        move-result-object v0
        :stock
        invoke-static {v0, p0}, $SET_REQUEST_CLICK
        return-void
    """)
    binder.addRequestBindBridge(bindDelete, deleteParameters, 6, """
        iget-object v1, p3, $REQUEST_ROW_BINDER->A08:LX/0VeV;
        ${checkListDelegate("v1")}
        move-object v0, p1
        move-object v1, p0
        iget-object v2, p3, $REQUEST_ROW_BINDER->A01:$USER_SESSION_CLASS
        iget-object v3, p2, $REQUEST_ROW_MODEL->A0D:$STRING
        iget-object v4, p2, $REQUEST_ROW_MODEL->A01:$REQUEST_USER
        const/4 v5, 0x1
        invoke-static/range {v0 .. v5}, $WRAP_REQUEST_CLICK
        move-result-object p0
        :stock
        invoke-static {p0, p1}, $SET_REQUEST_CLICK
        return-void
    """)
    legacy.addRequestBindBridge(bindLegacy, legacyParameters, 6, """
        move-object v0, p1
        move-object v1, p0
        iget-object v2, p3, $LEGACY_REQUEST_ACTIONS->A02:$USER_SESSION_CLASS
        invoke-virtual {p2}, $REQUEST_USER->A09()$STRING
        move-result-object v3
        move-object v4, p2
        move v5, p4
        invoke-static/range {v0 .. v5}, $WRAP_REQUEST_CLICK
        move-result-object v0
        invoke-static {v0, p1}, $SET_REQUEST_CLICK
        return-void
    """)
    listAccept.forEach { (index, registers) ->
        if (registers[2] != 7 || registers[3] != 2) throw PatchException("Unexpected follow request accept inputs")
        val args = (registers + 5).joinToString { "v$it" }
        bind.replaceInstruction(index, "invoke-static {$args}, $REQUEST_ROW_BINDER->$bindAccept(${acceptParameters.joinToString("")})V")
    }
    listDelete.sortedByDescending { it.first }.forEach { (index, registers) ->
        val (view, delegate, user, position, mode) = registers
        bind.replaceInstruction(index, "invoke-static {v14, v$view, v2, v5}, $REQUEST_ROW_BINDER->$bindDelete(${deleteParameters.joinToString("")})V")
        bind.addInstructions(index, """
            new-instance v14, $REQUEST_ROW_DELETE
            invoke-direct {v14, v$position, v$mode, v$delegate, v$user}, $REQUEST_ROW_DELETE-><init>(IILjava/lang/Object;Ljava/lang/Object;)V
        """.trimIndent())
    }
    legacyTargets.withIndex().reversed().forEach { (delete, site) ->
        legacyBind.replaceInstruction(site.first, "invoke-static {v1, v4, v5, v6, v2}, $LEGACY_REQUEST_LIST->$bindLegacy(${legacyParameters.joinToString("")})V")
        legacyBind.addInstructions(site.first, "const/4 v2, $delete")
    }
}

private fun MutableClass.requestBindMethod(name: String, parameters: List<String>, locals: Int): MutableMethod =
    methods.singleOrNull {
        it.name == name && it.returnType == "V" && !AccessFlags.STATIC.isSet(it.accessFlags) &&
            it.parameterTypes.map(CharSequence::toString) == parameters &&
            it.implementation?.registerCount == locals + parameters.size + 1
    } ?: throw PatchException("Expected 458 follow request row binder $type->$name")

private fun MutableMethod.requestBindSite(mode: Int, call: String): Pair<Int, List<Int>> {
    val instructions = implementation!!.instructions
    val site = instructions.indices.singleOrNull { index ->
        val previous = instructions.getOrNull(index - 1)
        val literal = if (previous?.opcode == Opcode.NEW_INSTANCE) instructions.getOrNull(index - 2) else previous
        instructions[index].isRequestBindCall(call) && (literal as? NarrowLiteralInstruction)?.narrowLiteral == mode
    } ?: throw PatchException("Follow request bind call $call mode $mode not found")
    return site to instructions[site].requestBindRegisters()
}

private fun MutableMethod.requestBindSite(call: String, registers: List<Int>): Pair<Int, List<Int>> {
    val instructions = implementation!!.instructions
    val site = instructions.indices.singleOrNull { index ->
        instructions[index].isRequestBindCall(call) && instructions[index].requestBindRegisters() == registers
    } ?: throw PatchException("Follow request bind call $call with $registers not found")
    return site to registers
}

private fun MutableMethod.requestBindSite(index: Int, call: String, registers: List<Int>): Pair<Int, List<Int>> {
    val instruction = implementation!!.instructions.getOrNull(index)
    if (instruction?.isRequestBindCall(call) != true || instruction.requestBindRegisters() != registers) {
        throw PatchException("Unexpected legacy follow request bind call")
    }
    return index to registers
}

private fun Instruction.isRequestBindCall(descriptor: String): Boolean =
    ((this as? ReferenceInstruction)?.reference as? MethodReference)?.toString() == descriptor

private fun Instruction.requestBindRegisters(): List<Int> {
    if (this is RegisterRangeInstruction) return (startRegister until startRegister + registerCount).toList()
    val invoke = this as? FiveRegisterInstruction ?: throw PatchException("Expected follow request bind invocation")
    return listOf(invoke.registerC, invoke.registerD, invoke.registerE, invoke.registerF, invoke.registerG)
        .take(invoke.registerCount)
}
