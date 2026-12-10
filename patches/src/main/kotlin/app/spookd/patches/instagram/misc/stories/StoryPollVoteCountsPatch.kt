/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.stories

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.Match
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.util.findInstructionIndicesReversed
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val POLL_VOTE_COUNTS = "$PATCHES_DESCRIPTOR/story/StoryPollVoteCounts;"
private const val RUNNABLE = "Ljava/lang/Runnable;"

// Reads each option's vote count from a poll's tallies, adding the viewer's own vote; percentages are made from it.
private object PollVoteCountsFingerprint : Fingerprint(
    returnType = "[I",
    parameters = listOf(USER_SESSION_CLASS, "Ljava/lang/Integer;", "Ljava/lang/String;", "Ljava/util/List;", "Z"),
    strings = listOf("itas-android"),
)

// After a vote on a two-option poll, hands the new percentages to the poll drawable.
private object ShowTwoOptionPollResultsFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(USER_SESSION_CLASS, RUNNABLE),
    filters = listOf(
        string("null cannot be cast to non-null type com.instagram.creation.capture.assetpicker.drawable.PollingDrawable"),
        methodCall(parameters = listOf("[I"), returnType = "V"),
    ),
)

// After a vote on a multi-option poll, sets each option row to its percentage.
private fun showMultiOptionPollResultsFingerprint(pollMathClass: String) = Fingerprint(
    returnType = "V",
    parameters = listOf(USER_SESSION_CLASS, RUNNABLE),
    filters = listOf(
        methodCall(definingClass = pollMathClass, returnType = "[I"),
        methodCall(parameters = listOf("Ljava/util/List;", "I"), returnType = "Ljava/lang/Object;"),
        methodCall(parameters = listOf(RUNNABLE, "I"), returnType = "V"),
    ),
)

/** Adds the count to both labels the two-option poll drawable builds from its percentages; false changes nothing. */
private fun hookTwoOptionPoll(results: Match): Boolean {
    val setPercents = results.instructionMatches[1].methodReference
    val drawable = setPercents.definingClass
    val setPercentsMethod = Fingerprint(
        definingClass = drawable, name = setPercents.name, parameters = listOf("[I"), returnType = "V",
    ).method
    val buildLabel = setPercentsMethod.findInstructionIndicesReversed(
        methodCall(definingClass = drawable, parameters = listOf("I"), opcode = Opcode.INVOKE_DIRECT),
    ).map { setPercentsMethod.getInstruction(it).getReference<MethodReference>()!! }
        .distinctBy { it.toString() }
        .singleOrNull() ?: return false
    val buildLabelMethod = Fingerprint(
        definingClass = drawable, name = buildLabel.name, parameters = listOf("I"), returnType = buildLabel.returnType,
    ).method
    val labelText = buildLabelMethod.findInstructionIndicesReversed(
        methodCall(definingClass = "Landroid/content/res/Resources;", name = "getString"),
    ).singleOrNull() ?: return false
    val result = buildLabelMethod.getInstruction(labelText + 1)
    if (result.opcode != Opcode.MOVE_RESULT_OBJECT) return false
    val label = (result as OneRegisterInstruction).registerA

    buildLabelMethod.addInstructions(
        labelText + 2,
        """
        invoke-static/range {v$label .. v$label}, $POLL_VOTE_COUNTS->label(Ljava/lang/String;)Ljava/lang/String;
        move-result-object v$label
        """.trimIndent(),
    )
    setPercentsMethod.addInstruction(0, "invoke-static/range {p1 .. p1}, $POLL_VOTE_COUNTS->startLabels([I)V")
    return true
}

// Binds a multi-option poll sticker; for a poll voted on earlier it sets each option row to its percentage.
private fun multiOptionPollBindFingerprint(setPercent: MethodReference) = Fingerprint(
    returnType = "V",
    filters = listOf(
        string("optionList"),
        methodCall(definingClass = setPercent.definingClass, name = setPercent.name, parameters = listOf(RUNNABLE, "I")),
    ),
)

/** Each place in [method] that sets an option row's percentage, with the hook to add after it; null when one has an unexpected shape. */
private fun planOptionCountHooks(method: MutableMethod, setPercent: MethodReference): List<Pair<Int, String>>? {
    val calls = method.findInstructionIndicesReversed(
        methodCall(
            definingClass = setPercent.definingClass, name = setPercent.name,
            parameters = listOf(RUNNABLE, "I"), returnType = "V",
        ),
    )
    if (calls.isEmpty()) return null
    return calls.map { callIndex ->
        val call = method.getInstruction(callIndex) as? FiveRegisterInstruction ?: return null
        val row = call.registerC
        val percent = call.registerE
        // The row comes from Instagram's lookup in its row list by option index, a few instructions earlier.
        val lookup = (callIndex - 1 downTo maxOf(0, callIndex - 16)).firstOrNull { i ->
            val reference = method.getInstruction(i).getReference<MethodReference>() ?: return@firstOrNull false
            reference.returnType == "Ljava/lang/Object;" &&
                reference.parameterTypes.map { it.toString() } == listOf("Ljava/util/List;", "I")
        } ?: return null
        val index = (method.getInstruction(lookup) as? FiveRegisterInstruction)?.registerD ?: return null
        val cast = method.getInstruction(lookup + 2)
        if (cast.opcode != Opcode.CHECK_CAST || (cast as OneRegisterInstruction).registerA != row) return null
        if (listOf(row, index, percent).any { it > 0xf }) return null
        callIndex + 1 to "invoke-static {v$row, v$index, v$percent}, $POLL_VOTE_COUNTS->showOptionCount(Ljava/lang/Object;II)V"
    }
}

/**
 * Adds the count to each option row of a multi-option poll as its percentage is set, right after a vote
 * and when a poll voted on earlier is shown again; false changes nothing.
 */
private fun hookMultiOptionPoll(results: Match): Boolean {
    val setPercent = results.instructionMatches[2].methodReference
    val bind = multiOptionPollBindFingerprint(setPercent).matchOrNull()?.method ?: return false
    val hooks = listOf(results.method, bind).map { method ->
        method to (planOptionCountHooks(method, setPercent) ?: return false)
    }
    // A plain insert keeps Instagram's skip for rows without a percentage jumping past the hook.
    hooks.forEach { (method, inserts) -> inserts.forEach { (index, smali) -> method.addInstruction(index, smali) } }
    return true
}

@Suppress("unused")
val storyPollVoteCountsPatch =
    patch(
        name = "Show poll vote counts",
        description = "Adds an option to show how many people picked each option on story polls.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            val counts = PollVoteCountsFingerprint.matchOrNull()?.method ?: return@execute
            // Each poll layout is optional; without either one the switch would do nothing.
            val twoOption = ShowTwoOptionPollResultsFingerprint.matchOrNull()
                ?.let { runCatching { hookTwoOptionPoll(it) }.onFailure { logSkip("yes/no", it) }.getOrDefault(false) } ?: false
            val multiOption = showMultiOptionPollResultsFingerprint(counts.definingClass).matchOrNull()
                ?.let { runCatching { hookMultiOptionPoll(it) }.onFailure { logSkip("multi-option", it) }.getOrDefault(false) } ?: false
            if (!twoOption && !multiOption) return@execute

            counts.instructions
                .withIndex()
                .filter { it.value.opcode == Opcode.RETURN_OBJECT }
                .map { it.index to (it.value as OneRegisterInstruction).registerA }
                .reversed()
                .forEach { (index, register) ->
                    counts.addInstructionsAtControlFlowLabel(
                        index,
                        "invoke-static/range {v$register .. v$register}, $POLL_VOTE_COUNTS->rememberCounts([I)V",
                    )
                }
            enableSettings("storyPollVoteCounts")
        }
    }

private fun logSkip(layout: String, error: Throwable) =
    java.util.logging.Logger.getLogger("StoryPollVoteCounts")
        .warning("Skipping $layout poll counts: $error")
