/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.instants

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.INSTANTS_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.mutableClassDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod.Companion.toMutable
import app.morphe.patcher.util.registersUsed
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.builder.MutableMethodImplementation
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference
import com.android.tools.smali.dexlib2.immutable.ImmutableMethod

private const val INSTANTS_UPLOAD_DESCRIPTOR = "$INSTANTS_DESCRIPTOR/upload/InstantsUpload;"
private const val CAPTURED_FRAME_CLASS =
    "Lcom/instagram/quicksnap/camera/ui/QuickSnapCameraShutterButtonComponent\$processCapturedFrame\$1\$job\$1\$1;"
private const val FUNCTION1 = "Lkotlin/jvm/functions/Function1;"
private const val FILE_HANDLER = "LX/0rzp;"
private const val COVER = "Lcom/instagram/quicksnap/camera/ui/QuickSnapCoverFrameLayout;"

/** The Instants camera's setup once its camera is ready: it builds the shutter, then tags the preview view. */
internal object InstantsCameraReadyFingerprint : Fingerprint(
    name = "onInitialized",
    returnType = "V",
    parameters = emptyList(),
    strings = listOf("camera_kit_init_callback"),
)

/** Hands a taken, cropped camera frame to the shutter's photo handler, an 8-argument function. */
internal object InstantsCapturedFrameFingerprint : Fingerprint(
    definingClass = CAPTURED_FRAME_CLASS,
    name = "invokeSuspend",
    returnType = "Ljava/lang/Object;",
    parameters = listOf("Ljava/lang/Object;"),
)

/** The shutter's recording listener: failures go to one handler, a good recording's file to the video handler. */
internal object InstantsVideoRecordedFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("Video capture failed, file path is null", "Empty (0-byte) video capture rejected: "),
)

private fun uploadStub(name: String) = Fingerprint(definingClass = INSTANTS_UPLOAD_DESCRIPTOR, name = name)

private fun replaceUploadStub(name: String, registers: Int, body: String) {
    val original = uploadStub(name).method
    val replacement = ImmutableMethod(
        original.definingClass, original.name, original.parameters, original.returnType,
        original.accessFlags, original.annotations, original.hiddenApiRestrictions,
        MutableMethodImplementation(registers),
    ).toMutable().apply { addInstructions(0, body.trimIndent()) }
    mutableClassDefBy(INSTANTS_UPLOAD_DESCRIPTOR).methods.apply {
        remove(original)
        add(replacement)
    }
}

@Suppress("unused")
val sendMediaAsInstantsPatch =
    patch(
        name = "Send media as Instants",
        description = "Adds an option for a button in the Instants camera that sends a photo or video from the phone or the private gallery as an Instant.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            val frame = InstantsCapturedFrameFingerprint.originalMethod.implementation!!.instructions
            val photoCall = frame.singleOrNull { instruction ->
                instruction.opcode == Opcode.INVOKE_INTERFACE_RANGE &&
                    instruction.getReference<MethodReference>()?.parameterTypes?.size == 8
            } ?: throw PatchException("Instants photo handler call not unique")
            val photoHandler = photoCall.getReference<MethodReference>()!!
            if (photoHandler.returnType != "Ljava/lang/Object;" ||
                photoHandler.parameterTypes.any { it.toString() != "Ljava/lang/Object;" }
            ) {
                throw PatchException("Instants photo handler is not a plain function")
            }
            val photoField = frame.mapNotNull { instruction ->
                if (instruction.opcode != Opcode.IGET_OBJECT ||
                    instruction.registersUsed.first() != photoCall.registersUsed.first()
                ) return@mapNotNull null
                instruction.getReference<FieldReference>()?.takeIf { it.type == photoHandler.definingClass }
            }.singleOrNull() ?: throw PatchException("Instants photo handler field not unique")
            val shutterType = photoField.definingClass

            val videoFields = InstantsVideoRecordedFingerprint.originalMethod.implementation!!.instructions.mapNotNull { instruction ->
                if (instruction.opcode != Opcode.IGET_OBJECT) return@mapNotNull null
                instruction.getReference<FieldReference>()?.takeIf { it.definingClass == shutterType && it.type == FUNCTION1 }
            }
            // The failure handler is read first; the good recording's handler is read last.
            val videoField = videoFields.lastOrNull()?.takeIf {
                videoFields.distinct().size == 2 && it != videoFields.first()
            } ?: throw PatchException("Instants video handler field not found")

            // The shutter's photo entry first checks, under its lock, whether the camera released it.
            val releasedField = classDefBy(shutterType).methods.singleOrNull {
                AccessFlags.STATIC.isSet(it.accessFlags) &&
                    it.parameterTypes.take(2).map(CharSequence::toString) == listOf("Landroid/graphics/Bitmap;", shutterType)
            }?.implementation?.instructions?.mapNotNull { instruction ->
                if (instruction.opcode != Opcode.IGET_BOOLEAN) return@mapNotNull null
                instruction.getReference<FieldReference>()?.takeIf { it.definingClass == shutterType }
            }?.singleOrNull() ?: throw PatchException("Instants shutter release flag not unique")

            val ready = InstantsCameraReadyFingerprint.method
            val code = ready.instructions.toList()
            // The recorder reads this millisecond limit from the shutter once during setup.
            val maxVideoField = code.mapNotNull { instruction ->
                if (instruction.opcode != Opcode.IGET_WIDE) return@mapNotNull null
                instruction.getReference<FieldReference>()?.takeIf { it.definingClass == shutterType && it.type == "J" }
            }.singleOrNull() ?: throw PatchException("Instants video time limit not found")
            val created = code.indices.singleOrNull { index ->
                code[index].opcode == Opcode.NEW_INSTANCE && code[index].getReference<TypeReference>()?.type == shutterType
            } ?: throw PatchException("Instants shutter allocation not unique")
            val tagged = code.indices.singleOrNull { index ->
                val instruction = code[index]
                instruction.opcode == Opcode.INVOKE_VIRTUAL && instruction.getReference<MethodReference>()?.let {
                    it.definingClass == "Landroid/view/View;" && it.name == "setTag" &&
                        it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/Object;") && it.returnType == "V"
                } == true
            } ?: throw PatchException("Instants preview tag not unique")
            if (tagged < created || code.getOrNull(tagged + 1)?.opcode != Opcode.RETURN_VOID) {
                throw PatchException("Instants preview tag is not at the successful setup exit")
            }
            val fileHandler = code.mapNotNull { instruction ->
                if (instruction.opcode != Opcode.INVOKE_DIRECT_RANGE) return@mapNotNull null
                instruction.getReference<MethodReference>()?.takeIf { it.definingClass == FILE_HANDLER && it.name == "<init>" }
            }.singleOrNull() ?: throw PatchException("Instants video crop callback not unique")
            if (fileHandler.parameterTypes.map(CharSequence::toString) != listOf("I") + List(5) { "Ljava/lang/Object;" } ||
                videoField.toString() != "$shutterType->A0X:$FUNCTION1"
            ) throw PatchException("Instants video crop callback changed")
            val shutterRegister = code[created].registersUsed.first()
            val (previewRegister, tagRegister) = code[tagged].registersUsed.take(2)
            val overwritten = (created + 1 until tagged).any { index ->
                val instruction = code[index]
                val written = instruction.registersUsed.firstOrNull()
                instruction.opcode.setsRegister() && written != null &&
                    (written == shutterRegister || instruction.opcode.setsWideRegister() && written + 1 == shutterRegister)
            }
            if (overwritten || shutterRegister > 15) throw PatchException("Instants shutter register is not kept")

            uploadStub("capturePhotoNative").method.addInstructions(
                0,
                """
                check-cast p0, $shutterType
                iget-object p0, p0, $photoField
                invoke-interface/range { p0 .. p8 }, $photoHandler
                return-void
                """.trimIndent(),
            )
            uploadStub("captureVideoNative").method.addInstructions(
                0,
                """
                check-cast p0, $shutterType
                iget-object p0, p0, $videoField
                invoke-interface { p0, p1 }, $FUNCTION1->invoke(Ljava/lang/Object;)Ljava/lang/Object;
                return-void
                """.trimIndent(),
            )
            uploadStub("maxVideoMillisNative").method.addInstructions(
                0,
                """
                check-cast p0, $shutterType
                iget-wide v0, p0, $maxVideoField
                return-wide v0
                """.trimIndent(),
            )
            uploadStub("releasedNative").method.addInstructions(
                0,
                """
                check-cast p0, $shutterType
                iget-boolean p0, p0, $releasedField
                return p0
                """.trimIndent(),
            )
            replaceUploadStub("readDisplayCropNative", 6, """
                instance-of v0, p0, $COVER
                if-eqz v0, :done
                check-cast p0, $COVER
                invoke-virtual { p0 }, $COVER->getHorizontalMarginPx()F
                move-result v0
                invoke-virtual { p0 }, $COVER->getVerticalCropOffsetPx()F
                move-result v1
                invoke-virtual { p0 }, $COVER->getPreviewSizePx()I
                move-result v2
                int-to-float v2, v2
                add-float v3, v1, v2
                add-float/2addr v2, v0
                invoke-virtual { p1, v0, v1, v2, v3 }, Landroid/graphics/RectF;->set(FFFF)V
                const/4 v0, 0x1
                :done
                return v0
            """)

            // Read the same current state as the File callback, including its nullable width fallback.
            replaceUploadStub("readVideoCropNative", 5, """
                check-cast p0, $shutterType
                iget-object p0, p0, $videoField
                check-cast p0, $FILE_HANDLER
                iget-object v0, p0, $FILE_HANDLER->A03:Ljava/lang/Object;
                invoke-static { v0 }, LX/0633;->A01(Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object v0
                check-cast v0, Ljava/lang/Number;
                if-eqz v0, :display_width
                invoke-virtual { v0 }, Ljava/lang/Number;->intValue()I
                move-result v0
                goto :margin
                :display_width
                iget-object v0, p0, $FILE_HANDLER->A01:Ljava/lang/Object;
                check-cast v0, Landroid/content/Context;
                invoke-static { v0 }, LX/0C2a;->A06(Landroid/content/Context;)I
                move-result v0
                :margin
                iget-object v1, p0, $FILE_HANDLER->A02:Ljava/lang/Object;
                check-cast v1, LX/0633;
                invoke-static { v1 }, LX/0BE8;->A0l(LX/0633;)I
                move-result v1
                iget-object v2, p0, $FILE_HANDLER->A04:Ljava/lang/Object;
                check-cast v2, LX/0633;
                invoke-static { v2 }, LX/0BE8;->A00(LX/0633;)F
                move-result v2
                int-to-float v0, v0
                int-to-float v1, v1
                const/4 v3, 0x3
                new-array p0, v3, [F
                const/4 v3, 0x0
                aput v0, p0, v3
                const/4 v3, 0x1
                aput v1, p0, v3
                const/4 v3, 0x2
                aput v2, p0, v3
                return-object p0
            """)

            ready.addInstruction(
                tagged + 1,
                "invoke-static { v$previewRegister, v$shutterRegister, v$tagRegister }, $INSTANTS_UPLOAD_DESCRIPTOR->" +
                    "onCameraReady(Landroid/view/View;Ljava/lang/Object;Ljava/lang/Object;)V",
            )

            enableSettings("instantsUpload")
        }
    }
