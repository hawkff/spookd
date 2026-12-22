/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.entity.mediadata

import app.spookd.patches.instagram.entity.decoder.decoderEntity
import app.spookd.patches.instagram.entity.originalSoundDataIntf.originalSoundDataIntfEntity
import app.spookd.patches.instagram.entity.trackDataIntf.trackDataIntfEntity
import app.spookd.patches.instagram.entity.userdata.userDataEntity
import app.spookd.patches.instagram.entity.videoData.videoDataEntity
import app.crimera.utils.changeFirstString
import app.crimera.utils.changeString
import app.crimera.utils.classNameToExtension
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.patch

private fun extensionMethod(name: String) = Fingerprint(definingClass = EXTENSION_CLASS_DESCRIPTOR, name = name)

internal val mediaUrlPatch = patch {
    dependsOn(decoderEntity, videoDataEntity)
    execute {
        extensionMethod("isVideo").changeFirstString(mediaVideoGetter.name)
        extensionMethod("getImageVariants").changeString(
            "methodName",
            ImageInfoCandidatesMapperFingerprint.instructionMatches.first().methodReference.name,
        )
        extensionMethod("getMessageAudioUrl").changeString(
            "BAj",
            AudioIntfMapperFingerprint.instructionMatches.last().methodReference.name,
        )
    }
}

val mediaDataEntity =
    patch(
        description = "This patch is used for decoding obfuscated code of the media data",
    ) {
        dependsOn(mediaUrlPatch, userDataEntity, originalSoundDataIntfEntity, trackDataIntfEntity)
        execute {
            extensionMethod("getHelperClass").changeFirstString(
                classNameToExtension(GetOriginalSoundDataIntfFromMediaFingerprint.originalClassDef.type),
            )

            // Extracting get original sound info data using media and user session.
            extensionMethod("getOriginalSoundDataIntf").changeFirstString(
                GetOriginalSoundDataIntfFromMediaFingerprint.originalMethod.name,
            )

            // Extracting get user data using media and user session.
            extensionMethod("getUserDataWithUserSession").changeFirstString(
                GetUserDataFromMediaFingerprint.originalMethod.name,
            )

            extensionMethod("getAdditionalImageCandidates").changeString(
                "additionalMethod",
                ImageInfoAdditionalCandidatesMapperFingerprint.instructionMatches[0].methodReference.name,
            )
            extensionMethod("getAdditionalImageCandidates").changeString(
                "firstFrameMethod",
                AdditionalImageCandidatesMapperFingerprint.instructionMatches[0].methodReference.name,
            )
            extensionMethod("getAdditionalImageCandidates").changeString(
                "igtvFrameMethod",
                AdditionalImageCandidatesMapperFingerprint.instructionMatches[2].methodReference.name,
            )
            extensionMethod("getAdditionalImageCandidates").changeString(
                "smartFrameMethod",
                AdditionalImageCandidatesMapperFingerprint.instructionMatches[4].methodReference.name,
            )

            extensionMethod("getMediaPkId").changeFirstString(
                FanClubContentPreviewInteractorImplFingerprint.instructionMatches.last().methodReference.name,
            )

            listOf("clips", "music").forEach { kind ->
                val metadata = metadataFieldFingerprint("${kind}_metadata").instructionMatches.first().fieldReference
                extensionMethod("getTrackDataIntf").changeString(
                    if (kind == "clips") "clipsMusicInfo" else "musicInfo",
                    musicInfoGetterFingerprint(metadata.type).originalMethod.name,
                )
            }
        }
    }
