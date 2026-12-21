/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.dm.saveDeletedMessages

import app.spookd.patches.instagram.entity.directItem.DirectItemJsonParserFingerprint
import app.spookd.patches.instagram.entity.directItem.FieldReactionEmojiExtension
import app.spookd.patches.instagram.entity.directItem.FieldReactionEmojisExtension
import app.spookd.patches.instagram.entity.directItem.FieldReactionLikesExtension
import app.spookd.patches.instagram.entity.directItem.FieldReactionsExtension
import app.spookd.patches.instagram.entity.directItem.ReactionSenderMethodExtension
import app.spookd.patches.instagram.entity.directItem.ReactionWriterFingerprint
import app.spookd.patches.instagram.entity.directItem.directItemEntity
import app.spookd.patches.instagram.entity.directItem.jsonKeyFieldFingerprint
import app.spookd.patches.instagram.entity.directItem.reactionListsFingerprint
import app.spookd.patches.instagram.entity.mediadata.mediaUrlPatch
import app.spookd.patches.instagram.entity.userdata.userDataEntity
import app.spookd.patches.instagram.misc.download.downloadCachePatch
import app.spookd.patches.instagram.misc.settings.SetCurrentUserSessionFingerprint
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.spookd.patches.instagram.utils.enableSettings
import app.crimera.utils.changeFirstString
import app.crimera.utils.changeString
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.extensions.InstructionExtensions.removeInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.registersUsed
import app.morphe.util.findInstructionIndicesReversedOrThrow
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction

private const val HOOK_CLASS = "$PATCHES_DESCRIPTOR/dm/SavedMessagesHook;"

@Suppress("unused")
val saveDeletedMessagesPatch =
    patch(
        name = "Save deleted messages",
        description = "Captures incoming DMs locally as they arrive from the server and marks them when the sender deletes them.",
        default = true,
    ) {
        dependsOn(settingsPatch, downloadCachePatch, directItemEntity, userDataEntity, mediaUrlPatch)
        compatibleWith(COMPATIBILITY_INSTAGRAM)

        execute {
            val idMap = UserCacheIdMapFingerprint.instructionMatches.last().fieldReference
            val cacheInstance = userCacheInstanceFingerprint(idMap.definingClass).originalMethod
            val cacheLookup = userCacheLookupFingerprint(idMap).originalMethod
            CachedUserLookupExtensionFingerprint.method.apply {
                removeInstructions(0, instructions.size)
                addInstructions(
                    0,
                    """
                    invoke-static/range {p0 .. p0}, $cacheInstance
                    move-result-object p0
                    invoke-virtual/range {p0 .. p1}, $cacheLookup
                    move-result-object p0
                    return-object p0
                    """.trimIndent(),
                )
            }

            // Hook 1: REST/JSON path, inject at the return of the parser.
            DirectItemJsonParserFingerprint.let {
                val returnObject = it.instructionMatches.last()
                val itemRegister = returnObject.instruction.registersUsed.single()

                it.method.addInstructionsAtControlFlowLabel(
                    returnObject.index,
                    """
                    invoke-static {v$itemRegister}, $HOOK_CLASS->onMessageReceived(Ljava/lang/Object;)V
                    """.trimIndent(),
                )
            }

            // Hook 2: MQTT/MSys real-time path, which REST never touches. Hook at entry because
            // normal branches jump directly to return instructions and skip code inserted before them.
            val postprocess = DirectItemPostprocessFingerprint.method
            val deltaType = postprocess.parameterTypes[1].toString()
            val deltaStringFields =
                classDefBy(deltaType)
                    .fields.filter { field ->
                        field.type == "Ljava/lang/String;" &&
                            !AccessFlags.STATIC.isSet(field.accessFlags)
                    }
            if (deltaStringFields.size != 1) {
                throw PatchException(
                    "Expected one delta thread-id field in $deltaType, " +
                        "found ${deltaStringFields.size}",
                )
            }
            DeltaThreadIdFieldExtensionFingerprint.changeString(
                "deltaThreadIdField",
                deltaStringFields.single().name,
            )
            postprocess.addInstructions(
                0,
                """
                invoke-static/range {p0 .. p2}, $HOOK_CLASS->onMessageReceived(Ljava/lang/Object;${USER_SESSION_CLASS}Ljava/lang/Object;)V
                """.trimIndent(),
            )

            DirectItemDbHideFingerprint.let {
                val serverId = it.instructionMatches[1].instruction.registersUsed.first()
                val clientContext = it.instructionMatches[2]
                val clientId = clientContext.instruction.registersUsed.first()
                it.method.addInstructions(
                    clientContext.index + 1,
                    "invoke-static {v$serverId, v$clientId}, $HOOK_CLASS->onMessageHiddenFromDb(Ljava/lang/String;Ljava/lang/String;)V",
                )
            }

            // The recipients array stores wrappers. Capture the User before it is wrapped.
            ThreadRecipientFingerprint.let {
                val result = it.instructionMatches[2]
                val user = result.instruction.registersUsed.single()
                it.method.addInstructions(
                    result.index + 1,
                    "invoke-static/range {v$user .. v$user}, $HOOK_CLASS->noteThreadUser(Ljava/lang/Object;)V",
                )
            }

            // Reactions, compared to log removed ones; a miss leaves them unread and changes nothing else.
            val parserClass = DirectItemJsonParserFingerprint.baseParserClass
            val reactionsField = jsonKeyFieldFingerprint("reactions", parserClass).matchOrNull()
                ?.instructionMatches?.last()?.fieldReference
            val itemIdField = jsonKeyFieldFingerprint("item_id", parserClass).instructionMatches.last().fieldReference
            val reactionLists = reactionsField?.let { reactionListsFingerprint(parserClass, it.type).matchOrNull() }
            val reactionWriter = ReactionWriterFingerprint.matchOrNull()
            if (reactionsField != null && reactionsField.definingClass == itemIdField.definingClass &&
                reactionLists != null && reactionWriter != null
            ) {
                FieldReactionsExtension.changeFirstString(reactionsField.name)
                FieldReactionLikesExtension.changeFirstString(reactionLists.instructionMatches[2].fieldReference.name)
                FieldReactionEmojisExtension.changeFirstString(reactionLists.instructionMatches[3].fieldReference.name)
                ReactionSenderMethodExtension.changeFirstString(reactionWriter.instructionMatches[1].methodReference.name)
                FieldReactionEmojiExtension.changeFirstString(reactionWriter.instructionMatches[4].fieldReference.name)
            }

            // The current session, for picture lookups from REST items and the viewer; optional.
            SetCurrentUserSessionFingerprint.matchOrNull()?.method?.apply {
                val returnIndex = findInstructionIndicesReversedOrThrow(Opcode.RETURN_OBJECT).singleOrNull()
                    ?: return@apply
                val register = getInstruction<OneRegisterInstruction>(returnIndex).registerA
                addInstruction(
                    returnIndex,
                    "invoke-static/range { v$register .. v$register }, " +
                        "$HOOK_CLASS->onCurrentSession($USER_SESSION_CLASS)V",
                )
            }

            enableSettings("saveDeletedMessages")
        }
    }
