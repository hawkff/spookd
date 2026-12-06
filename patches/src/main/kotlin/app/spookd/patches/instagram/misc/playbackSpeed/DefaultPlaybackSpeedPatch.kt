/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.playbackSpeed

import app.spookd.patches.instagram.entity.decoder.MEDIA_CLASS_NAME
import app.spookd.patches.instagram.misc.overflowMenuButton.reels.hookReelOverflowMenuButton
import app.spookd.patches.instagram.misc.reels.addReelMethod
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.removeInstructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.registersUsed
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val PLAYBACK_SPEED_CLASS = "$PATCHES_DESCRIPTOR/PlaybackSpeed;"
private const val OBJECT = "Ljava/lang/Object;"
private const val ITEM = "LX/04Dh;"
private const val CONTROLLER = "LX/07Ft;"
private const val REEL_PLAYER = "LX/0BYx;"
private const val SPEED_OPTION = "LX/003F;"
private const val FLOAT = "Ljava/lang/Float;"
private const val SPEED_SETTER = "LX/03Jc;->A0U(F)V"

// IgVideoPlayerImpl's prepared callback; its parameter is the player that owns the speed.
internal object VideoPreparedFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf("L"),
    filters = listOf(string("IgVideoPlayerImpl.onPreparedInternal")),
)

private object ReelSetSpeedFingerprint : Fingerprint(
    definingClass = REEL_PLAYER,
    name = "Hcd",
    returnType = "V",
    parameters = listOf("F"),
    filters = listOf(methodCall(smali = SPEED_SETTER)),
)

// The Reels player's listener, which IgVideoPlayerImpl notifies.
internal object ReelPreparedListenerFingerprint : Fingerprint(
    definingClass = "LX/0ECk;",
    name = "Gni",
    returnType = "V",
    parameters = listOf("LX/00i4;", "Z"),
    filters = listOf(methodCall(smali = "$CONTROLLER->A1Y(${ITEM}LX/0AWz;Z)V")),
)

// The feed video controller, the listener of feed players.
private object FeedVideoControllerFingerprint : Fingerprint(
    filters = listOf(string("feed_video_crash_when_adjusting_volume")),
)

// The boxed speed is still optional. Change only the rate that stock is about to apply.
private fun hookReelSpeedRestore() {
    for (name in listOf("A08", "A0L")) {
        val match = Fingerprint(
            definingClass = CONTROLLER,
            name = name,
            returnType = "V",
            filters = listOf(
                fieldAccess(opcode = Opcode.IGET_OBJECT, name = "A1c", type = "Lkotlin/jvm/functions/Function1;"),
                opcode(Opcode.IF_EQZ, MatchAfterImmediately()),
                methodCall(smali = "Lkotlin/jvm/functions/Function1;->invoke($OBJECT)$OBJECT", location = MatchAfterImmediately()),
                opcode(Opcode.MOVE_RESULT_OBJECT, MatchAfterImmediately()),
                opcode(Opcode.CHECK_CAST, MatchAfterImmediately()),
                opcode(Opcode.IF_EQZ, MatchAfterImmediately()),
                methodCall(smali = "Ljava/lang/Number;->floatValue()F", location = MatchAfterImmediately()),
                opcode(Opcode.MOVE_RESULT, MatchAfterImmediately()),
                methodCall(smali = "LX/0AWz;->Hcd(F)V", location = MatchAfterImmediately()),
            ),
        ).match()
        val matches = match.instructionMatches
        val code = match.method.instructions
        val call = matches[2].instruction.registersUsed
        val speed = matches[4].instruction.registersUsed.single()
        val item = call[1]
        require(
            matches[4].instruction.getReference<TypeReference>()?.type == FLOAT &&
                matches[5].instruction.registersUsed.single() == speed &&
                matches[6].instruction.registersUsed.single() == speed &&
                matches[7].instruction.registersUsed.single() == speed &&
                matches[8].instruction.registersUsed.last() == speed &&
                call[0] == speed && matches[0].instruction.registersUsed.first() == speed &&
                item in 0..15 && speed in 0..15 && item != speed &&
                (matches[1].index..matches[8].index).all { code[it].location.labels.isEmpty() },
        ) { "Unexpected Reels speed restore in $name" }
        match.method.addInstructions(matches[4].index + 1, """
            invoke-static {v$speed, v$item}, $PLAYBACK_SPEED_CLASS->reelResumeSpeed($FLOAT$OBJECT)$FLOAT
            move-result-object v$speed
        """)
    }
}

private fun hookReelMenuSpeed(itemMedia: FieldReference) {
    val rate = classDefBy(SPEED_OPTION).fields.single { it.type == "F" && !AccessFlags.STATIC.isSet(it.accessFlags) }
    val notePick = "$PLAYBACK_SPEED_CLASS->onMenuSpeedPicked(${OBJECT}F)V"
    val pickWriters = listOf(
        Fingerprint(
            definingClass = "LX/09Ip;", name = "A0J", returnType = "V", parameters = listOf(SPEED_OPTION, "LX/09Ip;"),
            filters = listOf(methodCall(smali = "LX/0EGq;->A03(${SPEED_OPTION}LX/0024;)V")),
        ).method,
        Fingerprint(
            definingClass = "LX/0DEk;", name = "A08", returnType = "V",
            parameters = listOf(SPEED_OPTION, "LX/0DEk;", "Ljava/lang/String;", "Z"),
            filters = listOf(methodCall(smali = "LX/08Lr;->A03(${FLOAT}Ljava/lang/String;F)V")),
        ).method,
    )
    // Record the choice before either writer compares it against its previously stored speed.
    for (writer in pickWriters) {
        val helper = writer.parameterTypes[1].toString()
        val parameterBase = writer.implementation!!.registerCount - writer.parameterTypes.size
        require(AccessFlags.STATIC.isSet(writer.accessFlags) && parameterBase in 2..14)
        val item = classDefBy(helper).fields.single { it.type == ITEM }
        writer.addInstructionsWithLabels(0, """
            iget-object v0, p1, $item
            if-eqz v0, :stock
            iget-object v0, v0, $itemMedia
            iget v1, p0, $rate
            invoke-static {v0, v1}, $notePick
            :stock
            nop
        """)
    }

    val sheet = Fingerprint(
        definingClass = "LX/0lsj;", name = "invoke", parameters = listOf(OBJECT), returnType = OBJECT,
        filters = listOf(
            opcode(Opcode.CHECK_CAST),
            fieldAccess(opcode = Opcode.IGET_OBJECT, name = "A08", definingClass = "LX/0gRm;", type = "LX/0jAJ;",
                location = MatchAfterImmediately()),
            methodCall(smali = "LX/0jAJ;->FGf(${FLOAT}F)V"),
        ),
    ).match()
    val (optionCast, delegate) = sheet.instructionMatches
    val option = optionCast.instruction.registersUsed.single()
    val (scratch, helper) = delegate.instruction.registersUsed
    val mediaSource = classDefBy("LX/0gRm;").fields.single { it.type == "LX/0mgm;" }
    require(optionCast.instruction.getReference<TypeReference>()?.type == SPEED_OPTION &&
        setOf(scratch, option, helper).size == 3 && listOf(scratch, option, helper).all { it in 0..15 } &&
        sheet.method.instructions[delegate.index].location.labels.isEmpty()) { "Unexpected Reels speed sheet selection" }
    val noteSheetPick = addReelMethod(
        "LX/0lsj;", "spookdNoteSheetSpeed", listOf(MEDIA_CLASS_NAME, SPEED_OPTION), "V", registers = 3,
        flags = AccessFlags.PRIVATE.value or AccessFlags.STATIC.value or AccessFlags.SYNTHETIC.value,
        instructions = """
            iget v0, p1, $rate
            invoke-static {p0, v0}, $notePick
            return-void
        """,
    )
    sheet.method.addInstructionsWithLabels(delegate.index, """
        iget-object v$scratch, v$helper, $mediaSource
        if-eqz v$scratch, :stock
        invoke-interface {v$scratch}, LX/0mgm;->CrB()$MEDIA_CLASS_NAME
        move-result-object v$scratch
        invoke-static {v$scratch, v$option}, $noteSheetPick
        :stock
        nop
    """)
}

private fun MethodReference.parameters() = parameterTypes.map(CharSequence::toString)

private fun replaceStub(name: String, smali: String) =
    Fingerprint(definingClass = PLAYBACK_SPEED_CLASS, name = name).method.apply {
        removeInstructions(0, instructions.size)
        addInstructionsWithLabels(0, smali)
    }

@Suppress("unused")
val defaultPlaybackSpeedPatch =
    patch(
        name = "Default playback speed",
        description = "Starts Reels and feed videos at a speed you choose, and adds a speed and seek panel to the Reels menu.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch, hookReelOverflowMenuButton)

        execute {
            val prepared = VideoPreparedFingerprint.method
            val owner = prepared.definingClass
            val groot = prepared.parameterTypes.single().toString()
            val setSpeed = ReelSetSpeedFingerprint.instructionMatches.last().methodReference
            val grootField = ReelSetSpeedFingerprint.originalMethod.implementation!!.instructions
                .mapNotNull { it.getReference<FieldReference>() }.distinct()
                .single { it.definingClass == owner && it.type == groot }
            require(setSpeed.definingClass == groot) { "Unexpected Reels speed setter" }

            val reelsListener = ReelPreparedListenerFingerprint.originalMethod
            val feedListener = FeedVideoControllerFingerprint.originalClassDef.type
            val code = VideoPreparedFingerprint.originalMethod.implementation!!.instructions
            val fields = code.mapNotNull { it.getReference<FieldReference>() }.distinct()
            val notify = code.mapNotNull { it.getReference<MethodReference>() }.distinct().single {
                it.name == reelsListener.name && it.parameters() == reelsListener.parameters() &&
                    it.returnType == reelsListener.returnType
            }
            val listenerField = fields.single { it.definingClass == owner && it.type == notify.definingClass }
            // The prepared callback reads the play request from the player's state to notify its listener.
            val source = notify.parameters().first()
            val sourceField = fields.single { it.type == source }
            val stateField = fields.single { it.definingClass == owner && it.type == sourceField.definingClass }
            val contentField = classDefBy(source).fields.single {
                it.type == OBJECT && !AccessFlags.STATIC.isSet(it.accessFlags)
            }

            val ownerMethods = classDefBy(owner).methods
            val intGetters = ownerMethods.filter { it.parameterTypes.isEmpty() && it.returnType == "I" }
            fun Method.has(predicate: (Instruction) -> Boolean) = implementation?.instructions?.any(predicate) == true
            // Both getters narrow a long; only duration reads the service player's duration field directly.
            val position = intGetters.single { m -> m.has { (it as? WideLiteralInstruction)?.wideLiteral == 86_400_000L } }
            val duration = intGetters.single { method ->
                method.has { it.opcode == Opcode.LONG_TO_INT } && method.has {
                    it.opcode == Opcode.IGET_WIDE && it.getReference<FieldReference>()?.toString() == "LX/03Li;->A1C:J"
                }
            }
            require(position != duration) { "Unexpected video player getters" }
            val seek = ownerMethods.single { it.parameters() == listOf("I", "Z", "Z") && it.returnType == "V" }
            val reels = reelsListener.definingClass
            val itemMedia = classDefBy(ITEM).fields.single { it.type == MEDIA_CLASS_NAME }
            val reelPlayer = classDefBy(reels).fields.single { it.type == REEL_PLAYER }
            val reelItem = classDefBy(REEL_PLAYER).fields.single { it.type == ITEM }
            val currentReelMedia = addReelMethod(
                owner, "spookdCurrentReelMedia", emptyList(), MEDIA_CLASS_NAME, registers = 2,
                flags = AccessFlags.PUBLIC.value or AccessFlags.FINAL.value or AccessFlags.SYNTHETIC.value,
                instructions = """
                    iget-object v0, p0, $listenerField
                    instance-of p0, v0, $reels
                    if-eqz p0, :none
                    check-cast v0, $reels
                    iget-object v0, v0, $reelPlayer
                    iget-object v0, v0, $reelItem
                    if-eqz v0, :none
                    iget-object v0, v0, $itemMedia
                    return-object v0
                    :none
                    const/4 v0, 0x0
                    return-object v0
                """,
            )

            val onPrepared = addReelMethod(
                owner, "spookdApplyDefaultSpeed", listOf(groot), "V", registers = 4,
                instructions = """
                    if-eqz p1, :done
                    iget-object v1, p0, $grootField
                    if-ne v1, p1, :done
                    iget-object v1, p0, $listenerField
                    instance-of v0, v1, $reels
                    if-eqz v0, :feed
                    invoke-virtual {p0}, $currentReelMedia
                    move-result-object v0
                    invoke-static {v0}, $PLAYBACK_SPEED_CLASS->reelPreparedSpeed($OBJECT)F
                    move-result v0
                    goto :apply
                    :feed
                    instance-of v0, v1, $feedListener
                    if-eqz v0, :done
                    invoke-static {}, $PLAYBACK_SPEED_CLASS->defaultSpeed()F
                    move-result v0
                    const/high16 v1, 0x3f800000
                    cmpl-float v1, v0, v1
                    if-eqz v1, :done
                    :apply
                    const/4 v1, 0x0
                    cmpl-float v1, v0, v1
                    if-eqz v1, :done
                    invoke-virtual {p1, v0}, $setSpeed
                    :done
                    return-void
                """,
            )
            val onStarted = addReelMethod(
                owner, "spookdTrackReelStart", emptyList(), "V", registers = 2,
                instructions = """
                    iget-object v0, p0, $listenerField
                    instance-of v0, v0, $reels
                    if-eqz v0, :done
                    invoke-static {p0}, $PLAYBACK_SPEED_CLASS->onReelStarted($OBJECT)V
                    :done
                    return-void
                """,
            )
            prepared.addInstruction(0, "invoke-direct/range {p0 .. p1}, $onPrepared")
            val startCallback = "${notify.definingClass}->GoU($source)V"
            for (method in classDefBy(owner).methods.filter { candidate ->
                candidate.has { it.getReference<MethodReference>()?.toString() == startCallback }
            }.also { require(it.size == 2 && it.any { method -> method.name == "GoS" }) }) {
                val start = Fingerprint(
                    definingClass = owner, name = method.name, parameters = method.parameters(), returnType = method.returnType,
                    filters = listOf(
                        fieldAccess(opcode = Opcode.IGET_OBJECT, name = listenerField.name, type = listenerField.type),
                        opcode(Opcode.IF_EQZ, MatchAfterImmediately()),
                        methodCall(smali = startCallback, location = MatchAfterImmediately()),
                    ),
                ).match()
                val (read, _, callback) = start.instructionMatches
                val (listener, player) = read.instruction.registersUsed
                require(listener == callback.instruction.registersUsed.first() &&
                    start.method.instructions[callback.index].location.labels.isEmpty())
                start.method.addInstruction(callback.index, "invoke-direct/range {v$player .. v$player}, $onStarted")
            }

            replaceStub("reelMedia", """
                check-cast p0, $owner
                invoke-virtual {p0}, $currentReelMedia
                move-result-object p0
                return-object p0
            """)
            replaceStub("itemMedia", """
                if-eqz p0, :none
                check-cast p0, $ITEM
                iget-object p0, p0, $itemMedia
                :none
                return-object p0
            """)
            // Native state copies retain this request, but a new Reel prepare creates a new one.
            replaceStub("reelPlaybackSource", """
                check-cast p0, $owner
                iget-object p0, p0, $stateField
                if-eqz p0, :none
                iget-object p0, p0, $sourceField
                :none
                return-object p0
            """)
            replaceStub("playingContent", """
                invoke-static {p0}, $PLAYBACK_SPEED_CLASS->reelPlaybackSource($OBJECT)$OBJECT
                move-result-object p0
                check-cast p0, $source
                if-eqz p0, :none
                iget-object p0, p0, $contentField
                :none
                return-object p0
            """)
            replaceStub("positionMs", """
                check-cast p0, $owner
                invoke-virtual {p0}, $position
                move-result p0
                return p0
            """)
            replaceStub("durationMs", """
                check-cast p0, $owner
                invoke-virtual {p0}, $duration
                move-result p0
                return p0
            """)
            replaceStub("seekTo", """
                check-cast p0, $owner
                invoke-virtual {p0, p1, p2, p2}, $seek
                return-void
            """)
            replaceStub("setSpeed", """
                check-cast p0, $owner
                iget-object p0, p0, $grootField
                if-eqz p0, :none
                invoke-virtual {p0, p1}, $setSpeed
                :none
                return-void
            """)
            hookReelSpeedRestore()
            hookReelMenuSpeed(itemMedia)

            enableSettings("defaultPlaybackSpeed")
        }
    }
