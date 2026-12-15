package app.spookd.patches.instagram.misc.counts

import app.spookd.patches.instagram.entity.decoder.MEDIA_CLASS_NAME
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.spookd.patches.instagram.utils.enableSettings
import app.spookd.patches.instagram.utils.feedUfiStateField
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resourceLiteral
import app.morphe.patcher.string
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.registersUsed
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val HIDE_COUNTS = "$PATCHES_DESCRIPTOR/counts/HideCounts;"
private const val TRUNCATE_AT = "Landroid/text/TextUtils\$TruncateAt;"
private const val FUNCTION1 = "Lkotlin/jvm/functions/Function1;"

// Feed action row state flags, by the label its toString() prints, and the HideCounts call that filters each.
private val feedCountFlags = listOf(
    ", shouldShowLikeCountInUfi=" to "showFeedLikeCount",
    ", shouldShowCommentCountInUfi=" to "showFeedCommentCount",
    ", shouldShowShareCountInUfi=" to "showFeedShareCount",
    ", shouldShowRepostCount=" to "showFeedRepostCount",
)

// The branch skips the likes-only text when the row has no likes to show.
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

// The like-count child calls the shared optional rail text builder; its int argument is the view id.
private object ReelLikeCountTextCallFingerprint : Fingerprint(
    parameters = listOf("L", "L", "L", FUNCTION1, "J", "J"),
    returnType = "L",
    filters = listOf(
        string("ufi_count"),
        resourceLiteral(ResourceType.ID, "like_count", location = MatchAfterImmediately()),
        methodCall(
            opcode = Opcode.INVOKE_DIRECT_RANGE,
            parameters = listOf(TRUNCATE_AT, "L", "L", "L") + List(3) { "Ljava/lang/String;" } +
                List(4) { FUNCTION1 } + listOf("F", "I", "J", "J", "J"),
            returnType = "L",
        ),
    ),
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
            hideFeedCounts()
            hideReelCounts()
            hideFeedLikedBy()
            hideReelLikedBy()
            enableSettings("hideCounts")
        }
    }

/** Filters each count flag right before the feed action row state stores it. */
private fun hideFeedCounts() {
    feedCountFlags.forEach { (label, call) ->
        val field = feedUfiStateField(label)
        val write = Fingerprint(
            definingClass = field.definingClass,
            name = "<init>",
            returnType = "V",
            filters = listOf(fieldAccess(reference = field, opcode = Opcode.IPUT_BOOLEAN)),
        ).matchAll(1..1).single()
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
    }
}

/** Leaves out the feed's likes row, and the likers its views line appends. */
private fun hideFeedLikedBy() {
    val row = FeedLikesRowFingerprint.matchAll(1..1).single()
    val method = row.method
    val instructions = method.implementation!!.instructions
    val branch = row.instructionMatches.last()
    // Keep the likes branch's opening instructions together for Hide like buttons in either patch order.
    val read = (branch.index + 1..minOf(branch.index + 8, instructions.size - 3)).firstOrNull {
        instructions[it].opcode == Opcode.IGET_OBJECT && instructions[it + 1].opcode == Opcode.CONST_16
    } ?: throw PatchException("Feed likes text branch not found")
    val emptyText = method.getInstruction(
        method.getInstruction<BuilderOffsetInstruction>(branch.index).target.location.index,
    )
    if (emptyText.getReference<StringReference>()?.string != "") {
        throw PatchException("Feed likes text branch does not fall back to empty text")
    }
    // The flag register is overwritten on both paths before its next read.
    val flag = branch.instruction.registersUsed.single()
    method.addInstructions(
        read + 2,
        """
        invoke-static {}, $HIDE_COUNTS->hideLikedBy()Z
        move-result v$flag
        if-nez v$flag, :empty_text
        """.trimIndent(),
        ExternalLabel("empty_text", emptyText),
    )

    val formatter = row.instructionMatches[1].methodReference
    val likers = Fingerprint(
        definingClass = formatter.definingClass,
        name = formatter.name,
        parameters = formatter.parameterTypes.map { it.toString() },
        returnType = formatter.returnType,
        filters = listOf(methodCall(smali = "Ljava/util/List;->isEmpty()Z")),
    ).matchAll(1..1).single()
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

/** Omits an optional rail child without changing the separate button builders. */
private fun hideReelCounts() {
    val text = ReelLikeCountTextCallFingerprint.matchAll(1..1).single().instructionMatches.last().methodReference
    val types = text.parameterTypes.map { it.toString() }
    val method = Fingerprint(
        definingClass = text.definingClass,
        name = text.name,
        parameters = types,
        returnType = text.returnType,
    ).matchAll(1..1).single().method
    val viewIdParameter = 1 + types.indexOf("I")
    val parameterRegisters = 1 + types.size + types.count { it == "J" || it == "D" }
    if (!AccessFlags.PRIVATE.isSet(method.accessFlags) || method.implementation!!.registerCount - parameterRegisters < 2) {
        throw PatchException("Unexpected Reel rail text builder")
    }
    method.addInstructions(
        0,
        """
        move-object/from16 v0, p1
        move/from16 v1, p$viewIdParameter
        invoke-static {v0, v1}, $HIDE_COUNTS->hideReelCount(${TRUNCATE_AT}I)Z
        move-result v0
        if-eqz v0, :keep_count
        const/4 v0, 0x0
        return-object v0
        """.trimIndent(),
        ExternalLabel("keep_count", method.getInstruction(0)),
    )
}

/**
 * Rejects the liked-by candidate while Instagram picks a Reel's social line, so it picks the next one, and
 * keeps its own liked-by fallback from being built. Both hooks only add code beside the branches that Hide
 * like buttons also hooks, so either patch can run first.
 */
private fun hideReelLikedBy() {
    val likedBy = LikedByTypeFingerprint.matchAll(1..1).single().instructionMatches.last().fieldReference
    val selector = Fingerprint(
        parameters = listOf(USER_SESSION_CLASS, MEDIA_CLASS_NAME, "L", "Ljava/lang/String;", "Ljava/lang/String;"),
        returnType = "L",
        filters = listOf(
            string("mutual_follower"),
            fieldAccess(reference = likedBy, opcode = Opcode.SGET_OBJECT),
            opcode(Opcode.IF_NE, location = MatchAfterImmediately()),
            fieldAccess(reference = likedBy, opcode = Opcode.SGET_OBJECT),
            opcode(Opcode.NEW_INSTANCE, location = MatchAfterImmediately()),
        ),
    ).matchAll(1..1).single()
    val method = selector.method
    val instructions = method.implementation!!.instructions
    val candidate = selector.instructionMatches[2]
    val nextCandidate = method.getInstruction(
        method.getInstruction<BuilderOffsetInstruction>(candidate.index).target.location.index,
    )
    val fallbackType = selector.instructionMatches[3].index
    // The fallback's eligibility check; Hide like buttons may have put its own check after it.
    val eligible = (fallbackType - 1 downTo maxOf(candidate.index + 1, fallbackType - 4)).firstOrNull {
        instructions[it].opcode == Opcode.IF_EQZ && instructions[it - 1].opcode == Opcode.MOVE_RESULT &&
            (instructions[it - 1] as OneRegisterInstruction).registerA == (instructions[it] as OneRegisterInstruction).registerA
    } ?: throw PatchException("Reel liked-by fallback gate not found")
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
    method.addInstructions(
        candidate.index + 1,
        """
        invoke-static {}, $HIDE_COUNTS->hideLikedBy()Z
        move-result v$candidateRegister
        if-nez v$candidateRegister, :next_candidate
        """.trimIndent(),
        ExternalLabel("next_candidate", nextCandidate),
    )
}
