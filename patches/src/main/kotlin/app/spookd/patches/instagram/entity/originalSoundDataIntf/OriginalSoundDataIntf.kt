/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.entity.originalSoundDataIntf

import app.crimera.utils.changeFirstString
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.patch

private fun extensionMethod(name: String) = Fingerprint(definingClass = EXTENSION_CLASS_DESCRIPTOR, name = name)

val originalSoundDataIntfEntity =
    patch(
        description = "This patch is used for decoding obfuscated code of Original sound data interface",
    ) {
        execute {
            OriginalSoundMapperFingerprint.instructionMatches.let {
                extensionMethod("getAudioId").changeFirstString(it[1].methodReference.name)
                extensionMethod("getAudioDashManifest").changeFirstString(it[3].methodReference.name)
                extensionMethod("getDurationMs").changeFirstString(it[5].methodReference.name)
                extensionMethod("getUserData").changeFirstString(OriginalSoundMapperFingerprint.userGetter.name)
                extensionMethod("getAudioName").changeFirstString(it[10].methodReference.name)
                extensionMethod("getAudioUrl").changeFirstString(it[12].methodReference.name)
            }
        }
    }
