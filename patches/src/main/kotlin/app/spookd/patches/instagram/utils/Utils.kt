/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.utils

import app.spookd.patches.instagram.misc.settings.HookFlagsLoadFingerprint
import app.spookd.patches.instagram.misc.settings.SettingsStatusLoadFingerprint
import app.spookd.patches.instagram.utils.Constants.ACTIVITY_SETTINGS_STATUS_CLASS
import app.spookd.patches.instagram.utils.Constants.LOAD_FLAGS_DESCRIPTOR
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionFilter
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode

fun enableSettings(fieldName: String) {
    // The injected write is a string, so the compiler cannot catch a renamed extension field.
    SettingsStatusLoadFingerprint.classDef.fields.singleOrNull {
        it.name == fieldName && it.type == "Z" &&
            AccessFlags.PUBLIC.isSet(it.accessFlags) && AccessFlags.STATIC.isSet(it.accessFlags)
    } ?: throw PatchException("Expected public static boolean SettingsStatus.$fieldName")

    val load = SettingsStatusLoadFingerprint.method
    if (load.implementation!!.registerCount == 0) throw PatchException("SettingsStatus.load() has no register")

    // load() has no parameters, so nothing is in v0 yet at its start.
    load.addInstructions(
        0,
        """
            const/4 v0, 0x1
            sput-boolean v0, $ACTIVITY_SETTINGS_STATUS_CLASS->$fieldName:Z
        """,
    )
}

fun addFlags(functionName: String) {
    HookFlagsLoadFingerprint.method.addInstruction(
        0,
        LOAD_FLAGS_DESCRIPTOR.format(functionName),
    )
}

internal fun storyComponentType(label: String) = Fingerprint(
    returnType = "Ljava/lang/String;",
    parameters = emptyList(),
    filters = listOf(
        string(label),
        opcode(Opcode.RETURN_OBJECT, location = MatchAfterImmediately()),
    ),
).originalClassDef.type

internal fun storyBindingFingerprint(component: String, filters: List<InstructionFilter>) = Fingerprint(
    definingClass = component,
    parameters = listOf("Ljava/lang/Object;"),
    returnType = "V",
    filters = filters,
)
