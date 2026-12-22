/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */
package app.spookd.patches.instagram.misc.confirm

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.spookd.patches.instagram.utils.addMethod
import app.spookd.patches.instagram.utils.replaceBody
import com.android.tools.smali.dexlib2.AccessFlags

internal const val CAPTURED_ACCOUNT_ACTION = "$PATCHES_DESCRIPTOR/confirm/CapturedAccountAction;"

internal fun installCapturedAccountActionHooks() {
    val owner = mutableClassDefBy(CAPTURED_ACCOUNT_ACTION)
    owner.methods.single {
        it.name == "currentSession" && AccessFlags.STATIC.isSet(it.accessFlags) &&
            it.parameterTypes.isEmpty() && it.returnType == "Ljava/lang/Object;"
    }.installAccountBridge(1, """
        invoke-static {}, LX/02A9;->A00()LX/02A7;
        move-result-object v0
        iget-object v0, v0, LX/02A7;->A06:Lcom/instagram/service/session/UserSessionManager;
        iget-object v0, v0, Lcom/instagram/service/session/UserSessionManager;->A04:$USER_SESSION_CLASS
        return-object v0
    """)
    owner.methods.single {
        it.name == "accountId" && AccessFlags.STATIC.isSet(it.accessFlags) &&
            it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/Object;") && it.returnType == "Ljava/lang/String;"
    }.installAccountBridge(1, """
        check-cast p0, $USER_SESSION_CLASS
        invoke-virtual {p0}, $USER_SESSION_CLASS->getUserId()Ljava/lang/String;
        move-result-object v0
        return-object v0
    """)
}

internal fun MutableMethod.installAccountBridge(locals: Int, code: String) {
    if (parameterTypes.any { it.toString() == "J" || it.toString() == "D" }) {
        throw PatchException("Account action bridge requires single-word parameters: $this")
    }
    val receiver = if (AccessFlags.STATIC.isSet(accessFlags)) 0 else 1
    replaceBody(locals + parameterTypes.size + receiver, code)
}

internal fun addAccountBridge(owner: String, name: String, parameters: List<String>, result: String,
                              locals: Int, code: String): MutableMethod {
    if (parameters.any { it == "J" || it == "D" }) {
        throw PatchException("Account action bridge requires single-word parameters: $owner->$name")
    }
    if (classDefBy(owner).methods.any { it.name == name }) {
        throw PatchException("Account action bridge already exists: $owner->$name")
    }
    return addMethod(
        owner, name, parameters, result, registers = locals + parameters.size,
        flags = AccessFlags.PUBLIC.value or AccessFlags.STATIC.value or AccessFlags.SYNTHETIC.value,
        instructions = code,
    )
}
