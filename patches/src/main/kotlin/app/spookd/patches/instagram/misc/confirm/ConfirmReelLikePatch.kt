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
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodParameter

private const val STRING = "Ljava/lang/String;"
private const val CLIP = "LX/04Dh;"
private const val STILL_UNLIKED = "spookdReelLikeStillUnliked"

private object ReelLikeMountFingerprint : Fingerprint(
    definingClass = "LX/00YS;",
    name = "A05",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf("LX/00TX;", "LX/00YS;", "Ljava/lang/Object;"),
)

private object ReelLikeUnmountFingerprint : Fingerprint(
    definingClass = "LX/00YS;",
    name = "A02",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf("Landroid/view/View;"),
)

private object ReelLikeDelegateEffectFingerprint : Fingerprint(
    definingClass = "LX/07kC;",
    name = "invoke",
    returnType = "Ljava/lang/Object;",
    parameters = emptyList(),
)

// The button's handler, not the gesture handler or the analytics method sharing these markers.
private object ReelLikeTapFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    definingClass = "LX/0Biw;",
    name = "ELF",
    returnType = "V",
    parameters = listOf(
        "Landroid/view/View;", CLIP, "LX/09YX;", "LX/0XyU;", STRING, STRING, STRING, STRING,
        "Lkotlin/jvm/functions/Function1;", "Z", "Z",
    ),
    filters = listOf(string("button_disabled"), string("clips_like"), string("clips_unlike")),
)

@Suppress("unused")
val confirmReelLikePatch =
    patch(
        name = "Confirm Reels likes",
        description = "Adds an option to ask before liking a Reel.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            val method = ReelLikeTapFingerprint.matchAll(1..1).single().method
            val owner = method.definingClass
            if (AccessFlags.STATIC.isSet(method.accessFlags)) throw PatchException("Expected an instance Reel like tap")
            val handler = mutableClassDefBy(owner)
            if (handler.methods.any { it.name == STILL_UNLIKED }) throw PatchException("Duplicate Reel like state accessor")
            val mount = ReelLikeMountFingerprint.matchAll(1..1).single().method
            val unmount = ReelLikeUnmountFingerprint.matchAll(1..1).single().method
            val effect = ReelLikeDelegateEffectFingerprint.matchAll(1..1).single().method
            val code = effect.implementation!!.instructions
            // useCallback1 replaces its delegate even when the mounted event handler is unchanged.
            val store = code.indices.singleOrNull { index ->
                index >= 3 && code[index].opcode == Opcode.IPUT_OBJECT &&
                    (code[index] as ReferenceInstruction).reference.toString() == "LX/01Pk;->A00:LX/1Egl;" &&
                    code[index - 3].opcode == Opcode.IGET_OBJECT &&
                    (code[index - 3] as ReferenceInstruction).reference.toString() == "LX/01Pl;->A00:LX/01Pk;" &&
                    (code[index - 3] as TwoRegisterInstruction).registerA == (code[index] as TwoRegisterInstruction).registerB
            } ?: throw PatchException("Expected one Reel heart delegate replacement")
            val delegate = code[store] as TwoRegisterInstruction
            // Read the same current repository state that ClipsLikeButtonUseCase uses when it binds.
            val stillUnliked = ImmutableMethod(
                owner, STILL_UNLIKED, listOf(ImmutableMethodParameter(CLIP, emptySet(), null)), "Z",
                AccessFlags.PUBLIC.value, null, null, MutableMethodImplementation(5),
            ).toMutable().apply {
                addInstructions(0, """
                    invoke-static {p1}, LX/0Aac;->A00($CLIP)LX/0Aaw;
                    move-result-object v0
                    if-eqz v0, :stale
                    invoke-virtual {v0}, LX/0Aaw;->A09()LX/0BLn;
                    move-result-object v0
                    iget-object v0, v0, LX/06Qj;->A01:LX/0BVH;
                    const v1, -0x4fb6da52
                    invoke-static {v0, v1}, LX/0020;->A08(LX/0BVH;I)LX/0BVH;
                    move-result-object v0
                    const v1, -0x7c8b0eb0
                    invoke-interface {v0, v1}, LX/0BVH;->H4L(I)LX/0BVH;
                    move-result-object v0
                    new-instance v2, LX/00k9;
                    invoke-direct {v2, v0}, LX/00k9;-><init>(LX/0BVH;)V
                    iget-object v0, p0, $owner->A0A:LX/07TT;
                    iget-object v0, v0, LX/07TT;->A03:LX/02pi;
                    invoke-virtual {v0, v2}, LX/02pi;->A0T(LX/00k9;)Z
                    move-result v0
                    xor-int/lit8 v0, v0, 0x1
                    return v0
                    :stale
                    const/4 v0, 0x0
                    return v0
                """.trimIndent())
            }
            val added = method.addConfirmGate(
                5,
                """
                filled-new-array/range {p0 .. p9}, [Ljava/lang/Object;
                move-result-object v0
                move/from16 v1, p10
                move/from16 v2, p11
                const-class v3, ${method.definingClass}
                const-string v4, "${method.name}"
                invoke-static {v0, v1, v2, v3, v4}, $ACTION_CONFIRM->allowReelLike([Ljava/lang/Object;ZZLjava/lang/Class;$STRING)Z
                move-result v0
                """,
            )
            if (!added) throw PatchException("Reel like tap has too few registers")
            handler.methods.add(stillUnliked)
            mount.addInstructions(0, "invoke-static/range {p2 .. p2}, $ACTION_CONFIRM->onReelLikeBindingChanged(Ljava/lang/Object;)V")
            unmount.addInstructions(0, "invoke-static/range {p0 .. p0}, $ACTION_CONFIRM->onReelLikeBindingChanged(Ljava/lang/Object;)V")
            effect.addInstructions(store, "invoke-static {v${delegate.registerB}, v${delegate.registerA}}, " +
                "$ACTION_CONFIRM->onReelLikeDelegateChanged(Ljava/lang/Object;Ljava/lang/Object;)V")
            enableSettings("confirmReelLike")
        }
    }
