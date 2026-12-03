/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.confirm

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.InstructionLocation.MatchAfterWithin
import app.morphe.patcher.checkCast
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.literal
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.spookd.patches.instagram.utils.enableSettings
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

// The feed repost button and the story heart share this view class, but not a listener.
private const val UFI_BUTTON = "Lcom/instagram/ui/widget/bouncyufibutton/IgBouncyUfiButtonImageView;"
private const val VIEW = "Landroid/view/View;"
private const val CLICK_LISTENER = "Landroid/view/View\$OnClickListener;"
private const val STORY_HEART = "LX/0ECn;"
private const val STORY_HEART_CLICK = "LX/0BRH;"
private const val STORY_HEART_PRESENTER = "LX/0DnX;"
private const val STORY_PRESENTER_BASE = "LX/0Jg4;"
private const val STORY_VIEW_MODEL = "LX/0ClU;"
private const val STORY_ITEM_MODEL = "LX/0EgR;"
private const val REEL_ITEM = "Lcom/instagram/model/reels/ReelItem;"
private const val OBJECT = "Ljava/lang/Object;"

private fun hookStoryLikeClick(): Boolean {
    // The concrete component registers case 6 on toolbar_like_button, not the sponsored stub.
    val constructor = Fingerprint(
        name = "<init>", definingClass = STORY_HEART, returnType = "V",
        filters = listOf(
            literal(0x7f0b4391),
            literal(6),
            methodCall(smali = "$STORY_HEART_CLICK-><init>(${OBJECT}I)V", opcode = Opcode.INVOKE_DIRECT),
            methodCall(smali = "LX/01vM;->A00($CLICK_LISTENER$VIEW)V", opcode = Opcode.INVOKE_STATIC,
                location = MatchAfterImmediately()),
        ),
    ).matchAllOrNull()?.singleOrNull() ?: return false
    val install = constructor.instructionMatches.last().getInstruction<FiveRegisterInstruction>()
    val newListener = constructor.instructionMatches[2].getInstruction<FiveRegisterInstruction>()
    val case = constructor.instructionMatches[1].getInstruction<OneRegisterInstruction>()
    if (newListener.registerCount != 3 || newListener.registerC != install.registerC || newListener.registerD != 11 ||
        newListener.registerE != case.registerA || install.registerCount != 2 || install.registerD != 3
    ) return false

    val click = Fingerprint(
        name = "onClick", definingClass = STORY_HEART_CLICK, returnType = "V", parameters = listOf(VIEW),
        filters = listOf(
            literal(0xbb5f319),
            methodCall(smali = "LX/05OM;->A05(I)I", location = MatchAfterImmediately()),
            opcode(Opcode.MOVE_RESULT, location = MatchAfterImmediately()),
            fieldAccess(definingClass = STORY_HEART_CLICK, name = "A00", type = OBJECT,
                opcode = Opcode.IGET_OBJECT, location = MatchAfterImmediately()),
            checkCast(STORY_HEART, location = MatchAfterImmediately()),
        ),
    ).matchAllOrNull()?.singleOrNull() ?: return false
    val presenterBind = Fingerprint(
        name = "A0R", definingClass = STORY_PRESENTER_BASE, returnType = "V", parameters = listOf(STORY_ITEM_MODEL),
        filters = listOf(
            checkCast(STORY_HEART_PRESENTER),
            fieldAccess(definingClass = STORY_PRESENTER_BASE, name = "A00", type = STORY_ITEM_MODEL, opcode = Opcode.IPUT_OBJECT,
                location = MatchAfterWithin(3)),
        ),
    ).matchAllOrNull()?.singleOrNull() ?: return false
    val componentBind = Fingerprint(
        name = "A0A", definingClass = "LX/0Jg6;", returnType = "V", parameters = listOf(OBJECT, OBJECT),
        filters = listOf(
            checkCast(STORY_HEART),
            fieldAccess(definingClass = STORY_HEART, name = "A00", type = STORY_VIEW_MODEL, opcode = Opcode.IPUT_OBJECT),
        ),
    ).matchAllOrNull()?.singleOrNull() ?: return false
    val liked = Fingerprint(
        name = "A0W", definingClass = STORY_HEART_PRESENTER, returnType = "Z", parameters = emptyList(),
        filters = listOf(fieldAccess(definingClass = STORY_ITEM_MODEL, type = REEL_ITEM, opcode = Opcode.IGET_OBJECT)),
    ).matchAllOrNull()?.singleOrNull()?.method ?: return false

    val clickMethod = click.method
    val implementation = clickMethod.implementation ?: return false
    val origin = click.instructionMatches[3].getInstruction<TwoRegisterInstruction>()
    if (implementation.registerCount != 22 || origin.registerB != 3 || origin.registerA != 8 ||
        !AccessFlags.STATIC.isSet(componentBind.method.accessFlags) ||
        AccessFlags.STATIC.isSet(presenterBind.method.accessFlags) || AccessFlags.STATIC.isSet(clickMethod.accessFlags) ||
        AccessFlags.STATIC.isSet(liked.accessFlags) || !AccessFlags.PUBLIC.isSet(liked.accessFlags)
    ) return false

    val start = click.instructionMatches.first().index
    val nativeStart = clickMethod.getInstruction(start)
    clickMethod.addInstructionsWithLabels(
        start,
        """
        invoke-static {}, $ACTION_CONFIRM->shouldCheckStoryLikeClick()Z
        move-result v4
        if-eqz v4, :story_native
        move-object/from16 v4, p1
        move-object v5, v3
        iget-object v6, v5, $STORY_HEART_CLICK->A00:$OBJECT
        check-cast v6, $STORY_HEART
        iget-object v12, v6, $STORY_HEART->A08:$UFI_BUTTON
        if-ne v4, v12, :story_native
        const/4 v7, 0x0
        const/4 v8, 0x0
        const/4 v9, 0x0
        const/4 v10, 0x0
        const/4 v11, 0x0
        iget-object v7, v6, LX/0Lgt;->A00:$OBJECT
        instance-of v12, v7, $STORY_HEART_PRESENTER
        if-eqz v12, :story_check
        check-cast v7, $STORY_HEART_PRESENTER
        iget-object v8, v6, $STORY_HEART->A06:$USER_SESSION_CLASS
        iget-object v9, v6, $STORY_HEART->A00:$STORY_VIEW_MODEL
        iget-object v12, v7, $STORY_HEART_PRESENTER->A02:$USER_SESSION_CLASS
        if-ne v8, v12, :story_check
        iget-object v12, v7, $STORY_PRESENTER_BASE->A00:$STORY_ITEM_MODEL
        if-eqz v12, :story_check
        iget-object v12, v12, $STORY_ITEM_MODEL->A05:$REEL_ITEM
        if-eqz v12, :story_check
        iget-object v13, v12, $REEL_ITEM->A1B:Lcom/instagram/feed/media/Media;
        if-eqz v13, :story_check
        iget-object v13, v12, $REEL_ITEM->A1I:Ljava/lang/Integer;
        sget-object v14, LX/0007;->A01:Ljava/lang/Integer;
        if-ne v13, v14, :story_check
        invoke-virtual {v7}, $liked
        move-result v11
        move-object v10, v12
        goto :story_check
        move-exception v13
        :story_check
        invoke-static/range {v4 .. v11}, $ACTION_CONFIRM->allowStoryLikeClick($VIEW$CLICK_LISTENER$OBJECT$OBJECT$OBJECT$OBJECT${OBJECT}Z)Z
        move-result v4
        if-nez v4, :story_native
        return-void
        """.trimIndent(),
        ExternalLabel("story_native", nativeStart),
    )
    // Exceptions while reading the binding or repository leave the item null (unverified).
    val added = implementation.instructions.subList(start, nativeStart.location.index)
    val presenterCheck = added.indexOfFirst { it.opcode == Opcode.INSTANCE_OF }
    val likedRead = added.indexOfFirst { it.opcode == Opcode.INVOKE_VIRTUAL }
    implementation.addCatch(
        added[presenterCheck - 1].location.addNewLabel(),
        added[likedRead + 2].location.addNewLabel(),
        added.single { it.opcode == Opcode.MOVE_EXCEPTION }.location.addNewLabel(),
    )
    for (bind in listOf(presenterBind, componentBind)) {
        val store = bind.instructionMatches.last()
        val receiver = store.getInstruction<TwoRegisterInstruction>().registerB
        bind.method.addInstruction(store.index + 1, "invoke-static {v$receiver}, $ACTION_CONFIRM->onStoryLikeRebind($OBJECT)V")
    }
    return true
}

@Suppress("unused")
val confirmUfiButtonPatch =
    patch(
        name = "Confirm feed reposts and story likes",
        description = "Adds an option to ask before reposting a post from the feed or liking a story with its heart.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            val added = addConfirmedPerformClick(
                UFI_BUTTON,
                """
                invoke-static {p0}, $ACTION_CONFIRM->allowUfiClick(Landroid/view/View;)Z
                move-result v0
                """,
            )
            if (!added) return@execute
            enableSettings("confirmFeedRepost")
            if (hookStoryLikeClick()) enableSettings("confirmStoryLike")
        }
    }
