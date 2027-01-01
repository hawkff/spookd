package app.spookd.patches.instagram.misc.distractionFree

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.p0Register
import com.android.tools.smali.dexlib2.Opcode

// Both caption layouts use this component. The text factory also serves the end screen.
private object ReelsSocialContextFingerprint : Fingerprint(
    definingClass = "LX/0E85;",
    isStatic = false,
    parameters = listOf("LX/02l3;"),
    returnType = "LX/07x4;",
    strings = listOf("social_context"),
    filters = listOf(
        fieldAccess(definingClass = "this", type = "LX/0JmY;", opcode = Opcode.IGET_OBJECT),
        methodCall(definingClass = "LX/0ERH;", returnType = "LX/0EYB;"),
        fieldAccess(definingClass = "LX/0JmY;", type = "LX/04Dz;", opcode = Opcode.IGET_OBJECT),
    ),
)

@Suppress("unused")
val hideReelsSocialContextPatch =
    patch(
        name = "Hide Reels social context",
        description = "Adds an option to hide Liked by and Followed by under Reels captions.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            val row = ReelsSocialContextFingerprint.matchAll(1..1).single()
            val model = row.instructionMatches.first().fieldReference
            val type = row.instructionMatches.last().fieldReference
            Fingerprint(
                definingClass = type.type,
                superclass = "Ljava/lang/Enum;",
                name = "<clinit>",
                strings = listOf("FOLLOWED_BY", "LIKED_BY"),
            ).match()
            require(row.method.p0Register > 0)
            row.method.addInstructions(0, """
                move-object/from16 v0, p0
                iget-object v0, v0, $model
                if-eqz v0, :original
                iget-object v0, v0, $type
                invoke-static {v0}, $PATCHES_DESCRIPTOR/distractionFree/ReelsSocialContext;->hide(Ljava/lang/Enum;)Z
                move-result v0
                if-eqz v0, :original
                const/4 v0, 0x0
                return-object v0
                :original
                nop
            """.trimIndent())

            enableSettings("hideReelsSocialContext")
        }
    }
