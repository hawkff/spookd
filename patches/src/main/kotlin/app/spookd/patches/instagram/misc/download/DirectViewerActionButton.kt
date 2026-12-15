/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.download

import app.spookd.patches.instagram.entity.decoder.MEDIA_CLASS_NAME as MEDIA
import app.spookd.patches.instagram.utils.Constants.DOWNLOAD_DESCRIPTOR
import app.crimera.utils.changeString
import app.crimera.utils.classNameToExtension
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod
import java.util.logging.Logger

private const val ACTION_BUTTON_DESCRIPTOR = "$DOWNLOAD_DESCRIPTOR/ActionButton;"
private const val CONTROLLER = "Linstagram/features/direct/visual/internal/DirectVisualMessageViewerController;"
private const val REMIX_MEDIA =
    "Lcom/instagram/direct/visual/model/DirectVisualMessageItemModel\$MediaFields\$RemixMedia;"
private const val HEADER_FIELD = "viewerInfoContainer"

/** The DM photo and video viewer: the fragment that owns the visual message viewer controller. */
private object DirectViewerResumeFingerprint : Fingerprint(
    name = "onResume",
    returnType = "V",
    parameters = emptyList(),
    custom = { _, classDef -> classDef.instanceFields.any { it.type == CONTROLLER } },
)

/**
 * Adds the action button to the DM viewer's header when it resumes. Optional: when the viewer has changed,
 * the button is left out and Instagram's own Save still opens the menu.
 */
internal fun hookDirectViewerActionButton() {
    Fingerprint(definingClass = ACTION_BUTTON_DESCRIPTOR, name = "showDirect")
        .changeString("mediaClass", classNameToExtension(MEDIA))

    val resume = DirectViewerResumeFingerprint.matchOrNull()
    val controller = classDefByOrNull(CONTROLLER)
    val controllerField = resume?.classDef?.instanceFields?.singleOrNull { it.type == CONTROLLER }
    val header = controller?.instanceFields?.singleOrNull { it.name == HEADER_FIELD && it.type == "Landroid/view/View;" }
    // The current item model is the one class that carries both the Media and its remix fields.
    val itemGetter = controller?.methods?.singleOrNull { method ->
        AccessFlags.STATIC.isSet(method.accessFlags) && method.parameterTypes.map { it.toString() } == listOf(CONTROLLER) &&
            classDefByOrNull(method.returnType)?.instanceFields?.let { fields ->
                fields.count { it.type == MEDIA } == 1 && fields.any { it.type == REMIX_MEDIA }
            } == true
    }
    if (resume == null || controllerField == null || header == null || itemGetter == null) {
        Logger.getLogger("DirectViewerActionButton").warning(
            "DM viewer action button skipped: resume=${resume != null} controller=${controllerField != null} " +
                "header=${header != null} item=${itemGetter != null}",
        )
        return
    }
    val mediaField = classDefByOrNull(itemGetter.returnType)!!.instanceFields.single { it.type == MEDIA }
    val fragment = resume.classDef.type

    replaceActionButtonBody("directViewerHeader", """
        check-cast p0, $fragment
        iget-object v0, p0, $controllerField
        if-eqz v0, :none
        iget-object v0, v0, $header
        return-object v0
        :none
        const/4 v0, 0x0
        return-object v0
    """)
    replaceActionButtonBody("directViewerMedia", """
        check-cast p0, $fragment
        iget-object v0, p0, $controllerField
        if-eqz v0, :none
        invoke-static {v0}, $itemGetter
        move-result-object v0
        if-eqz v0, :none
        iget-object v0, v0, $mediaField
        return-object v0
        :none
        const/4 v0, 0x0
        return-object v0
    """)
    resume.method.addInstructions(
        0,
        "invoke-static/range {p0 .. p0}, $ACTION_BUTTON_DESCRIPTOR->onDirectViewerResumed(Ljava/lang/Object;)V",
    )
}

// Each path returns its own register so the verifier never merges unrelated types at a return.
private fun replaceActionButtonBody(name: String, body: String) {
    val original = Fingerprint(definingClass = ACTION_BUTTON_DESCRIPTOR, name = name).method
    val replacement = ImmutableMethod(
        original.definingClass, original.name, original.parameters, original.returnType,
        original.accessFlags, original.annotations, original.hiddenApiRestrictions,
        MutableMethodImplementation(2),
    ).toMutable().apply { addInstructions(0, body.trimIndent()) }
    mutableClassDefBy(original.definingClass).methods.apply {
        remove(original)
        add(replacement)
    }
}
