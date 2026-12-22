/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.entity.userdata

import app.spookd.patches.instagram.entity.decoder.decoderEntity
import app.spookd.patches.instagram.entity.userfriendshipstatus.userFriendshipStatusEntity
import app.spookd.patches.instagram.utils.replaceBody
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.AccessFlags

val userDataEntity =
    patch(
        description = "This patch is used for decoding obfuscated code of the user data",
    ) {
        dependsOn(decoderEntity, userFriendshipStatusEntity)

        execute {
            val request = ProfileUserRequestFingerprint.originalMethod
            val repository = ProfileUserRequestFingerprint.originalClassDef.staticFields.single {
                it.type == request.definingClass && AccessFlags.PUBLIC.isSet(it.accessFlags)
            }
            Fingerprint(definingClass = EXTENSION_CLASS_DESCRIPTOR, name = "fetchProfileUser").method.replaceBody("""
                sget-object p0, $repository
                invoke-virtual/range {p0 .. p2}, $request
                move-result-object p0
                return-object p0
            """)
        }
    }
