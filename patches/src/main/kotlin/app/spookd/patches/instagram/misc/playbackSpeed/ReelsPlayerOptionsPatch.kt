/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.playbackSpeed

import app.spookd.patches.instagram.misc.reels.addReelMethod
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.literal
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.registersUsed
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val OPTIONS = "$PATCHES_DESCRIPTOR/ReelsPlayerOptions;"
private const val OBJECT = "Ljava/lang/Object;"
private const val STRING = "Ljava/lang/String;"
private const val USER_SESSION = "Lcom/instagram/common/session/UserSession;"
private const val CLIPS_VIEWER_CONFIG = "Lcom/instagram/clips/intf/ClipsViewerConfig;"
private const val CLIPS_VIEWER_SOURCE = "Lcom/instagram/clips/intf/ClipsViewerSource;"

private fun MethodReference.parameters() = parameterTypes.map(CharSequence::toString)

// The Reels player plays without its loop flag and records when it reaches the end.
private fun hookReelEnd(owner: String, groot: String, reels: String, request: String) {
    val completed = Fingerprint(
        definingClass = owner, returnType = "V", parameters = listOf(groot),
        filters = listOf(string("Playback completed ")),
    ).matchAll(1..1).single().method
    val completedCode = completed.implementation!!.instructions
    val notify = completedCode.mapNotNull { it.getReference<MethodReference>() }.single {
        it.definingClass != owner && it.parameterTypes.isEmpty() && it.returnType == "V"
    }
    val listenerField = completedCode.mapNotNull { it.getReference<FieldReference>() }.distinct()
        .single { it.definingClass == owner && it.type == notify.definingClass }

    val preparedFields = VideoPreparedFingerprint.originalMethod.implementation!!.instructions
        .mapNotNull { it.getReference<FieldReference>() }.distinct()
    val playRequest = preparedFields.single { it.type == request }
    val playState = preparedFields.single { it.definingClass == owner && it.type == playRequest.definingClass }
    val attachedPlayer = classDefBy(owner).fields.single { it.type == groot && !AccessFlags.STATIC.isSet(it.accessFlags) }

    val play = Fingerprint(
        definingClass = owner, returnType = "V", parameters = listOf(owner, STRING, "Z", "Z"),
        filters = listOf(
            string("IgVideoPlayerImpl.playInternal playAfterSeek: "),
            methodCall(definingClass = groot, parameters = listOf("Z"), returnType = "V"),
        ),
    ).matchAll(1..1).single()
    val setLooping = play.instructionMatches.last()
    val loop = setLooping.instruction.registersUsed.last()
    require(
        AccessFlags.STATIC.isSet(play.method.accessFlags) && play.method.parameterTypes.first().toString() == owner &&
            play.method.implementation!!.instructions[setLooping.index].location.labels.isEmpty(),
    ) { "Unexpected video player play path" }

    val looping = addReelMethod(
        owner, "spookdReelLooping", listOf("Z"), "Z", registers = 3,
        instructions = """
            if-eqz p1, :keep
            iget-object v0, p0, $listenerField
            instance-of v0, v0, $reels
            if-eqz v0, :keep
            invoke-static {}, $OPTIONS->stopLooping()Z
            move-result v0
            if-eqz v0, :keep
            const/4 p1, 0x0
            :keep
            return p1
        """,
    )
    val ended = addReelMethod(
        owner, "spookdReelEnded", listOf(groot), "V", registers = 3,
        instructions = """
            iget-object v0, p0, $attachedPlayer
            if-ne v0, p1, :done
            iget-object v0, p0, $listenerField
            instance-of v0, v0, $reels
            if-eqz v0, :done
            iget-object v0, p0, $playState
            if-eqz v0, :done
            iget-object v0, v0, $playRequest
            invoke-static {p0, v0}, $OPTIONS->onReelEnded($OBJECT$OBJECT)V
            :done
            return-void
        """,
    )
    // The static play method receives the player as its first parameter.
    play.method.addInstructions(setLooping.index, """
        invoke-direct {p0, v$loop}, $looping
        move-result v$loop
    """)
    completed.addInstruction(0, "invoke-direct/range {p0 .. p1}, $ended")
}

// Without a stored sound choice, the Reels controller asks for silence instead of Instagram's sound-on default.
private fun hookStartMuted(controller: String): MethodReference {
    val audio = Fingerprint(
        definingClass = controller, returnType = "Z", parameters = emptyList(),
        filters = listOf(methodCall(parameters = listOf("Ljava/lang/Integer;", "Z", "Z"), returnType = "Z")),
    ).matchAll(1..1).single()
    val call = audio.instructionMatches.single()
    val code = audio.method.implementation!!.instructions
    val enabled = code[call.index + 1].registersUsed.single()
    require(
        code[call.index + 1].opcode == Opcode.MOVE_RESULT && code[call.index + 2].opcode == Opcode.RETURN &&
            code[call.index + 2].registersUsed.single() == enabled && code[call.index + 2].location.labels.isEmpty(),
    ) { "Unexpected Reels audio check" }

    val sessionAudioCode = call.instruction.getReference<MethodReference>()!!.let { audioState ->
        classDefBy(audioState.definingClass).methods.single { it == audioState }.implementation!!.instructions
    }
    // Instagram's session sound choice: null until the user or Instagram turns sound on or off.
    val sessionAudio = sessionAudioCode.mapNotNull { it.getReference<FieldReference>() }.distinct()
        .single { it.type == "Ljava/lang/Boolean;" }
    val sessionAudioOf = sessionAudioCode.mapNotNull { it.getReference<MethodReference>() }.distinct()
        .single { it.returnType == sessionAudio.definingClass && it.parameters() == listOf(USER_SESSION) }
    val session = code.mapNotNull { it.getReference<FieldReference>() }.distinct()
        .single { it.definingClass == controller && it.type == USER_SESSION }

    val muted = addReelMethod(
        controller, "spookdStartReelMuted", listOf("Z"), "Z", registers = 3,
        instructions = """
            if-eqz p1, :keep
            invoke-static {}, $OPTIONS->startMuted()Z
            move-result v0
            if-eqz v0, :keep
            iget-object v0, p0, $session
            invoke-static {v0}, $sessionAudioOf
            move-result-object v0
            iget-object v0, v0, $sessionAudio
            if-nez v0, :keep
            const/4 p1, 0x0
            :keep
            return p1
        """,
    )
    audio.method.addInstructions(call.index + 2, """
        invoke-direct {p0, v$enabled}, $muted
        move-result v$enabled
    """)
    val setSound = guardAutomaticSoundOn(sessionAudio.definingClass)
    hookExpandedFeedMuted(controller, audio.method, session, sessionAudioOf, setSound)
    return audio.method
}

// A Reels viewer opened from the home feed turns the session sound off once, before its first sound check.
private fun hookExpandedFeedMuted(
    controller: String, audio: MutableMethod, session: FieldReference, sessionAudioOf: MethodReference, setSound: MethodReference,
) {
    fun instanceField(owner: String, type: String) = classDefBy(owner).fields.single {
        it.type == type && !AccessFlags.STATIC.isSet(it.accessFlags)
    }
    val config = instanceField(controller, CLIPS_VIEWER_CONFIG)
    val source = instanceField(CLIPS_VIEWER_CONFIG, CLIPS_VIEWER_SOURCE)
    val mute = addReelMethod(
        controller, "spookdMuteExpandedFeedVideo", emptyList(), "V", registers = 3,
        instructions = """
            iget-object v0, p0, $config
            if-eqz v0, :done
            iget-object v0, v0, $source
            invoke-static {p0, v0}, $OPTIONS->muteExpandedFeedVideo($OBJECT$OBJECT)Z
            move-result v0
            if-eqz v0, :done
            iget-object v0, p0, $session
            invoke-static {v0}, $sessionAudioOf
            move-result-object v0
            const/4 v1, 0x0
            invoke-virtual {v0, v1}, $setSound
            :done
            return-void
        """,
    )
    audio.addInstruction(0, "invoke-direct/range {p0 .. p0}, $mute")
}

// Guard the native automatic writes, not the setters shared by explicit taps and volume keys.
private fun guardAutomaticSoundOn(store: String): MethodReference {
    val foreground = Fingerprint(
        name = "onAppForegrounded", returnType = "V", parameters = emptyList(),
        filters = listOf(
            methodCall(smali = "Landroid/media/AudioManager;->getStreamVolume(I)I"),
            literal(36333902905964572L),
            methodCall(definingClass = store, parameters = listOf("Z"), returnType = "V"),
        ),
    ).matchAll(1..1).single()
    val setter = foreground.instructionMatches.last().instruction.getReference<MethodReference>()!!
    val timer = Fingerprint(
        definingClass = store, returnType = "V", parameters = listOf("J"),
        filters = listOf(methodCall(smali = setter.toString())),
    ).matchAll(1..1).single()
    val automaticReelsSound = Fingerprint(
        returnType = "Z", parameters = listOf(USER_SESSION, "Ljava/lang/Boolean;", "Ljava/lang/Boolean;", "I", "Z", "Z", "Z"),
        filters = listOf(methodCall(smali = setter.toString())),
    ).matchAll(1..1).single()
    for (write in listOf(foreground, timer, automaticReelsSound)) {
        val index = write.instructionMatches.last().index
        val code = write.method.implementation!!.instructions
        val (receiver, value) = code[index].registersUsed
        val previous = code[index - 1]
        val (check, scratch) = if (write == automaticReelsSound) {
            require(previous.opcode == Opcode.MOVE_RESULT_OBJECT && previous.registersUsed.single() == receiver &&
                code[index - 2].getReference<MethodReference>()?.returnType == store)
            (index - 2) to receiver
        } else {
            require(previous.opcode == Opcode.CONST_4 && previous.registersUsed.single() == value &&
                code[index + 1].opcode.setsRegister() && code[index + 1].registersUsed.first() == value)
            (index - 1) to value
        }
        require(scratch in 0..15 && code[check].location.labels.isEmpty()) { "Unexpected automatic sound write" }
        // Keep the setter call visible for Keep other audio playing regardless of patch order.
        write.method.addInstructions(check, """
            invoke-static {}, $OPTIONS->startMuted()Z
            move-result v$scratch
            if-nez v$scratch, :spookd_sound_write_done
        """, ExternalLabel("spookd_sound_write_done", code[index + 1]))
    }
    return setter
}

// Rewind only the request still installed for the tapped item, not the next player's current slot.
private fun hookReelTap(pause: Method, audio: MethodReference, request: String) {
    val controller = pause.definingClass
    val mute = classDefBy(controller).methods.single { it.parameters() == listOf("I", "Z") && it.returnType == "V" }
    val resume = classDefBy(controller).methods.single { it.parameters() == listOf(STRING, "J", "Z", "Z", "Z") && it.returnType == "V" }
    val seek = classDefBy(controller).methods.single { it.parameters() == listOf("I", "Z", "Z") && it.returnType == "Z" }
    val activeRequest = classDefBy(controller).methods.single { it.parameters().isEmpty() && it.returnType == request }
    val tap = Fingerprint(
        name = "invoke", parameters = List(6) { OBJECT }, returnType = OBJECT,
        filters = listOf(string("single_tap"), methodCall(smali = mute.toString())),
    ).matchAll(1..1).single().method
    val code = tap.implementation!!.instructions
    fun calls(method: MethodReference) = code.indices.filter { code[it].getReference<MethodReference>() == method }
    fun target(index: Int, opcode: Opcode): Int {
        val branch = code[index] as BuilderOffsetInstruction
        require(branch.opcode == opcode) { "Unexpected Reels tap branch" }
        return branch.target.location.index
    }

    val muteCalls = calls(mute)
    require(muteCalls.size == 3) { "Unexpected Reels single-tap sound routes" }
    val (pendingMute, focusMute, tapMute) = muteCalls
    val pendingRead = pendingMute - 2
    val controllerField = code[pendingRead].getReference<FieldReference>()!!
    val (pendingController, navigator) = code[pendingRead].registersUsed
    val pendingDecision = target(pendingRead - 1, Opcode.IF_NE)
    val audioCheck = calls(audio).single()
    val audioRead = audioCheck - 1
    val previewPause = target(audioRead - 1, Opcode.IF_EQZ)
    val actualPause = target(tapMute - 2, Opcode.IF_EQZ)
    val eligibility = code[actualPause].getReference<MethodReference>()!!
    require(eligibility == code[previewPause].getReference<MethodReference>() && eligibility.returnType == "Z" &&
        eligibility.parameterTypes.size == 2 && eligibility.parameterTypes[1].toString() == controllerField.definingClass)
    val item = eligibility.parameterTypes.first().toString()
    val pauseGate = code[actualPause + 3].getReference<MethodReference>()!!
    val (tapItem, state, tapNavigator, _) = code[actualPause + 3].registersUsed
    val actualGate = actualPause + 5
    val actualAction = actualGate + 1
    val focusRead = (audioCheck + 1 until focusMute).single { index ->
        code[index].getReference<FieldReference>() == controllerField &&
            code[index + 1].opcode == Opcode.IGET_OBJECT &&
            code[index + 1].getReference<FieldReference>()?.definingClass == controller &&
            code[index].registersUsed.first() == code[focusMute].registersUsed.first()
    }
    val focusCheck = focusRead + 1
    val focusController = code[focusRead].registersUsed.first()
    val scratch = code[actualGate].registersUsed.single()
    val pendingScratch = code[pendingRead - 1].registersUsed.first()
    val previewScratch = code[audioRead - 1].registersUsed.single()
    val done = target(pendingMute + 2, Opcode.GOTO_16)
    require(
        controllerField.type == controller && code[pendingRead].opcode == Opcode.IGET_OBJECT &&
            code[pendingMute].registersUsed.first() == pendingController && code[pendingRead - 2].opcode == Opcode.IGET_BOOLEAN &&
            code[pendingDecision].opcode == Opcode.IGET_OBJECT && code[pendingDecision].registersUsed == listOf(pendingScratch, navigator) &&
            code[audioRead].getReference<FieldReference>() == controllerField && code[audioRead].registersUsed[1] == navigator &&
            code[focusRead].registersUsed[1] == navigator && code[focusCheck].opcode == Opcode.IGET_OBJECT &&
            code[focusCheck].registersUsed == listOf(scratch, focusController) &&
            code[actualPause].registersUsed == listOf(tapItem, navigator) &&
            code[previewPause].registersUsed == listOf(tapItem, navigator) &&
            pauseGate == code[audioRead - 3].getReference<MethodReference>() &&
            pauseGate.parameters() == listOf(item, code[actualAction + 2].getReference<FieldReference>()!!.definingClass,
                controllerField.definingClass, "Z") &&
            code[actualPause + 3].opcode == Opcode.INVOKE_STATIC && code[actualGate].opcode == Opcode.IF_EQZ &&
            code[actualPause + 4].opcode == Opcode.MOVE_RESULT && code[actualPause + 4].registersUsed.single() == scratch &&
            code[actualAction].opcode == Opcode.INVOKE_STATIC_RANGE &&
            code[actualAction].getReference<MethodReference>()?.toString() == "LX/000H;->A1C(I)Z" &&
            code[actualAction + 1].opcode == Opcode.MOVE_RESULT && tapNavigator == navigator &&
            code[actualAction + 2].opcode == Opcode.IGET_OBJECT && code[actualAction + 2].registersUsed == listOf(scratch, state) &&
            setOf(tapItem, state, navigator, scratch).size == 4 &&
            listOf(tapItem, navigator, scratch, previewScratch, pendingScratch, focusController).all { it in 0..15 } &&
            listOf(pendingRead, audioRead, focusCheck, actualAction).all { code[it].location.labels.isEmpty() } &&
            code[done].getReference<FieldReference>()?.definingClass == "Lkotlin/Unit;" && code[done + 1].opcode == Opcode.RETURN_OBJECT,
    ) { "Unexpected Reels single-tap dispatcher" }

    // Resume and seek both use the same current item and selected slot as this check.
    val resumeCode = resume.implementation!!.instructions
    val currentItem = resumeCode.mapNotNull { it.getReference<MethodReference>() }.single {
        it.returnType == item && it.parameterTypes.isEmpty()
    }
    val viewer = resumeCode.mapNotNull { it.getReference<MethodReference>() }.distinct().single {
        it.definingClass == controller && it.returnType == currentItem.definingClass && it.parameterTypes.isEmpty()
    }
    val endedForTap = addReelMethod(controller, "spookdEndedRequestForTap", listOf(item), request, registers = 3, instructions = """
        invoke-static {}, $OPTIONS->hasEndedReel()Z
        move-result v0
        if-eqz v0, :none
        invoke-virtual {p0}, $viewer
        move-result-object v0
        invoke-interface {v0}, $currentItem
        move-result-object v0
        invoke-virtual {p1, v0}, Ljava/lang/Object;->equals($OBJECT)Z
        move-result v0
        if-eqz v0, :none
        invoke-virtual {p0}, $activeRequest
        move-result-object v0
        return-object v0
        :none
        const/4 v0, 0x0
        return-object v0
    """)
    val publicHelper = AccessFlags.PUBLIC.value or AccessFlags.FINAL.value or AccessFlags.SYNTHETIC.value
    val usePause = addReelMethod(controller, "spookdUsePauseForTap", listOf(item), "Z", registers = 3, flags = publicHelper, instructions = """
        invoke-static {}, $OPTIONS->tapPausesReel()Z
        move-result v0
        if-nez v0, :done
        invoke-direct {p0, p1}, $endedForTap
        move-result-object v0
        invoke-static {v0}, $OPTIONS->isEndedReel($OBJECT)Z
        move-result v0
        :done
        return v0
    """)
    // A failed native seek falls through without consuming the request; never restore a stale marker.
    val restart = addReelMethod(controller, "spookdRestartEndedReel", listOf(item), "Z", registers = 9, flags = publicHelper, instructions = """
        invoke-direct {p0, p1}, $endedForTap
        move-result-object p1
        invoke-static {p1}, $OPTIONS->isEndedReel($OBJECT)Z
        move-result v0
        if-eqz v0, :keep
        move-object v0, p0
        const-string v1, "seek"
        const/4 v2, 0x0
        invoke-virtual {v0, v1, v2, v2}, $pause
        const/4 v3, 0x1
        invoke-virtual {v0, v2, v2, v3}, $seek
        move-result v3
        invoke-static {p1, v3}, $OPTIONS->finishEndedReelSeek(${OBJECT}Z)Z
        move-result v4
        if-eqz v3, :keep
        if-eqz v4, :handled
        const-string v1, "resume"
        const-wide/16 v2, 0x0
        const/4 v4, 0x0
        const/4 v5, 0x0
        const/4 v6, 0x0
        invoke-virtual/range {v0 .. v6}, $resume
        :handled
        const/4 v0, 0x1
        return v0
        :keep
        const/4 v0, 0x0
        return v0
    """)

    // Cover the pending mute shortcut, classification, and both actual mute actions without replacing native tap gates.
    fun branch(index: Int, target: Int, register: Int, invoke: MethodReference, loadController: Boolean = true) {
        val load = if (loadController) "iget-object v$register, v$navigator, $controllerField" else ""
        val receiver = if (loadController) register else focusController
        tap.addInstructions(index, """
            $load
            invoke-virtual {v$receiver, v$tapItem}, $invoke
            move-result v$register
            if-nez v$register, :spookd_tap_branch
        """, ExternalLabel("spookd_tap_branch", code[target]))
    }
    branch(actualAction, done, scratch, restart)
    branch(focusCheck, actualPause, scratch, usePause, loadController = false)
    branch(audioRead, previewPause, previewScratch, usePause)
    branch(pendingRead, pendingDecision, pendingScratch, usePause)
}

@Suppress("unused")
val reelsPlayerOptionsPatch =
    patch(
        name = "Reels player options",
        description = "Adds switches to start Reels and expanded feed videos muted, stop Reels from looping, and tap a Reel to pause it instead of muting it.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch, defaultPlaybackSpeedPatch)

        execute {
            val owner = VideoPreparedFingerprint.method.definingClass
            val groot = VideoPreparedFingerprint.method.parameterTypes.single().toString()
            val reelListener = ReelPreparedListenerFingerprint.originalMethod
            val request = reelListener.parameterTypes.first().toString()
            val pause = Fingerprint(
                returnType = "V", parameters = listOf(STRING, "Z", "Z"),
                filters = listOf(string("ClipsVideoPlayerController.pauseCurrentPlayer pauseReason="), string("single_tap_paused")),
            ).matchAll(1..1).single().method

            hookReelEnd(owner, groot, reelListener.definingClass, request)
            val audio = hookStartMuted(pause.definingClass)
            hookReelTap(pause, audio, request)

            enableSettings("reelsPlayerOptions")
        }
    }
