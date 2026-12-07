/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */
package app.spookd.patches.instagram.misc.confirm

import app.morphe.patcher.patch.patch
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.enableSettings

@Suppress("unused")
val confirmUnfollowPatch = patch(
    name = "Confirm unfollows",
    description = "Adds an option to ask before a Following or Requested button unfollows a public account or withdraws a follow request.",
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch)
    execute {
        installUnfollowClickHooks()
        enableSettings("confirmUnfollow")
    }
}
