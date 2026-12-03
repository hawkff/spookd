/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.confirm

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val STRING = "Ljava/lang/String;"
private const val MESSAGE_TYPE = "LX/03VY;"
private const val VIEW = "Landroid/view/View;"
private const val FRAGMENT = "Landroidx/fragment/app/Fragment;"
private const val THREAD_KEY = "Lcom/instagram/model/direct/DirectThreadKey;"
private const val BINDING = "spookdDmReactionBinding"

// Both error labels are in the lower-level add/remove dispatcher, not the entry that classifies them.
private object DmReactionSendFingerprint : Fingerprint(
    name = "A02",
    accessFlags = listOf(AccessFlags.PRIVATE, AccessFlags.FINAL),
    returnType = "Z",
    parameters = listOf(MESSAGE_TYPE) + List(6) { STRING } + "Z",
    filters = listOf(
        string("DirectThreadFragment.sendInlineLike"),
        string("DirectThreadFragment.sendLikeReaction"),
    ),
)

private object DmReactionFingerprint : Fingerprint(
    classFingerprint = DmReactionSendFingerprint,
    name = "A00",
    accessFlags = listOf(AccessFlags.PRIVATE, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf(MESSAGE_TYPE) + List(8) { STRING } + listOf("Z", "Z"),
)

@Suppress("unused")
val confirmDmReactionPatch =
    patch(
        name = "Confirm chat reactions",
        description = "Adds an option to ask before a reaction is sent to a message in a chat.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            val method = DmReactionFingerprint.method
            val owner = method.definingClass
            val handler = mutableClassDefBy(owner)
            if (handler.methods.any { it.name == BINDING }) throw PatchException("Chat reaction binding already defined")
            val binding = ImmutableMethod(
                owner, BINDING, listOf(ImmutableMethodParameter(STRING, emptySet(), null)), "[Ljava/lang/Object;",
                AccessFlags.PUBLIC.value or AccessFlags.FINAL.value, null, null, MutableMethodImplementation(7),
            ).toMutable()
            binding.addInstructions(
                0,
                """
                iget-object v3, p0, $owner->A01:LX/06y6;
                invoke-virtual {v3}, $FRAGMENT->isResumed()Z
                move-result v4
                if-eqz v4, :stale
                invoke-virtual {v3}, $FRAGMENT->isHidden()Z
                move-result v4
                if-nez v4, :stale
                invoke-virtual {v3}, $FRAGMENT->getView()$VIEW
                move-result-object v0
                if-eqz v0, :stale
                invoke-virtual {v0}, $VIEW->isAttachedToWindow()Z
                move-result v4
                if-eqz v4, :stale
                iget-object v1, p0, $owner->A02:$USER_SESSION_CLASS
                invoke-virtual {v3}, LX/06y6;->getSession()LX/01xj;
                move-result-object v3
                if-ne v1, v3, :stale
                invoke-virtual {v1}, $USER_SESSION_CLASS->hasEnded()Z
                move-result v4
                if-nez v4, :stale
                iget-object v4, p0, $owner->A07:LX/0Wkl;
                invoke-static {v4}, LX/0C3B;->A0V(LX/0Wkl;)LX/05Ew;
                move-result-object v3
                invoke-virtual {v3}, LX/05Ew;->Bbz()$THREAD_KEY
                move-result-object v2
                if-eqz v2, :stale
                invoke-static {p1, v4}, LX/0C3D;->A0P(${STRING}LX/0Wkl;)LX/05NJ;
                move-result-object v4
                if-eqz v4, :stale
                invoke-virtual {v2}, $THREAD_KEY->A00()$STRING
                move-result-object v2
                iget-object v3, p0, $owner->A01:LX/06y6;
                invoke-virtual {v3}, $FRAGMENT->getActivity()Landroidx/fragment/app/FragmentActivity;
                move-result-object v3
                if-eqz v3, :stale
                invoke-virtual {v3}, Landroid/app/Activity;->isFinishing()Z
                move-result v4
                if-nez v4, :stale
                filled-new-array {v0, v1, v2, v3}, [Ljava/lang/Object;
                move-result-object v0
                return-object v0
                :stale
                const/4 v0, 0x0
                return-object v0
                """.trimIndent(),
            )
            val added = method.addConfirmGate(
                5,
                """
                filled-new-array/range {p0 .. p9}, [Ljava/lang/Object;
                move-result-object v0
                move/from16 v1, p10
                move/from16 v2, p11
                const-class v3, $MESSAGE_TYPE
                const-string v4, "${method.name}"
                invoke-static {v0, v1, v2, v3, v4}, $ACTION_CONFIRM->allowDmReaction([Ljava/lang/Object;ZZLjava/lang/Class;$STRING)Z
                move-result v0
                """,
            )
            if (!added) throw PatchException("Chat reaction send has too few registers")
            handler.methods.add(binding)
            enableSettings("confirmDmReactions")
        }
    }
