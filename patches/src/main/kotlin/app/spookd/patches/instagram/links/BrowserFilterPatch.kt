package app.spookd.patches.instagram.links

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceFile
import app.morphe.util.inputStreamFromBundledResource
import app.morphe.patcher.string
import app.morphe.patcher.util.registersUsed
import app.morphe.patcher.util.smali.ExternalLabel
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import app.spookd.patches.instagram.utils.typeReference
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import java.util.zip.GZIPInputStream

private const val REQUEST = "Landroid/webkit/WebResourceRequest;"
private const val RESPONSE = "Landroid/webkit/WebResourceResponse;"
private const val INTERCEPT = "$PATCHES_DESCRIPTOR/BrowserFilter;->intercept($REQUEST)$RESPONSE"

private object BrowserLiteRequestFingerprint : Fingerprint(
    name = "shouldInterceptRequest",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    parameters = listOf("Landroid/webkit/WebView;", REQUEST),
    returnType = RESPONSE,
    filters = listOf(
        opcode(Opcode.INSTANCE_OF),
        opcode(Opcode.IF_EQZ, MatchAfterImmediately()),
        opcode(Opcode.CHECK_CAST, MatchAfterImmediately()),
        opcode(Opcode.CONST_4, MatchAfterImmediately()),
        string("IgPixelRequestBuffer"),
        methodCall(smali = "$REQUEST->getUrl()Landroid/net/Uri;"),
        methodCall(smali = "$REQUEST->getRequestHeaders()Ljava/util/Map;"),
    ),
    custom = { _, owner ->
        owner.superclass == "Landroid/webkit/WebViewClient;" &&
            "Lcom/meta/webview/chromium/membrane/AppHostedShareDelegate;" in owner.interfaces
    },
)

@Suppress("unused")
val browserFilterPatch = patch(
    name = "Block ads and trackers in the in-app browser",
    description = "Adds an option to block requests to known ad and tracking domains on pages opened in Instagram.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch)

    execute {
        for (file in listOf("light.txt.gz", "LICENSE", "NOTICE")) {
            val source = inputStreamFromBundledResource("instagram/browser", file)
                ?: throw PatchException("Missing browser filter resource: $file")
            val asset = resourceFile("assets/spookd/browser/${file.removeSuffix(".gz")}", copy = false)
            asset.parentFile.mkdirs()
            source.use {
                val data = if (file.endsWith(".gz")) GZIPInputStream(it) else it
                data.use { input -> asset.outputStream().use { output -> input.copyTo(output) } }
            }
        }

        val match = BrowserLiteRequestFingerprint.matchAll(1..1).single()
        val (test, branch, cast, resume) = match.instructionMatches
        val (flag, delegate) = test.instruction.registersUsed
        // The same client also serves autofill help, shop prefetch and browser teardown.
        if (branch.instruction.registersUsed.single() != flag || cast.instruction.registersUsed.single() != delegate ||
            test.typeReference != cast.typeReference || classDefBy(cast.typeReference).instanceFields.none {
                it.type == "Lcom/facebook/browser/lite/BrowserLiteFragment;"
            }
        ) throw PatchException("Expected the active BrowserLiteFragment request delegate")

        // The original const/4 overwrites this register on both paths back into BrowserLite.
        val scratch = resume.instruction.registersUsed.single()
        match.method.addInstructions(
            resume.index,
            """
            invoke-static/range { p2 .. p2 }, $INTERCEPT
            move-result-object v$scratch
            if-eqz v$scratch, :original
            return-object v$scratch
            """,
            ExternalLabel("original", match.method.getInstruction(resume.index)),
        )
        enableSettings("browserFilter")
    }
}
