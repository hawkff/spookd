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
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.InstructionLocation.MatchFirst
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.findFreeRegister
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode

// Whether Reels may offer recommending them on Facebook; the cross-posting holdout flag lets it pass.
private object RecommendOnFacebookUpsellFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    returnType = "Z",
    parameters = listOf("Lcom/instagram/common/session/UserSession;"),
    strings = listOf("PREFERENCE_REELS_RECOMMEND_ON_FACEBOOK_SHOULD_SHOW_CONSUMPTION_UPSELL"),
)

// Accounts Center prompts (logout, story viewers, after sharing, profile photo): content per entry point.
private object AccountsCenterUpsellContentFingerprint : Fingerprint(
    returnType = "L",
    parameters = listOf("Ljava/lang/String;"),
    strings = listOf("Unknown entry point '", "IG_LOGOUT_UPSELL", "IG_FB_REEL_STORY_VIEWERS_DASHBOARD_BOTTOM"),
)

// Whether an entry point's Accounts Center prompt may show, read from its prefetched eligibility.
private fun accountsCenterUpsellEligibleFingerprint(store: String) = Fingerprint(
    definingClass = store,
    returnType = "Z",
    parameters = listOf("Ljava/lang/String;"),
    filters = listOf(
        opcode(Opcode.CONST_4, location = MatchFirst()),
        fieldAccess(opcode = Opcode.IGET_OBJECT, type = "Ljava/util/Map;", location = MatchAfterImmediately()),
        methodCall(smali = "Ljava/util/Map;->get(Ljava/lang/Object;)Ljava/lang/Object;", location = MatchAfterImmediately()),
    ),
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
        description = "Adds an option to hide prompts to share to Facebook, Accounts Center prompts and Meta Verified prompts on your profile.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch, hookFlagsPatch)

        execute {
            RecommendOnFacebookUpsellFingerprint.matchAll(1..1).single().method.returnFalseWhileHidingMetaPromotions()

            val store = AccountsCenterUpsellContentFingerprint.matchAll(1..1).single().method.definingClass
            // Two identical getters read the same eligibility map.
            accountsCenterUpsellEligibleFingerprint(store).matchAll(2..2).forEach {
                it.method.returnFalseWhileHidingMetaPromotions()
            }

            addFlags("hideMetaPromotionsFlags")
            enableSettings("hideMetaPromotions")
        }
    }
