/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.download

import app.spookd.patches.instagram.entity.originalSoundDataIntf.originalSoundDataIntfEntity
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.DOWNLOAD_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.registersUsed
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val IGDS_ACTION_BAR_CLASS = "Lcom/instagram/igds/components/actionbar/IgdsActionBar;"
private const val LINEAR_LAYOUT_CLASS = "Landroid/widget/LinearLayout;"
private const val AUDIO_PAGE_HANDLER = "LX/0ici;"
private const val AUDIO_PAGE_BAR_MODEL = "LX/0Yg9;"
private const val PAGE_AUDIO = "LX/0mvh;"
private const val ORIGINAL_PAGE_AUDIO = "LX/0hiV;"
private const val ORIGINAL_SOUND = "Lcom/instagram/api/schemas/OriginalSoundDataIntf;"

// The same IGDS bind handles initial inflation and refresh; the Prime bar is a separate path.
private object AudioPageActionBarBindFingerprint : Fingerprint(
    definingClass = AUDIO_PAGE_HANDLER,
    name = "A06",
    returnType = "V",
    parameters = listOf(AUDIO_PAGE_HANDLER),
)

private fun publicAudioField(owner: String, type: String) = classDefBy(owner).run {
    fields.singleOrNull { it.type == type }?.takeIf {
        AccessFlags.PUBLIC.isSet(accessFlags) && AccessFlags.PUBLIC.isSet(it.accessFlags) &&
            !AccessFlags.STATIC.isSet(it.accessFlags)
    } ?: throw PatchException("Expected one public audio page field of type $type in $owner")
}

val audioPageDownloadButtonPatch =
    patch(
        description = "Adds a download button to the action bar of original audio pages.",
    ) {
        dependsOn(originalSoundDataIntfEntity)
        compatibleWith(COMPATIBILITY_INSTAGRAM)

        execute {
            // Optional: without the bind the setting stays hidden and Download media still applies.
            val bind = AudioPageActionBarBindFingerprint.matchAll(0..1).singleOrNull() ?: return@execute
            val method = bind.method
            val code = method.implementation ?: throw PatchException("Audio page bind has no code")
            val instructions = code.instructions
            val actionBar = publicAudioField(AUDIO_PAGE_HANDLER, IGDS_ACTION_BAR_CLASS)
            val barModel = publicAudioField(AUDIO_PAGE_HANDLER, AUDIO_PAGE_BAR_MODEL)
            val pageAudio = publicAudioField(AUDIO_PAGE_BAR_MODEL, PAGE_AUDIO)
            val originalSound = publicAudioField(ORIGINAL_PAGE_AUDIO, ORIGINAL_SOUND)
            val exit = instructions.indices.singleOrNull { instructions[it].opcode == Opcode.RETURN_VOID }
                ?: throw PatchException("Expected one audio page bind exit")
            val barRead = instructions.first()
            val barConfig = instructions.indexOfFirst {
                it.getReference<MethodReference>()?.toString() == "$IGDS_ACTION_BAR_CLASS->A04(LX/0A41;Z)V"
            }
            val pillText = instructions.indexOfFirst {
                it.getReference<MethodReference>()?.toString() == "Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V"
            }
            val handlerRegister = code.registerCount - 1
            val handlerOverwritten = instructions.any {
                val dest = it.registersUsed.firstOrNull()
                it.opcode.setsRegister() && dest != null &&
                    (dest == handlerRegister || it.opcode.setsWideRegister() && dest + 1 == handlerRegister)
            }
            if (!AccessFlags.PUBLIC.isSet(method.accessFlags) || !AccessFlags.STATIC.isSet(method.accessFlags) ||
                code.registerCount != 12 || handlerOverwritten || barRead.opcode != Opcode.IGET_OBJECT ||
                barRead.getReference<FieldReference>() != actionBar ||
                (barRead as TwoRegisterInstruction).registerB != handlerRegister ||
                classDefBy(IGDS_ACTION_BAR_CLASS).superclass != LINEAR_LAYOUT_CLASS ||
                PAGE_AUDIO !in classDefBy(ORIGINAL_PAGE_AUDIO).interfaces ||
                barConfig <= 0 || pillText <= barConfig || exit <= pillText
            ) throw PatchException("Unexpected audio page action bar bind")

            // Reconcile at the shared return, including binds without an original sound.
            method.addInstructionsAtControlFlowLabel(
                exit,
                """
                iget-object v0, p0, $actionBar
                iget-object v1, p0, $barModel
                if-eqz v1, :spookd_bind_audio
                iget-object v1, v1, $pageAudio
                instance-of v2, v1, $ORIGINAL_PAGE_AUDIO
                if-eqz v2, :spookd_no_original
                check-cast v1, $ORIGINAL_PAGE_AUDIO
                iget-object v1, v1, $originalSound
                goto :spookd_bind_audio
                :spookd_no_original
                const/4 v1, 0x0
                :spookd_bind_audio
                invoke-static {v0, v1}, $DOWNLOAD_DESCRIPTOR/AudioPageDownload;->onActionBarBound(${LINEAR_LAYOUT_CLASS}Ljava/lang/Object;)V
                """.trimIndent(),
            )
            enableSettings("audioPageDownloadButton")
        }
    }
