/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.audio

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.literal
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.p0Register
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val EXTENSION_CLASS = "$PATCHES_DESCRIPTOR/audio/KeepOtherAudio;"
private const val FOCUS_LISTENER = "Landroid/media/AudioManager\$OnAudioFocusChangeListener;"

// Instagram's audio focus helper: asks Android for audio focus for a player that is about to play sound.
private object AudioFocusRequestFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf(FOCUS_LISTENER),
    filters = listOf(
        literal(36327855597378316L),
        methodCall(smali = "Landroid/media/AudioManager;->requestAudioFocus(${FOCUS_LISTENER}II)I"),
    ),
)

// The helper subclass shared by an account's players, which hands focus from one player to the next.
private object SharedAudioFocusReleaseFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL, AccessFlags.DECLARED_SYNCHRONIZED),
    returnType = "V",
    parameters = listOf(FOCUS_LISTENER, "L", "Z"),
    filters = listOf(literal(36333902906095646L)),
)

// Its request, which remembers the player before it asks the helper for focus.
private object SharedAudioFocusRequestFingerprint : Fingerprint(
    classFingerprint = SharedAudioFocusReleaseFingerprint,
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL, AccessFlags.DECLARED_SYNCHRONIZED),
    returnType = "V",
    parameters = listOf(FOCUS_LISTENER, "L", "L", "Ljava/lang/Integer;"),
    filters = listOf(methodCall(smali = "$FOCUS_LISTENER->onAudioFocusChange(I)V")),
)

private const val AUDIO_FOCUS_REQUEST = "Landroid/media/AudioFocusRequest;"
private const val AUDIO_MANAGER = "Landroid/media/AudioManager;"
private const val REQUEST_FOCUS = "$AUDIO_MANAGER->requestAudioFocus($AUDIO_FOCUS_REQUEST)I"
private const val SOUND_STATE = "LX/03he;"

// The foreground observer first resets a stale choice, then checks whether to unmute for other media.
private object SoundOnForOtherMediaFingerprint : Fingerprint(
    name = "onAppForegrounded",
    returnType = "V",
    parameters = emptyList(),
    filters = listOf(
        methodCall(smali = "$SOUND_STATE->A08(Z)Z"),
        methodCall(smali = "$AUDIO_MANAGER->getStreamVolume(I)I"),
        literal(36333902905964572L),
        methodCall(smali = "$SOUND_STATE->A05(Z)V"),
    ),
)

private object SetSoundExtensionFingerprint : Fingerprint(
    definingClass = EXTENSION_CLASS,
    name = "setSound",
    returnType = "V",
    parameters = listOf("Ljava/lang/Object;", "Z"),
)

// Reels picture-in-picture's onCreate builds the direct request before checking the player's mode.
private object PipFocusSetupFingerprint : Fingerprint(
    name = "onCreate",
    returnType = "V",
    parameters = listOf("Landroid/os/Bundle;"),
    filters = listOf(
        string("clips_pip_fragment"),
        methodCall(smali = "Landroid/media/AudioFocusRequest\$Builder;->setOnAudioFocusChangeListener($FOCUS_LISTENER)Landroid/media/AudioFocusRequest\$Builder;"),
        methodCall(smali = REQUEST_FOCUS),
    ),
)

// Its later check, which asks again through the player or directly.
private fun pipFocusCheck(pipType: String) = Fingerprint(
    name = "run",
    returnType = "V",
    parameters = emptyList(),
    filters = listOf(
        fieldAccess(opcode = Opcode.IGET_OBJECT, type = pipType),
        methodCall(smali = "$AUDIO_MANAGER->isMusicActive()Z"),
        methodCall(smali = REQUEST_FOCUS),
    ),
)

private object RequestPipFocusExtensionFingerprint : Fingerprint(
    definingClass = EXTENSION_CLASS,
    name = "requestPipFocus",
    returnType = "V",
    parameters = listOf("Ljava/lang/Object;", "Ljava/lang/Object;", "Ljava/lang/Object;", "Ljava/lang/Object;"),
)

private fun MutableMethod.reference(index: Int) = getInstruction<ReferenceInstruction>(index).reference

// Skips a request when not allowed, jumping to skipTo; temp is a register that is not read before it is written.
private fun MutableMethod.gatePipFocus(index: Int, pip: Int, temp: Int, skipTo: Int) {
    addInstructions(
        index,
        """
        invoke-static/range {v$pip .. v$pip}, $EXTENSION_CLASS->allowPipFocusRequest(Ljava/lang/Object;)Z
        move-result v$temp
        if-eqz v$temp, :spookd_pip_focus_skip
        """.trimIndent(),
        ExternalLabel("spookd_pip_focus_skip", getInstruction(skipTo)),
    )
}

// Gates the direct request: the two flags it sets, then the request, which is skipped when the request is null.
private fun MutableMethod.gatePipDirectFocus(pipType: String): Pair<FieldReference, FieldReference> {
    val list = instructions
    val read = list.indices.single { index ->
        list[index].opcode == Opcode.IGET_OBJECT && list[index].getReference<FieldReference>()?.let {
            it.definingClass == pipType && it.type == AUDIO_FOCUS_REQUEST
        } == true
    }
    require(list[read - 1].opcode == Opcode.CONST_STRING && list[read + 1].opcode == Opcode.IF_EQZ)
    val flags = read - 3
    val requested = reference(flags) as FieldReference
    val held = reference(flags + 1) as FieldReference
    val write = getInstruction<TwoRegisterInstruction>(flags)
    require((flags..flags + 1).all { list[it].opcode == Opcode.IPUT_BOOLEAN } &&
        requested.definingClass == pipType && held.definingClass == pipType &&
        getInstruction<TwoRegisterInstruction>(read).registerB == write.registerB &&
        getInstruction<TwoRegisterInstruction>(flags + 1).let {
            it.registerA == write.registerA && it.registerB == write.registerB
        }) { "Unexpected picture-in-picture focus flags" }
    val skipTo = getInstruction<BuilderOffsetInstruction>(read + 1).target.location.index
    val before = list[flags - 1]
    if (before.opcode == Opcode.CONST_4 && (before as OneRegisterInstruction).registerA == write.registerA) {
        gatePipFocus(flags - 1, write.registerB, write.registerA, skipTo)
    } else {
        val scratch = getInstruction<OneRegisterInstruction>(read - 1).registerA
        require(scratch != write.registerA && scratch != write.registerB)
        gatePipFocus(flags, write.registerB, scratch, skipTo)
    }
    return requested to held
}

// Gates the player-managed request: from the read of the player's focus handler to the call.
private fun MutableMethod.gatePipPlayerFocus(handlerField: FieldReference, request: MethodReference) {
    val list = instructions
    val call = list.indexOfFirst {
        it.opcode == Opcode.INVOKE_VIRTUAL && (it as ReferenceInstruction).reference == request
    }
    if (call < 0) throw PatchException("Unexpected picture-in-picture player focus request")
    val pip = getInstruction<FiveRegisterInstruction>(call).registerD
    val handlerRead = (call - 1 downTo 0).first {
        list[it].opcode == Opcode.IGET_OBJECT && reference(it) == handlerField &&
            getInstruction<TwoRegisterInstruction>(it).registerB == pip
    }
    gatePipFocus(handlerRead, pip, getInstruction<TwoRegisterInstruction>(handlerRead).registerA, call + 1)
}

@Suppress("unused")
val keepOtherAudioPatch =
    patch(
        name = "Keep other audio playing",
        description = "Adds an option to keep music and other apps' audio playing when Instagram opens or plays " +
            "muted videos. Instagram takes audio focus only after you turn its sound on.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            val helper = AudioFocusRequestFingerprint.classDef
            val sharedRequest = SharedAudioFocusRequestFingerprint.method
            if (SharedAudioFocusRequestFingerprint.classDef.superclass != helper.type ||
                sharedRequest.parameterTypes[2].toString() != sharedRequest.definingClass
            ) {
                throw PatchException("Unexpected shared audio focus helper")
            }
            // The helper's entry for a player, which goes on to the request.
            val requestName = AudioFocusRequestFingerprint.originalMethod.name
            val helperEntry = helper.methods.singleOrNull { method ->
                method.name != requestName && !AccessFlags.STATIC.isSet(method.accessFlags) &&
                    method.returnType == "V" && method.parameterTypes.map(CharSequence::toString) == listOf(FOCUS_LISTENER) &&
                    method.implementation?.instructions?.any { instruction ->
                        instruction.getReference<MethodReference>()
                            ?.let { it.definingClass == helper.type && it.name == requestName } == true
                    } == true
            } ?: throw PatchException("Could not find the audio focus helper entry")
            // The router players call: it hands the request to the helper, or to the player's own focus
            // handling when Instagram's player-managed focus is on.
            val router = Fingerprint(
                accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
                returnType = "V",
                parameters = listOf(FOCUS_LISTENER, "L", "Z"),
                filters = listOf(methodCall(smali = "${helper.type}->${helperEntry.name}(${FOCUS_LISTENER})V")),
            ).method

            val foreground = SoundOnForOtherMediaFingerprint.matchAll().single()
            val soundSetter = foreground.instructionMatches.last().methodReference
            val timedSoundOn = Fingerprint(
                definingClass = SOUND_STATE, parameters = listOf("J"), returnType = "V",
                filters = listOf(methodCall(smali = soundSetter.toString())),
            ).method
            // Explicit mute/unmute can use either setter selected by A06(ZZ)V.
            val setChoice = "$SOUND_STATE->A01(${SOUND_STATE}Ljava/lang/Boolean;)V"
            val soundSetters = Fingerprint(
                definingClass = SOUND_STATE, parameters = listOf("Z"), returnType = "V",
                accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
                filters = listOf(methodCall(smali = setChoice)),
            ).matchAll().map { it.method }
            require(soundSetters.size == 2 && soundSetters.any { it == soundSetter }) { "Unexpected sound setters" }

            SetSoundExtensionFingerprint.method.addInstructions(
                0,
                """
                check-cast p0, $SOUND_STATE
                invoke-virtual {p0, p1}, $soundSetter
                return-void
                """.trimIndent(),
            )

            listOf(AudioFocusRequestFingerprint.method, sharedRequest, router).forEach { request ->
                if (request.p0Register < 1) throw PatchException("Unexpected audio focus request")
                request.addInstructions(
                    0,
                    """
                    invoke-static {}, $EXTENSION_CLASS->allowFocusRequest()Z
                    move-result v0
                    if-nez v0, :spookd_audio_focus_original
                    return-void
                    """.trimIndent(),
                    ExternalLabel("spookd_audio_focus_original", request.getInstruction(0)),
                )
            }

            foreground.method.apply {
                val check = foreground.instructionMatches.first().index
                val state = getInstruction<FiveRegisterInstruction>(check).registerC
                val scratch = getInstruction<FiveRegisterInstruction>(check).registerD
                val managerCast = getInstruction<OneRegisterInstruction>(check - 2)
                val skip = getInstruction<BuilderOffsetInstruction>(check + 2)
                require(managerCast.opcode == Opcode.CHECK_CAST && reference(check - 2).toString() == AUDIO_MANAGER &&
                    getInstruction(check - 1).opcode == Opcode.CONST_4 && skip.opcode == Opcode.IF_NEZ &&
                    scratch == getInstruction<OneRegisterInstruction>(check - 1).registerA &&
                    scratch == getInstruction<OneRegisterInstruction>(check + 1).registerA &&
                    scratch != managerCast.registerA && scratch != state) { "Unexpected foreground sound check" }
                addInstructions(
                    check - 1,
                    """
                    invoke-static {v$state, v${managerCast.registerA}}, $EXTENSION_CLASS->onForeground(Ljava/lang/Object;$AUDIO_MANAGER)Z
                    move-result v$scratch
                    if-nez v$scratch, :spookd_sound_on_done
                    """.trimIndent(),
                    ExternalLabel("spookd_sound_on_done", getInstruction(skip.target.location.index)),
                )
            }

            timedSoundOn.apply {
                if (p0Register < 1) throw PatchException("Unexpected timed sound on")
                addInstructions(
                    0,
                    """
                    invoke-static {}, $EXTENSION_CLASS->skipTimedSoundOn()Z
                    move-result v0
                    if-eqz v0, :spookd_timed_sound_on_original
                    return-void
                    """.trimIndent(),
                    ExternalLabel("spookd_timed_sound_on_original", getInstruction(0)),
                )
            }

            soundSetters.forEach { it.addInstruction(0, "invoke-static {p1}, $EXTENSION_CLASS->onSoundSet(Z)V") }

            // Reels picture-in-picture asks for focus on its own, directly or through the player.
            val pipCreate = PipFocusSetupFingerprint.matchAll().single().method
            val pipType = pipCreate.definingClass
            val pipCheck = pipFocusCheck(pipType).matchAll().single().method
            val checkList = pipCheck.instructions
            val playerCall = checkList.indices.single { index ->
                val instruction = checkList[index]
                instruction.opcode == Opcode.INVOKE_VIRTUAL &&
                    instruction.getReference<MethodReference>()?.let {
                        it.returnType == "V" && it.parameterTypes.map(CharSequence::toString).let { types ->
                            types.size == 3 && types[0] == FOCUS_LISTENER && types[2] == "Lkotlin/jvm/functions/Function1;"
                        }
                    } == true
            }
            if (playerCall < 8) throw PatchException("Could not find the picture-in-picture player focus request")
            val playerRequest = pipCheck.reference(playerCall) as MethodReference
            fun fieldRead(index: Int, opcode: Opcode) = checkList[index].takeIf { it.opcode == opcode }
                ?.let { pipCheck.reference(index) as FieldReference }?.takeIf { it.definingClass == pipType }
            val handler = fieldRead(playerCall - 5, Opcode.IGET_OBJECT)?.takeIf { it.type == playerRequest.definingClass }
            val playerItem = fieldRead(playerCall - 4, Opcode.IGET_OBJECT)
            val callbackId = (checkList[playerCall - 3] as? NarrowLiteralInstruction)?.narrowLiteral
            val callback = checkList[playerCall - 2].takeIf { it.opcode == Opcode.NEW_INSTANCE }
                ?.let { pipCheck.reference(playerCall - 2).toString() }
            val callbackInit = checkList[playerCall - 1].takeIf { it.opcode == Opcode.INVOKE_DIRECT }
                ?.let { pipCheck.reference(playerCall - 1) as MethodReference }
                ?.takeIf { it.toString() == "$callback-><init>(Ljava/lang/Object;I)V" }
            val playerManaged = checkList[playerCall - 8].takeIf { it.opcode == Opcode.INVOKE_STATIC }
                ?.let { pipCheck.reference(playerCall - 8) as MethodReference }
                ?.takeIf { it.returnType == "Z" && it.parameterTypes.map(CharSequence::toString) == listOf(pipType) }
            val flagReads = (0 until playerCall - 8).filter { checkList[it].opcode == Opcode.IGET_BOOLEAN }.takeLast(2)
                .map { fieldRead(it, Opcode.IGET_BOOLEAN) }
            val (focusRequested, focusHeld) = pipCheck.gatePipDirectFocus(pipType)
            val playerFocusHeld = flagReads.firstOrNull()
            if (handler == null || playerItem == null || callbackId == null || callback == null || callbackInit == null ||
                playerManaged == null || playerFocusHeld == null || flagReads.getOrNull(1) != focusRequested
            ) {
                throw PatchException("Unexpected picture-in-picture focus check")
            }
            val pipFields = classDefBy(pipType).fields
            val focusRequest = pipFields.singleOrNull { it.type == AUDIO_FOCUS_REQUEST }
            val audioManager = pipFields.singleOrNull { it.type == AUDIO_MANAGER }
            if (focusRequest == null || audioManager == null) throw PatchException("Unexpected picture-in-picture fields")

            pipCheck.gatePipPlayerFocus(handler, playerRequest)
            pipCreate.gatePipDirectFocus(pipType)
            Fingerprint(
                name = "invoke",
                returnType = "Ljava/lang/Object;",
                parameters = listOf(),
                filters = listOf(
                    fieldAccess(reference = handler, opcode = Opcode.IGET_OBJECT),
                    methodCall(smali = playerRequest.toString()),
                ),
            ).matchAll().single().method.gatePipPlayerFocus(handler, playerRequest)

            // The same choice as the later check, without its music check, for a request the switch skipped.
            RequestPipFocusExtensionFingerprint.method.apply {
                val stubReturn = getInstruction(0)
                if (stubReturn.opcode != Opcode.RETURN_VOID) throw PatchException("Unexpected picture-in-picture retry stub")
                // The direct request, reached from the block below once the fragment was cast.
                addInstructions(
                    0,
                    """
                    iget-boolean p1, p0, $focusHeld
                    if-nez p1, :spookd_pip_retry_done
                    const/4 p1, 0x1
                    iput-boolean p1, p0, $focusRequested
                    iput-boolean p1, p0, $focusHeld
                    iget-object p1, p0, $focusRequest
                    if-eqz p1, :spookd_pip_retry_done
                    iget-object p2, p0, $audioManager
                    if-eqz p2, :spookd_pip_retry_done
                    invoke-virtual {p2, p1}, $AUDIO_MANAGER->requestAudioFocus($AUDIO_FOCUS_REQUEST)I
                    """.trimIndent(),
                    ExternalLabel("spookd_pip_retry_done", stubReturn),
                )
                val direct = getInstruction(0)
                addInstructions(
                    0,
                    """
                    check-cast p0, $pipType
                    invoke-virtual {p0}, Landroidx/fragment/app/Fragment;->isAdded()Z
                    move-result p1
                    if-eqz p1, :spookd_pip_retry_done
                    iget-boolean p1, p0, $playerFocusHeld
                    if-nez p1, :spookd_pip_retry_done
                    invoke-static {p0}, $playerManaged
                    move-result p1
                    if-eqz p1, :spookd_pip_retry_direct
                    iget-boolean p1, p0, $focusRequested
                    if-nez p1, :spookd_pip_retry_done
                    iget-object p1, p0, $handler
                    const/16 p2, $callbackId
                    new-instance p3, $callback
                    invoke-direct {p3, p0, p2}, $callbackInit
                    iget-object p2, p0, $playerItem
                    invoke-virtual {p1, p0, p2, p3}, $playerRequest
                    return-void
                    """.trimIndent(),
                    ExternalLabel("spookd_pip_retry_done", stubReturn),
                    ExternalLabel("spookd_pip_retry_direct", direct),
                )
            }

            enableSettings("keepOtherAudio")
        }
    }
