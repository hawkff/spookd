package app.spookd.patches.instagram.misc.longvideo

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.registersUsed
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.addMethod
import app.spookd.patches.instagram.utils.parameterList
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode

private const val ACTIONS = "$PATCHES_DESCRIPTOR/longvideo/LongVideoActions;"
private const val CREATE = "$ACTIONS->create(Landroid/content/Context;Ljava/lang/Object;Ljava/lang/String;Z)$ACTIONS"
private const val SAVE = "LX/0vdq;->A00(LX/1Pmk;LX/0IbF;LX/0tAH;LX/0lYP;Ljava/lang/Integer;II)V"
private const val MENU_ROW = "LX/0gIt;->A03(Landroid/content/Context;Landroid/view/View\$OnClickListener;Ljava/lang/String;I)V"

internal fun installLongVideoActions() {
    val row = Fingerprint(
        definingClass = "LX/0vdr;", name = "A00", returnType = "V",
        filters = listOf(
            methodCall(smali = SAVE, opcode = Opcode.INVOKE_STATIC_RANGE),
            methodCall(smali = "LX/0BE8;->A1b(LX/02dI;)Z", location = MatchAfterImmediately()),
        ),
    ).match()
    val save = row.instructionMatches.first()
    val args = save.instruction.registersUsed
    // Reuse Save's composer, modifier, controller, media state and size before the row closes.
    // A Compose key for (controller, id) cancels any press still in flight when the target changes.
    val button = addMethod(
        row.method.definingClass, "spookdLongVideoActions", save.methodReference.parameterList().take(5), "V",
        registers = 18, flags = AccessFlags.PRIVATE.value or AccessFlags.STATIC.value,
        instructions = """
            invoke-static {p0}, LX/0U5V;->A1M(LX/1Pmk;)Ljava/lang/Object;
            move-result-object v4
            check-cast v4, Landroid/content/Context;
            move-object/from16 v5, p3
            iget-object v5, v5, LX/0lYP;->A00:Ljava/lang/String;
            const/4 v2, 0x0
            invoke-static {v4, p2, v5, v2}, $CREATE
            move-result-object v6
            if-eqz v6, :done
            invoke-interface {p0, p2, v5}, LX/1Pmk;->Egg(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
            move-result-object v5
            const v4, ${ACTIONS.hashCode()}
            invoke-interface {p0, v4, v5}, LX/1Pmk;->Hq3(ILjava/lang/Object;)V
            move-object v0, p0
            move-object v1, p1
            move-object/from16 v3, p4
            iget-object v4, v6, $ACTIONS->label:Ljava/lang/String;
            const/4 v5, 0x0
            iget v7, v6, $ACTIONS->icon:I
            const/16 v8, 0x0
            const/16 v9, 0xa0
            invoke-static {p0}, LX/0821;->A0H(LX/1Pmk;)J
            move-result-wide v10
            const/16 v12, 0x0
            invoke-static/range {v0 .. v12}, LX/0SIa;->A01(LX/1Pmk;LX/0IbF;LX/0sb9;Ljava/lang/Integer;Ljava/lang/String;Ljava/lang/String;Lkotlin/jvm/functions/Function0;IIIJZ)V
            invoke-static {p0, v12}, LX/0821;->A0O(Ljava/lang/Object;Z)LX/02dI;
            :done
            return-void
        """,
    )
    row.method.addInstruction(save.index + 1, "invoke-static/range {v${args.first()} .. v${args[4]}}, $button")

    val menu = Fingerprint(
        definingClass = "LX/0riy;", name = "invoke", parameters = emptyList(), returnType = "Ljava/lang/Object;",
        filters = listOf(
            fieldAccess(opcode = Opcode.IPUT_OBJECT, definingClass = "LX/0nIe;", name = "A01", type = "LX/0qdt;"),
            fieldAccess(opcode = Opcode.IGET_OBJECT, definingClass = "LX/0qcs;", name = "A00", type = "Ljava/lang/String;"),
            methodCall(smali = MENU_ROW),
            methodCall(smali = "LX/0SRC;->A15(Landroid/content/Context;LX/0gIt;)V"),
        ),
    ).match()
    val (controller, id, _, show) = menu.instructionMatches
    require(controller.instruction.registersUsed.last() == 12 && id.instruction.registersUsed.last() == 2 &&
        show.instruction.registersUsed == listOf(11, 3)) { "Unexpected long video More menu registers" }
    // The item loop jumps straight to show. Append once there, without changing its item types.
    menu.method.addInstructionsAtControlFlowLabel(show.index, """
        iget-object v0, v12, ${controller.fieldReference}
        iget-object v1, v2, ${id.fieldReference}
        const/4 v4, 0x1
        invoke-static {v11, v0, v1, v4}, $CREATE
        move-result-object v0
        if-eqz v0, :show
        iget-object v1, v0, $ACTIONS->label:Ljava/lang/String;
        iget v4, v0, $ACTIONS->icon:I
        invoke-virtual {v3, v11, v0, v1, v4}, $MENU_ROW
        :show
        nop
    """.trimIndent())
}
