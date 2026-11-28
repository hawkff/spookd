package app.spookd.patches.instagram.misc.counts

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.misc.story.uniqueMatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import app.spookd.patches.instagram.utils.feedUfiStateField
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.findFreeRegister
import app.morphe.patcher.util.registersUsed
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.util.addInstructionsAtControlFlowLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction

private const val HIDE_COUNTS = "$PATCHES_DESCRIPTOR/counts/HideCounts;"
private const val TRUNCATE_AT = "Landroid/text/TextUtils\$TruncateAt;"

// Feed action row state flags, by the label its toString() prints, and the HideCounts call that filters each.
private val feedCountFlags = listOf(
    ", shouldShowLikeCountInUfi=" to "showFeedLikeCount",
    ", shouldShowCommentCountInUfi=" to "showFeedCommentCount",
    ", shouldShowShareCountInUfi=" to "showFeedShareCount",
    ", shouldShowRepostCount=" to "showFeedRepostCount",
)

// The feed summary row; the branch matched last is taken when the row shows likes.
private object FeedLikesRowFingerprint : Fingerprint(
    parameters = listOf("L"),
    returnType = "L",
    filters = listOf(
        string("row_feed_textview_likes"),
        methodCall(
            opcode = Opcode.INVOKE_STATIC,
            parameters = listOf("Landroid/content/Context;", "L", "L", "Ljava/lang/String;"),
            returnType = "Ljava/lang/CharSequence;",
        ),
        opcode(Opcode.MOVE_RESULT_OBJECT, location = MatchAfterImmediately()),
        opcode(Opcode.GOTO_16, location = MatchAfterImmediately()),
        fieldAccess(type = "Z", opcode = Opcode.IGET_BOOLEAN, location = MatchAfterImmediately()),
        opcode(Opcode.IF_EQZ, location = MatchAfterImmediately()),
    ),
)

// Builds every text of the Reels action rail; its int argument is the text's view id.
private object ReelRailTextFingerprint : Fingerprint(
    returnType = "L",
    filters = listOf(string("android_purge_26_q2_ClipsUfiComponent_getUFITextComponent")),
)

// The social line type enum's liked-by constant.
private object LikedByTypeFingerprint : Fingerprint(
    name = "<clinit>",
    filters = listOf(
        string("EFFECT_USED_BY_FRIENDS"),
        string("liked_by"),
        string("LIKED_BY", location = MatchAfterImmediately()),
        methodCall(name = "<init>", parameters = listOf("Ljava/lang/String;", "I", "Ljava/lang/String;")),
        fieldAccess(opcode = Opcode.SPUT_OBJECT, location = MatchAfterImmediately()),
    ),
)

@Suppress("unused")
val hideCountsPatch =
    patch(
        name = "Hide counts",
        description = "Adds an option to hide the like, comment, repost, share and save counts next to the buttons of feed posts and Reels.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            val feed = hideFeedCounts()
            val reels = hideReelCounts()
            // Liked-by lines only follow the counts they belong with.
            if (feed) hideFeedLikedBy()
            if (reels) hideReelLikedBy()
            if (feed || reels) enableSettings("hideCounts")
        }
    }

/** Filters each count flag right before the feed action row state stores it. */
private fun hideFeedCounts(): Boolean = feedCountFlags.count { (label, call) ->
    val field = runCatching { feedUfiStateField(label) }.getOrNull() ?: return@count false
    val write = Fingerprint(
        returnType = field.definingClass,
        filters = listOf(fieldAccess(reference = field, opcode = Opcode.IPUT_BOOLEAN)),
    ).uniqueMatch() ?: return@count false
    val index = write.instructionMatches.first().index
    val flag = write.method.getInstruction(index).registersUsed.first()
    // At the label, so other patches that branch to this store still pass through.
    write.method.addInstructionsAtControlFlowLabel(
        index,
        """
        invoke-static/range {v$flag .. v$flag}, $HIDE_COUNTS->$call(Z)Z
        move-result v$flag
        """.trimIndent(),
    )
    true
} > 0

/** Leaves out the feed's likes row, and the likers its views line appends. */
private fun hideFeedLikedBy() {
    val row = FeedLikesRowFingerprint.uniqueMatch() ?: return
    val method = row.method
    val instructions = method.implementation!!.instructions
    val branch = row.instructionMatches.last().index
    // The likes branch starts by reading its state; Hide like buttons may have put its own check first.
    val read = (branch + 1..minOf(branch + 8, instructions.size - 3)).firstOrNull {
        instructions[it].opcode == Opcode.IGET_OBJECT && instructions[it + 1].opcode == Opcode.CONST_16
    } ?: return
    val at = read + 2
    val scratch = runCatching { method.findFreeRegister(at) }.getOrNull()?.takeIf { it <= 255 } ?: return
    method.addInstructionsWithLabels(
        at,
        """
        invoke-static {}, $HIDE_COUNTS->hideLikedBy()Z
        move-result v$scratch
        if-eqz v$scratch, :keep_likes
        const/16 v$scratch, 0x0
        return-object v$scratch
        """.trimIndent(),
        ExternalLabel("keep_likes", method.getInstruction(at)),
    )

    val formatter = row.instructionMatches[1].methodReference
    val likers = Fingerprint(
        definingClass = formatter.definingClass,
        name = formatter.name,
        parameters = formatter.parameterTypes.map { it.toString() },
        returnType = formatter.returnType,
        filters = listOf(methodCall(smali = "Ljava/util/List;->isEmpty()Z")),
    ).uniqueMatch() ?: return
    val isEmpty = likers.instructionMatches.first()
    val list = isEmpty.instruction.registersUsed.single()
    likers.method.addInstructionsAtControlFlowLabel(
        isEmpty.index,
        """
        invoke-static/range {v$list .. v$list}, $HIDE_COUNTS->likers(Ljava/util/List;)Ljava/util/List;
        move-result-object v$list
        """.trimIndent(),
    )
}

/** Returns no text from the Reels rail text builder for a hidden count. */
private fun hideReelCounts(): Boolean {
    val method = ReelRailTextFingerprint.uniqueMatch()?.method ?: return false
    val types = method.parameterTypes.map { it.toString() }
    if (AccessFlags.STATIC.isSet(method.accessFlags) || types.firstOrNull() != TRUNCATE_AT || types.count { it == "I" } != 1) {
        return false
    }
    val viewId = 1 + types.takeWhile { it != "I" }.sumOf { if (it == "J" || it == "D") 2 else 1 }
    val parameterRegisters = 1 + types.sumOf { if (it == "J" || it == "D") 2 else 1 }
    if (method.implementation!!.registerCount - parameterRegisters < 2) return false
    method.addInstructionsWithLabels(
        0,
        """
        move-object/from16 v0, p1
        move/from16 v1, p$viewId
        invoke-static {v0, v1}, $HIDE_COUNTS->hideReelCount(${TRUNCATE_AT}I)Z
        move-result v0
        if-eqz v0, :keep_count
        const/4 v0, 0x0
        return-object v0
        """.trimIndent(),
        ExternalLabel("keep_count", method.getInstruction(0)),
    )
    return true
}

/**
 * Rejects the liked-by candidate while Instagram picks a Reel's social line, so it picks the next one, and
 * keeps its own liked-by fallback from being built. Both hooks only add code beside the branches that Hide
 * like buttons also hooks, so either patch can run first.
 */
private fun hideReelLikedBy() {
    val likedBy = LikedByTypeFingerprint.uniqueMatch()?.instructionMatches?.last()?.fieldReference ?: return
    val selector = Fingerprint(
        returnType = "L",
        filters = listOf(
            string("android_purge_26_q3_MediaSocialContextViewUtil_getClipsViewerSocialContextModelFromMedia"),
            fieldAccess(reference = likedBy, opcode = Opcode.SGET_OBJECT),
            opcode(Opcode.IF_NE, location = MatchAfterImmediately()),
        ),
    ).uniqueMatch() ?: return
    val method = selector.method
    val instructions = method.implementation!!.instructions
    val candidate = selector.instructionMatches.last()
    val nextCandidate = method.getInstruction(
        method.getInstruction<BuilderOffsetInstruction>(candidate.index).target.location.index,
    )
    val fallbackType = instructions.indices.firstOrNull {
        it + 1 < instructions.size && instructions[it].opcode == Opcode.SGET_OBJECT &&
            (instructions[it] as ReferenceInstruction).reference == likedBy &&
            instructions[it + 1].opcode == Opcode.NEW_INSTANCE
    } ?: return
    // The fallback's eligibility check; Hide like buttons may have put its own check after it.
    val eligible = (fallbackType - 1 downTo maxOf(1, fallbackType - 4)).firstOrNull {
        instructions[it].opcode == Opcode.IF_EQZ && instructions[it - 1].opcode == Opcode.MOVE_RESULT &&
            (instructions[it - 1] as OneRegisterInstruction).registerA == (instructions[it] as OneRegisterInstruction).registerA
    } ?: return
    if (eligible <= candidate.index) return
    val eligibleRegister = (instructions[eligible] as OneRegisterInstruction).registerA
    val candidateRegister = candidate.instruction.registersUsed.first()

    // The later hook first, so the candidate branch keeps its index.
    method.addInstructionsAtControlFlowLabel(
        eligible,
        """
        invoke-static/range {v$eligibleRegister .. v$eligibleRegister}, $HIDE_COUNTS->showLikedBy(Z)Z
        move-result v$eligibleRegister
        """.trimIndent(),
    )
    // Past the type check the candidate register is overwritten on both paths, as Hide like buttons relies on too.
    method.addInstructionsWithLabels(
        candidate.index + 1,
        """
        invoke-static {}, $HIDE_COUNTS->hideLikedBy()Z
        move-result v$candidateRegister
        if-nez v$candidateRegister, :next_candidate
        """.trimIndent(),
        ExternalLabel("next_candidate", nextCandidate),
    )
}
