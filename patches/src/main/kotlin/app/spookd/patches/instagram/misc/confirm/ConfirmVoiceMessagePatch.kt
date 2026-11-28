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
import com.android.tools.smali.dexlib2.AccessFlags

private const val STRING = "Ljava/lang/String;"

// The chat voice controller's static send of a finished recording, which logs "audio_clips_send".
private object VoiceRecordingSendFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf("L", "L"),
    strings = listOf("audio_clips_send"),
    custom = { method, classDef -> method.parameterTypes.first().toString() == classDef.type },
)

@Suppress("unused")
val confirmVoiceMessagePatch =
    patch(
        name = "Confirm voice messages",
        description = "Adds an option to ask before a voice message recorded with the mic in a chat is sent.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            val method = VoiceRecordingSendFingerprint.method
            val added = method.addConfirmGate(
                4,
                """
                move-object/from16 v0, p0
                move-object/from16 v1, p1
                const-class v2, ${method.definingClass}
                const-string v3, "${method.name}"
                invoke-static {v0, v1, v2, v3}, $ACTION_CONFIRM->allowVoiceSend(Ljava/lang/Object;Ljava/lang/Object;Ljava/lang/Class;$STRING)Z
                move-result v0
                """,
            )
            if (!added) throw PatchException("Voice message send has too few registers")
            enableSettings("confirmVoiceMessages")
        }
    }
