package app.spookd.patches.instagram.misc.longvideo

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.smali.ExternalLabel
import app.spookd.patches.instagram.entity.decoder.MEDIA_CLASS_NAME
import app.spookd.patches.instagram.entity.mediadata.mediaDataEntity
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.spookd.patches.instagram.utils.enableSettings
import app.spookd.patches.instagram.utils.replaceBody
import com.android.tools.smali.dexlib2.Opcode

private const val BRIDGE = "$PATCHES_DESCRIPTOR/longvideo/LongVideo;"
private const val VIEWER = "LX/0hO9;"
private const val MODEL = "LX/0hq9;"

@Suppress("unused")
val longVideoPatch = patch(
    name = "Long video controls",
    description = "Adds actions, playback controls and Reels confirmations to the standalone long video viewer.",
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch, mediaDataEntity)

    execute {
        val resume = Fingerprint(
            definingClass = VIEWER, name = "onResume", parameters = emptyList(),
            filters = listOf(string("LongformVideoFragment.onResume"), opcode(Opcode.RETURN_VOID)),
        ).match()
        val exit = resume.instructionMatches.last().index
        require(resume.method.implementation!!.registerCount in 3..16)
        resume.method.addInstructions(
            exit,
            """
            invoke-static {}, $BRIDGE->enabled()Z
            move-result v0
            if-eqz v0, :done
            invoke-virtual {p0}, Landroidx/fragment/app/Fragment;->getActivity()Landroidx/fragment/app/FragmentActivity;
            move-result-object v0
            invoke-static {p0}, $VIEWER->A00($VIEWER)$MODEL
            move-result-object v1
            invoke-static {p0, v0, v1}, $BRIDGE->onResume(Ljava/lang/Object;Landroid/app/Activity;Ljava/lang/Object;)V
            """.trimIndent(),
            ExternalLabel("done", resume.method.getInstruction(exit)),
        )
        Fingerprint(
            definingClass = VIEWER, name = "onPause", parameters = emptyList(),
            strings = listOf("LongformVideoFragment.onPause"),
        ).method.addInstruction(0, "invoke-static {p0}, $BRIDGE->onPause(Ljava/lang/Object;)V")

        // Resolve the current ID through the same state and getter that guard the media lookup.
        val lookup = Fingerprint(
            definingClass = MODEL, parameters = listOf("Ljava/lang/String;"), returnType = MEDIA_CLASS_NAME,
            filters = listOf(
                fieldAccess(smali = "$MODEL->A03:LX/0tgr;", opcode = Opcode.IGET_OBJECT),
                methodCall(smali = "LX/0ten;->CWB()LX/1Qa4;"),
                methodCall(smali = "LX/1Qa4;->getValue()Ljava/lang/Object;"),
                fieldAccess(smali = "LX/0bAb;->A02:LX/0gK2;", opcode = Opcode.IGET_OBJECT),
                methodCall(smali = "LX/07vU;->A0A(LX/07vU;)Ljava/lang/String;"),
                fieldAccess(type = USER_SESSION_CLASS, opcode = Opcode.IGET_OBJECT),
            ),
        ).match()
        fun stub(name: String) = Fingerprint(definingClass = BRIDGE, name = name).method
        stub("mediaIdOf").replaceBody("""
            check-cast p0, $MODEL
            iget-object p0, p0, ${lookup.instructionMatches[0].fieldReference}
            if-eqz p0, :missing
            invoke-interface {p0}, ${lookup.instructionMatches[1].methodReference}
            move-result-object p0
            invoke-interface {p0}, ${lookup.instructionMatches[2].methodReference}
            move-result-object p0
            check-cast p0, LX/0bAb;
            if-eqz p0, :missing
            iget-object p0, p0, ${lookup.instructionMatches[3].fieldReference}
            if-eqz p0, :missing
            invoke-static {p0}, ${lookup.instructionMatches[4].methodReference}
            move-result-object p0
            return-object p0
            :missing
            const/4 p0, 0x0
            return-object p0
        """)
        stub("mediaOf").replaceBody("""
            check-cast p0, $MODEL
            invoke-virtual {p0, p1}, ${lookup.originalMethod}
            move-result-object p0
            return-object p0
        """)
        stub("sessionOf").replaceBody(2, """
            check-cast p0, $MODEL
            iget-object p0, p0, ${lookup.instructionMatches[5].fieldReference}
            if-eqz p0, :done
            invoke-virtual {p0}, $USER_SESSION_CLASS->isStopped()Z
            move-result v0
            if-eqz v0, :done
            const/4 p0, 0x0
            :done
            return-object p0
        """)
        stub("controllerOf").replaceBody("""
            check-cast p0, $MODEL
            iget-object p0, p0, $MODEL->A04:LX/0qdt;
            return-object p0
        """)

        installLongVideoPlayback()
        installLongVideoActions()
        installLongVideoSend()
        installLongVideoConfirmations()
        enableSettings("longVideoControls")
    }
}
