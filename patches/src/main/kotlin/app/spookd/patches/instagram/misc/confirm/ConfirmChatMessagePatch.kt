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
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode

private const val STRING = "Ljava/lang/String;"

// The chat composer's static send, which its send button and the keyboard's send key call; the flag means an edit.
// It reads the composer's text first.
private object ChatComposerSendFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf("L", "Z"),
    filters = listOf(
        methodCall(opcode = Opcode.INVOKE_INTERFACE, parameters = emptyList(), returnType = STRING),
        string("Attempted to edit message after the time limit"),
    ),
    custom = { method, classDef -> method.parameterTypes.firstOrNull()?.toString() == classDef.type },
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
            val match = ChatComposerSendFingerprint.match()
            val method = match.method
            val text = match.instructionMatches.first().methodReference
            val composer = classDefBy(method.definingClass).fields.singleOrNull {
                it.type == text.definingClass && !AccessFlags.STATIC.isSet(it.accessFlags)
            }?.let { "${it.definingClass}->${it.name}:${it.type}" } ?: throw PatchException("Chat composer not found")
            val added = method.addConfirmGate(
                5,
                """
                move-object/from16 v0, p0
                iget-object v1, v0, $composer
                invoke-interface {v1}, $text
                move-result-object v1
                move/from16 v2, p1
                const-class v3, ${method.definingClass}
                const-string v4, "${method.name}"
                invoke-static {v0, v1, v2, v3, v4}, $ACTION_CONFIRM->allowMessageSend(Ljava/lang/Object;${STRING}ZLjava/lang/Class;$STRING)Z
                move-result v0
                """,
            )
            if (!added) throw PatchException("Chat composer send has too few registers")
            enableSettings("confirmChatMessages")
        }
    }
