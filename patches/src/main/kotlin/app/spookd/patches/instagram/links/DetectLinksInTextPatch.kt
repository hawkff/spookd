/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.links

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.spookd.patches.instagram.entity.decoder.MEDIA_CLASS_NAME
import app.spookd.patches.instagram.misc.extension.sharedExtensionPatch
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import com.android.tools.smali.dexlib2.immutable.ImmutableMethodImplementation

private const val TEXT_LINKS_CLASS = "$PATCHES_DESCRIPTOR/TextLinks;"

private object FeedCaptionLayoutBindFingerprint : Fingerprint(
    filters = listOf(
        string("row_feed_comment_textview_layout"),
        methodCall(
            definingClass = "LX/04Kc;",
            name = "<init>",
            parameters = listOf("Landroid/text/Layout;", "LX/06hK;", "Ljava/lang/Integer;"),
            opcode = Opcode.INVOKE_DIRECT,
        ),
    ),
)

internal fun hookFeedCaptionLayouts(hook: String) {
    val binders = FeedCaptionLayoutBindFingerprint.matchAll()
    if (binders.size != 2) throw PatchException("Expected both feed caption layout binders")
    binders.forEach { binder ->
        val constructor = binder.instructionMatches.last().index
        val method = binder.method
        val layout = method.getInstruction<FiveRegisterInstruction>(constructor).registerD
        method.addInstruction(constructor + 1, "invoke-static { v$layout }, $hook(Landroid/text/Layout;)V")
    }
}

private object CaptionMediaExtensionFingerprint : Fingerprint(
    definingClass = TEXT_LINKS_CLASS,
    name = "captionMedia",
    parameters = listOf("Landroid/text/style/ClickableSpan;"),
    returnType = "Ljava/lang/Object;",
)

internal val feedCaptionTapSpansPatch = patch {
    dependsOn(sharedExtensionPatch)

    execute {
        val stub = CaptionMediaExtensionFingerprint.method
        // The compiled null stub may have no locals; keep the span in p0 and the tests in a separate v0.
        val captionMedia = MutableMethod(ImmutableMethod(
            stub.definingClass, stub.name, stub.parameters, stub.returnType,
            stub.accessFlags, stub.annotations, stub.hiddenApiRestrictions,
            ImmutableMethodImplementation(2, emptyList(), emptyList(), emptyList()),
        ))
        // Only tag 2 carries the caption. Tag 3 is the More/translation suffix.
        captionMedia.addInstructions(
            0,
            """
            instance-of v0, p0, LX/06x3;
            if-eqz v0, :full_caption
            check-cast p0, LX/06x3;
            iget-object p0, p0, LX/06x3;->A00:LX/02h2;
            goto :media
            :full_caption
            instance-of v0, p0, LX/08O6;
            if-eqz v0, :alternate_full_caption
            check-cast p0, LX/08O6;
            iget-object p0, p0, LX/08O6;->A00:$MEDIA_CLASS_NAME
            return-object p0
            :alternate_full_caption
            instance-of v0, p0, LX/07h0;
            if-eqz v0, :tagged_span
            check-cast p0, LX/07h0;
            iget-object p0, p0, LX/07h0;->A00:$MEDIA_CLASS_NAME
            return-object p0
            :tagged_span
            instance-of v0, p0, LX/0Jhv;
            if-eqz v0, :not_caption
            check-cast p0, LX/0Jhv;
            iget v0, p0, LX/0Jhv;->${'$'}t:I
            add-int/lit8 v0, v0, -0x2
            if-nez v0, :not_caption
            iget-object p0, p0, LX/0Jhv;->A00:Ljava/lang/Object;
            check-cast p0, LX/02h2;
            :media
            iget-object p0, p0, LX/02h2;->A02:$MEDIA_CLASS_NAME
            return-object p0
            :not_caption
            const/4 v0, 0x0
            return-object v0
            """.trimIndent(),
        )
        val implementation = captionMedia.implementation
        if (implementation == null || implementation.registerCount != 2 || implementation.instructions.any {
                (it.opcode == Opcode.INSTANCE_OF || it.opcode == Opcode.IGET) &&
                    (it as TwoRegisterInstruction).let { read -> read.registerA != 0 || read.registerB != 1 }
            }) {
            throw PatchException("captionMedia must keep p0 separate from the v0 scratch register")
        }
        mutableClassDefBy(stub.definingClass).methods.apply {
            remove(stub)
            add(captionMedia)
        }
    }
}

@Suppress("unused")
val detectLinksInTextPatch =
    patch(
        name = "Detect links in captions",
        description = "Adds an option to make plain web addresses in feed captions tappable.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch, feedCaptionTapSpansPatch)

        execute {
            hookFeedCaptionLayouts("$TEXT_LINKS_CLASS->onCaptionLayout")
            enableSettings("detectLinksInText")
        }
    }
