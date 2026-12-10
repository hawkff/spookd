/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.distractionFree

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.patch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resourceLiteral
import app.morphe.patcher.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val VIEW = "Landroid/view/View;"
private const val IG_IMAGE_VIEW = "Lcom/instagram/common/ui/widget/imageview/IgImageView;"
private const val COMPOSER_VIEW = "$DISTRACTION_FREE_HIDES->commentComposerView($VIEW)V"

// The comment composer's lazy view lookups: each case loads its view id and jumps to one shared findViewById.
private object CommentComposerLazyViewFingerprint : Fingerprint(
    name = "invoke",
    returnType = "Ljava/lang/Object;",
    parameters = emptyList(),
    filters = listOf(resourceLiteral(ResourceType.ID, "comment_composer_gift_button")),
)

// The older comment composer binds its Gifts button once when its view is created.
private object LegacyCommentComposerFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(VIEW),
    filters = listOf(
        resourceLiteral(ResourceType.ID, "layout_comment_thread_gift_button"),
        methodCall(parameters = listOf(VIEW, "I"), returnType = IG_IMAGE_VIEW, location = MatchAfterImmediately()),
        opcode(Opcode.MOVE_RESULT_OBJECT, location = MatchAfterImmediately()),
        fieldAccess(opcode = Opcode.IPUT_OBJECT, type = IG_IMAGE_VIEW, location = MatchAfterImmediately()),
    ),
)

@Suppress("unused")
val hideCommentGiftsButtonPatch =
    patch(
        name = "Hide comment Gifts button",
        description = "Adds an option to hide the Gifts button in the comment box.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            var hooked = false

            CommentComposerLazyViewFingerprint.matchOrNull()?.let { match ->
                val method = match.method
                val jump = method.getInstruction(match.instructionMatches.first().index + 1) as? BuilderOffsetInstruction
                    ?: return@let
                val lookup = jump.target.location.index
                val call = method.getInstruction(lookup).getReference<MethodReference>()
                if (call?.name != "findViewById" || call.definingClass != VIEW) return@let
                val result = method.getInstruction(lookup + 1)
                if (result.opcode != Opcode.MOVE_RESULT_OBJECT) return@let
                val view = (result as OneRegisterInstruction).registerA
                method.addInstruction(lookup + 2, "invoke-static/range {v$view .. v$view}, $COMPOSER_VIEW")
                hooked = true
            }

            LegacyCommentComposerFingerprint.matchOrNull()?.let { match ->
                val store = match.instructionMatches.last()
                val view = store.getInstruction<TwoRegisterInstruction>().registerA
                match.method.addInstruction(store.index + 1, "invoke-static/range {v$view .. v$view}, $COMPOSER_VIEW")
                hooked = true
            }

            // Without either hook the switch would do nothing, so it stays out of settings.
            if (hooked) enableSettings("hideCommentGiftsButton")
        }
    }
