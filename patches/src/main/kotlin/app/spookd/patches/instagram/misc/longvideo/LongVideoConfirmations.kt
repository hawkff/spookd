package app.spookd.patches.instagram.misc.longvideo

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.registersUsed
import app.morphe.patcher.util.smali.ExternalLabel
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.spookd.patches.instagram.utils.replaceBody
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction

private const val CONFIRM = "$PATCHES_DESCRIPTOR/confirm/LongVideoConfirm;"
private const val OBJECT = "Ljava/lang/Object;"
private const val STRING = "Ljava/lang/String;"
private const val REPOST = "LX/0tAz;->GBq($STRING)V"
private const val ANIMATE = "LX/0rLX;->A00(LX/09Om;Z)V"

private fun callback(owner: String, arity: Int, locals: Int): MutableMethod = Fingerprint(
    definingClass = owner, name = "invoke", isStatic = false, parameters = List(arity) { OBJECT }, returnType = OBJECT,
).matchAll(1..1).single().method.also {
    if (it.implementation!!.registerCount != locals + arity + 1) throw PatchException("Unexpected viewer callback: $it")
}

private fun MutableMethod.site(reference: String, vararg registers: Int): Int {
    val code = implementation!!.instructions
    return code.indices.singleOrNull {
        (code[it] as? ReferenceInstruction)?.reference.toString() == reference && code[it].registersUsed == registers.toList()
    } ?: throw PatchException("Expected viewer action $reference in $this")
}

private fun MutableMethod.gate(index: Int, scratch: String, call: String) {
    addInstructions(index, """
        $call
        move-result $scratch
        if-nez $scratch, :allowed
        sget-object $scratch, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
        return-object $scratch
    """.trimIndent(), ExternalLabel("allowed", getInstruction(index)))
}

internal fun installLongVideoConfirmations() {
    // Same live graph flag as both 0qej handlers. A fresh media conversion need not retain identity.
    Fingerprint(definingClass = CONFIRM, name = "liked").method.replaceBody(1, """
        check-cast p0, LX/0hq9;
        iget-object p0, p0, LX/0hq9;->A03:LX/0tgr;
        invoke-static {p0}, LX/0ten;->A00(LX/0ten;)LX/0gK2;
        move-result-object p0
        invoke-static {p0}, LX/0mgZ;->A00(LX/0gK2;)LX/0m3L;
        move-result-object p0
        iget-boolean p0, p0, LX/0m3L;->A03:Z
        return p0
    """)
    val heart = callback("LX/0YY6;", 0, 12)
    heart.gate(heart.site("LX/0tau;->Fmb($STRING)V", 1, 0), "v2",
        "invoke-static {p0, v1, v0}, $CONFIRM->allowHeart($OBJECT$OBJECT$STRING)Z")

    // Both gesture paths animate before FmR. Gate after the ID check, including the no-layout path.
    val doubleTap = "$CONFIRM->allowDoubleTap([$OBJECT$OBJECT$STRING)Z"
    val measured = callback("LX/1NpA;", 3, 16)
    val controller = measured.site("LX/1NpA;->A03:LX/0qdt;", 6, 6)
    val animation = measured.site(ANIMATE, 8, 10, 0)
    if (controller >= animation || measured.site("LX/0qdt;->FmR($STRING)V", 6, 7) != animation + 1) {
        throw PatchException("Unexpected measured viewer double tap")
    }
    measured.gate(controller + 1, "v2", """
        filled-new-array/range {p0 .. p3}, [$OBJECT
        move-result-object v2
        invoke-static {v2, v6, v7}, $doubleTap
    """.trimIndent())

    val pointer = callback("LX/0V2W;", 1, 15)
    val animate = pointer.site(ANIMATE, 4, 7, 0)
    val code = pointer.implementation!!.instructions
    val start = pointer.site("LX/0BRB;->A0o($OBJECT)$OBJECT", 0) + 3
    if (start >= animate || code[start - 2].opcode != Opcode.MOVE_RESULT_OBJECT ||
        code[start - 2].registersUsed != listOf(6) || code[start - 1].opcode != Opcode.IF_EQZ ||
        code[start - 1].registersUsed != listOf(6) ||
        (code[animate + 1] as? ReferenceInstruction)?.reference.toString() != "LX/0V2W;->A03:$OBJECT") {
        throw PatchException("Unexpected pointer viewer double tap")
    }
    pointer.gate(start, "v0", """
        iget-object v0, p0, LX/0V2W;->A03:$OBJECT
        instance-of v1, v0, LX/0rah;
        if-eqz v1, :allowed
        check-cast v0, LX/01FY;
        iget-object v0, v0, LX/01FY;->receiver:$OBJECT
        check-cast v6, $STRING
        filled-new-array/range {p0 .. p1}, [$OBJECT
        move-result-object v1
        invoke-static {v1, v0, v6}, $doubleTap
    """.trimIndent())

    // Resolve the actual undo ID inside GBq before analytics, optimistic state or either request.
    Fingerprint(definingClass = CONFIRM, name = "nativeRepost").method.replaceBody(2, """
        check-cast p0, LX/0tAz;
        invoke-interface {p0, p1}, $REPOST
        return-void
    """)
    val native = Fingerprint(definingClass = "LX/0qem;", name = "GBq", isStatic = false,
        parameters = listOf(STRING), returnType = "V").matchAll(1..1).single().method
    val state = native.site("LX/02y2;->A00(${USER_SESSION_CLASS}LX/02y4;$STRING)LX/02y8;", 2, 11, 0, 3) + 1
    val result = native.getInstruction(state)
    if (result.opcode != Opcode.MOVE_RESULT_OBJECT || result.registersUsed != listOf(5) ||
        native.site("LX/02y8;->A01:$STRING", 1, 5) <= state) throw PatchException("Unexpected viewer repost state")
    native.addInstructions(state + 1, """
        iget-object v0, v5, LX/02y8;->A01:$STRING
        iget-object v1, v5, LX/02y8;->A00:LX/02y7;
        sget-object v2, LX/02y7;->A03:LX/02y7;
        if-eq v1, v2, :resolved
        const/4 v0, 0x0
        :resolved
        invoke-static {v11, v15, v0}, $CONFIRM->allowRepost($OBJECT$STRING$STRING)Z
        move-result v0
        if-nez v0, :allowed
        return-void
    """.trimIndent(), ExternalLabel("allowed", native.getInstruction(state + 1)))
    val repost = callback("LX/0rjs;", 0, 19)
    val dispatch = repost.site(REPOST, 2, 1)
    if (repost.site("LX/1Kti;->A01:$STRING", 1, 1) != dispatch - 1) throw PatchException("Unexpected repost ID")
    repost.replaceInstruction(dispatch, "invoke-static {v0, v2, v1}, $CONFIRM->dispatchRepost($OBJECT$OBJECT$STRING)Z")
    repost.gate(dispatch + 1, "v4", "")
}
