/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */
package app.spookd.patches.instagram.misc.confirm

import app.spookd.patches.instagram.entity.decoder.USER_MODEL_CLASS_NAME as USER
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.replaceInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.registersUsed
import app.morphe.patcher.util.smali.ExternalLabel
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.spookd.patches.instagram.utils.enableSettings
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.BuilderOffsetInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction

internal const val FOLLOW_REQUEST_CONFIRM = "$PATCHES_DESCRIPTOR/confirm/FollowRequestConfirm;"
private const val OBJECT = "Ljava/lang/Object;"
private const val STRING = "Ljava/lang/String;"
private const val UTIL = "Lcom/instagram/user/follow/ConfirmFollowerUtil;"
private const val ACTIVITY = "Lcom/instagram/newsfeed/fragment/NewsfeedYouComposeFragment;"
private const val CALLBACK = "LX/0lim;"
private const val CONTROLLER = "LX/0BWf;"
private const val ACCEPT_USER = "$UTIL->A03(Landroidx/fragment/app/FragmentActivity;LX/03E8;$USER_SESSION_CLASS${CALLBACK}LX/0Wc9;Z)V"
private const val BLOKS = "LX/0RDP;"

@Suppress("unused")
val confirmFollowRequestPatch = patch(
    name = "Confirm accepting follow requests",
    description = "Adds an option to ask before accepting a follow request in Activity or Requests, or deleting one in Requests.",
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch)
    execute {
        installCapturedAccountActionHooks()
        installFollowRequestListGates()
        installFollowRequestDispatchHooks()
        enableSettings("confirmFollowRequest")
    }
}

private fun installFollowRequestDispatchHooks() {
    val helper = mutableClassDefBy(FOLLOW_REQUEST_CONFIRM)
    fun bridge(name: String, locals: Int, code: String) =
        helper.methods.single { it.name == name }.installAccountBridge(locals, code)
    bridge("requestState", 1, """
        check-cast p0, $USER_SESSION_CLASS
        invoke-static {p0, p1}, LX/0233;->A0i($USER_SESSION_CLASS$STRING)$USER
        move-result-object v0
        if-eqz v0, :unknown
        invoke-virtual {v0}, $USER->A8F()Z
        move-result v0
        return v0
        :unknown
        const/4 v0, -0x1
        return v0
    """)
    bridge("legacyTarget", 1, """
        check-cast p0, LX/0Wc9;
        invoke-virtual {p0}, LX/0Wc9;->A0G()LX/0Uuv;
        move-result-object v0
        invoke-static {v0}, LX/07vU;->A0A(LX/07vU;)$STRING
        move-result-object v0
        return-object v0
    """)
    bridge("userId", 1, """
        check-cast p0, $USER
        invoke-virtual {p0}, $USER->A09()$STRING
        move-result-object v0
        return-object v0
    """)
    bridge("userPending", 1, """
        check-cast p0, $USER
        invoke-virtual {p0}, $USER->A8F()Z
        move-result v0
        return v0
    """)
    bridge("controllerSession", 2, """
        check-cast p0, [Ljava/lang/Object;
        const/4 v0, 0x3
        aget-object v0, p0, v0
        check-cast v0, LX/0faV;
        iget-object v0, v0, LX/0faV;->A02:$OBJECT
        check-cast v0, $CONTROLLER
        iget-object v0, v0, $CONTROLLER->A0C:$USER_SESSION_CLASS
        const/4 v1, 0x2
        aget-object v1, p0, v1
        if-eq v0, v1, :current
        const/4 v0, 0x0
        :current
        return-object v0
    """)

    val legacy = mutableClassDefBy(UTIL).methods.singleOrNull { it.name == "A03" && it.parameterTypes.size == 6 }
        ?: throw PatchException("Missing follow request accept dispatch")
    if (!legacy.addConfirmGate(4, """
        filled-new-array/range {p0 .. p4}, [Ljava/lang/Object;
        move-result-object v0
        move/from16 v1, p5
        const-class v2, $UTIL
        const-string v3, "${legacy.name}"
        invoke-static {v0, v1, v2, v3}, $FOLLOW_REQUEST_CONFIRM->allowLegacy([Ljava/lang/Object;ZLjava/lang/Class;$STRING)Z
        move-result v0
    """)) throw PatchException("Follow request accept dispatch has too few registers")

    val activity = mutableClassDefBy(ACTIVITY).methods.single { it.name == "A08" && it.parameterTypes.size == 7 }
    bridge("activityTarget", 6, """
        const/4 v0, 0x0
        aget-object v1, p0, v0
        sget-object v2, LX/0C42;->A0D:LX/0C42;
        if-ne v1, v2, :no
        const/4 v1, 0x3
        aget-object v1, p0, v1
        instance-of v2, v1, LX/0Bqe;
        if-eqz v2, :story
        check-cast v1, LX/0Bqe;
        iget-object v1, v1, LX/0Bqe;->A01:LX/0I39;
        const/4 v2, 0x4
        aget-object v2, p0, v2
        instance-of v3, v2, LX/0BW8;
        if-eqz v3, :no
        check-cast v2, LX/0BW8;
        iget-object v2, v2, LX/0BW8;->A00:LX/0DZx;
        sget-object v3, LX/0DZx;->A07:LX/0DZx;
        if-eq v2, v3, :no
        iget-object v1, v1, LX/0I39;->A02:LX/0lkt;
        invoke-interface {v1}, LX/0lkt;->Dtr()$USER
        move-result-object v1
        goto :pending
        :story
        instance-of v2, v1, LX/0BTs;
        if-eqz v2, :no
        const/4 v2, 0x4
        aget-object v2, p0, v2
        instance-of v3, v2, LX/0BW8;
        if-eqz v3, :story_user
        check-cast v2, LX/0BW8;
        iget-object v2, v2, LX/0BW8;->A00:LX/0DZx;
        sget-object v3, LX/0DZx;->A07:LX/0DZx;
        if-ne v2, v3, :story_user
        const/4 v2, 0x1
        aget-object v2, p0, v2
        check-cast v2, $USER_SESSION_CLASS
        const/4 v3, 0x0
        invoke-static {v2, v3}, LX/05iX;->A02(LX/08Zc;Z)LX/0Ua6;
        move-result-object v2
        const-wide v4, 0x81097000063657L
        invoke-static {v2, v4, v5}, LX/000H;->A1H(${OBJECT}J)Z
        move-result v2
        if-nez v2, :no
        :story_user
        check-cast v1, LX/0BTs;
        iget-object v1, v1, LX/0BTs;->A01:LX/0BTb;
        iget-object v1, v1, LX/0BTb;->A02:LX/05C8;
        iget-object v2, v1, LX/05C8;->A0D:$STRING
        const/16 v3, 0x121
        invoke-static {v3}, LX/0005;->A00(I)$STRING
        move-result-object v3
        invoke-virtual {v3, v2}, $STRING->equals($OBJECT)Z
        move-result v2
        if-eqz v2, :no
        invoke-virtual {v1}, LX/05C8;->A07()$USER
        move-result-object v1
        if-eqz v1, :no
        :pending
        invoke-virtual {v1}, $USER->A8F()Z
        move-result v2
        if-eqz v2, :no
        invoke-virtual {v1}, $USER->A09()$STRING
        move-result-object v0
        return-object v0
        :no
        const/4 v0, 0x0
        return-object v0
    """)
    bridge("dispatchActivity", 7, """
        const/4 v0, 0x0
        aget-object v0, p0, v0
        check-cast v0, LX/0C42;
        const/4 v1, 0x1
        aget-object v1, p0, v1
        check-cast v1, $USER_SESSION_CLASS
        const/4 v2, 0x2
        aget-object v2, p0, v2
        check-cast v2, $ACTIVITY
        const/4 v3, 0x3
        aget-object v3, p0, v3
        check-cast v3, LX/0BT9;
        const/4 v4, 0x4
        aget-object v4, p0, v4
        check-cast v4, LX/0Q6j;
        const/4 v5, 0x5
        aget-object v5, p0, v5
        check-cast v5, $STRING
        const/4 v6, 0x6
        aget-object v6, p0, v6
        check-cast v6, Lkotlin/jvm/functions/Function0;
        invoke-static/range {v0 .. v6}, $ACTIVITY->A08(LX/0C42;${USER_SESSION_CLASS}${ACTIVITY}LX/0BT9;LX/0Q6j;${STRING}Lkotlin/jvm/functions/Function0;)V
        return-void
    """)
    if (!activity.addConfirmGate(1, """
        filled-new-array/range {p0 .. p6}, [Ljava/lang/Object;
        move-result-object v0
        invoke-static {v0}, $FOLLOW_REQUEST_CONFIRM->allowActivity([Ljava/lang/Object;)Z
        move-result v0
    """)) throw PatchException("Activity follow request has too few registers")

    val activityBody = activity.implementation!!.instructions
    val accepts = activityBody.indices.filter { index ->
        (activityBody[index] as? ReferenceInstruction)?.reference.toString() == "LX/0a1j;->AWl(LX/05lR;$USER)V"
    }
    if (accepts.size != 2) throw PatchException("Unexpected Activity follow request optimistic dispatches")
    for (accept in accepts.asReversed()) {
        val user = (activityBody[accept] as com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction).registerE
        activity.addInstructions(accept, """
            invoke-static {v$user}, $FOLLOW_REQUEST_CONFIRM->allowActivityUser($OBJECT)Z
            move-result v15
            if-nez v15, :accept
            return-void
        """.trimIndent(), ExternalLabel("accept", activity.getInstruction(accept)))
    }

    val handler = mutableClassDefBy(BLOKS).methods.single { it.name == "A00" }
    val lookup = handler.implementation!!.instructions.withIndex().singleOrNull { (_, instruction) ->
        (instruction as? ReferenceInstruction)?.reference.toString() == "LX/0233;->A0i($USER_SESSION_CLASS$STRING)$USER"
    }?.index ?: throw PatchException("Expected one Bloks follow requester lookup")
    handler.addInstructions(lookup, """
        invoke-static {v7, v6, v5, v3}, $FOLLOW_REQUEST_CONFIRM->allowBloks($OBJECT${STRING}I$OBJECT)Z
        move-result v0
        if-nez v0, :lookup
        const/4 v0, 0x0
        return-object v0
    """.trimIndent(), ExternalLabel("lookup", handler.getInstruction(lookup)))
    installBloksMissCallbackCast()
    val bloksDispatch = "spookdDispatchFollowRequest"
    addAccountBridge(BLOKS, bloksDispatch, listOf(USER_SESSION_CLASS, STRING, "I", CALLBACK), "V", 4, """
        invoke-static {p0, p1}, LX/0233;->A0i($USER_SESSION_CLASS$STRING)$USER
        move-result-object v2
        if-eqz v2, :miss
        invoke-static {p0}, LX/05rP;->A00(LX/08Zc;)LX/05rP;
        move-result-object v1
        new-instance v0, LX/0VdN;
        invoke-direct {v0}, Ljava/lang/Object;-><init>()V
        iput-object v2, v0, LX/0VdN;->A02:$USER
        iput p2, v0, LX/0VdN;->A00:I
        iput-object p3, v0, LX/0VdN;->A01:$CALLBACK
        invoke-virtual {v1, v0}, LX/05rP;->A01(LX/0F7n;)V
        return-void
        :miss
        sget-object v1, LX/02Jy;->A02:LX/02Jy;
        const/4 v2, 0x0
        new-instance v0, LX/0Wrk;
        invoke-direct {v0, p2, v2, p3, p0}, LX/0Wrk;-><init>(IILjava/lang/Object;Ljava/lang/Object;)V
        invoke-virtual {v1, p0, v0, p1}, LX/02Jy;->A02(${USER_SESSION_CLASS}LX/0TpL;$STRING)V
        return-void
    """)
    bridge("bloksCallbackType", 1, """
        const-class v0, $CALLBACK
        return-object v0
    """)
    bridge("dispatchBloks", 0, """
        check-cast p0, $USER_SESSION_CLASS
        check-cast p3, $CALLBACK
        invoke-static {p0, p1, p2, p3}, $BLOKS->$bloksDispatch($USER_SESSION_CLASS${STRING}I$CALLBACK)V
        return-void
    """)

    // 458 inlines the controller handoff at both sites. Keep the evaluated model and native callback wrapper.
    for ((owner, name, first) in listOf(Triple(CONTROLLER, "A97", 10), Triple("LX/0BR6;", "FWU", 5))) {
        val entry = mutableClassDefBy(owner).methods.single { it.name == name }
        val body = entry.implementation!!.instructions
        val call = body.indices.singleOrNull { index ->
            (body[index] as? ReferenceInstruction)?.reference.toString() == ACCEPT_USER
        } ?: throw PatchException("Missing controller follow request handoff: $owner->$name")
        val args = body[call] as? RegisterRangeInstruction
        val wrapper = (0 until call).singleOrNull { index ->
            (body[index] as? ReferenceInstruction)?.reference.toString() == "LX/0faV;-><init>(I${OBJECT.repeat(3)})V"
        } ?: throw PatchException("Expected one follow request callback wrapper: $owner->$name")
        val wrapperArgs = if (owner == CONTROLLER) listOf(2, 1, 9, 0, 10) else listOf(8, 10, 3, 0, 2)
        val callbackRegister = first + 3
        val copy = body.subList(wrapper + 1, call).lastOrNull {
            it.opcode.setsRegister() && it.registersUsed.firstOrNull() == callbackRegister
        }
        val hasWrapper = if (callbackRegister == wrapperArgs.first()) copy == null
            else copy?.opcode == Opcode.MOVE_OBJECT && copy.registersUsed == listOf(callbackRegister, wrapperArgs.first())
        if (!hasWrapper || args?.startRegister != first || args.registerCount != 6 ||
            body[wrapper].registersUsed != wrapperArgs) {
            throw PatchException("Unexpected controller follow request inputs: $owner->$name")
        }
        entry.replaceInstruction(call, "invoke-static {v$first, v${first + 1}, v${first + 2}, v${first + 5}}, $FOLLOW_REQUEST_CONFIRM->acceptUser($OBJECT$OBJECT${OBJECT}Z)V")
        entry.addInstructions(call, """
            filled-new-array/range {v$first .. v${first + 4}}, [Ljava/lang/Object;
            move-result-object v$first
            iget-object v${first + 1}, v${first + 3}, LX/0faV;->A00:$OBJECT
            iget-object v${first + 2}, v${first + 3}, LX/0faV;->A01:$OBJECT
        """.trimIndent())
    }
    bridge("dispatchUser", 6, """
        check-cast p0, [Ljava/lang/Object;
        const/4 v0, 0x0
        aget-object v0, p0, v0
        check-cast v0, Landroidx/fragment/app/FragmentActivity;
        const/4 v1, 0x1
        aget-object v1, p0, v1
        check-cast v1, LX/03E8;
        const/4 v2, 0x2
        aget-object v2, p0, v2
        check-cast v2, $USER_SESSION_CLASS
        const/4 v3, 0x3
        aget-object v3, p0, v3
        check-cast v3, $CALLBACK
        const/4 v4, 0x4
        aget-object v4, p0, v4
        check-cast v4, LX/0Wc9;
        move v5, p3
        invoke-static/range {v0 .. v5}, $ACCEPT_USER
        return-void
    """)

    bridge("callbackSession", 1, """
        check-cast p0, LX/09Dp;
        iget-object v0, p0, LX/09Dp;->A00:$OBJECT
        check-cast v0, LX/02Vt;
        iget-object v0, v0, LX/02Vt;->A01:$USER_SESSION_CLASS
        return-object v0
    """)
    bridge("dispatchCallback", 0, """
        check-cast p0, Lkotlin/jvm/functions/Function1;
        invoke-interface {p0, p1}, Lkotlin/jvm/functions/Function1;->invoke($OBJECT)$OBJECT
        return-void
    """)
    val callback = mutableClassDefBy("LX/09Dp;").methods.single { it.name == "A0M" }
    val callbackBody = callback.implementation!!.instructions
    val acceptCall = callbackBody.indices.singleOrNull { index ->
        (callbackBody[index] as? ReferenceInstruction)?.reference.toString() == ACCEPT_USER
    } ?: throw PatchException("Missing user callback follow request dispatch")
    val userCast = (0 until acceptCall).singleOrNull { index ->
        callbackBody[index].opcode == Opcode.CHECK_CAST &&
            (callbackBody[index] as? ReferenceInstruction)?.reference.toString() == USER
    } ?: throw PatchException("Missing user callback follow requester")
    val callbackP0 = callback.implementation!!.registerCount - 2
    if (!AccessFlags.STATIC.isSet(callback.accessFlags) || callback.parameterTypes != listOf(OBJECT, OBJECT) ||
        callback.returnType != OBJECT || callbackP0 !in 1..14 ||
        callbackBody[userCast].registersUsed != listOf(callbackP0) ||
        callbackBody.first().opcode != Opcode.CHECK_CAST ||
        callbackBody.first().registersUsed != listOf(callbackP0 + 1) ||
        (callbackBody.first() as? ReferenceInstruction)?.reference.toString() != callback.definingClass
    ) throw PatchException("Unexpected follow request callback registers")
    callback.addInstructions(userCast + 1, """
        invoke-static {p1, p0}, $FOLLOW_REQUEST_CONFIRM->allowCallback($OBJECT$OBJECT)Z
        move-result v0
        if-nez v0, :native
        sget-object v0, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
        return-object v0
    """.trimIndent(), ExternalLabel("native", callback.getInstruction(userCast + 1)))

    bridge("callbackModelTarget", 3, """
        check-cast p0, LX/07v9;
        iget-object v0, p0, LX/07v9;->A01:LX/0Tad;
        const v1, -0x58d9a243
        invoke-interface {v0, v1}, LX/0Tad;->GwZ(I)LX/0Tad;
        move-result-object v0
        const-string v2, "itas-android"
        invoke-interface {v0, v2, v1}, LX/0Tad;->AH0(${STRING}I)LX/0Tad;
        move-result-object v0
        new-instance v1, LX/0Wc9;
        invoke-direct {v1, v0}, LX/0Wc9;-><init>(LX/0Tad;)V
        invoke-static {v1}, $FOLLOW_REQUEST_CONFIRM->legacyTarget($OBJECT)$STRING
        move-result-object v0
        return-object v0
    """)
    val modelCallback = mutableClassDefBy("LX/0kht;").methods.single { it.name == "invoke" }
    val modelBody = modelCallback.implementation!!.instructions
    val modelAccept = modelBody.indices.singleOrNull { index ->
        (modelBody[index] as? ReferenceInstruction)?.reference.toString() == ACCEPT_USER
    } ?: throw PatchException("Missing model callback follow request dispatch")
    // The reject branch also decodes a user, but from a different model and session.
    val requester = (0 until modelAccept).singleOrNull { index ->
        (modelBody[index] as? ReferenceInstruction)?.reference.toString() ==
            "LX/03oU;->A01(LX/0Tad;LX/02ek;Z)$USER" && modelBody[index].registersUsed == listOf(3, 0, 5)
    } ?: throw PatchException("Expected one model callback requester")
    if (modelCallback.implementation!!.registerCount != 17 ||
        modelBody[requester + 1].opcode != Opcode.MOVE_RESULT_OBJECT ||
        (modelBody[requester + 1] as com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction).registerA != 4
    ) throw PatchException("Unexpected model callback requester registers")
    modelCallback.addInstructions(requester + 2, """
        invoke-static {p0, v1, v9, v4}, $FOLLOW_REQUEST_CONFIRM->allowModelCallback(${OBJECT.repeat(4)})Z
        move-result v0
        if-nez v0, :model_callback
        sget-object v0, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
        return-object v0
    """.trimIndent(),
        ExternalLabel("model_callback", modelCallback.getInstruction(requester + 2)))

    val nativeReview = mutableClassDefBy("LX/0Slx;").methods.single { it.name == "invokeSuspend" }
    val nativeAccept = nativeReview.implementation!!.instructions.withIndex().singleOrNull { (_, instruction) ->
        (instruction as? ReferenceInstruction)?.reference.toString() ==
            "$UTIL->A06(Landroid/content/Context;$USER_SESSION_CLASS${CALLBACK}LX/0Wc9;LX/0LhE;Lkotlin/jvm/functions/Function3;Z)$OBJECT"
    } ?: throw PatchException("Missing native review follow request dispatch")
    val nativeArgs = nativeAccept.value as? RegisterRangeInstruction
        ?: throw PatchException("Unexpected native review invoke")
    if (nativeArgs.startRegister != 12 || nativeArgs.registerCount != 8) {
        throw PatchException("Unexpected native review follow request registers")
    }
    nativeReview.addInstructions(nativeAccept.index, """
        move-object/from16 v1, v16
        invoke-static {v14, v1, v15}, $FOLLOW_REQUEST_CONFIRM->preserveNativeAccept($OBJECT$OBJECT$OBJECT)V
    """.trimIndent())

    val requestUseCase = "Lcom/instagram/newsfeed/followrequests/domain/FollowRequestUseCase;"
    bridge("useCaseSession", 1, """
        check-cast p0, $requestUseCase
        iget-object v0, p0, $requestUseCase->A00:$USER_SESSION_CLASS
        return-object v0
    """)
    bridge("eventUser", 1, """
        check-cast p0, LX/0VdN;
        iget-object v0, p0, LX/0VdN;->A02:$USER
        return-object v0
    """)
    bridge("eventCallback", 1, """
        check-cast p0, LX/0VdN;
        iget-object v0, p0, LX/0VdN;->A01:$CALLBACK
        return-object v0
    """)
    val eventDelivery = mutableClassDefBy("LX/0I55;").methods.single { it.name == "invokeSuspend" }
    val eventBody = eventDelivery.implementation!!.instructions
    val acceptEvent = eventBody.indices.singleOrNull { index ->
        eventBody[index].opcode == Opcode.CHECK_CAST &&
            (eventBody[index] as? ReferenceInstruction)?.reference.toString() == "LX/0VdN;"
    } ?: throw PatchException("Missing Requests Accept event")
    val eventOwner = (acceptEvent + 1 until eventBody.size).first { eventBody[it].opcode == Opcode.CHECK_CAST }
    if (eventBody[acceptEvent].registersUsed != listOf(10) || eventBody[eventOwner].registersUsed != listOf(8) ||
        (eventBody[eventOwner] as ReferenceInstruction).reference.toString() != requestUseCase
    ) throw PatchException("Unexpected Requests Accept event owner")
    eventDelivery.addInstructions(eventOwner + 1, """
        invoke-static {v8, v10}, $FOLLOW_REQUEST_CONFIRM->allowUseCaseEvent($OBJECT$OBJECT)Z
        move-result v2
        if-nez v2, :accept_event
        sget-object v2, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
        return-object v2
    """.trimIndent(), ExternalLabel("accept_event", eventDelivery.getInstruction(eventOwner + 1)))

    val useCase = mutableClassDefBy(requestUseCase)
        .methods.single { it.name == "A00" }
    val useCaseCall = useCase.implementation!!.instructions.withIndex().singleOrNull { (_, instruction) ->
        (instruction as? ReferenceInstruction)?.reference.toString() ==
            "$UTIL->A06(Landroid/content/Context;$USER_SESSION_CLASS${CALLBACK}LX/0Wc9;LX/0LhE;Lkotlin/jvm/functions/Function3;Z)$OBJECT"
    }?.index ?: throw PatchException("Missing list follow request coroutine handoff")
    useCase.addInstructions(useCaseCall, """
        invoke-static {v7, p2, v9, v8}, $FOLLOW_REQUEST_CONFIRM->bindServiceTarget($OBJECT$STRING$OBJECT$OBJECT)Z
        move-result v0
        if-nez v0, :continue_accept
        sget-object v0, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
        return-object v0
    """.trimIndent(), ExternalLabel("continue_accept", useCase.getInstruction(useCaseCall)))

    bridge("modelTarget", 1, """
        check-cast p0, LX/07vU;
        invoke-static {p0}, LX/07vU;->A0A(LX/07vU;)$STRING
        move-result-object v0
        return-object v0
    """)
    val delete = mutableClassDefBy(requestUseCase).methods.single { it.name == "A01" }
    delete.addInstructions(0, """
        invoke-static {p0, p1, p2, p3}, $FOLLOW_REQUEST_CONFIRM->allowDeleteStart($OBJECT$STRING${OBJECT}Z)Z
        move-result v0
        if-nez v0, :delete_start
        sget-object v0, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
        return-object v0
    """.trimIndent(), ExternalLabel("delete_start", delete.getInstruction(0)))
    val dataSource = "Lcom/instagram/newsfeed/followrequests/data/FollowRequestsActionDataSource;"
    val deleteHandoff = delete.implementation!!.instructions.withIndex().singleOrNull { (_, instruction) ->
        (instruction as? ReferenceInstruction)?.reference.toString() ==
            "$dataSource->A01(LX/0RgZ;LX/0LhE;Lkotlin/jvm/functions/Function0;Z)$OBJECT"
    }?.index ?: throw PatchException("Missing list delete handoff")
    delete.addInstructions(deleteHandoff, """
        invoke-static {p0, p1, v2, p2, v0}, $FOLLOW_REQUEST_CONFIRM->bindDeleteModel($OBJECT$STRING$OBJECT$OBJECT$OBJECT)Z
        move-result v1
        if-nez v1, :delete_handoff
        sget-object v1, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
        return-object v1
    """.trimIndent(), ExternalLabel("delete_handoff", delete.getInstruction(deleteHandoff)))
    val deleteCoroutine = mutableClassDefBy(dataSource).methods.single { it.name == "A01" }
    val deleteSend = deleteCoroutine.implementation!!.instructions.withIndex().singleOrNull { (_, instruction) ->
        (instruction as? ReferenceInstruction)?.reference.toString() ==
            "LX/05MC;->A0E($STRING${STRING}LX/0LhE;)$OBJECT"
    }?.index ?: throw PatchException("Missing list delete dispatch")
    deleteCoroutine.addInstructions(deleteSend, """
        iget-object p2, v3, LX/05MC;->A02:$USER_SESSION_CLASS
        invoke-static {p3, p2, v1, p1}, $FOLLOW_REQUEST_CONFIRM->allowDeleteService($OBJECT$OBJECT$STRING$OBJECT)Z
        move-result p2
        if-nez p2, :delete_send
        sget-object p2, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
        return-object p2
    """.trimIndent(), ExternalLabel("delete_send", deleteCoroutine.getInstruction(deleteSend)))
    val legacyDelete = mutableClassDefBy("LX/0J58;").methods.single { it.name == "invokeSuspend" }
    val legacyDeleteBody = legacyDelete.implementation!!.instructions
    val legacySend = legacyDeleteBody.indices.singleOrNull { index ->
        (legacyDeleteBody[index] as? ReferenceInstruction)?.reference.toString() ==
            "LX/05MC;->A0E($STRING${STRING}LX/0LhE;)$OBJECT"
    } ?: throw PatchException("Expected one legacy list delete dispatch")
    val legacyUser = (0 until legacySend).singleOrNull { index ->
        legacyDeleteBody[index].opcode == Opcode.CHECK_CAST && legacyDeleteBody[index].registersUsed == listOf(6) &&
            (legacyDeleteBody[index] as? ReferenceInstruction)?.reference.toString() == USER
    } ?: throw PatchException("Expected one legacy list delete requester")
    legacyDelete.addInstructions(legacySend, """
        iget-object v8, v3, LX/05MC;->A02:$USER_SESSION_CLASS
        const/4 v9, 0x0
        invoke-static {v0, v8, v2, v9}, $FOLLOW_REQUEST_CONFIRM->allowDeleteService($OBJECT$OBJECT$STRING$OBJECT)Z
        move-result v10
        if-nez v10, :legacy_delete_send
        sget-object v10, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
        return-object v10
    """.trimIndent(), ExternalLabel("legacy_delete_send", legacyDelete.getInstruction(legacySend)))
    legacyDelete.addInstructions(legacyUser + 1, """
        iget-object v8, v0, LX/0J58;->A02:$OBJECT
        check-cast v8, LX/0IrV;
        iget-object v8, v8, LX/0IrV;->A02:$USER_SESSION_CLASS
        invoke-virtual {v6}, $USER->A09()$STRING
        move-result-object v9
        invoke-static {v0, v8, v9}, $FOLLOW_REQUEST_CONFIRM->startDelete($OBJECT$OBJECT$STRING)Z
        move-result v10
        if-nez v10, :legacy_delete_start
        sget-object v10, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
        return-object v10
    """.trimIndent(), ExternalLabel("legacy_delete_start", legacyDelete.getInstruction(legacyUser + 1)))

    bridge("dispatchLegacyDelete", 0, """
        check-cast p0, $USER
        check-cast p1, LX/0SIq;
        invoke-static {p0, p1, p2}, LX/0SIq;->A00(${USER}LX/0SIq;I)V
        return-void
    """)
    installFollowRequestDeleteOperationHooks()

    val acceptCoroutine = mutableClassDefBy(UTIL).methods.single { it.name == "A00" }
    val preflight = acceptCoroutine.implementation!!.instructions.withIndex().singleOrNull { (_, instruction) ->
        (instruction as? ReferenceInstruction)?.reference.toString() == "$CALLBACK->FKW(${STRING}LX/0LhE;)$OBJECT"
    }?.index ?: throw PatchException("Missing follow request preflight callback")
    acceptCoroutine.addInstructions(preflight, """
        invoke-static {v5}, $FOLLOW_REQUEST_CONFIRM->shouldCheckAccept($OBJECT)Z
        move-result v3
        if-eqz v3, :preflight
        invoke-static {v13}, LX/07vU;->A0A(LX/07vU;)$STRING
        move-result-object v3
        invoke-static {v4, v3, v5}, $FOLLOW_REQUEST_CONFIRM->startAccept($OBJECT$STRING$OBJECT)Z
        move-result v3
        if-nez v3, :preflight
        sget-object v3, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
        return-object v3
    """.trimIndent(), ExternalLabel("preflight", acceptCoroutine.getInstruction(preflight)))
    val service = acceptCoroutine.implementation!!.instructions.withIndex().singleOrNull { (_, instruction) ->
        (instruction as? ReferenceInstruction)?.reference.toString() ==
            "LX/05MC;->A0D(Ljava/lang/Boolean;Ljava/lang/Boolean;${STRING}LX/0LhE;)$OBJECT"
    }?.index ?: throw PatchException("Expected one follow request accept service")
    acceptCoroutine.addInstructions(service, """
        invoke-static {v4, v3, v5}, $FOLLOW_REQUEST_CONFIRM->allowService($OBJECT$STRING$OBJECT)Z
        move-result v14
        if-nez v14, :send
        sget-object v14, Lkotlin/Unit;->INSTANCE:Lkotlin/Unit;
        return-object v14
    """.trimIndent(), ExternalLabel("send", acceptCoroutine.getInstruction(service)))
}

private fun installBloksMissCallbackCast() {
    val owner = "LX/0Wrk;"
    val concrete = "LX/0R6a;"
    val delivery = mutableClassDefBy(owner).methods.singleOrNull {
        it.name == "GRF" && it.parameterTypes.map(CharSequence::toString) == listOf(USER) && it.returnType == "V"
    } ?: throw PatchException("Missing Bloks cache-miss callback delivery")
    val code = delivery.implementation!!.instructions.toList()
    val cast = code.indices.singleOrNull { index ->
        code[index].opcode == Opcode.CHECK_CAST &&
            (code[index] as ReferenceInstruction).reference.toString() == concrete
    } ?: throw PatchException("Expected one concrete Bloks cache-miss callback cast")
    val start = cast - 4
    val expected = listOf(
        Triple(Opcode.IGET, "$owner->A00:I", listOf(2, 4)),
        Triple(Opcode.IGET_OBJECT, "$owner->A02:$OBJECT", listOf(1, 4)),
        Triple(Opcode.CHECK_CAST, "LX/08Zc;", listOf(1)),
        Triple(Opcode.IGET_OBJECT, "$owner->A01:$OBJECT", listOf(0, 4)),
        Triple(Opcode.CHECK_CAST, concrete, listOf(0)),
        Triple(Opcode.INVOKE_STATIC, "LX/05rP;->A00(LX/08Zc;)LX/05rP;", listOf(1)),
        Triple(Opcode.MOVE_RESULT_OBJECT, null, listOf(3)),
        Triple(Opcode.NEW_INSTANCE, "LX/0VdN;", listOf(1)),
        Triple(Opcode.INVOKE_DIRECT, "Ljava/lang/Object;-><init>()V", listOf(1)),
        Triple(Opcode.IPUT_OBJECT, "LX/0VdN;->A02:$USER", listOf(5, 1)),
        Triple(Opcode.IPUT, "LX/0VdN;->A00:I", listOf(2, 1)),
        Triple(Opcode.IPUT_OBJECT, "LX/0VdN;->A01:$CALLBACK", listOf(0, 1)),
    )
    val mode = code.getOrNull(2) as? BuilderOffsetInstruction
        ?: throw PatchException("Missing Bloks cache-miss mode branch")
    if (delivery.implementation!!.registerCount != 6 || start < 3 || start + expected.size >= code.size ||
        code[0].opcode != Opcode.IGET || code[0].registersUsed != listOf(0, 4) ||
        (code[0] as? ReferenceInstruction)?.reference.toString() != "$owner->${'$'}t:I" ||
        mode.opcode != Opcode.IF_EQZ || mode.registersUsed != listOf(0) || mode.target.location.index != start ||
        expected.withIndex().any { (offset, shape) ->
            val instruction = code[start + offset]
            instruction.opcode != shape.first || instruction.registersUsed != shape.third ||
                (instruction as? ReferenceInstruction)?.reference?.toString() != shape.second
        } || code.any { (it as? ReferenceInstruction)?.reference?.toString()?.startsWith("$concrete->") == true } ||
        mutableClassDefBy(concrete).interfaces.none { it == CALLBACK }
    ) throw PatchException("Unexpected mode-0 Bloks cache-miss callback handoff")
    val publish = code[start + expected.size] as? BuilderOffsetInstruction
        ?: throw PatchException("Missing Bloks cache-miss publication branch")
    if (publish.opcode != Opcode.GOTO ||
        (code[publish.target.location.index] as? ReferenceInstruction)?.reference?.toString() !=
        "LX/05rP;->A01(LX/0F7n;)V" || code[publish.target.location.index].registersUsed != listOf(3, 1)
    ) throw PatchException("Unexpected Bloks cache-miss event publication")

    // Mode 0 only stores this callback in an interface field; no concrete callback API is used.
    delivery.replaceInstruction(cast, "check-cast v0, $CALLBACK")
    val emitted = delivery.implementation!!.instructions
    if (delivery.implementation!!.registerCount != 6 || emitted.size != code.size || emitted[cast].opcode != Opcode.CHECK_CAST ||
        emitted[cast].registersUsed != listOf(0) ||
        (emitted[cast] as ReferenceInstruction).reference.toString() != CALLBACK ||
        code.indices.any { it != cast && emitted[it] !== code[it] }
    ) throw PatchException("Bloks callback cast replacement changed another instruction")
}
