/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.story

import app.spookd.patches.instagram.entity.decoder.MEDIA_CLASS_NAME
import app.spookd.patches.instagram.entity.mediadata.mediaDataEntity
import app.spookd.patches.instagram.entity.userdata.userDataEntity
import app.spookd.patches.instagram.links.privacy.REEL_ITEM_CLASS
import app.spookd.patches.instagram.misc.download.storyViewerItemList
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.misc.stories.OnCLickStoryButtonFingerprint
import app.spookd.patches.instagram.misc.stories.handleStoryButtonPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.p0Register
import app.morphe.patcher.util.registersUsed
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val STORY_LINK_CLASS = "$PATCHES_DESCRIPTOR/story/StoryLink;"
private const val CHAR_SEQUENCE = "Ljava/lang/CharSequence;"
private const val DISMISS_LISTENER = "Landroid/content/DialogInterface\$OnDismissListener;"

private fun storyLinkStub(name: String) = Fingerprint(definingClass = STORY_LINK_CLASS, name = name)

private fun addOwnerHighlightMenuHooks(reelType: String) {
    val menuClass = OnCLickStoryButtonFingerprint.originalClassDef
    val menuType = menuClass.type
    val listType = "Ljava/util/ArrayList;"
    val sheet = Fingerprint(
        definingClass = menuType,
        isStatic = false,
        returnType = "V",
        strings = listOf("ReelOptionsOverflowHelper"),
        filters = listOf(
            methodCall(definingClass = menuType, parameters = listOf(menuType), returnType = listType, opcode = Opcode.INVOKE_STATIC),
            methodCall(definingClass = menuType, returnType = listType, opcode = Opcode.INVOKE_STATIC),
        ),
    ).matchAll(1..1).single()
    val (first, second) = sheet.instructionMatches
    val code = sheet.method.instructions
    val join = first.index + 2
    val jump = code[second.index + 2] as? BuilderOffsetInstruction
    if (jump?.opcode !in setOf(Opcode.GOTO, Opcode.GOTO_16, Opcode.GOTO_32) || jump?.target?.location?.index != join ||
        code[first.index + 1].opcode != Opcode.MOVE_RESULT_OBJECT || code[second.index + 1].opcode != Opcode.MOVE_RESULT_OBJECT
    ) throw PatchException("Expected both owner highlight lists to meet before the sheet reads them")
    val listRegister = code[first.index + 1].registersUsed.single()
    if (code[second.index + 1].registersUsed.single() != listRegister ||
        code[join].opcode != Opcode.INVOKE_VIRTUAL || code[join].registersUsed.singleOrNull() != listRegister ||
        code[join].getReference<MethodReference>()?.toString() !in setOf(
            "Ljava/util/AbstractCollection;->iterator()Ljava/util/Iterator;",
            "Ljava/util/AbstractCollection;->isEmpty()Z",
        )
    ) throw PatchException("Expected a single highlight menu list at the join")

    // Follow the listener installed for each entry, rather than matching localized menu text.
    val rowListener = code.filter { it.opcode == Opcode.NEW_INSTANCE }
        .mapNotNull { it.getReference<TypeReference>()?.type }.distinct().mapNotNull { classDefByOrNull(it) }
        .single { "Landroid/view/View\$OnClickListener;" in it.interfaces }
    val onClick = rowListener.methods.single { it.name == "onClick" && it.parameterTypes == listOf("Landroid/view/View;") }
    val target = onClick.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>() }.distinct()
        .single { it.definingClass == menuType && it.returnType == "V" && CHAR_SEQUENCE in it.parameterTypes &&
            DISMISS_LISTENER in it.parameterTypes }
    val click = mutableClassDefBy(menuType).methods.single { it == target && AccessFlags.STATIC.isSet(it.accessFlags) }
    fun menuField(type: String) = menuClass.instanceFields.singleOrNull { it.type == type }
        ?: throw PatchException("Expected one highlight menu field of type $type")
    val sessionField = menuField(USER_SESSION_CLASS)
    val itemField = menuField(REEL_ITEM_CLASS)
    val reelField = menuField(reelType)
    val dismissField = menuField(DISMISS_LISTENER)
    val mediaField = click.instructions.mapNotNull { it.getReference<FieldReference>() }
        .filter { it.definingClass == REEL_ITEM_CLASS && it.type == MEDIA_CLASS_NAME }
        .distinctBy { it.toString() }
        .singleOrNull() ?: throw PatchException("Expected the highlight item's media field")
    val parameters = click.parameterTypes.map { it.toString() }
    fun parameter(type: String) = parameters.indices.singleOrNull { parameters[it] == type }
        ?: throw PatchException("Expected one highlight menu click parameter of type $type")
    val textParameter = parameter(CHAR_SEQUENCE)
    val menuParameter = parameter(menuType)
    val dismissParameter = parameter(DISMISS_LISTENER)
    if (parameters.any { it == "J" || it == "D" } || click.p0Register < 3) {
        throw PatchException("Unexpected highlight menu click registers")
    }

    storyLinkStub("menuSessionNative").method.addInstructions(
        0,
        """
        check-cast p0, $menuType
        iget-object p0, p0, $sessionField
        return-object p0
        """.trimIndent(),
    )
    storyLinkStub("menuReelNative").method.addInstructions(
        0,
        """
        check-cast p0, $menuType
        iget-object p0, p0, $reelField
        return-object p0
        """.trimIndent(),
    )
    storyLinkStub("menuMediaNative").method.addInstructions(
        0,
        """
        check-cast p0, $menuType
        iget-object p0, p0, $itemField
        iget-object p0, p0, $mediaField
        return-object p0
        """.trimIndent(),
    )
    sheet.method.addInstructionsAtControlFlowLabel(
        join,
        "invoke-static/range {v$listRegister .. v$listRegister}, $STORY_LINK_CLASS->addOwnerHighlightMenuItem($listType)V",
    )
    // Like Instagram's own entries, a handled entry clears the menu's dismiss listener and resumes the story itself.
    click.addInstructionsWithLabels(
        0,
        """
        move-object/from16 v0, p$textParameter
        invoke-static {v0}, $STORY_LINK_CLASS->isOwnerHighlightMenuItem($CHAR_SEQUENCE)Z
        move-result v0
        if-eqz v0, :spookd_original
        move-object/from16 v1, p$menuParameter
        move-object/from16 v2, p$dismissParameter
        if-eqz v2, :spookd_done
        iget-object v0, v1, $dismissField
        if-ne v0, v2, :spookd_done
        const/4 v0, 0x0
        iput-object v0, v1, $dismissField
        invoke-static {v1, v2}, $STORY_LINK_CLASS->onOwnerHighlightMenuClick(Ljava/lang/Object;$DISMISS_LISTENER)V
        :spookd_done
        return-void
        """.trimIndent(),
        ExternalLabel("spookd_original", click.getInstruction(0)),
    )
}

@Suppress("unused")
val copyStoryLinkPatch =
    patch(
        name = "Copy story link",
        description = "Adds an option to copy a story's link from the story menu, also on Close Friends stories. " +
            "On a highlight it copies the highlight link.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch, handleStoryButtonPatch, mediaDataEntity, userDataEntity)

        execute {
            val reelType = storyViewerItemList().definingClass
            // The reel model is the only field besides the item with an id ("highlight:<id>" for highlights).
            val reelModelField = classDefBy(reelType).instanceFields.singleOrNull { field ->
                field.type != REEL_ITEM_CLASS && classDefByOrNull(field.type)?.methods?.any {
                    it.name == "getId" && it.parameterTypes.isEmpty() && it.returnType == "Ljava/lang/String;" &&
                        !AccessFlags.STATIC.isSet(it.accessFlags)
                } == true
            } ?: throw PatchException("Expected one highlight reel ID source")
            storyLinkStub("reelIdNative").method.addInstructions(
                0,
                """
                check-cast p0, $reelType
                iget-object p0, p0, $reelModelField
                invoke-virtual {p0}, ${reelModelField.type}->getId()Ljava/lang/String;
                move-result-object p0
                return-object p0
                """.trimIndent(),
            )
            addOwnerHighlightMenuHooks(reelType)

            enableSettings("copyStoryLink")
        }
    }
