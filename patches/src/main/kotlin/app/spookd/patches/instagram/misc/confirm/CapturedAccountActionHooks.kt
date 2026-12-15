/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */
package app.spookd.patches.instagram.misc.confirm

import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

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
    val replacement = ImmutableMethod(definingClass, name, parameters, returnType, accessFlags,
        annotations, hiddenApiRestrictions, MutableMethodImplementation(locals + parameterTypes.size +
            if (AccessFlags.STATIC.isSet(accessFlags)) 0 else 1)).toMutable().apply {
        addInstructions(0, code.trimIndent())
    }
    mutableClassDefBy(definingClass).methods.apply {
        remove(this@installAccountBridge)
        add(replacement)
    }
}

internal fun addAccountBridge(owner: String, name: String, parameters: List<String>, result: String,
                              locals: Int, code: String): MutableMethod {
    if (parameters.any { it == "J" || it == "D" }) {
        throw PatchException("Account action bridge requires single-word parameters: $owner->$name")
    }
    val type = mutableClassDefBy(owner)
    if (type.methods.any { it.name == name }) throw PatchException("Account action bridge already exists: $owner->$name")
    return ImmutableMethod(owner, name, parameters.map { ImmutableMethodParameter(it, emptySet(), null) }, result,
        AccessFlags.PUBLIC.value or AccessFlags.STATIC.value or AccessFlags.SYNTHETIC.value,
        null, null, MutableMethodImplementation(locals + parameters.size)).toMutable().also {
        it.addInstructions(0, code.trimIndent())
        type.methods.add(it)
    }
}
