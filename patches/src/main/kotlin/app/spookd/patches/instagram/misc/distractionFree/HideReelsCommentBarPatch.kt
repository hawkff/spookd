/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.distractionFree

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.literal
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.resource.ResourceType
import app.morphe.patcher.resourceLiteral
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.p0Register
import app.morphe.patcher.util.registersUsed
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val VIEWER_SOURCE = "Lcom/instagram/clips/intf/ClipsViewerSource;"
private const val VIEW = "Landroid/view/View;"
private const val COMMENT_BAR = "$PATCHES_DESCRIPTOR/distractionFree/ReelsCommentBar;"
private const val SHOULD_HIDE = "$DISTRACTION_FREE_HIDES->hideReelsCommentBar()Z"

private object NativeCommentBarFingerprint : Fingerprint(
    name = "onViewCreated",
    parameters = listOf(VIEW, "Landroid/os/Bundle;"),
    returnType = "V",
    filters = listOf(
        resourceLiteral(ResourceType.ID, "comment_composer_text_view"),
        methodCall(smali = "$VIEW->requireViewById(I)$VIEW", location = MatchAfterImmediately()),
        opcode(Opcode.MOVE_RESULT_OBJECT, location = MatchAfterImmediately()),
        fieldAccess(definingClass = "this", type = VIEW, opcode = Opcode.IPUT_OBJECT, location = MatchAfterImmediately()),
        resourceLiteral(ResourceType.ID, "clips_viewer_cta_button_stub"),
        methodCall(name = "Hao", parameters = listOf("L"), returnType = "V", opcode = Opcode.INVOKE_INTERFACE),
        opcode(Opcode.RETURN_VOID),
    ),
)

// The tagged-media viewer can use the same view to display a label instead of a comment prompt.
private object TaggedMediaLabelFingerprint : Fingerprint(
    parameters = emptyList(), returnType = "V",
    filters = listOf(
        fieldAccess(definingClass = "this", opcode = Opcode.IGET_OBJECT),
        opcode(Opcode.INSTANCE_OF, location = MatchAfterImmediately()),
        fieldAccess(type = "Ljava/lang/String;", opcode = Opcode.IGET_OBJECT),
        methodCall(smali = "Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V"),
    ),
)

private object InlineCommentBarFingerprint : Fingerprint(
    parameters = listOf("Lcom/instagram/clips/intf/ClipsViewerConfig;", "L", "L"),
    returnType = "L",
    filters = listOf(
        methodCall(parameters = listOf(VIEWER_SOURCE, "Lcom/instagram/common/session/UserSession;", "Z", "Z", "Z"), returnType = "Z"),
        opcode(Opcode.MOVE_RESULT, location = MatchAfterImmediately()),
        opcode(Opcode.IF_NEZ, location = MatchAfterImmediately()),
        fieldAccess(definingClass = VIEWER_SOURCE, type = VIEWER_SOURCE, opcode = Opcode.SGET_OBJECT, location = MatchAfterImmediately()),
        opcode(Opcode.IF_EQ, location = MatchAfterImmediately()),
        literal("enable_comment_composer_in_viewer".hashCode()),
        methodCall(parameters = listOf("I"), returnType = "Z", location = MatchAfterImmediately()),
    ),
)

@Suppress("unused")
val hideReelsCommentBarPatch =
    patch(
        name = "Hide Reels comment bar",
        description = "Adds an option to hide the comment bar at the bottom of the Reels viewer.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            val native = NativeCommentBarFingerprint.matchAll().single()
            val matches = native.instructionMatches
            val prompt = matches[3].fieldReference
            val ctaType = matches[5].methodReference.definingClass
            val controller = mutableClassDefBy(native.method.definingClass)
            val cta = controller.fields.single { it.type == ctaType }
            val ctaVisibility = "$ctaType->setVisibility(I)V"
            val label = TaggedMediaLabelFingerprint.match(native.originalClassDef).instructionMatches
            val config = label[0].fieldReference
            val tagLabel = label[2].fieldReference
            require(native.method.p0Register in 3..15)

            // Keep the CTA hidden when later bar state updates try to show it again.
            val setters = controller.methods.mapNotNull { method ->
                val calls = method.implementation?.instructions.orEmpty().mapIndexedNotNull { index, instruction ->
                    if (instruction.opcode == Opcode.INVOKE_INTERFACE &&
                        instruction.getReference<MethodReference>()?.toString() == ctaVisibility
                    ) index else null
                }
                if (calls.isEmpty()) null else method to calls
            }
            require(setters.sumOf { it.second.size } == 4) { "Expected the four native comment bar CTA visibility calls" }
            for ((method, calls) in setters) {
                for (index in calls.asReversed()) {
                    val visibility = method.getInstruction<FiveRegisterInstruction>(index).registerD
                    method.addInstructionsAtControlFlowLabel(index, """
                        invoke-static {v$visibility}, $DISTRACTION_FREE_HIDES->reelsCommentBarCtaVisibility(I)I
                        move-result v$visibility
                    """.trimIndent())
                }
            }

            native.method.addInstructionsAtControlFlowLabel(matches.last().index, """
                invoke-static {}, $SHOULD_HIDE
                move-result v0
                if-eqz v0, :done
                iget-object v0, p0, $prompt
                if-eqz v0, :done
                iget-object v1, p0, $config
                instance-of v2, v1, ${tagLabel.definingClass}
                if-eqz v2, :comment
                check-cast v1, ${tagLabel.definingClass}
                iget-object v1, v1, $tagLabel
                if-nez v1, :done
                :comment
                iget-object v1, p0, $cta
                if-eqz v1, :hide_prompt
                const/16 v2, 0x8
                invoke-interface {v1, v2}, $ctaVisibility
                :hide_prompt
                invoke-static {v0}, $COMMENT_BAR->removePrompt($VIEW)V
                :done
                nop
            """.trimIndent())

            // Both the inline renderer and the layout calculation must take their existing hidden branch.
            val inline = InlineCommentBarFingerprint.matchAll()
            require(inline.size == 2) { "Expected the Reels inline comment bar and its layout calculation" }
            for (match in inline) {
                val read = match.instructionMatches[3]
                val branch = match.instructionMatches[4]
                val scratch = read.instruction.registersUsed.single()
                val (viewer, excluded) = branch.instruction.registersUsed
                require(excluded == scratch && viewer != scratch)
                val hidden = match.method.getInstruction<BuilderOffsetInstruction>(branch.index).target.location.index
                match.method.addInstructionsWithLabels(read.index, """
                    invoke-static {}, $SHOULD_HIDE
                    move-result v$scratch
                    if-nez v$scratch, :hidden
                """.trimIndent(), ExternalLabel("hidden", match.method.getInstruction(hidden)))
            }

            enableSettings("hideReelsCommentBar")
        }
    }
