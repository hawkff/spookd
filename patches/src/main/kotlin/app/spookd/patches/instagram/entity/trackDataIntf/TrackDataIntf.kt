/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.entity.trackDataIntf

import app.crimera.utils.changeFirstString
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.patch
import app.spookd.patches.instagram.utils.Constants
import com.android.tools.smali.dexlib2.Opcode

private const val EXTENSION_CLASS_DESCRIPTOR = "${Constants.ENTITY_CLASS}/TrackDataIntf;"

private object TrackDataFromMusicInfoMethodFingerprint : Fingerprint(
    definingClass = "Lcom/instagram/api/schemas/MusicInfo;",
    returnType = "Lcom/instagram/api/schemas/TrackData;",
)

private object AudioFilterInfoTreeUpdaterFingerprint : Fingerprint(
    definingClass = "Lcom/instagram/api/schemas/ImmutablePandoAudioFilterInfo;",
    returnType = "Lcom/facebook/pando/TreeUpdaterJNI;",
    filters = listOf(methodCall(opcode = Opcode.INVOKE_VIRTUAL)),
)

private fun extensionMethod(name: String) = Fingerprint(definingClass = EXTENSION_CLASS_DESCRIPTOR, name = name)

val trackDataIntfEntity =
    patch(
        description = "This patch is used for decoding obfuscated code of track data interface",
    ) {
        execute {
            extensionMethod("getTrackData").changeFirstString(TrackDataFromMusicInfoMethodFingerprint.originalMethod.name)
            extensionMethod("getMappings").changeFirstString(
                AudioFilterInfoTreeUpdaterFingerprint.instructionMatches.first().methodReference.name,
            )
        }
    }
