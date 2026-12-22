/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.entity.commentDataEntity

import app.spookd.patches.instagram.entity.decoder.MEDIA_CLASS_NAME
import app.spookd.patches.instagram.entity.decoder.USER_MODEL_CLASS_NAME
import app.spookd.patches.instagram.entity.decoder.decoderEntity
import app.spookd.patches.instagram.misc.comment.copyComment.CopyTextChatButtonToStringFingerprint
import app.crimera.utils.changeFirstString
import app.crimera.utils.changeStringAt
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import kotlin.properties.Delegates

var CHAT_CONTEXT_BUTTON_SUPER_CLASS: String by Delegates.notNull()
    private set

private fun extensionMethod(name: String) = Fingerprint(definingClass = EXTENSION_CLASS_DESCRIPTOR, name = name)

val commentDataEntity =
    patch(
        description = "This patch is used for decoding obfuscated code of comment data",
    ) {
        dependsOn(decoderEntity)

        execute {
            CHAT_CONTEXT_BUTTON_SUPER_CLASS = CopyTextChatButtonToStringFingerprint.originalClassDef.superclass.toString()

            CommentShareClickFingerprint.let {
                val textField = it.method.getInstruction(it.instructionMatches.last().index - 1).getReference<FieldReference>()!!
                extensionMethod("getText").changeFirstString(textField.name)
            }

            val commentObject = RandomGetCommentObjectMediaFingerprint.originalMethod.returnType
            val commentMediaHelperClass = RandomGetCommentObjectMediaFingerprint.instructionMatches.first().methodReference.definingClass

            val gifFields = CommentGifFieldsFingerprint.instructionMatches
            val commentGifObject = gifFields.first().fieldReference.definingClass
            gifFields.let {
                extensionMethod("getGifCreatorName").changeFirstString(it[6].fieldReference.name)
                extensionMethod("getWebpUrl").changeFirstString(it[4].fieldReference.name)
                extensionMethod("getGifUrl").changeFirstString(it[3].fieldReference.name)
                extensionMethod("getGifTag").changeFirstString(it[0].fieldReference.name)
            }

            val commentObjectFields = classDefBy(commentObject).fields
            extensionMethod("getImageMedia").changeFirstString(
                commentObjectFields.single { it.type == commentMediaHelperClass }.name,
            )
            extensionMethod("getGifMedia").changeFirstString(
                commentObjectFields.single { it.type == commentGifObject }.name,
            )
            extensionMethod("getCommentUserData").changeFirstString(
                commentObjectFields.single { it.type == USER_MODEL_CLASS_NAME }.name,
            )
            extensionMethod("getImageMedia").changeStringAt(
                1,
                classDefBy(commentMediaHelperClass).fields.single { it.type == MEDIA_CLASS_NAME }.name,
            )
        }
    }
