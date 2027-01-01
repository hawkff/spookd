/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.navigation

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.PREF_CALL_DESCRIPTOR
import app.spookd.patches.instagram.utils.returnVoidIf
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.registersUsed
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val REFRESH_CONTROL = "$PATCHES_DESCRIPTOR/navigation/RefreshControl;"

// Home's scroll to top with a reason; after scrolling it reloads only when the cooldown check passes.
internal object HomeScrollToTopFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("L"),
    filters = listOf(
        string("MainFeedFragment.scrollToTopWithReason."),
        string("refresh_cooldown_ms"),
        string("pass_cooldown_check"),
    ),
)

// The alarm that reloads Home while the app is in the background.
private object HomeBackgroundRefreshAlarmFingerprint : Fingerprint(
    name = "onAlarm",
    returnType = "V",
    parameters = emptyList(),
    filters = listOf(
        string("bg_refresh_fired"),
        string("ms_since_backgrounded"),
    ),
)

private object ClipsViewerFragmentFingerprint : Fingerprint(
    filters = listOf(string("ClipsViewerFragment.onCreate:storiesController")),
)

// The Reels viewer's tab-retap handler can request a reload before it scrolls to the top.
private object ReelsTabScrollToTopFingerprint : Fingerprint(
    classFingerprint = ClipsViewerFragmentFingerprint,
    returnType = "V",
    parameters = emptyList(),
    filters = listOf(
        methodCall(smali = "Ljava/lang/Boolean;->booleanValue()Z"),
        opcode(Opcode.MOVE_RESULT, MatchAfterImmediately()),
        opcode(Opcode.IF_EQZ, MatchAfterImmediately()),
        fieldAccess(definingClass = "LX/0Aby;", name = "A0F", type = "Lkotlin/jvm/functions/Function0;",
            opcode = Opcode.IGET_OBJECT, location = MatchAfterImmediately()),
        methodCall(smali = "LX/0Abx;->A02(Z)Z"),
    ),
)

// Both options use the same tap handler. Install it once even when both patches are selected.
internal val reelsTabActionPatch = patch {
    dependsOn(settingsPatch)

    execute {
        // A selected tab can fetch another Reel in Guw or Hvj without reaching scroll-to-top.
        // Leave the nested back stack pop alone and stop before the first fragment callback.
        val retap = Fingerprint(
            definingClass = "LX/01vN;", name = "A00", returnType = "V",
            parameters = listOf("Landroidx/fragment/app/Fragment;"),
            filters = listOf(
                fieldAccess(smali = "LX/01vN;->A02:LX/05pY;", opcode = Opcode.IGET_OBJECT),
                methodCall(smali = "Lcom/instagram/mainactivity/InstagramMainActivity;->A2u(LX/05pY;)V"),
                opcode(Opcode.CONST_4, MatchAfterImmediately()),
                opcode(Opcode.IF_EQZ, MatchAfterImmediately()),
                opcode(Opcode.IF_NEZ, MatchAfterImmediately()),
                methodCall(smali = "LX/0Avo;->Guw()Z"),
                methodCall(smali = "LX/0Awm;->Hvj()V"),
                methodCall(smali = "LX/0NiA;->H9u()V"),
            ),
        ).match()
        val tab = retap.instructionMatches.first().instruction.registersUsed.first()
        require(tab == retap.instructionMatches[1].instruction.registersUsed.last())
        retap.method.returnVoidIf(
            "invoke-static {v$tab}, $REFRESH_CONTROL->blockReelsRetap(Ljava/lang/Object;)Z",
            "t0", "spookd_native_retap", retap.instructionMatches[4].index,
        )

        ReelsTabScrollToTopFingerprint.let {
            val result = it.instructionMatches[1].getInstruction<OneRegisterInstruction>()
            val branch = it.instructionMatches[2]
            val refresh = branch.getInstruction<OneRegisterInstruction>().registerA
            if (refresh != result.registerA || refresh > 15) throw PatchException("Unexpected Reels tab reload register")
            it.method.addInstructions(
                branch.index,
                """
                invoke-static {v$refresh}, $REFRESH_CONTROL->allowReelsTabRefresh(Z)Z
                move-result v$refresh
                """.trimIndent(),
            )
            if (it.method.implementation!!.registerCount < 2) throw PatchException("Reels tab tap has no free register")
            it.method.returnVoidIf("$PREF_CALL_DESCRIPTOR->strictReelsLimit()Z", "v0", "spookd_retap")
        }
    }
}

@Suppress("unused")
val refreshControlPatch =
    patch(
        name = "Refresh controls",
        description = "Adds options to stop Home and Reels from reloading when you tap their tab again, " +
            "and Home from reloading while the app is in the background.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(reelsTabActionPatch)

        execute {
            HomeScrollToTopFingerprint.let {
                val method = it.method
                val check = it.instructionMatches[2].index - 1
                val branch = method.implementation!!.instructions[check]
                if (branch.opcode != Opcode.IF_EQZ) throw PatchException("Home reload check not found")
                val refresh = (branch as OneRegisterInstruction).registerA
                // The reason is p1, the last register of this one-parameter instance method.
                val reason = method.implementation!!.registerCount - 1
                if (refresh > 15 || reason > 15) throw PatchException("Home reload check uses high registers")
                method.addInstructions(
                    check,
                    """
                    invoke-static {v$refresh, p1}, $REFRESH_CONTROL->allowHomeScrollRefresh(ZLjava/lang/Object;)Z
                    move-result v$refresh
                    """.trimIndent(),
                )

                // Before that check a shown New posts pill opens instead: an own field, null-checked, opened by its class's static.
                val instructions = method.implementation!!.instructions
                val pillRead = (0 until check).firstOrNull { i ->
                    val pill = ((instructions[i] as? ReferenceInstruction)?.reference as? FieldReference)
                        ?.takeIf { instructions[i].opcode == Opcode.IGET_OBJECT && it.definingClass == method.definingClass }
                        ?: return@firstOrNull false
                    val register = (instructions[i] as OneRegisterInstruction).registerA
                    val nullCheck = instructions.getOrNull(i + 1)
                    nullCheck?.opcode == Opcode.IF_EQZ && (nullCheck as OneRegisterInstruction).registerA == register &&
                        (i + 2..minOf(i + 12, check - 1)).any { j ->
                            val open = (instructions[j] as? ReferenceInstruction)?.reference as? MethodReference
                            instructions[j].opcode == Opcode.INVOKE_STATIC && open?.definingClass == pill.type &&
                                open?.parameterTypes?.firstOrNull()?.toString() == pill.type &&
                                instructions.getOrNull(j + 1)?.opcode == Opcode.RETURN_VOID
                        }
                } ?: throw PatchException("Home New posts pill check not found")
                val pillRegister = (instructions[pillRead] as OneRegisterInstruction).registerA
                val pillType = ((instructions[pillRead] as ReferenceInstruction).reference as FieldReference).type
                if (pillRegister > 15) throw PatchException("Home New posts pill check uses a high register")
                method.addInstructions(
                    pillRead + 1,
                    """
                    invoke-static {v$pillRegister, p1}, $REFRESH_CONTROL->homeScrollNewPostsPill(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
                    move-result-object v$pillRegister
                    check-cast v$pillRegister, $pillType
                    """.trimIndent(),
                )
            }

            HomeBackgroundRefreshAlarmFingerprint.method.apply {
                if (implementation!!.registerCount < 2) throw PatchException("Home background refresh has no free register")
                addInstructions(
                    0,
                    """
                    invoke-static {}, $REFRESH_CONTROL->allowHomeBackgroundRefresh()Z
                    move-result v0
                    if-nez v0, :refresh_allowed
                    return-void
                    """.trimIndent(),
                    ExternalLabel("refresh_allowed", getInstruction(0)),
                )
            }

            enableSettings("refreshControls")
        }
    }
