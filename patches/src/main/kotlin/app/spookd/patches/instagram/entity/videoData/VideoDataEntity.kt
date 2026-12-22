/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.entity.videoData

import app.crimera.utils.changeFirstString
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.patch

private fun extensionMethod(name: String) = Fingerprint(definingClass = EXTENSION_CLASS_DESCRIPTOR, name = name)

val videoDataEntity =
    patch(
        description = "This patch is used for decoding obfuscated code of Video data",
    ) {
        execute {
            VideoVersionMapperFingerprint.instructionMatches.let {
                extensionMethod("getHeight").changeFirstString(it[1].methodReference.name)
                extensionMethod("getCodec").changeFirstString(it[3].methodReference.name)
                extensionMethod("getUrl").changeFirstString(it[5].methodReference.name)
                extensionMethod("getWidth").changeFirstString(it[7].methodReference.name)
            }
        }
    }
