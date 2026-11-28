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
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import com.android.tools.smali.dexlib2.AccessFlags

private const val STRING = "Ljava/lang/String;"

// New message's static create of a group chat, which its Chat button calls with two or more people and no chat yet.
private object GroupChatCreateFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf("L", "L", "L", "Ljava/util/List;"),
    strings = listOf("group_thread_creation_create_chat_button_clicked"),
    custom = { method, classDef -> method.parameterTypes.getOrNull(2)?.toString() == classDef.type },
)

@Suppress("unused")
val confirmGroupChatPatch =
    patch(
        name = "Confirm new group chats",
        description = "Adds an option to ask before the New message screen creates a group chat.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            val method = GroupChatCreateFingerprint.method
            val added = method.addConfirmGate(
                3,
                """
                filled-new-array/range {p0 .. p3}, [Ljava/lang/Object;
                move-result-object v0
                const-class v1, ${method.definingClass}
                const-string v2, "${method.name}"
                invoke-static {v0, v1, v2}, $ACTION_CONFIRM->allowGroupChatCreate([Ljava/lang/Object;Ljava/lang/Class;$STRING)Z
                move-result v0
                """,
            )
            if (!added) throw PatchException("Group chat create has too few registers")
            enableSettings("confirmGroupChats")
        }
    }
