package app.spookd.patches.instagram.misc.copytext

import app.spookd.patches.instagram.entity.mediadata.MediaCaptionGetterFingerprint
import app.spookd.patches.instagram.entity.mediadata.captionTextGetterFingerprint
import app.spookd.patches.instagram.entity.profileinfo.ProfileUserInfoViewBinderFingerprint
import app.spookd.patches.instagram.entity.profileinfo.profileInfoEntity
import app.spookd.patches.instagram.entity.userdata.userDataEntity
import app.spookd.patches.instagram.links.feedCaptionTapSpansPatch
import app.spookd.patches.instagram.links.hookFeedCaptionLayouts
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import app.spookd.patches.instagram.utils.typeReference
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

private const val COPY_TEXT_CLASS = "$PATCHES_DESCRIPTOR/copytext/CopyText;"
private const val IG_TEXT_LAYOUT_VIEW = "Lcom/instagram/ui/widget/textview/IgTextLayoutView;"

private object IgTextLayoutViewOnTouchEventFingerprint : Fingerprint(
    definingClass = IG_TEXT_LAYOUT_VIEW,
    name = "onTouchEvent",
    returnType = "Z",
    parameters = listOf("Landroid/view/MotionEvent;"),
)

private object CaptionTextExtensionFingerprint : Fingerprint(
    definingClass = COPY_TEXT_CLASS,
    name = "originalCaption",
)

private fun hookCaptionLongPress() {
    // Media's original caption model, not the laid-out text or its separately stored headline.
    val caption = MediaCaptionGetterFingerprint.originalMethod
    val textName = captionTextGetterFingerprint(MediaCaptionGetterFingerprint.instructionMatches.last().typeReference)
        .originalMethod.name
    val text = classDefBy(caption.returnType).methods.single {
        it.name == textName && it.parameterTypes.isEmpty() && it.returnType == "Ljava/lang/String;"
    }
    CaptionTextExtensionFingerprint.method.addInstructionsWithLabels(
        0,
        """
        check-cast p0, ${caption.definingClass}
        invoke-virtual { p0 }, $caption
        move-result-object p0
        if-eqz p0, :done
        invoke-interface { p0 }, $text
        move-result-object p0
        :done
        check-cast p0, Ljava/lang/String;
        return-object p0
        """.trimIndent(),
    )
    hookFeedCaptionLayouts("$COPY_TEXT_CLASS->onCaptionLayout")
    val touch = IgTextLayoutViewOnTouchEventFingerprint.method
    // p0 and p1 must fit invoke-static's 4-bit registers, with v0 free at entry.
    if ((touch.implementation?.registerCount ?: 0) !in 3..16) {
        throw PatchException("Unexpected feed caption touch register count")
    }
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
        dependsOn(settingsPatch, profileInfoEntity, userDataEntity, feedCaptionTapSpansPatch)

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
