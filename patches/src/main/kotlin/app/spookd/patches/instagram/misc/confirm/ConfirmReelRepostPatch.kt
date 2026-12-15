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
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.registersUsed
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11x

private const val REPOST_OWNER = "LX/0A87;"
private const val REPOST_ARGS = "LX/01u1;LX/0ESq;LX/0A87;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;I"
private const val REPOST_CORE = "$REPOST_OWNER->A00($REPOST_ARGS)V"
private const val REPOST_BUILD = "LX/08MV;->A00(LX/0Idi;LX/01u1;LX/0h3j;Ljava/lang/Integer;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/util/List;)LX/0Oaz;"

private object ReelRepostCoreFingerprint : Fingerprint(
    definingClass = REPOST_OWNER, name = "A00", returnType = "V",
    parameters = listOf("LX/01u1;", "LX/0ESq;", REPOST_OWNER,
        "Ljava/lang/String;", "Ljava/lang/String;", "Ljava/lang/String;", "I"),
)
private object ReelRepostTapFingerprint : Fingerprint(definingClass = REPOST_OWNER, name = "E8D")
private object ReelRepostMenuFingerprint : Fingerprint(
    definingClass = "LX/0Zgd;", name = "invoke", parameters = listOf("Ljava/lang/Object;"),
)

@Suppress("unused")
val confirmReelRepostPatch = patch(
    name = "Confirm Reels reposts",
    description = "Adds an option to ask before reposting a Reel.",
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch)

    execute {
        val core = ReelRepostCoreFingerprint.matchAll(1..1).single().method
        val direct = ReelRepostTapFingerprint.matchAll(1..1).single().method
        val menu = ReelRepostMenuFingerprint.matchAll(1..1).single().method
        val owner = mutableClassDefBy(REPOST_OWNER)
        if (owner.methods.any { it.name == "spookdPrepareRepost" }) throw PatchException("Duplicate repost snapshot")
        val source = core.implementation!!
        val instructions = source.instructions
        if (!AccessFlags.STATIC.isSet(core.accessFlags) || source.registerCount != 22 || source.tryBlocks.isNotEmpty()) {
            throw PatchException("Unexpected repost preparation register or exception layout")
        }
        val build = instructions.indices.singleOrNull {
            (instructions[it] as? ReferenceInstruction)?.reference.toString() == REPOST_BUILD
        } ?: throw PatchException("Expected one plain repost model builder")
        val graphStart = (0 until build).singleOrNull {
            (instructions[it] as? NarrowLiteralInstruction)?.narrowLiteral == 0x1b021dcc
        } ?: throw PatchException("Expected one repost preparation graph selection")
        val prefix = instructions.take(graphStart)
        fun input(opcode: Opcode, dest: Int, src: Int, field: String? = null) = prefix.singleOrNull {
            it.opcode == opcode && it is TwoRegisterInstruction && it.registerA == dest && it.registerB == src &&
                (field == null || (it as? ReferenceInstruction)?.reference.toString() == field)
        } ?: throw PatchException("Unexpected repost preparation input v$dest")
        // Only copy the live inputs, not click logging, interaction updates or the performance marker.
        val inputs = listOf(
            input(Opcode.MOVE_OBJECT_FROM16, 6, 17),
            input(Opcode.IGET_OBJECT, 1, 6, "$REPOST_OWNER->A07:Lcom/instagram/common/session/UserSession;"),
            input(Opcode.MOVE_OBJECT_FROM16, 8, 16),
            input(Opcode.IGET_OBJECT, 3, 8, "LX/07v9;->A01:LX/0Tad;"),
            prefix.single { it is OneRegisterInstruction && it.registerA == 7 &&
                ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == "itas-android" },
            input(Opcode.MOVE_OBJECT, 13, 15),
            prefix.single { it.opcode == Opcode.CONST_4 && (it as OneRegisterInstruction).registerA == 4 &&
                (it as NarrowLiteralInstruction).narrowLiteral == 0 },
        )
        val call = instructions[build] as? RegisterRangeInstruction
        val result = instructions[build + 1] as? OneRegisterInstruction
        if (build - graphStart !in 1..64 || call == null || call.startRegister != 12 || call.registerCount != 8 ||
            instructions[build + 1].opcode != Opcode.MOVE_RESULT_OBJECT || result?.registerA != 10) {
            throw PatchException("Unexpected repost preparation bounds or result")
        }
        val preparation = instructions.subList(graphStart, build + 2)
        if (preparation.any { it is OffsetInstruction || it.opcode in setOf(
                Opcode.RETURN, Opcode.RETURN_VOID, Opcode.RETURN_OBJECT, Opcode.RETURN_WIDE, Opcode.THROW,
            ) }) throw PatchException("Repost preparation is not a straight-line interval")
        owner.methods.add(ImmutableMethod(
            REPOST_OWNER, "spookdPrepareRepost", core.parameters, "LX/0Oaz;",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, null, null,
            ImmutableMethodImplementation(source.registerCount,
                inputs + preparation + ImmutableInstruction11x(Opcode.RETURN_OBJECT, 10),
                emptyList(), emptyList()),
        ).toMutable())
        // Both plain paths hold the callback before it can change local action state.
        for (tap in listOf(direct, menu)) {
            val code = tap.implementation!!.instructions
            val dispatch = code.indices.singleOrNull {
                (code[it] as? ReferenceInstruction)?.reference.toString() == REPOST_CORE
            } ?: throw PatchException("Expected one repost dispatch")
            val dispatchCall = code[dispatch] as? RegisterRangeInstruction
            if (code[dispatch].opcode != Opcode.INVOKE_STATIC_RANGE || dispatchCall == null ||
                dispatchCall.registerCount != 7 || dispatchCall.startRegister != (if (tap == direct) 8 else 1)) {
                throw PatchException("Unexpected repost dispatch registers")
            }
            val callback = if (tap == direct) {
                code.indices.singleOrNull {
                    val instruction = code[it]
                    instruction is FiveRegisterInstruction && instruction.registerC == 15 &&
                        (instruction as? ReferenceInstruction)?.reference.toString() == "Lkotlin/jvm/functions/Function0;->invoke()Ljava/lang/Object;"
                }
            } else {
                code.indices.singleOrNull { it > 0 &&
                    (code[it - 1] as? ReferenceInstruction)?.reference.toString() == "LX/0Zgd;->A03:Ljava/lang/Object;" &&
                    (code[it] as? ReferenceInstruction)?.reference.toString() == "LX/0018;->A1N(Ljava/lang/Object;)V"
                }
            } ?: throw PatchException("Expected one plain repost optimistic callback")
            if (callback >= dispatch) throw PatchException("Repost callback is not before dispatch")
            if (tap == direct) {
                // Check the same undo ID that reaches the native dispatch in v12.
                if (code.subList(callback + 1, dispatch).any {
                        it.opcode.setsRegister() && it.registersUsed.firstOrNull() == 12
                    }) throw PatchException("Repost undo ID changes before dispatch")
            } else if (code[callback - 1].opcode != Opcode.IGET_OBJECT ||
                (code[callback - 1] as TwoRegisterInstruction).registerA != 0 ||
                code[callback].registersUsed != listOf(0)
            ) throw PatchException("Unexpected menu repost callback register")
            if (tap == direct) {
                tap.replaceInstruction(dispatch, "filled-new-array/range {v8 .. v13}, [Ljava/lang/Object;")
                tap.addInstructions(dispatch + 1, """
                    move-result-object v0
                    move v1, v14
                    move-object v2, v15
                    invoke-static {v0, v1, v2}, $ACTION_CONFIRM->performCapturedRepost([Ljava/lang/Object;ILjava/lang/Object;)V
                """.trimIndent())
            } else {
                tap.replaceInstruction(dispatch, "filled-new-array/range {v1 .. v6}, [Ljava/lang/Object;")
                tap.addInstructions(dispatch + 1, """
                    move-result-object v0
                    move v1, v7
                    iget-object v2, p0, LX/0Zgd;->A03:Ljava/lang/Object;
                    invoke-static {v0, v1, v2}, $ACTION_CONFIRM->performCapturedRepost([Ljava/lang/Object;ILjava/lang/Object;)V
                """.trimIndent())
            }
            tap.replaceInstruction(callback, if (tap == direct)
                "invoke-static {v12}, $ACTION_CONFIRM->deferRepostOptimistic(Ljava/lang/String;)Z"
                else "const/4 v1, 0x0")
            tap.addInstructions(callback + 1, if (tap == direct) """
                move-result v0
                if-nez v0, :repost_held
                invoke-interface {v15}, Lkotlin/jvm/functions/Function0;->invoke()Ljava/lang/Object;
            """.trimIndent() else """
                invoke-static {v1}, $ACTION_CONFIRM->deferRepostOptimistic(Ljava/lang/String;)Z
                move-result v1
                if-nez v1, :repost_held
                invoke-static {v0}, LX/0018;->A1N(Ljava/lang/Object;)V
            """.trimIndent(), ExternalLabel("repost_held", tap.getInstruction(callback + 1)))
        }
        val dispatch = instructions.indices.singleOrNull {
            val reference = (instructions[it] as? ReferenceInstruction)?.reference.toString()
            reference == "LX/08MV;->A0U(LX/0Oaz;Lkotlin/jvm/functions/Function1;)V"
        } ?: throw PatchException("Expected one plain repost dispatch")
        core.addInstructions(dispatch, "invoke-static {v10}, $ACTION_CONFIRM->requireCapturedPostStillValid(Ljava/lang/Object;)V")
        // Approval uses the captured parent, child and index without reading the live carousel again.
        core.addInstructions(build + 2, "check-cast v10, LX/0Oaz;")
        core.addInstructions(build, """
            invoke-static {}, $ACTION_CONFIRM->capturedRepostRequest()Ljava/lang/Object;
            move-result-object v10
            if-nez v10, :repost_snapshot
        """.trimIndent(), ExternalLabel("repost_snapshot", core.getInstruction(build + 2)))
        enableSettings("confirmReelRepost")
    }
}
