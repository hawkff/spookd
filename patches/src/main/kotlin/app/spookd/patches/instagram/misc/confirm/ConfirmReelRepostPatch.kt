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
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.instruction.ImmutableInstruction11x

private const val REPOST_OWNER = "LX/09Cn;"
private const val REPOST_ARGS = "Landroid/view/View;LX/0024;LX/0Jod;LX/09Cn;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;I"
private const val REPOST_CORE = "$REPOST_OWNER->A00($REPOST_ARGS)V"
private const val REPOST_BUILD = "LX/07XV;->A00(LX/06XS;LX/0024;LX/0Pfi;Ljava/lang/Integer;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/util/List;)LX/0KlT;"

private object ReelRepostCoreFingerprint : Fingerprint(
    definingClass = REPOST_OWNER, name = "A00", returnType = "V",
    parameters = listOf("Landroid/view/View;", "LX/0024;", "LX/0Jod;", REPOST_OWNER,
        "Ljava/lang/String;", "Ljava/lang/String;", "Ljava/lang/String;", "I"),
)
private object ReelRepostTapFingerprint : Fingerprint(definingClass = REPOST_OWNER, name = "EN0")
private object ReelRepostMenuFingerprint : Fingerprint(
    definingClass = "LX/0Mna;", name = "invoke", parameters = listOf("Ljava/lang/Object;"),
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
        if (!AccessFlags.STATIC.isSet(core.accessFlags) || source.registerCount != 19 || source.tryBlocks.isNotEmpty()) {
            throw PatchException("Unexpected repost preparation register or exception layout")
        }
        val build = instructions.indices.singleOrNull {
            (instructions[it] as? ReferenceInstruction)?.reference.toString() == REPOST_BUILD
        } ?: throw PatchException("Expected one plain repost model builder")
        val graphStart = (0 until build).singleOrNull {
            val instruction = instructions[it]
            instruction.opcode == Opcode.IGET_OBJECT && instruction is TwoRegisterInstruction &&
                instruction.registerA == 6 && instruction.registerB == 13 &&
                (instruction as? ReferenceInstruction)?.reference.toString() == "LX/06Qc;->A01:LX/0BVH;"
        } ?: throw PatchException("Expected one repost preparation graph read")
        val sessionRead = instructions.take(graphStart).singleOrNull {
            it.opcode == Opcode.IGET_OBJECT && it is TwoRegisterInstruction && it.registerA == 1 && it.registerB == 14 &&
                (it as? ReferenceInstruction)?.reference.toString() == "$REPOST_OWNER->A07:Lcom/instagram/common/session/UserSession;"
        } ?: throw PatchException("Expected one repost preparation session input")
        val stateMove = instructions.take(graphStart).singleOrNull {
            it.opcode == Opcode.MOVE_OBJECT && it is TwoRegisterInstruction && it.registerA == 10 && it.registerB == 12
        } ?: throw PatchException("Expected one repost preparation state input")
        val call = instructions[build] as? RegisterRangeInstruction
        val result = instructions[build + 1] as? OneRegisterInstruction
        if (build - graphStart !in 1..64 || call == null || call.startRegister != 9 || call.registerCount != 8 ||
            instructions[build + 1].opcode != Opcode.MOVE_RESULT_OBJECT || result?.registerA != 8) {
            throw PatchException("Unexpected repost preparation bounds or result")
        }
        val preparation = instructions.subList(graphStart, build + 2)
        if (preparation.any { it is OffsetInstruction || it.opcode in setOf(
                Opcode.RETURN, Opcode.RETURN_VOID, Opcode.RETURN_OBJECT, Opcode.RETURN_WIDE, Opcode.THROW,
            ) }) throw PatchException("Repost preparation is not a straight-line interval")
        // Reuse the bounded preparation and its two live inputs; keep UI guards and dispatch in place.
        owner.methods.add(ImmutableMethod(
            REPOST_OWNER, "spookdPrepareRepost", core.parameters, "LX/0KlT;",
            AccessFlags.PUBLIC.value or AccessFlags.STATIC.value, null, null,
            ImmutableMethodImplementation(source.registerCount,
                listOf<Instruction>(sessionRead, stateMove) + preparation + ImmutableInstruction11x(Opcode.RETURN_OBJECT, 8),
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
                dispatchCall.registerCount != 8 || dispatchCall.startRegister != (if (tap == direct) 19 else 0)) {
                throw PatchException("Unexpected repost dispatch registers")
            }
            val callback = if (tap == direct) {
                code.indices.singleOrNull {
                    val instruction = code[it]
                    instruction is RegisterRangeInstruction && instruction.startRegister == 17 &&
                        (instruction as? ReferenceInstruction)?.reference.toString() == "Lkotlin/jvm/functions/Function0;->invoke()Ljava/lang/Object;"
                }
            } else {
                code.indices.singleOrNull { it > 0 &&
                    (code[it - 1] as? ReferenceInstruction)?.reference.toString() == "LX/0Mna;->A07:Lkotlin/jvm/functions/Function0;" &&
                    (code[it] as? ReferenceInstruction)?.reference.toString() == "Lkotlin/jvm/functions/Function0;->invoke()Ljava/lang/Object;"
                }
            } ?: throw PatchException("Expected one plain repost optimistic callback")
            if (callback >= dispatch) throw PatchException("Repost callback is not before dispatch")
            if (tap == direct) {
                tap.replaceInstruction(dispatch, "filled-new-array/range {v19 .. v25}, [Ljava/lang/Object;")
                tap.addInstructions(dispatch + 1, """
                    move-result-object v0
                    move/from16 v1, v26
                    move-object/from16 v2, v17
                    invoke-static {v0, v1, v2}, $ACTION_CONFIRM->performCapturedRepost([Ljava/lang/Object;ILjava/lang/Object;)V
                """.trimIndent())
            } else {
                tap.replaceInstruction(dispatch, "filled-new-array/range {v0 .. v6}, [Ljava/lang/Object;")
                tap.addInstructions(dispatch + 1, """
                    move-result-object v0
                    move v1, v7
                    iget-object v2, p0, LX/0Mna;->A07:Lkotlin/jvm/functions/Function0;
                    invoke-static {v0, v1, v2}, $ACTION_CONFIRM->performCapturedRepost([Ljava/lang/Object;ILjava/lang/Object;)V
                """.trimIndent())
            }
            tap.replaceInstruction(callback, if (tap == direct)
                "invoke-static/range {p5 .. p5}, $ACTION_CONFIRM->deferRepostOptimistic(Ljava/lang/String;)Z"
                else "const/4 v1, 0x0")
            tap.addInstructionsWithLabels(callback + 1, if (tap == direct) """
                move-result v0
                if-nez v0, :repost_held
                invoke-interface/range {v17 .. v17}, Lkotlin/jvm/functions/Function0;->invoke()Ljava/lang/Object;
            """.trimIndent() else """
                invoke-static {v1}, $ACTION_CONFIRM->deferRepostOptimistic(Ljava/lang/String;)Z
                move-result v1
                if-nez v1, :repost_held
                invoke-interface {v0}, Lkotlin/jvm/functions/Function0;->invoke()Ljava/lang/Object;
            """.trimIndent(), ExternalLabel("repost_held", tap.getInstruction(callback + 1)))
        }
        val dispatch = instructions.indices.singleOrNull {
            val reference = (instructions[it] as? ReferenceInstruction)?.reference.toString()
            reference == "LX/07XV;->A0R(LX/0KlT;Lkotlin/jvm/functions/Function1;)V"
        } ?: throw PatchException("Expected one plain repost dispatch")
        core.addInstructions(dispatch, "invoke-static {v8}, $ACTION_CONFIRM->requireCapturedPostStillValid(Ljava/lang/Object;)V")
        // Approval uses the captured parent, child and index without reading the live carousel again.
        core.addInstructions(build + 2, "check-cast v8, LX/0KlT;")
        core.addInstructionsWithLabels(build, """
            invoke-static {}, $ACTION_CONFIRM->capturedRepostRequest()Ljava/lang/Object;
            move-result-object v8
            if-nez v8, :repost_snapshot
        """.trimIndent(), ExternalLabel("repost_snapshot", core.getInstruction(build + 2)))
        enableSettings("confirmReelRepost")
    }
}
