/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.entity.dialogbox

import app.crimera.utils.changeFirstString
import app.crimera.utils.classNameToExtension
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.patch

private fun extensionMethod(name: String) = Fingerprint(definingClass = EXTENSION_CLASS_DESCRIPTOR, name = name)

val instagramDialogBoxEntity =
    patch(
        description = "This patch is used for decoding obfuscated code of the native box of Instagram",
    ) {
        execute {
            extensionMethod("<init>").changeFirstString(
                classNameToExtension(GetDialogFingerprint.originalClassDef.type),
            )

            extensionMethod("getDialog").changeFirstString(GetDialogFingerprint.originalMethod.name)

            ShowDialogHelperFingerprint.instructionMatches.let {
                extensionMethod("setTitle").changeFirstString(it[0].fieldReference.name)
                extensionMethod("setMessage").changeFirstString(it[1].methodReference.name)
                extensionMethod("setCancelable").changeFirstString(it[3].methodReference.name)
                extensionMethod("setCanceledOnTouchOutside").changeFirstString(it[5].methodReference.name)
                extensionMethod("setNegativeButton").changeFirstString(it[7].methodReference.name)
                extensionMethod("setPositiveButton").changeFirstString(it[9].methodReference.name)
                extensionMethod("setOnDismissListener").changeFirstString(it[10].methodReference.name)
            }

            extensionMethod("addDialogMenuItems").changeFirstString(AddDialogMenuItemsFingerprint.originalMethod.name)

            extensionMethod("clearMenuBottomCorners").changeFirstString(
                GetDialogFingerprint.instructionMatches.last().fieldReference.name,
            )
        }
    }
