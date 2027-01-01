package app.spookd.patches.instagram.misc.audio

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.registersUsed
import app.morphe.patcher.util.smali.ExternalLabel
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import com.android.tools.smali.dexlib2.Opcode

private const val NOTES_FOCUS = "$PATCHES_DESCRIPTOR/audio/NotesAudioFocus;"
private const val PLAYER = "LX/0JBF;"
private const val LISTENER = "Landroid/media/AudioManager\$OnAudioFocusChangeListener;"
private const val REQUEST = "LX/0SAJ;->H3u(${LISTENER}LX/0tfd;Z)V"

@Suppress("unused")
val notesAudioFocusPatch = patch(
    name = "Pause other audio for music notes",
    description = "Adds an option to ask other apps to pause while a music note plays.",
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch)

    execute {
        // Register at the note viewers, not in the shared music editor or track player.
        val self = Fingerprint(filters = listOf(
            string("SelfNoteBottomSheetFragment"),
            methodCall(definingClass = "LX/08D5;", name = "A01", returnType = "LX/0bdp;"),
            opcode(Opcode.MOVE_RESULT_OBJECT, location = MatchAfterImmediately()),
        )).match()
        val compose = Fingerprint(
            definingClass = "LX/0gVV;", returnType = "LX/0D3q;",
            filters = listOf(methodCall(smali = "LX/0D3q;-><init>(LX/0bdp;)V")),
        ).match()
        for (viewer in listOf(self, compose)) {
            val creation = viewer.instructionMatches.last()
            val player = creation.instruction.registersUsed.last()
            viewer.method.addInstruction(creation.index + 1, "invoke-static {v$player}, $NOTES_FOCUS->register(Ljava/lang/Object;)V")
        }

        // The player asks twice: once on setting the source and once on actual playback.
        val prepare = Fingerprint(definingClass = PLAYER, filters = listOf(
            string("Invalid dataSource mediaId:"), methodCall(smali = REQUEST),
        )).match()
        val start = Fingerprint(definingClass = PLAYER, filters = listOf(
            string("start"), methodCall(smali = REQUEST), string("Null video player while playOnPrepared()"),
        )).match()
        val early = prepare.instructionMatches.last().index
        prepare.method.addInstructions(
            early,
            """
            invoke-static/range {p0 .. p0}, $NOTES_FOCUS->deferFocus(Ljava/lang/Object;)Z
            move-result t0
            if-nez t0, :deferred
            """.trimIndent(),
            ExternalLabel("deferred", prepare.method.getInstruction(early + 1)),
        )
        val call = start.instructionMatches[1]
        val (_, listener, source) = call.instruction.registersUsed
        start.method.addInstructions(
            call.index,
            """
            if-eqz v$source, :native
            invoke-static {p0, v$listener}, $NOTES_FOCUS->request(Ljava/lang/Object;$LISTENER)Z
            move-result t0
            if-nez t0, :handled
            """.trimIndent(),
            ExternalLabel("native", start.method.getInstruction(call.index)),
            ExternalLabel("handled", start.method.getInstruction(call.index + 1)),
        )

        // Pause, completion and release converge here. Playback errors have a separate callback.
        for ((method, callback) in listOf("A03" to "FND", "FWB" to "FN7")) {
            Fingerprint(
                definingClass = PLAYER, name = method,
                filters = listOf(methodCall(smali = "LX/0sNh;->$callback()V")),
            ).method.addInstruction(0, "invoke-static {p0}, $NOTES_FOCUS->release(Ljava/lang/Object;)V")
        }
        enableSettings("notesPauseOtherAudio")
    }
}
