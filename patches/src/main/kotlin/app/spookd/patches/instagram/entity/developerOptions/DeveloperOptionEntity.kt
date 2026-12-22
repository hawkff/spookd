/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.entity.developerOptions

import app.crimera.utils.changeFirstString
import app.crimera.utils.classNameToExtension
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.patch

private fun extensionMethod(name: String) = Fingerprint(definingClass = EXTENSION_CLASS_DESCRIPTOR, name = name)

val developerOptionsEntity =
    patch(
        description = "This patch is used for decoding obfuscated code of developer options items",
    ) {
        execute {
            extensionMethod("getQuickExperimentHelperClass").changeFirstString(
                classNameToExtension(GetAllExperimentsFingerprint.originalClassDef.type),
            )
            extensionMethod("getAllExperiments").changeFirstString(GetAllExperimentsFingerprint.originalMethod.name)

            ExperimentsGetMobileConfigSpecifier.let {
                extensionMethod("getExperimentItemHelperClass").changeFirstString(classNameToExtension(it.originalClassDef.type))
                val lookup = it.instructionMatches[1].methodReference
                Fingerprint(definingClass = ITEM_CLASS_DESCRIPTOR, name = "getUniversalIdHelperClass")
                    .changeFirstString(classNameToExtension(lookup.definingClass))
                Fingerprint(definingClass = ITEM_CLASS_DESCRIPTOR, name = "getUniversalIdMethod")
                    .changeFirstString(lookup.name)
            }
        }
    }
