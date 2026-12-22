/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.dm.markChatAsRead

import app.spookd.patches.instagram.misc.dm.ThreadLongPressButtonActionFingerprint
import app.spookd.patches.instagram.misc.dm.ThreadLongPressButtonsEnumInitFingerprint
import app.spookd.patches.instagram.misc.dm.chatMenuActionPatch
import app.spookd.patches.instagram.misc.dm.chatMenuThreadInfoParameter
import app.spookd.patches.instagram.misc.ghostMode.DMSeenFingerprint
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.enableSettings
import app.crimera.utils.changeFirstString
import app.crimera.utils.classNameToExtension
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private fun extensionMethod(name: String) = Fingerprint(definingClass = EXTENSION_CLASS_NAME, name = name)

@Suppress("unused")
val markChatAsReadPatch =
    patch(
        name = "Mark chat as read manually",
        description = "Adds option to mark a thread aka message as read manually",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(chatMenuActionPatch)
        execute {

            DMSeenFingerprint.apply {
                extensionMethod("getThreadSeenFunctionClassName").changeFirstString(classNameToExtension(classDef.type))

                method.apply {
                    extensionMethod("getThreadSeenFunctionMethodName").changeFirstString(name)

                    val dummyParameterClassName = parameters[1].toString()
                    extensionMethod("getThreadSeenDummyParameterClassName").changeFirstString(
                        classNameToExtension(dummyParameterClassName),
                    )
                }
            }

            val messageCursorField = DmInfoJsonParserFingerprint.instructionMatches.last().fieldReference
            extensionMethod("getMessageCursorFieldName").changeFirstString(messageCursorField.name)

            // -------------------------

            val buttonEnumClassName = ThreadLongPressButtonsEnumInitFingerprint.instructionMatches.last().fieldReference.definingClass
            extensionMethod("getButtonEnumClassName").changeFirstString(classNameToExtension(buttonEnumClassName))

            ThreadLongPressMuteButtonBuilderFingerprint.method.apply {
                val listParameterIndex = parameterTypes.indexOf("Ljava/util/List;")
                addInstructions(
                    0,
                    """
                    invoke-static {p$listParameterIndex}, $EXTENSION_CLASS_NAME->addButton(Ljava/util/List;)Ljava/util/List;
                    move-result-object p$listParameterIndex
                    
                    """.trimIndent(),
                )
            }

            ThreadLongPressButtonActionFingerprint.method.apply {
                val threadInfoField = instructions
                    .filter { it.opcode == Opcode.IGET_OBJECT }
                    .mapNotNull { it.getReference<FieldReference>() }
                    .filter { it.type == messageCursorField.definingClass }
                    .distinct()
                    .singleOrNull() ?: throw PatchException("Could not resolve the chat menu thread info field")
                val threadInfoClass = classDefBy(threadInfoField.definingClass)
                val parameter = parameters.indices.singleOrNull {
                    parameters[it].type == threadInfoClass.type || parameters[it].type in threadInfoClass.interfaces
                } ?: throw PatchException("Could not resolve the chat menu thread info parameter")
                chatMenuThreadInfoParameter = parameter + 1
                extensionMethod("getThreadInfoFieldName").changeFirstString(threadInfoField.name)
            }

            enableSettings("markChatAsRead")
        }
    }
