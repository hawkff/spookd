package app.spookd.patches.instagram.misc.copytext

import app.crimera.utils.changeFirstString
import app.spookd.patches.instagram.entity.profileinfo.ProfileUserInfoViewBinderFingerprint
import app.spookd.patches.instagram.entity.profileinfo.profileInfoEntity
import app.spookd.patches.instagram.entity.userdata.userDataEntity
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterWithin
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.util.addInstructionsAtControlFlowLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val COPY_TEXT_CLASS = "$PATCHES_DESCRIPTOR/copytext/CopyText;"
private const val IG_TEXT_LAYOUT_VIEW = "Lcom/instagram/ui/widget/textview/IgTextLayoutView;"

// The comment model's text field, which caption spans read.
private object CommentToStringFingerprint : Fingerprint(
    name = "toString",
    filters = listOf(
        fieldAccess(definingClass = "this", type = "Ljava/lang/String;", opcode = Opcode.IGET_OBJECT),
        opcode(Opcode.FILLED_NEW_ARRAY, location = MatchAfterWithin(1)),
        string("Comment{mCreatedAtSeconds=%d, mUser=@%s, mText=\'%s\'}"),
    ),
)

private object IgTextLayoutViewOnTouchEventFingerprint : Fingerprint(
    definingClass = IG_TEXT_LAYOUT_VIEW,
    name = "onTouchEvent",
    returnType = "Z",
    parameters = listOf("Landroid/view/MotionEvent;"),
)

// The caption builder's span over the caption text logs its taps as the text area; two classes implement it.
private object CaptionTextAreaSpanFingerprint : Fingerprint(
    name = "onClick",
    returnType = "V",
    parameters = listOf("Landroid/view/View;"),
    strings = listOf("tap_area", "text_area"),
    custom = { _, classDef ->
        classDef.methods.any { method ->
            method.name == "<init>" &&
                method.parameterTypes.any { it.toString() == "Lcom/instagram/search/common/analytics/SearchContext;" }
        }
    },
)

private fun copyTextStub(name: String) = Fingerprint(definingClass = COPY_TEXT_CLASS, name = name)

/** Reads span, its caption model, the caption comment, then the comment text; null unless each step is one field. */
private fun captionTextReads(spanType: String, textField: FieldReference): String? {
    val (modelField, commentField) = classDefBy(spanType).instanceFields.mapNotNull { field ->
        classDefByOrNull(field.type)?.instanceFields
            ?.singleOrNull { it.type == textField.definingClass }
            ?.let { field to it }
    }.singleOrNull() ?: return null
    return """
        check-cast p0, $spanType
        iget-object p0, p0, $modelField
        iget-object p0, p0, $commentField
        iget-object p0, p0, $textField
        return-object p0
    """.trimIndent()
}

/** Optional: when a part is not found, captions keep Instagram's touch handling. */
private fun hookCaptionLongPress() {
    val textField = CommentToStringFingerprint.matchOrNull()?.instructionMatches?.first()?.fieldReference ?: return
    val spanTypes = CaptionTextAreaSpanFingerprint.matchAllOrNull()?.map { it.originalClassDef.type }?.distinct()
    if (spanTypes == null || spanTypes.size !in 1..2) return
    val reads = spanTypes.map { captionTextReads(it, textField) ?: return }
    val touch = IgTextLayoutViewOnTouchEventFingerprint.matchOrNull()?.method ?: return
    // p0 and p1 must fit invoke-static's 4-bit registers, with v0 free at entry.
    val registers = touch.implementation?.registerCount ?: return
    if (registers !in 3..16) return

    listOf("firstCaptionTextNative", "secondCaptionTextNative").zip(reads).forEach { (stub, smali) ->
        copyTextStub(stub).method.addInstructions(0, smali)
    }
    copyTextStub("captionSpanClasses").changeFirstString(
        spanTypes.joinToString(",") { it.substring(1, it.length - 1).replace('/', '.') },
    )
    touch.addInstructionsWithLabels(
        0,
        """
        invoke-virtual { p0 }, $IG_TEXT_LAYOUT_VIEW->getTextLayout()Landroid/text/Layout;
        move-result-object v0
        invoke-static { p0, p1, v0 }, $COPY_TEXT_CLASS->onTextTouch(Landroid/view/View;Landroid/view/MotionEvent;Landroid/text/Layout;)Z
        move-result v0
        if-eqz v0, :spookd_original
        const/4 v0, 0x1
        return v0
        """.trimIndent(),
        ExternalLabel("spookd_original", touch.getInstruction(0)),
    )
}

@Suppress("unused")
val copyTextOnLongPressPatch =
    patch(
        name = "Copy text on long press",
        description = "Adds an option to copy a post caption, or the name in a profile header, by long-pressing it.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch, profileInfoEntity, userDataEntity)

        execute {
            ProfileUserInfoViewBinderFingerprint.method.apply {
                instructions.withIndex().filter { it.value.opcode == Opcode.RETURN_OBJECT }.reversed().forEach {
                    val register = (it.value as OneRegisterInstruction).registerA
                    if (register > 15) return@forEach
                    // Every register but the returned view is dead here; p2 is the profile model ProfileInfo reads.
                    val profile = if (register == 0) 1 else 0
                    // At the label, so the branch that skips the trace end also passes through.
                    addInstructionsAtControlFlowLabel(
                        it.index,
                        """
                        move-object/from16 v$profile, p2
                        invoke-static { v$register, v$profile }, $COPY_TEXT_CLASS->onProfileHeaderView(Landroid/view/View;Ljava/lang/Object;)V
                        """.trimIndent(),
                    )
                }
            }
            hookCaptionLongPress()

            enableSettings("copyTextOnLongPress")
        }
    }
