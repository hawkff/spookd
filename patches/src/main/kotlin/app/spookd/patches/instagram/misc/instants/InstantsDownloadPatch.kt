/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.instants

import app.spookd.patches.instagram.entity.decoder.USER_MODEL_CLASS_NAME as USER
import app.spookd.patches.instagram.entity.decoder.MEDIA_CLASS_NAME
import app.spookd.patches.instagram.entity.mediadata.mediaDataEntity
import app.spookd.patches.instagram.misc.settings.accountSettingsPatch
import app.spookd.patches.instagram.misc.download.downloadCachePatch
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.INSTANTS_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.registersUsed
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val INSTANTS_DOWNLOAD_HOOK_DESCRIPTOR = "$INSTANTS_DESCRIPTOR/InstantsDownloadHook;"
private const val VIEWER_MODEL = "Lcom/instagram/quicksnap/viewer/viewmodel/QuickSnapConsumptionViewModel;"
private const val DISPLAY_BRIDGE = "spookdRetainDisplayedInstant"
private const val STRING_EQUALS = "Ljava/lang/String;->equals(Ljava/lang/Object;)Z"

private object ShowingCallbackFingerprint : Fingerprint(
    name = "<init>",
    strings = listOf("onMediaShowingChange(Ljava/lang/String;Z)V"),
)

/** The callback's exact-ID success edge, before unrelated sender-timing bookkeeping. */
private fun showingItemFingerprint(owner: String, item: String) = Fingerprint(
    definingClass = owner,
    name = "invoke",
    parameters = listOf("Ljava/lang/Object;", "Ljava/lang/Object;"),
    returnType = "Ljava/lang/Object;",
    filters = listOf(
        fieldAccess(definingClass = item, type = "Ljava/lang/String;", opcode = Opcode.IGET_OBJECT),
        methodCall(smali = STRING_EQUALS, location = MatchAfterImmediately()),
        opcode(Opcode.MOVE_RESULT, MatchAfterImmediately()),
        opcode(Opcode.IF_EQZ, MatchAfterImmediately()),
        fieldAccess(definingClass = item, type = "Ljava/lang/Integer;", opcode = Opcode.IGET_OBJECT,
            location = MatchAfterImmediately()),
        opcode(Opcode.IF_NEZ, MatchAfterImmediately()),
    ),
)

@Suppress("unused")
val instantsDownloadPatch = patch(
    name = "Save Instants",
    description = "Retains photos and videos from Instants you view so saved files stay available offline.",
) {
    dependsOn(settingsPatch, accountSettingsPatch, downloadCachePatch, mediaDataEntity)
    compatibleWith(COMPATIBILITY_INSTAGRAM)

    execute {
        val ownerType = ShowingCallbackFingerprint.matchAll(1..1).single().originalClassDef.type
        val itemType = InstantItemFingerprint.originalClassDef.type
        val match = showingItemFingerprint(ownerType, itemType).matchAll(1..1).single()
        val method = match.method
        val code = method.instructions.toList()
        val idRead = match.instructionMatches.first().index
        val start = idRead - 15
        val expected = listOf(
            Opcode.IF_EQZ, Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT_OBJECT, Opcode.IGET_OBJECT,
            Opcode.INVOKE_STATIC, Opcode.MOVE_RESULT_OBJECT, Opcode.INVOKE_VIRTUAL, Opcode.MOVE_RESULT_OBJECT,
            Opcode.INVOKE_INTERFACE, Opcode.MOVE_RESULT, Opcode.IF_EQZ, Opcode.INVOKE_INTERFACE,
            Opcode.MOVE_RESULT_OBJECT, Opcode.MOVE_OBJECT, Opcode.CHECK_CAST, Opcode.IGET_OBJECT,
            Opcode.INVOKE_VIRTUAL, Opcode.MOVE_RESULT, Opcode.IF_EQZ, Opcode.IGET_OBJECT, Opcode.IF_NEZ,
        )
        if (start < 8 || code.subList(start, start + expected.size).map { it.opcode } != expected) {
            throw PatchException("Unexpected Instants showing-item scan")
        }
        fun at(offset: Int) = code[start + offset]
        fun target(offset: Int) = (at(offset) as BuilderOffsetInstruction).target.location.index
        val itemRegister = at(15).registersUsed.last()
        val viewerRegister = at(1).registersUsed.single()
        val idRegister = at(16).registersUsed.first()
        val equalityResult = at(17).registersUsed.single()
        val stateGetter = at(1).getReference<MethodReference>()!!
        val flatten = at(4).getReference<MethodReference>()!!
        val iterator = at(7).registersUsed.single()
        val candidate = at(12).registersUsed.single()
        val falseTarget = target(0)
        val insertIndex = start + 19
        val equalities = code.indices.filter { index ->
            code[index].getReference<MethodReference>()?.toString() == STRING_EQUALS &&
                code.getOrNull(index + 3)?.getReference<FieldReference>()?.let {
                    it.definingClass == itemType && it.type == "Ljava/lang/Integer;"
                } == true
        }
        val showing = at(0).registersUsed.single()
        val event = at(-2).getReference<MethodReference>()
        if (equalities != listOf(start + 16) ||
            at(-8).opcode != Opcode.CHECK_CAST || at(-8).getReference<TypeReference>()?.type != "Ljava/lang/String;" ||
            at(-8).registersUsed != listOf(idRegister) || at(-6).opcode != Opcode.MOVE_RESULT ||
            at(-6).registersUsed != listOf(showing) ||
            event?.parameterTypes?.map { it.toString() } != listOf("Ljava/lang/String;", "Z") || event?.returnType != "V" ||
            at(-2).registersUsed.drop(1) != listOf(idRegister, showing) ||
            stateGetter.definingClass != VIEWER_MODEL || stateGetter.parameterTypes.map { it.toString() } != listOf(VIEWER_MODEL) ||
            flatten.parameterTypes.map { it.toString() } != listOf("Ljava/lang/Iterable;") ||
            flatten.returnType != "Ljava/util/ArrayList;" ||
            at(6).getReference<MethodReference>()?.toString() != "Ljava/util/AbstractCollection;->iterator()Ljava/util/Iterator;" ||
            at(8).getReference<MethodReference>()?.toString() != "Ljava/util/Iterator;->hasNext()Z" ||
            at(11).getReference<MethodReference>()?.toString() != "Ljava/util/Iterator;->next()Ljava/lang/Object;" ||
            at(8).registersUsed != listOf(iterator) || at(11).registersUsed != listOf(iterator) ||
            at(13).registersUsed != listOf(itemRegister, candidate) ||
            at(14).getReference<TypeReference>()?.type != itemType || at(14).registersUsed != listOf(itemRegister) ||
            at(16).registersUsed != listOf(idRegister, at(15).registersUsed.first()) ||
            at(18).registersUsed != listOf(equalityResult) || target(18) != start + 8 || target(20) != start + 8 ||
            at(19).registersUsed.last() != itemRegister || at(20).registersUsed != listOf(at(19).registersUsed.first()) ||
            falseTarget <= start + 20 ||
            target(10) !in ((start + 21) until falseTarget) || itemRegister !in 0..15 || viewerRegister !in 0..15
        ) throw PatchException("Instants showing, exact-ID selection or iterator control flow changed")
        val receiverCasts = code.subList(maxOf(0, start - 8), start).filter {
            it.opcode == Opcode.CHECK_CAST && it.getReference<TypeReference>()?.type == VIEWER_MODEL &&
                it.registersUsed == listOf(viewerRegister)
        }
        if (receiverCasts.size != 1) throw PatchException("Expected the bound Instants viewer receiver")

        fun publicFinalField(owner: String, type: String) = classDefBy(owner).instanceFields.singleOrNull {
            it.type == type && AccessFlags.PUBLIC.isSet(it.accessFlags) && AccessFlags.FINAL.isSet(it.accessFlags)
        } ?: throw PatchException("Expected one final Instants field of type $type")
        val mediaField = publicFinalField(itemType, MEDIA_CLASS_NAME)
        val authorField = publicFinalField(itemType, USER)
        val sessionField = publicFinalField(VIEWER_MODEL, USER_SESSION_CLASS)
        val owner = mutableClassDefBy(ownerType)
        if (owner.methods.any { it.name == DISPLAY_BRIDGE }) throw PatchException("Instants display bridge already exists")
        val bridge = ImmutableMethod(
            ownerType, DISPLAY_BRIDGE,
            listOf(itemType, VIEWER_MODEL).map { ImmutableMethodParameter(it, emptySet(), null) }, "V",
            AccessFlags.PRIVATE.value or AccessFlags.STATIC.value or AccessFlags.SYNTHETIC.value,
            emptySet(), emptySet(), MutableMethodImplementation(5),
        ).toMutable().apply {
            addInstructions(0, """
                iget-object v0, p0, $mediaField
                iget-object v1, p0, $authorField
                iget-object v2, p1, $sessionField
                invoke-static {v0, v1, v2}, $INSTANTS_DOWNLOAD_HOOK_DESCRIPTOR->onInstantDisplayed(Ljava/lang/Object;Ljava/lang/Object;$USER_SESSION_CLASS)V
                return-void
            """.trimIndent())
        }
        // No caller register is written; false/dispose and unmatched items never reach this success edge.
        val nativeTargets = code.filterIsInstance<BuilderOffsetInstruction>().map { it to code[it.target.location.index] }
        if (nativeTargets.any { it.second === code[insertIndex] }) {
            throw PatchException("Instants capture edge has an unexpected incoming branch")
        }
        owner.methods.add(bridge)
        method.addInstruction(insertIndex, "invoke-static {v$itemRegister, v$viewerRegister}, $bridge")
        // Normalize switch/payload fixups before reading label indices, not inside an indexed getter.
        val updated = method.instructions.toList()
        if (nativeTargets.any { (branch, instruction) -> updated.getOrNull(branch.target.location.index) !== instruction }) {
            throw PatchException("Instants display insertion changed native branch targets")
        }
        enableSettings("instantsDownload")
    }
}
