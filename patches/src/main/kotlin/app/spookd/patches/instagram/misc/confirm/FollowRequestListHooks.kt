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
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val STRING = "Ljava/lang/String;"
private const val REQUEST_ROW_BINDER = "LX/0C9Q;"
private const val REQUEST_ROW_MODEL = "LX/0I8D;"
private const val REQUEST_ROW_ACCEPT = "LX/0Sd7;"
private const val LEGACY_REQUEST_LIST = "LX/0CSu;"
private const val LEGACY_REQUEST_ACTIONS = "LX/0Bs2;"
private const val REQUEST_VIEW = "Landroid/view/View;"
private const val REQUEST_CLICK = "Landroid/view/View\$OnClickListener;"
private const val SET_REQUEST_CLICK = "LX/01vM;->A00($REQUEST_CLICK$REQUEST_VIEW)V"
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
    val listAccept = listOf(0x13, 0x15, 0x16).map { mode ->
        bind.requestBindSite(mode, "$REQUEST_ROW_ACCEPT->A01(${REQUEST_VIEW}ILjava/lang/Object;Ljava/lang/Object;)V")
    }
    val deleteCtor = "LX/0Sct;-><init>(IILjava/lang/Object;Ljava/lang/Object;)V"
    val listDelete = listOf(
        bind.requestBindSite(deleteCtor, listOf(12, 4, 9, 7, 6), listOf(12, 13)),
        bind.requestBindSite(deleteCtor, listOf(9, 4, 7, 1, 6), listOf(9, 12)),
    )
    val legacy = mutableClassDefBy(LEGACY_REQUEST_LIST)
    val legacyBind = legacy.requestBindMethod("A0c", listOf("LX/06Nf;", "I"), 36)
    val legacyTargets = listOf(0x33, 0x35).map { mode ->
        val constructor = legacyBind.requestBindSite(mode, "LX/0Ok8;-><init>(${REQUEST_USER}LX/0CtI;${LEGACY_REQUEST_LIST}I)V")
        legacyBind.requestBindSite(constructor.first + 1, SET_REQUEST_CLICK, listOf(1, 4))
    }

    val acceptParameters = listOf(REQUEST_VIEW, "I", "Ljava/lang/Object;", REQUEST_ROW_MODEL, REQUEST_ROW_BINDER)
    val deleteParameters = listOf(REQUEST_CLICK, REQUEST_VIEW, REQUEST_ROW_MODEL, REQUEST_ROW_BINDER)
    val legacyParameters = listOf(REQUEST_CLICK, REQUEST_VIEW, REQUEST_USER, LEGACY_REQUEST_ACTIONS, "Z")
    val bindAccept = "spookdBindFollowRequestAccept"
    val bindDelete = "spookdBindFollowRequestDelete"
    val bindLegacy = "spookdBindLegacyFollowRequest"
    fun checkListDelegate(delegate: String) = """
        instance-of v2, $delegate, LX/0RT1;
        if-nez v2, :follow_requests_list
        instance-of v2, $delegate, LX/0I3D;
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
        iget-object v1, p3, $REQUEST_ROW_BINDER->A08:LX/0YPn;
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
        invoke-virtual {p2}, $REQUEST_USER->A7M()$STRING
        move-result-object v3
        move-object v4, p2
        move v5, p4
        invoke-static/range {v0 .. v5}, $WRAP_REQUEST_CLICK
        move-result-object v0
        invoke-static {v0, p1}, $SET_REQUEST_CLICK
        return-void
    """)
    listAccept.forEach { (index, registers) ->
        if (registers[2] != 6 || registers[3] != 2) throw PatchException("Unexpected follow request accept inputs")
        val args = (registers + 5).joinToString { "v$it" }
        bind.replaceInstruction(index, "invoke-static {$args}, $REQUEST_ROW_BINDER->$bindAccept(${acceptParameters.joinToString("")})V")
    }
    listDelete.forEach { (index, registers) ->
        val args = (registers + listOf(2, 5)).joinToString { "v$it" }
        bind.replaceInstruction(index, "invoke-static {$args}, $REQUEST_ROW_BINDER->$bindDelete(${deleteParameters.joinToString("")})V")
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
    } ?: throw PatchException("Expected 456 follow request row binder $type->$name")

private fun MutableMethod.requestBindSite(mode: Int, call: String): Pair<Int, List<Int>> {
    val instructions = implementation!!.instructions
    val site = instructions.indices.singleOrNull { index ->
        val previous = instructions.getOrNull(index - 1)
        val literal = if (previous?.opcode == Opcode.NEW_INSTANCE) instructions.getOrNull(index - 2) else previous
        instructions[index].isRequestBindCall(call) && (literal as? NarrowLiteralInstruction)?.narrowLiteral == mode
    } ?: throw PatchException("Follow request bind call $call mode $mode not found")
    return site to instructions[site].requestBindRegisters()
}

private fun MutableMethod.requestBindSite(ctor: String, ctorRegs: List<Int>, bindRegs: List<Int>): Pair<Int, List<Int>> {
    val instructions = implementation!!.instructions
    val site = instructions.indices.singleOrNull { index ->
        instructions[index].isRequestBindCall(ctor) && instructions[index].requestBindRegisters() == ctorRegs &&
            instructions.getOrNull(index + 1)?.isRequestBindCall(SET_REQUEST_CLICK) == true &&
            instructions[index + 1].requestBindRegisters() == bindRegs
    } ?: throw PatchException("Follow request Delete bind not found")
    return site + 1 to bindRegs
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
    val invoke = this as? FiveRegisterInstruction ?: throw PatchException("Expected non-range follow request bind")
    return listOf(invoke.registerC, invoke.registerD, invoke.registerE, invoke.registerF, invoke.registerG)
        .take(invoke.registerCount)
}
