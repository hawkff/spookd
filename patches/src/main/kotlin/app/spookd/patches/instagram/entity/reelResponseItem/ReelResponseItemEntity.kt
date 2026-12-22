/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.entity.reelResponseItem

import app.spookd.patches.instagram.entity.decoder.USER_MODEL_CLASS_NAME
import app.spookd.patches.instagram.entity.decoder.decoderEntity
import app.crimera.utils.changeFirstString
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch

private fun extensionMethod(name: String) = Fingerprint(definingClass = EXTENSION_CLASS_DESCRIPTOR, name = name)

val reelResponseItemEntity =
    patch(
        description = "This patch is used for decoding obfuscated code of ReelResponseItem class",
    ) {
        dependsOn(decoderEntity)
        execute {
            // The tray also accepts immutable Pando items, which store these values differently.
            val methods = classDefBy("Lcom/instagram/model/reels/ReelResponseItemIntf;").methods
            fun getter(returnType: String) = methods.single {
                it.parameterTypes.isEmpty() && it.returnType == returnType
            }.name

            extensionMethod("getReelType").changeFirstString(getter(ReelTypeEnumInitFingerprint.originalClassDef.type))
            extensionMethod("getUserData").changeFirstString(getter(USER_MODEL_CLASS_NAME))

            extensionMethod("getMediaCount").changeFirstString(
                ReelMediaCountFingerprint.originalMethod.name,
            )
        }
    }
