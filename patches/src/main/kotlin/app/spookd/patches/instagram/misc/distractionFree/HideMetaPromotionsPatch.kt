/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.distractionFree

import app.spookd.patches.instagram.misc.hookFlags.hookFlagsPatch
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PREF_CALL_DESCRIPTOR
import app.spookd.patches.instagram.utils.addFlags
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.findFreeRegister
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags

// Whether Reels may offer recommending them on Facebook; the cross-posting holdout flag lets it pass.
private object RecommendOnFacebookUpsellFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    returnType = "Z",
    parameters = listOf("Lcom/instagram/common/session/UserSession;"),
    strings = listOf("PREFERENCE_REELS_RECOMMEND_ON_FACEBOOK_SHOULD_SHOW_CONSUMPTION_UPSELL"),
)

private fun MutableMethod.returnFalseWhileHidingMetaPromotions() {
    val free = findFreeRegister(0)
    addInstructionsWithLabels(
        0,
        """
        $PREF_CALL_DESCRIPTOR->hideMetaPromotions()Z
        move-result v$free
        if-eqz v$free, :spookd_meta_promotions
        const/4 v$free, 0x0
        return v$free
        """.trimIndent(),
        ExternalLabel("spookd_meta_promotions", getInstruction(0)),
    )
}

@Suppress("unused")
val hideMetaPromotionsPatch =
    patch(
        name = "Hide Meta promotions",
        description = "Adds an option to hide prompts to share to Facebook and the Meta Verified prompt on your profile.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch, hookFlagsPatch)

        execute {
            RecommendOnFacebookUpsellFingerprint.matchAll(1..1).single().method.returnFalseWhileHidingMetaPromotions()

            addFlags("hideMetaPromotionsFlags")
            enableSettings("hideMetaPromotions")
        }
    }
