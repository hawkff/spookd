package app.spookd.patches.instagram.misc.longvideo

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.util.registersUsed
import app.morphe.patcher.util.smali.ExternalLabel
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction

private const val SEND = "$PATCHES_DESCRIPTOR/longvideo/LongVideoSend;"
private const val CALLBACK = "Lkotlin/jvm/functions/Function0;"
private const val ICON = "LX/0SIa;"
private const val COMPOSER = "LX/1Pmk;"
private const val MODIFIER = "LX/0IbF;"

internal fun installLongVideoSend() {
    val send = Fingerprint(
        definingClass = "LX/0vds;", name = "A00", returnType = "V",
        parameters = listOf(COMPOSER, MODIFIER, "LX/0the;", "LX/0m3M;", "LX/0ta0;", "Ljava/lang/Integer;", CALLBACK, "I", "I"),
        filters = listOf(
            fieldAccess(smali = "LX/0m3M;->A02:Ljava/lang/String;", opcode = Opcode.IGET_OBJECT),
            methodCall(definingClass = "LX/0E97;", name = "<init>"),
            methodCall(smali = "$COMPOSER->I1R(Ljava/lang/Object;)V", location = MatchAfterImmediately()),
            methodCall(definingClass = ICON, name = "A01"),
        ),
    ).match()
    val (id, constructor, remember, render) = send.instructionMatches
    val code = send.method.instructions
    val iconCall = render.instruction as? RegisterRangeInstruction
    require(id.instruction.registersUsed == listOf(10, 2) &&
        code[constructor.index - 4].registersUsed == listOf(18, 9) &&
        remember.instruction.registersUsed == listOf(12, 0) &&
        code[render.index - 1].registersUsed == listOf(18, 0) &&
        iconCall?.startRegister == 12 && iconCall.registerCount == 13) { "Unexpected long video Send callback" }

    // Key the icon by the remembered callback. A new video must dispose any press still in flight.
    send.method.addInstructions(render.index + 1, """
        if-eqz v3, :done
        const/4 v3, 0x0
        invoke-static {v12, v3}, LX/0821;->A0O(Ljava/lang/Object;Z)LX/02dI;
    """, ExternalLabel("done", code[render.index + 1]))
    send.method.addInstructions(render.index, """
        instance-of v3, v0, $SEND
        if-eqz v3, :render
        const v4, 0x4117b3e8
        invoke-interface {v12, v4, v0}, $COMPOSER->Hq3(ILjava/lang/Object;)V
    """, ExternalLabel("render", code[render.index]))
    send.method.addInstructions(remember.index, """
        invoke-static {v9, v10, v0}, $SEND->bind(Ljava/lang/Object;Ljava/lang/String;$CALLBACK)$CALLBACK
        move-result-object v0
    """)

    // Only the marked Send uses combinedClickable. Keep the same interaction source, modifier and role.
    val icon = Fingerprint(
        definingClass = ICON, name = "A00", returnType = "V",
        filters = listOf(methodCall(smali = "LX/04Yt;->A0B(LX/0FET;${MODIFIER}LX/04Ys;$CALLBACK)$MODIFIER")),
    ).match()
    val click = icon.instructionMatches.single()
    val body = icon.method.instructions
    require(click.instruction.registersUsed == listOf(11, 9, 8, 0) &&
        body[click.index + 1].opcode == Opcode.MOVE_RESULT_OBJECT &&
        body[click.index + 1].registersUsed == listOf(8) &&
        body[click.index + 2].registersUsed == listOf(5, 2) &&
        icon.method.implementation!!.registerCount == 43) { "Unexpected long video icon modifier" }
    val combined = Fingerprint(
        definingClass = "LX/04Yt;", name = "A02", returnType = MODIFIER,
        parameters = listOf("LX/0n1A;", "LX/0FET;", MODIFIER, "LX/04Ys;", CALLBACK, CALLBACK, "Z"),
    ).method
    icon.method.addInstructions(click.index, """
        instance-of v10, v0, $SEND
        if-eqz v10, :stock
        check-cast v0, $SEND
        const/16 v23, 0x0
        move-object/from16 v24, v11
        move-object/from16 v25, v9
        move-object/from16 v26, v8
        iget-object v10, v0, $SEND->hold:$CALLBACK
        move-object/from16 v27, v10
        move-object/from16 v28, v0
        const/16 v29, 0x1
        invoke-static/range {v23 .. v29}, $combined
        move-result-object v8
        goto :ready
    """, ExternalLabel("stock", body[click.index]), ExternalLabel("ready", body[click.index + 2]))
}
