/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.entity.developerOptions

import app.crimera.utils.changeFirstString
import app.crimera.utils.classNameToExtension
import app.morphe.patcher.patch.patch

val developerOptionsEntity =
    patch(
        description = "This patch is used for decoding obfuscated code of developer options items",
    ) {
        execute {
            GetQuickExperimentHelperClassExtension.changeFirstString(
                classNameToExtension(GetAllExperimentsFingerprint.originalClassDef.type),
            )
            GetAllExperimentsClassExtension.changeFirstString(GetAllExperimentsFingerprint.originalMethod.name)

            ExperimentsGetMobileConfigSpecifier.let {
                GetExperimentItemHelperClassExtension.changeFirstString(classNameToExtension(it.originalClassDef.type))
                val lookup = it.instructionMatches[1].methodReference
                GetUniversalIdHelperClassExtension.changeFirstString(classNameToExtension(lookup.definingClass))
                GetUniversalIdMethodExtension.changeFirstString(lookup.name)
            }
        }
    }
