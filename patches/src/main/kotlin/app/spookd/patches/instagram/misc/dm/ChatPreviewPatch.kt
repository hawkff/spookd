package app.spookd.patches.instagram.misc.dm

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.getReference
import app.spookd.patches.instagram.entity.directItem.directItemEntity
import app.spookd.patches.instagram.misc.settings.accountSettingsPatch
import app.spookd.patches.instagram.misc.settings.hookCurrentSession
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.spookd.patches.instagram.utils.enableSettings
import app.spookd.patches.instagram.utils.replaceBody
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val PREVIEW = "$PATCHES_DESCRIPTOR/dm/ChatPreview;"
private const val STORE = "Lcom/instagram/direct/store/impl/DirectThreadStoreImpl;"
private const val KEY = "Lcom/instagram/model/direct/DirectThreadKey;"
private const val CONTEXT = "Landroid/content/Context;"

// Same lock state the native inbox uses to choose between Lock and Unlock.
internal fun nativeChatLockState() = Fingerprint(
    parameters = listOf(CONTEXT, USER_SESSION_CLASS, "L", "Ljava/util/List;"), returnType = "V",
    filters = listOf(
        methodCall(name = "isLockedChatEnabled"),
        methodCall(opcode = Opcode.INVOKE_INTERFACE, parameters = emptyList(), returnType = "I"),
    ),
).instructionMatches.last().methodReference

@Suppress("unused")
val chatPreviewPatch = patch(
    name = "Chat preview",
    description = "Adds a read-only preview of recent text messages to the inbox chat menu.",
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(accountSettingsPatch, directItemEntity)
    execute {
        val menu = MenuOpenFingerprint.originalMethod
        val calls = menu.implementation!!.instructions.mapNotNull { it.getReference<MethodReference>() }
        val storeOf = calls.single {
            it.parameterTypes.map(CharSequence::toString) == listOf(USER_SESSION_CLASS) && it.returnType in classDefBy(STORE).interfaces
        }
        val thread = calls.single {
            it.definingClass == STORE && it.parameterTypes.map(CharSequence::toString) == listOf(STORE, KEY)
        }.returnType
        // The entry lookup only consults the in-memory map. The higher-level list getter has a cache-miss fallback.
        val lookup = Fingerprint(
            definingClass = STORE, parameters = listOf(KEY),
            filters = listOf(string("ThreadEntry not found in non-empty map")),
        ).originalMethod
        val entry = classDefBy(lookup.returnType)
        val owner = entry.instanceFields.single { it.type == USER_SESSION_CLASS }
        val chat = entry.instanceFields.single { it.type == thread }
        val keyOf = classDefBy(thread).methods.single { it.returnType == KEY && it.parameterTypes.isEmpty() }
        val snapshot = entry.methods.single { it.parameters.singleOrNull()?.type == "Z" && it.returnType == "Ljava/util/ArrayList;" }
        val lock = nativeChatLockState()
        Fingerprint(definingClass = PREVIEW, name = "cachedEntry").method.replaceBody(5, """
            invoke-virtual {p0}, $USER_SESSION_CLASS->isStopped()Z
            move-result v0
            if-nez v0, :deny
            invoke-static {p0}, $storeOf
            move-result-object v0
            check-cast v0, $STORE
            invoke-virtual {v0, p1}, $lookup
            move-result-object v0
            if-eqz v0, :deny
            iget-object v1, v0, $owner
            if-ne v1, p0, :deny
            iget-object v1, v0, $chat
            invoke-interface {v1}, $lock
            move-result v2
            if-nez v2, :deny
            invoke-virtual {v1}, $keyOf
            move-result-object v1
            iget-object v1, v1, $KEY->A00:Ljava/lang/String;
            iget-object v2, p1, $KEY->A00:Ljava/lang/String;
            invoke-virtual {v2, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
            move-result v2
            if-eqz v2, :deny
            return-object v0
            :deny
            const/4 v0, 0x0
            return-object v0
        """)
        Fingerprint(definingClass = PREVIEW, name = "messages").method.replaceBody(2, """
            check-cast p0, ${entry.type}
            const/4 v0, 0x1
            invoke-virtual {p0, v0}, $snapshot
            move-result-object v0
            return-object v0
        """)

        val context = MenuButtonsLabelsFingerprint.classDef.instanceFields.single { it.type == CONTEXT }
        val session = MenuButtonsLabelsFingerprint.classDef.instanceFields.single { it.type == USER_SESSION_CLASS }
        fun parameter(type: String) = menu.parameters.indices.single { menu.parameters[it].type == type }
        val list = parameter("Ljava/util/List;")
        MenuOpenFingerprint.method.addInstructions(0, """
            move-object/from16 v0, p$list
            move-object/from16 v1, p${parameter(menu.definingClass)}
            iget-object v2, v1, $session
            iget-object v1, v1, $context
            move-object/from16 v3, p${parameter(KEY)}
            invoke-static {v0, v1, v2, v3}, $PREVIEW->menuOpening(Ljava/util/List;$CONTEXT$USER_SESSION_CLASS$KEY)Ljava/util/List;
            move-result-object v0
            move-object/from16 p$list, v0
        """.trimIndent())
        hookChatMenuLabels(PREVIEW)
        hookChatMenuPress(PREVIEW, "spookd_preview_menu")
        hookCurrentSession(PREVIEW)
        enableSettings("chatPreview")
    }
}
