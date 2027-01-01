/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.presence

import app.spookd.patches.instagram.misc.confirm.installCapturedAccountActionHooks
import app.spookd.patches.instagram.misc.dm.MenuButtonActionFingerprint
import app.spookd.patches.instagram.misc.dm.MenuButtonsEnumFingerprint
import app.spookd.patches.instagram.misc.dm.MenuOpenFingerprint
import app.spookd.patches.instagram.misc.dm.hookChatMenuLabels
import app.spookd.patches.instagram.misc.dm.nativeChatLockState
import app.spookd.patches.instagram.misc.settings.accountSettingsPatch
import app.spookd.patches.instagram.misc.settings.hookCurrentSession
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.spookd.patches.instagram.utils.enableSettings
import app.spookd.patches.instagram.utils.replaceBody
import app.spookd.patches.instagram.utils.returnVoidIf
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionFilter
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.InstructionLocation.MatchAfterWithin
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.literal
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.getReference
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private const val EXTENSION_CLASS = "$PATCHES_DESCRIPTOR/dm/presence/ActivityAlerts;"
private const val STRING = "Ljava/lang/String;"
private const val THREAD_KEY_CLASS = "Lcom/instagram/model/direct/DirectThreadKey;"
private const val THREAD_STORE = "LX/06eU;"
private const val THREAD = "LX/02wC;"
private const val RECEIPT = "LX/0zp3;"

// MobileConfig long 0x82136e000320c9: Instagram's wait in ms between active status refreshes while the app is open.
private const val PRESENCE_REFRESH_INTERVAL = 36613110139920585L

// Instagram's presence store tells its listeners about its map of presence states by user id after every change.
private object PresenceStoreNotifyFingerprint : Fingerprint(
    isStatic = true,
    returnType = "V",
    parameters = listOf("L", "Ljava/util/Map;"),
    filters = listOf(
        string("PresenceStore"),
        string("notify new presence state"),
    ),
)

// Writes a presence state as JSON; the field read right after "is_active" is whether the person is active.
private object PresenceStateJsonFingerprint : Fingerprint(
    returnType = STRING,
    parameters = emptyList(),
    strings = listOf("PresenceState"),
    filters = listOf(
        string("is_active"),
        fieldAccess(opcode = Opcode.IGET_BOOLEAN, type = "Z", location = MatchAfterImmediately()),
        string("lastActivityAtMs"),
    ),
)

// Handles a realtime typing indicator; the static call with the chat, the sender and their activity stores it.
private object TypingIndicatorFingerprint : Fingerprint(
    name = "handleRealtimeOperation",
    returnType = "V",
    filters = listOf(
        string("indicate_activity: in addOrReplaceDirectActivityIndicator"),
        methodCall(opcode = Opcode.INVOKE_STATIC, returnType = "V", parameters = listOf("L", "L", "L", "I")),
    ),
)

// The applicator has both the parsed receipt and the receiving account, including on inbox sync.
private object ReadReceiptApplicatorFingerprint : Fingerprint(
    name = "getTAG",
    returnType = STRING,
    parameters = emptyList(),
    filters = listOf(string("IGThreadReadReceiptDeltaApplicator")),
)

// Requests who is active now; its class runs Instagram's active status refreshes.
private object PresenceActiveNowRequestFingerprint : Fingerprint(
    filters = listOf(string("direct_v2/get_presence_active_now/")),
)

private fun refreshDelayFilters(): List<InstructionFilter> = listOf(
    literal(PRESENCE_REFRESH_INTERVAL),
    methodCall(
        definingClass = "Lcom/facebook/mobileconfig/factory/MobileConfigUnsafeContext;",
        parameters = listOf("J"),
        returnType = "J",
        opcode = Opcode.INVOKE_INTERFACE,
        location = MatchAfterWithin(2),
    ),
    opcode(Opcode.MOVE_RESULT_WIDE, location = MatchAfterImmediately()),
)

// Schedules the first refresh when the app comes to the foreground.
private object PresenceRefreshStartFingerprint : Fingerprint(
    classFingerprint = PresenceActiveNowRequestFingerprint,
    isStatic = true,
    returnType = "V",
    filters = refreshDelayFilters(),
)

// Each refresh asks for who is active now, then schedules the next one.
private fun presenceRefreshFingerprint(manager: String) = Fingerprint(
    name = "run",
    returnType = "V",
    parameters = emptyList(),
    filters = listOf<InstructionFilter>(methodCall(definingClass = manager, opcode = Opcode.INVOKE_STATIC, returnType = "V")) +
        refreshDelayFilters(),
)

/** Passes the refresh wait Instagram just read through the chosen interval. */
private fun Fingerprint.hookRefreshDelay() {
    val index = instructionMatches.last().index
    val wait = method.getInstruction<OneRegisterInstruction>(index).registerA
    if (wait > 14) throw PatchException("Presence refresh wait is in a high register")
    method.addInstructions(
        index + 1,
        """
        invoke-static {v$wait, v${wait + 1}}, $EXTENSION_CLASS->presenceRefreshMs(J)J
        move-result-wide v$wait
        """.trimIndent(),
    )
}

/** Rewrites an extension stub to cast its only argument to [type] and return what [read] puts in v0. */
private fun replaceStub(name: String, type: String, read: String, returnOpcode: String) =
    Fingerprint(definingClass = EXTENSION_CLASS, name = name).method
        .replaceBody("check-cast p0, $type\n$read\n$returnOpcode v0")

// 458: the session-scoped store reads thread summaries and messages by Instagram id, not client context.
private fun installThreadLookups() {
    val storeOf = Fingerprint(
        isStatic = true,
        returnType = THREAD_STORE,
        parameters = listOf(USER_SESSION_CLASS),
        filters = listOf(methodCall(name = "getScopedLazy")),
    ).originalMethod
    val getThread = Fingerprint(
        definingClass = "Lcom/instagram/direct/store/impl/DirectThreadStoreImpl;",
        parameters = listOf(STRING),
        returnType = THREAD,
        filters = listOf(string("DirectThreadStoreImpl.getThread")),
    ).originalMethod
    Fingerprint(definingClass = EXTENSION_CLASS, name = "cachedThread").method.replaceBody("""
        invoke-static {p0}, $storeOf
        move-result-object p0
        invoke-interface {p0, p1}, $THREAD_STORE->${getThread.name}($STRING)$THREAD
        move-result-object p0
        return-object p0
    """)
    fun getter(stub: String, method: String, type: String, result: String) {
        val read = Fingerprint(definingClass = THREAD, name = method, parameters = emptyList(), returnType = type).originalMethod
        replaceStub(stub, THREAD, "invoke-virtual {p0}, $read\nmove-result$result v0", "return$result")
    }
    val lock = nativeChatLockState()
    replaceStub("lockState", THREAD, "invoke-interface {p0}, $lock\nmove-result v0", "return")
    getter("muted", "isMuted", "Z", "")
    getter("group", "ES4", "Z", "")
    getter("groupTitle", "Dip", STRING, "-object")
    // CZk uses the item id; CZj takes a client context instead. A1F is the message JSON's user_id.
    Fingerprint(definingClass = EXTENSION_CLASS, name = "messageSender").method.replaceBody("""
        invoke-static {p0}, $storeOf
        move-result-object p0
        check-cast p1, $THREAD
        invoke-virtual {p1}, $THREAD->CLD()$THREAD_KEY_CLASS
        move-result-object p1
        invoke-interface {p0, p1, p2}, $THREAD_STORE->CZk($THREAD_KEY_CLASS$STRING)LX/06qK;
        move-result-object p0
        if-nez p0, :found
        const/4 p0, 0x0
        return-object p0
        :found
        iget-object p0, p0, LX/08d1;->A1F:$STRING
        return-object p0
    """)
}

@Suppress("unused")
val activityNotificationsPatch =
    patch(
        name = "Activity notifications",
        description = "Adds an option to the chat menu in the inbox to get notified, while Instagram is running, " +
            "when the person comes online, goes offline, types to you or reads your message, " +
            "and a setting for how often Instagram refreshes active status.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch, accountSettingsPatch)

        execute {
            // Presence: whether a state says active, and every change of the store, with the store's account.
            val isActive = PresenceStateJsonFingerprint.instructionMatches[1].fieldReference
            if (isActive.definingClass != PresenceStateJsonFingerprint.originalMethod.definingClass) {
                throw PatchException("Unexpected presence active field $isActive")
            }
            replaceStub("presenceActive", isActive.definingClass, "iget-boolean v0, p0, $isActive", "return")

            PresenceStoreNotifyFingerprint.method.apply {
                val storeFields = classDefBy(parameterTypes.first().toString()).fields
                val session = storeFields.firstOrNull { it.type == USER_SESSION_CLASS }
                    ?: throw PatchException("Presence store has no session")
                // Updates pass the store's own map; the session ending passes another one.
                val storeMap = storeFields.singleOrNull { it.type == "Ljava/util/Map;" }
                    ?: throw PatchException("Presence store has no single map")
                // v0 and v1 are free at the start and the method has two parameters, so p1 sits in a low register.
                if (implementation!!.registerCount !in 4..16) throw PatchException("Unexpected presence store registers")
                addInstructions(
                    0,
                    """
                    iget-object v0, p0, $session
                    iget-object v1, p0, $storeMap
                    invoke-static {v0, p1, v1}, $EXTENSION_CLASS->onPresence(Ljava/lang/Object;Ljava/util/Map;Ljava/util/Map;)V
                    """.trimIndent(),
                )
            }

            // Typing: the store call takes the chat and the sender as id pairs, whose id is the first text the pair is made with.
            val typingStore = TypingIndicatorFingerprint.instructionMatches[1].methodReference
            val typingTypes = typingStore.parameterTypes.map(CharSequence::toString)
            val pair = typingTypes[1]
            if (typingTypes[2] != pair) throw PatchException("Unexpected typing indicator store $typingStore")
            val pairInit = classDefBy(pair).methods.firstOrNull {
                it.name == "<init>" && it.parameterTypes.map(CharSequence::toString) == listOf(STRING, STRING)
            }?.implementation ?: throw PatchException("Id pair has no constructor")
            val firstText = pairInit.registerCount - 2
            val pairId = pairInit.instructions.firstOrNull {
                it.opcode == Opcode.IPUT_OBJECT && (it as TwoRegisterInstruction).registerA == firstText
            }?.getReference<FieldReference>() ?: throw PatchException("Id pair has no id field")
            replaceStub("pairId", pair, "iget-object v0, p0, $pairId", "return-object")

            mutableClassDefBy(typingStore.definingClass).methods.first {
                it.name == typingStore.name && it.parameterTypes.map(CharSequence::toString) == typingTypes
            }.apply {
                // 458: the typing service owns a session-scoped user cache. Other accounts also receive events.
                if (typingStore.definingClass != "LX/03RN;" || implementation!!.registerCount !in 5..16) {
                    throw PatchException("Unexpected typing indicator store $typingStore")
                }
                addInstructions(0, """
                    iget-object v0, p0, LX/03RN;->A03:LX/02dw;
                    iget-object v0, v0, LX/02dw;->A00:$USER_SESSION_CLASS
                    invoke-static {v0, p1, p2, p3}, $EXTENSION_CLASS->onTyping(${USER_SESSION_CLASS}Ljava/lang/Object;Ljava/lang/Object;I)V
                """.trimIndent())
            }

            // Both the legacy and GQL factories pass the owner as p3. The receipt contains reader, time, thread and item.
            Fingerprint(
                classFingerprint = ReadReceiptApplicatorFingerprint,
                name = "<init>",
                parameters = listOf(RECEIPT, "L", STRING),
            ).method.apply {
                val end = instructions.size - 1
                if (getInstruction(end).opcode != Opcode.RETURN_VOID) throw PatchException("Unexpected read receipt applicator")
                addInstructions(end, """
                    if-eqz p1, :no_receipt
                    iget-object t0, p1, $RECEIPT->A06:$STRING
                    iget-object t1, p1, $RECEIPT->A04:$STRING
                    iget-object t2, p1, $RECEIPT->A08:$STRING
                    iget-object t3, p1, $RECEIPT->A01:$STRING
                    invoke-static {p3, t0, t1, t2, t3}, $EXTENSION_CLASS->onReadReceipt($STRING$STRING$STRING$STRING$STRING)V
                    :no_receipt
                    nop
                """.trimIndent())
            }

            installThreadLookups()
            installCapturedAccountActionHooks()

            // A chat link opens with the current account, so another account's notifications go when it changes.
            hookCurrentSession(EXTENSION_CLASS)

            // Refresh interval: the wait before the first refresh and before each next one.
            PresenceRefreshStartFingerprint.hookRefreshDelay()
            presenceRefreshFingerprint(PresenceActiveNowRequestFingerprint.classDef.type).hookRefreshDelay()

            // Chat menu entry, as Choose chats for DM ghost adds its own.
            MenuOpenFingerprint.method.apply {
                val list = parameters.indexOfFirst { it.type == "Ljava/util/List;" }
                val key = parameters.indexOfFirst { it.type == THREAD_KEY_CLASS }
                val title = parameters.indexOfFirst { it.type == STRING }
                if (list < 0 || key < 0 || title < 0) throw PatchException("Chat menu opener has no list, chat key or title")
                // The method is static and its parameters sit far above v0, so they are copied down to be passed on.
                addInstructions(
                    0,
                    """
                    move-object/from16 v0, p$list
                    move-object/from16 v1, p$key
                    move-object/from16 v2, p$title
                    invoke-static {v0, v1, v2}, $EXTENSION_CLASS->menuOpening(Ljava/util/List;Ljava/lang/Object;Ljava/lang/String;)Ljava/util/List;
                    move-result-object v0
                    move-object/from16 p$list, v0
                    """.trimIndent(),
                )
            }

            hookChatMenuLabels(EXTENSION_CLASS)

            val buttonEnum = MenuButtonsEnumFingerprint.classDef.type
            MenuButtonActionFingerprint.apply {
                val session = classDef.fields.first { it.type == USER_SESSION_CLASS }
                method.apply {
                    val button = parameters.indexOfFirst { it.type == buttonEnum } + 1
                    if (button < 1) throw PatchException("Chat menu press has no button")
                    // Registers are fixed because the code goes first and nothing is live yet.
                    returnVoidIf("""
                        move-object/from16 v0, p0
                        iget-object v1, v0, $session
                        move-object/from16 v2, p$button
                        invoke-static {v1, v2}, $EXTENSION_CLASS->onMenuButton(Ljava/lang/Object;Ljava/lang/Object;)Z
                    """, "v0", "spookd_activity_menu")
                }
            }

            enableSettings("activityAlerts")
        }
    }
