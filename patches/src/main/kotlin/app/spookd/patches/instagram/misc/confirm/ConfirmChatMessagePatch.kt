/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.confirm

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.checkCast
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode

private const val STRING = "Ljava/lang/String;"

// The send button and IME both use this dispatcher's boolean result. The edit branch
// calls Function1; the send branch reads the text before trimming and invoking Function2.
private object ChatComposerSendFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    parameters = listOf("Z"),
    returnType = "Z",
    filters = listOf(
        methodCall(smali = "Lkotlin/jvm/functions/Function1;->invoke(Ljava/lang/Object;)Ljava/lang/Object;"),
        fieldAccess(definingClass = "this", type = "Lkotlin/jvm/functions/Function0;", opcode = Opcode.IGET_OBJECT),
        methodCall(
            smali = "Lkotlin/jvm/functions/Function0;->invoke()Ljava/lang/Object;",
            location = MatchAfterImmediately(),
        ),
        opcode(Opcode.MOVE_RESULT_OBJECT, MatchAfterImmediately()),
        checkCast(STRING, location = MatchAfterImmediately()),
        methodCall(
            opcode = Opcode.INVOKE_STATIC, parameters = listOf("Ljava/lang/CharSequence;"),
            returnType = "Ljava/lang/CharSequence;", location = MatchAfterImmediately(),
        ),
        methodCall(smali = "Ljava/lang/Object;->toString()Ljava/lang/String;"),
        methodCall(
            name = "invoke", parameters = listOf("Ljava/lang/Object;", "Ljava/lang/Object;"),
            returnType = "Ljava/lang/Object;", opcode = Opcode.INVOKE_INTERFACE,
        ),
    ),
)

@Suppress("unused")
val confirmChatMessagePatch =
    patch(
        name = "Confirm chat messages",
        description = "Adds an option to ask before a message typed in a chat is sent.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            val match = ChatComposerSendFingerprint.matchAll(1..1).single()
            val method = match.method
            val input = match.instructionMatches[1].fieldReference
            val getter = match.instructionMatches[2].methodReference
            if ((method.implementation?.registerCount ?: 0) !in 5..16) {
                throw PatchException("Unexpected chat send registers")
            }
            // Consume the keyboard action while the confirmation is open.
            method.addInstructions(
                0,
                """
                const-string v0, "${input.name}"
                const-string v1, "${getter.name}"
                const-string v2, "${method.name}"
                invoke-static {p0, p1, v0, v1, v2}, $ACTION_CONFIRM->allowMessageSend(Ljava/lang/Object;Z$STRING$STRING$STRING)Z
                move-result v0
                if-nez v0, :send
                const/4 v0, 0x1
                return v0
                """.trimIndent(),
                ExternalLabel("send", method.getInstruction(0)),
            )
            enableSettings("confirmChatMessages")
        }
    }
