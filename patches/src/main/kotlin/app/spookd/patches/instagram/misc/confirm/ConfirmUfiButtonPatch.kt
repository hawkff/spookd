/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.confirm

import app.spookd.patches.instagram.entity.decoder.MEDIA_CLASS_NAME
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.InstructionLocation.MatchAfterWithin
import app.morphe.patcher.checkCast
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.literal
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableField.Companion.toMutable
import app.morphe.patcher.util.registersUsed
import app.morphe.patcher.util.smali.ExternalLabel
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PREF_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.spookd.patches.instagram.utils.enableSettings
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.immutable.ImmutableField

// The feed repost button and the story heart share this view class, but not a listener.
private const val UFI_BUTTON = "Lcom/instagram/ui/widget/bouncyufibutton/IgBouncyUfiButtonImageView;"
private const val VIEW = "Landroid/view/View;"
private const val CLICK_LISTENER = "Landroid/view/View\$OnClickListener;"
private const val STORY_HEART = "LX/01V7;"
private const val STORY_HEART_CLICK = "LX/0S4W;"
private const val STORY_HEART_PRESENTER = "LX/0KBp;"
private const val STORY_PRESENTER_BASE = "LX/0KPn;"
private const val STORY_VIEW_MODEL = "LX/024o;"
private const val STORY_ITEM_MODEL = "LX/0JZN;"
private const val REEL_ITEM = "Lcom/instagram/model/reels/ReelItem;"
private const val OBJECT = "Ljava/lang/Object;"

private fun hookStoryLikeClick(): Boolean {
    // The concrete component registers case 4 on toolbar_like_button, not the sponsored stub.
    val constructor = Fingerprint(
        name = "<init>", definingClass = STORY_HEART, returnType = "V",
        filters = listOf(
            literal(0x7f0b43c4),
            literal(4),
            methodCall(smali = "$STORY_HEART_CLICK-><init>(${OBJECT}I)V", opcode = Opcode.INVOKE_DIRECT),
            methodCall(smali = "LX/01vR;->A00($CLICK_LISTENER$VIEW)V", opcode = Opcode.INVOKE_STATIC,
                location = MatchAfterImmediately()),
        ),
    ).matchAllOrNull()?.singleOrNull() ?: return false
    val install = constructor.instructionMatches.last().getInstruction<FiveRegisterInstruction>()
    val newListener = constructor.instructionMatches[2].getInstruction<FiveRegisterInstruction>()
    val case = constructor.instructionMatches[1].getInstruction<OneRegisterInstruction>()
    if (newListener.registerCount != 3 || newListener.registerC != install.registerC || newListener.registerD != 12 ||
        newListener.registerE != case.registerA || install.registerCount != 2 || install.registerD != 3
    ) return false

    val click = Fingerprint(
        name = "onClick", definingClass = STORY_HEART_CLICK, returnType = "V", parameters = listOf(VIEW),
        filters = listOf(
            literal(0xbb5f319),
            methodCall(smali = "LX/049d;->A05(I)I", location = MatchAfterImmediately()),
            opcode(Opcode.MOVE_RESULT, location = MatchAfterImmediately()),
            fieldAccess(definingClass = STORY_HEART_CLICK, name = "A00", type = OBJECT,
                opcode = Opcode.IGET_OBJECT, location = MatchAfterImmediately()),
            checkCast(STORY_HEART, location = MatchAfterImmediately()),
        ),
    ).matchAllOrNull()?.singleOrNull() ?: return false
    val presenterBind = Fingerprint(
        name = "A0P", definingClass = STORY_PRESENTER_BASE, returnType = "V", parameters = listOf(STORY_ITEM_MODEL),
        filters = listOf(
            checkCast(STORY_HEART_PRESENTER),
            fieldAccess(definingClass = STORY_PRESENTER_BASE, name = "A00", type = STORY_ITEM_MODEL, opcode = Opcode.IPUT_OBJECT,
                location = MatchAfterWithin(3)),
        ),
    ).matchAllOrNull()?.singleOrNull() ?: return false
    val componentBind = Fingerprint(
        name = "A0R", definingClass = STORY_HEART, returnType = "V", parameters = listOf(OBJECT),
        filters = listOf(
            checkCast(STORY_VIEW_MODEL),
            fieldAccess(definingClass = STORY_HEART, name = "A00", type = STORY_VIEW_MODEL, opcode = Opcode.IPUT_OBJECT),
        ),
    ).matchAllOrNull()?.singleOrNull() ?: return false
    val liked = Fingerprint(
        name = "A0U", definingClass = STORY_HEART_PRESENTER, returnType = "Z", parameters = emptyList(),
        filters = listOf(fieldAccess(definingClass = STORY_ITEM_MODEL, type = REEL_ITEM, opcode = Opcode.IGET_OBJECT)),
    ).matchAllOrNull()?.singleOrNull()?.method ?: return false

    val produce = Fingerprint(
        name = "A0Q", definingClass = STORY_HEART_PRESENTER, returnType = STORY_VIEW_MODEL, parameters = emptyList(),
        filters = listOf(
            opcode(Opcode.MOVE_OBJECT_FROM16),
            fieldAccess(definingClass = STORY_PRESENTER_BASE, name = "A00", type = STORY_ITEM_MODEL,
                opcode = Opcode.IGET_OBJECT, location = MatchAfterImmediately()),
        ),
    ).matchAllOrNull()?.singleOrNull() ?: return false
    val modelEquals = Fingerprint(
        name = "equals", definingClass = STORY_VIEW_MODEL, returnType = "Z", parameters = listOf(OBJECT),
        filters = listOf(checkCast(STORY_VIEW_MODEL)),
    ).matchAllOrNull()?.singleOrNull() ?: return false

    val producer = produce.method
    val producerCode = producer.implementation ?: return false
    val receiverCopy = produce.instructionMatches[0].getInstruction<TwoRegisterInstruction>()
    val sourceRead = produce.instructionMatches[1]
    val sourceRegs = sourceRead.getInstruction<TwoRegisterInstruction>()
    val modelReturns = producerCode.instructions.indices.filter { index ->
        val insn = producerCode.instructions[index]
        insn.opcode == Opcode.RETURN_OBJECT && (insn as OneRegisterInstruction).registerA == 7
    }
    val equalsCast = modelEquals.instructionMatches.single()
    if (producerCode.registerCount != 20 || produce.instructionMatches[0].index != 0 ||
        receiverCopy.registerA != 5 || receiverCopy.registerB != 19 || sourceRegs.registerA != 7 || sourceRegs.registerB != 5 ||
        AccessFlags.STATIC.isSet(producer.accessFlags) || modelReturns.size != 3 ||
        producerCode.instructions.drop(1).any { 19 in it.registersUsed } ||
        producerCode.instructions.count { it.opcode == Opcode.RETURN_OBJECT } != 4 ||
        modelReturns.any {
            producerCode.instructions[it - 1].opcode != Opcode.INVOKE_DIRECT_RANGE ||
            producerCode.instructions[it - 1].getReference<MethodReference>()?.toString() !=
                "$STORY_VIEW_MODEL-><init>(Ljava/lang/String;ZZZZZZZ)V"
        } || modelEquals.method.implementation?.registerCount != 6 ||
        AccessFlags.STATIC.isSet(modelEquals.method.accessFlags) ||
        equalsCast.getInstruction<OneRegisterInstruction>().registerA != 5
    ) return false

    val clickMethod = click.method
    val implementation = clickMethod.implementation ?: return false
    val origin = click.instructionMatches[3].getInstruction<TwoRegisterInstruction>()
    val marker = click.instructionMatches[0].getInstruction<OneRegisterInstruction>().registerA
    if (implementation.registerCount != 22 || marker in 4..14 || origin.registerB != 3 || origin.registerA != 8 ||
        AccessFlags.STATIC.isSet(componentBind.method.accessFlags) ||
        AccessFlags.STATIC.isSet(presenterBind.method.accessFlags) || AccessFlags.STATIC.isSet(clickMethod.accessFlags) ||
        AccessFlags.STATIC.isSet(liked.accessFlags) || !AccessFlags.PUBLIC.isSet(liked.accessFlags)
    ) return false

    val sourceItem = ImmutableField(STORY_VIEW_MODEL, "spookdStorySourceItem", REEL_ITEM,
        AccessFlags.PUBLIC.value or AccessFlags.SYNTHETIC.value, null, emptySet(), emptySet())
    modelEquals.classDef.fields.add(sourceItem.toMutable())
    // Both publishers call A0Q; keep its first item-model read, not a second read at delivery.
    for (index in modelReturns.asReversed()) {
        // Untagged models retain the stock comparison when confirmation is off.
        producer.addInstructions(index, """
            invoke-static {}, $PREF_DESCRIPTOR->confirmStoryLike()Z
            move-result v3
            if-eqz v3, :return_model
            move-object/from16 v3, p0
            iget-object v3, v3, $STORY_ITEM_MODEL->A05:$REEL_ITEM
            iput-object v3, v7, $sourceItem
        """.trimIndent(), ExternalLabel("return_model", producer.getInstruction(index)))
    }
    producer.addInstruction(sourceRead.index + 1, "move-object/16 p0, v7")
    // StateFlow must not keep the previous model when a different item produces the same visual state.
    val equalsMethod = modelEquals.method
    val equalsResume = equalsMethod.getInstruction(equalsCast.index + 1)
    equalsMethod.addInstructions(equalsCast.index + 1, """
        iget-object v0, p0, $sourceItem
        iget-object v1, p1, $sourceItem
        if-eq v0, v1, :story_model_equal
        const/4 v0, 0x0
        return v0
    """.trimIndent(), ExternalLabel("story_model_equal", equalsResume))

    // The switch jumps to the marker constant. Gate after it, before native click logging starts.
    val start = click.instructionMatches[1].index
    val nativeStart = clickMethod.getInstruction(start)
    clickMethod.addInstructions(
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
        iget-object v7, v6, LX/0Mo0;->A00:$OBJECT
        instance-of v12, v7, $STORY_HEART_PRESENTER
        if-eqz v12, :story_unverified
        check-cast v7, $STORY_HEART_PRESENTER
        iget-object v8, v6, $STORY_HEART->A06:$USER_SESSION_CLASS
        iget-object v9, v6, $STORY_HEART->A00:$STORY_VIEW_MODEL
        if-eqz v9, :story_unverified
        iget-object v12, v7, $STORY_HEART_PRESENTER->A02:$USER_SESSION_CLASS
        if-ne v8, v12, :story_unverified
        iget-object v13, v7, $STORY_PRESENTER_BASE->A00:$STORY_ITEM_MODEL
        if-eqz v13, :story_unverified
        iget-object v13, v13, $STORY_ITEM_MODEL->A05:$REEL_ITEM
        if-eqz v13, :story_unverified
        iget-object v14, v13, $REEL_ITEM->A1A:$MEDIA_CLASS_NAME
        if-eqz v14, :story_unverified
        iget-object v14, v13, $REEL_ITEM->A1H:Ljava/lang/Integer;
        sget-object v12, LX/0008;->A01:Ljava/lang/Integer;
        if-ne v14, v12, :story_unverified
        iget-object v11, v9, $sourceItem
        invoke-virtual {v7}, $liked
        move-result v12
        move-object v10, v13
        goto :story_check
        move-exception v13
        :story_unverified
        const/4 v12, 0x0
        :story_check
        invoke-static/range {v4 .. v12}, $ACTION_CONFIRM->allowStoryLikeClick($VIEW$CLICK_LISTENER$OBJECT$OBJECT$OBJECT$OBJECT$OBJECT${OBJECT}Z)Z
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
