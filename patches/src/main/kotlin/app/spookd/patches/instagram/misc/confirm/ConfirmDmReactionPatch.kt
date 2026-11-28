/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.confirm

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.AccessFlags

private const val STRING = "Ljava/lang/String;"

// The chat screen's reaction handler sends a reaction here; its error reports name the chat screen.
private object DmReactionSendFingerprint : Fingerprint(
    returnType = "Z",
    filters = listOf(
        string("DirectThreadFragment.sendInlineLike"),
        string("DirectThreadFragment.sendLikeReaction"),
    ),
)

// What the double-tap heart and the long-press emoji bar call: the last two flags are "take it back" and "go on".
private object DmReactionFingerprint : Fingerprint(
    classFingerprint = DmReactionSendFingerprint,
    returnType = "V",
    parameters = listOf("L", STRING, STRING, STRING, STRING, STRING, STRING, STRING, "Z", "Z"),
)

@Suppress("unused")
val confirmDmReactionPatch =
    patch(
        name = "Confirm chat reactions",
        description = "Adds an option to ask before a reaction is sent to a message in a chat.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            val method = DmReactionFingerprint.method
            if (AccessFlags.STATIC.isSet(method.accessFlags)) throw PatchException("Chat reaction send not found")
            val added = method.addConfirmGate(
                5,
                """
                filled-new-array/range {p0 .. p8}, [Ljava/lang/Object;
                move-result-object v0
                move/from16 v1, p9
                move/from16 v2, p10
                const-class v3, ${method.definingClass}
                const-string v4, "${method.name}"
                invoke-static {v0, v1, v2, v3, v4}, $ACTION_CONFIRM->allowDmReaction([Ljava/lang/Object;ZZLjava/lang/Class;$STRING)Z
                move-result v0
                """,
            )
            if (!added) throw PatchException("Chat reaction send has too few registers")
            enableSettings("confirmDmReactions")
        }
    }
