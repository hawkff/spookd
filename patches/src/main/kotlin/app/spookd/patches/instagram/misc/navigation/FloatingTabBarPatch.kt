/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.navigation

import app.spookd.patches.instagram.misc.extension.hooks.instagramInitHook
import app.spookd.patches.instagram.misc.hookFlags.hookFlagsPatch
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.addFlags
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.literal
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.util.indexOfFirstInstructionOrThrow
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction

private const val EXTENSION_CLASS = "$PATCHES_DESCRIPTOR/navigation/FloatingTabBar;"

// android.R.attr.state_selected
private const val STATE_SELECTED = 0x010100a1

// A tab button's selected-state highlight: a rounded pill centered in a layer, shown for state_selected.
private object ActiveTabPillFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    returnType = "V",
    parameters = listOf("L"),
    filters = listOf(
        methodCall(smali = "Landroid/graphics/drawable/GradientDrawable;->setColor(I)V"),
        methodCall(smali = "Landroid/graphics/drawable/LayerDrawable;->setLayerSize(III)V"),
        methodCall(smali = "Landroid/graphics/drawable/LayerDrawable;->setLayerGravity(II)V"),
        literal(STATE_SELECTED),
        methodCall(smali = "Landroid/graphics/drawable/StateListDrawable;->addState([ILandroid/graphics/drawable/Drawable;)V"),
    ),
)

@Suppress("unused")
val floatingTabBarPatch =
    patch(
        name = "Floating tab bar",
        description = "Turns on Instagram's floating tab bar over the feed and slides it away while you scroll the feed down.",
        default = true,
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch, hookFlagsPatch)

        execute {
            addFlags("floatingTabBarFlags")

            instagramInitHook.fingerprint.method.apply {
                val superIndex = indexOfFirstInstructionOrThrow(Opcode.INVOKE_SUPER)
                addInstruction(superIndex + 1, "invoke-static {}, $EXTENSION_CLASS->init()V")
            }

            ActiveTabPillFingerprint.let {
                val setColor = it.instructionMatches[0].index
                val color = it.method.getInstruction<FiveRegisterInstruction>(setColor).registerD
                if (color > 15) throw PatchException("Active tab pill color uses a high register")
                it.method.addInstructions(
                    setColor,
                    """
                    invoke-static {v$color}, $EXTENSION_CLASS->activeTabPillColor(I)I
                    move-result v$color
                    """.trimIndent(),
                )
            }

            enableSettings("floatingTabBar")
        }
    }
