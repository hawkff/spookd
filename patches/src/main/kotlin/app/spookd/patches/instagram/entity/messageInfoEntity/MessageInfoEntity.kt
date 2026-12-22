/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.entity.messageInfoEntity

import app.spookd.patches.instagram.entity.decoder.MEDIA_CLASS_NAME
import app.spookd.patches.instagram.entity.decoder.decoderEntity
import app.crimera.utils.changeFirstString
import app.crimera.utils.changeStringAt
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch

private fun extensionMethod(name: String) = Fingerprint(definingClass = EXTENSION_CLASS_DESCRIPTOR, name = name)

val messageInfoEntity =
    patch(
        description = "This patch is used for decoding obfuscated code of message info",
    ) {
        dependsOn(decoderEntity)
        execute {
            val voiceMediaField = StellaDirectMessagingServiceAudioRelatedFingerprint.instructionMatches.last().fieldReference
            extensionMethod("getAudioMedia").changeFirstString(voiceMediaField.name)
            extensionMethod("getAudioMedia").changeStringAt(
                1,
                classDefBy(voiceMediaField.type).instanceFields.single { it.type == MEDIA_CLASS_NAME }.name,
            )
        }
    }
