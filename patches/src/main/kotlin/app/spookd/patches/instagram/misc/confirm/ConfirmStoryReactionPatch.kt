/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.confirm

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.checkCast
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode

private const val STORY_REACTION_CONFIRM = "$PATCHES_DESCRIPTOR/confirm/StoryReactionConfirm;"
private const val STORY_VIEWER = "Linstagram/features/stories/fragment/ReelViewerFragment;"
private const val STORY_ITEM = "Lcom/instagram/model/reels/ReelItem;"

// Sends a quick reaction from the story reply bar; the fifth argument is the emoji.
private object StoryQuickReactionFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(
        "Landroid/content/Context;", "Landroid/view/View;", "L", STORY_ITEM, STRING, STRING,
    ),
    filters = listOf(
        fieldAccess(definingClass = "this", type = "LX/0RhO;", opcode = Opcode.IGET_OBJECT),
        checkCast(STORY_VIEWER),
        string("flyingReactionController"),
        string("reply_with_quick_reaction"),
    ),
)

@Suppress("unused")
val confirmStoryReactionPatch =
    patch(
        name = "Confirm story quick reactions",
        description = "Adds an option to ask before a quick reaction is sent from a story's reply bar.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            val reaction = StoryQuickReactionFingerprint.matchOrNull() ?: return@execute
            val method = reaction.method
            if (AccessFlags.STATIC.isSet(method.accessFlags)) return@execute
            val viewer = reaction.instructionMatches.first().fieldReference
            val current = Fingerprint(
                definingClass = STORY_VIEWER, parameters = emptyList(), returnType = STORY_ITEM,
                accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
            ).matchAllOrNull()?.singleOrNull()?.method ?: return@execute
            Fingerprint(definingClass = STORY_REACTION_CONFIRM, name = "currentItemNative").method.addInstructions(
                0,
                """
                check-cast p0, ${method.definingClass}
                iget-object p0, p0, $viewer
                check-cast p0, $STORY_VIEWER
                invoke-virtual {p0}, $current
                move-result-object p0
                return-object p0
                """.trimIndent(),
            )
            val added = method.addConfirmGate(
                3,
                """
                filled-new-array/range {p0 .. p6}, [Ljava/lang/Object;
                move-result-object v0
                const-class v1, ${method.definingClass}
                const-string v2, "${method.name}"
                invoke-static {v0, v1, v2}, $STORY_REACTION_CONFIRM->allow([Ljava/lang/Object;Ljava/lang/Class;$STRING)Z
                move-result v0
                """,
            )
            if (added) enableSettings("confirmStoryReaction")
        }
    }
