package app.spookd.patches.instagram.misc.privacy

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import app.morphe.patcher.util.registersUsed
import app.morphe.patcher.util.smali.ExternalLabel
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private const val IMAGE_UPLOAD = "Lcom/instagram/pendingmedia/service/upload/ImageUploadUtil;"
private const val MEDIA_UPLOAD = "Lcom/instagram/mediapublisher/operations/upload/DefaultFbMediaUploader;"
private const val UPLOADER = "Lcom/instagram/pendingmedia/service/upload/FbUploaderUtil;"
private const val MEDIA_TYPE = "Lcom/instagram/model/mediatype/MediaType;"
private const val FILE_UPLOAD = "$UPLOADER->A03(LX/0dbC;LX/0de2;LX/0Ru5;LX/0Ru6;" +
    "Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;LX/0LhE;I)Ljava/lang/Object;"
private const val PREPARE = "$PATCHES_DESCRIPTOR/uploads/UploadMetadata;->prepare(Ljava/lang/String;)Ljava/lang/String;"

// Both callers map a null path to CreationFailure. Never substitute the source if preparation fails.
private fun uploadCaller(owner: String, parameters: List<String>, startRegister: Int): Pair<MutableMethod, Int> {
    val method = Fingerprint(
        definingClass = owner,
        name = "A00",
        parameters = parameters,
        returnType = "Ljava/lang/Object;",
        filters = listOf(
            methodCall(smali = FILE_UPLOAD, opcode = Opcode.INVOKE_VIRTUAL_RANGE),
            methodCall(smali = "$UPLOADER->A00(Lcom/instagram/pendingmedia/model/constants/ShareType;" +
                "Ljava/lang/String;Z)Lcom/instagram/pendingmedia/model/CreationFailure;"),
        ),
    ).match().method
    val code = method.instructions
    val call = code.indices.singleOrNull { code[it].getReference<MethodReference>()?.toString() == FILE_UPLOAD }
        ?: throw PatchException("Expected one whole-file upload in $owner")
    val range = code[call] as RegisterRangeInstruction
    if (range.startRegister != startRegister || range.registerCount != 10) {
        throw PatchException("Unexpected upload registers in $owner")
    }
    return method to call
}

private fun hookPendingPhotos() {
    val (method, call) = uploadCaller(
        IMAGE_UPLOAD, listOf("LX/0Rt9;", IMAGE_UPLOAD, "Ljava/lang/String;", "LX/0LhE;", "Z"), startRegister = 21,
    )
    val code = method.instructions
    if (call < 6 || call + 2 >= code.size ||
        code[call - 6].opcode != Opcode.MOVE_OBJECT_FROM16 || code[call - 6].registersUsed != listOf(24, 5) ||
        code[call - 4].opcode != Opcode.MOVE_OBJECT_FROM16 || code[call - 4].registersUsed != listOf(26, 6) ||
        code[call + 1].opcode != Opcode.MOVE_RESULT_OBJECT || code[call + 1].registersUsed != listOf(6) ||
        code[call + 2].opcode != Opcode.MOVE_OBJECT_FROM16 || code[call + 2].registersUsed != listOf(4, 20) ||
        (call - 6..call).any { code[it].location.labels.isNotEmpty() } ||
        (call - 5 until call).any { 5 in code[it].registersUsed || 24 in code[it].registersUsed } ||
        (call - 3 until call).any { 26 in code[it].registersUsed }
    ) throw PatchException("Unexpected pending photo upload arguments")

    // v6 and v4 are overwritten on return. The image helper also handles animated media.
    method.addInstructions(
        call,
        """
        if-eqz v26, :upload
        iget-object v6, v5, LX/0Ru5;->A01:$MEDIA_TYPE
        sget-object v4, $MEDIA_TYPE->A0P:$MEDIA_TYPE
        if-ne v6, v4, :upload
        invoke-static/range {v26 .. v26}, $PREPARE
        move-result-object v26
        """,
        ExternalLabel("upload", code[call]),
    )
}

private fun hookMediaPublisher() {
    val (method, call) = uploadCaller(
        MEDIA_UPLOAD, listOf("LX/0Vu5;", "LX/0LhE;", "Lkotlin/jvm/functions/Function1;"), startRegister = 2,
    )
    val code = method.instructions
    val path = call - 8
    if (path < 0 ||
        code[path].opcode != Opcode.IGET_OBJECT || code[path].registersUsed != listOf(7, 13) ||
        code[path].getReference<FieldReference>()?.toString() != "LX/0Vu5;->A04:Ljava/lang/String;" ||
        code[path + 1].opcode != Opcode.IGET_OBJECT || code[path + 1].registersUsed != listOf(8, 13) ||
        code[path + 2].opcode != Opcode.IGET || code[path + 2].registersUsed != listOf(11, 13) ||
        (path + 1..call).any { code[it].location.labels.isNotEmpty() } ||
        (path + 1 until call).any { 5 in code[it].registersUsed || 7 in code[it].registersUsed }
    ) throw PatchException("Unexpected MediaPublisher upload arguments")

    // Check PHOTO or VIDEO just before Instagram fills v8 and v11 with the upload ID and retry count.
    method.addInstructions(
        path + 1,
        """
        iget-object v8, v5, LX/0Ru5;->A01:$MEDIA_TYPE
        sget-object v11, $MEDIA_TYPE->A0P:$MEDIA_TYPE
        if-eq v8, v11, :prepare
        sget-object v11, $MEDIA_TYPE->A0X:$MEDIA_TYPE
        if-ne v8, v11, :continue_upload
        :prepare
        invoke-static {v7}, $PREPARE
        move-result-object v7
        """,
        ExternalLabel("continue_upload", code[path + 1]),
    )
}

@Suppress("unused")
val stripUploadMetadataPatch = patch(
    name = "Strip upload metadata",
    description = "Removes personal tags on supported whole-file uploads. Stops the upload if cleaning fails. " +
        "Does not cover segmented video or every uploader.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch)

    execute {
        hookPendingPhotos()
        hookMediaPublisher()
        enableSettings("stripUploadMetadata")
    }
}
