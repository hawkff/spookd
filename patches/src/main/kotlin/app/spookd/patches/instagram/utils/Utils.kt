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
import app.morphe.patcher.Match
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.removeInstructions
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.string
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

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

/** Throws unless [accessFlags] of [member], which the extension calls or reads, are public. */
internal fun requirePublic(member: String, accessFlags: Int) {
    if (!AccessFlags.PUBLIC.isSet(accessFlags)) throw PatchException("$member is not public")
}

/** Type referenced by a matched instruction such as a check-cast or new-instance. */
internal val Match.InstructionMatch.typeReference: String
    get() = instruction.getReference<TypeReference>()!!.type

internal fun MethodReference.parameterList() = parameterTypes.map(CharSequence::toString)

/** Replaces the instructions of this extension stub with [smali]; it keeps the registers it was compiled with. */
internal fun MutableMethod.replaceBody(smali: String) {
    removeInstructions(0, instructions.size)
    addInstructions(0, smali.trimIndent())
}

/** Replaces this extension stub with a method of [registers] registers, parameters included, that runs [smali]. */
internal fun MutableMethod.replaceBody(registers: Int, smali: String): MutableMethod {
    val stub = this
    val replacement = ImmutableMethod(
        definingClass, name, parameters, returnType, accessFlags, annotations, hiddenApiRestrictions,
        MutableMethodImplementation(registers),
    ).toMutable()
    replacement.addInstructions(0, smali.trimIndent())
    mutableClassDefBy(definingClass).methods.apply {
        remove(stub)
        add(replacement)
    }
    return replacement
}

/**
 * Returns from this void method before the instruction at [index] if [call] gives true.
 * [register] takes the result of [call], so it must be free there. [continueLabel] is the instruction at [index].
 */
internal fun MutableMethod.returnVoidIf(call: String, register: String, continueLabel: String, index: Int = 0) =
    returnIf(call, register, continueLabel, index, "return-void")

/** Like [returnVoidIf], for a method that returns a boolean or an object: it returns false or null. */
internal fun MutableMethod.returnZeroIf(call: String, register: String, continueLabel: String, index: Int = 0) {
    val returnOpcode = when {
        returnType == "Z" -> "return"
        returnType.startsWith("L") -> "return-object"
        else -> throw PatchException("Unexpected return type of $this")
    }
    returnIf(call, register, continueLabel, index, "const/4 $register, 0x0\n$returnOpcode $register")
}

private fun MutableMethod.returnIf(
    call: String, register: String, continueLabel: String, index: Int, returnInstructions: String,
) = addInstructions(
    index,
    "${call.trimIndent()}\nmove-result $register\nif-eqz $register, :$continueLabel\n$returnInstructions",
    ExternalLabel(continueLabel, getInstruction(index)),
)

/** Adds a method of [registers] registers, parameters included, to [owner]. */
internal fun addMethod(
    owner: String, name: String, parameters: List<String>, returnType: String,
    registers: Int, flags: Int = AccessFlags.PRIVATE.value or AccessFlags.SYNTHETIC.value,
    instructions: String,
): MutableMethod = ImmutableMethod(
    owner, name, parameters.map { ImmutableMethodParameter(it, null, null) }, returnType,
    flags, null, null, MutableMethodImplementation(registers),
).toMutable().apply {
    addInstructions(0, instructions.trimIndent())
    mutableClassDefBy(owner).methods.add(this)
}
