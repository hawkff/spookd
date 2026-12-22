/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.entity.userfriendshipstatus

import app.crimera.utils.changeString
import app.crimera.utils.classNameToExtension
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.patch

private fun extensionMethod(name: String) = Fingerprint(definingClass = EXTENSION_CLASS, name = name)

@Suppress("unused")
val userFriendshipStatusEntity =
    patch(
        description = "Used to decode user friendship status",
    ) {

        execute {

            val mapping = FriendshipStatusMapperFingerprint.originalMethod
            extensionMethod("getMappings").changeString("classname", classNameToExtension(mapping.definingClass))
            extensionMethod("getMappings").changeString("methodname", mapping.name)
            extensionMethod("getMappings").changeString("friendshipstatusclass", classNameToExtension(FRIENDSHIP_STATUS_CLASS))
        }
    }
