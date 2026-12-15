package app.spookd.patches.instagram.misc.profile

import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.checkCast
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.registersUsed
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

// The profile Reels tab provider passes the selected sort to the tab fragment.
internal object ClipsProfileTabFragmentArgsFingerprint : Fingerprint(
    returnType = "L",
    parameters = listOf("Ljava/lang/Integer;", "Z", "Z"),
    strings = listOf("sort_by_views", "is_watch_and_browse"),
)

@Suppress("unused")
val profileReelsSortPatch =
    patch(
        name = "Profile Reels sort",
        description = "Adds an option to keep or remove the Most viewed sort on the Reels tab of profiles.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch)

        execute {
            // 458 inlines the getter. Its lazy initializer shares a return with an unrelated switch case.
            val provider = ClipsProfileTabFragmentArgsFingerprint.matchAll(1..1).single().originalClassDef
            val mostViewed = provider.fields.single { it.type == "LX/0TXX;" }
            for ((event, reads) in listOf(
                "tap_reels_sort_dropdown" to 4,
                "impression_reels_sort_dropdown" to 2,
                "tap_reels_sort_latest" to 1,
            )) {
                val match = Fingerprint(
                    returnType = "V",
                    strings = listOf(event),
                    filters = listOf(fieldAccess(reference = mostViewed, opcode = Opcode.IGET_OBJECT)) + List(reads) {
                        listOf(
                            methodCall(smali = "${mostViewed.type}->getValue()Ljava/lang/Object;", opcode = Opcode.INVOKE_INTERFACE),
                            opcode(Opcode.MOVE_RESULT_OBJECT, location = MatchAfterImmediately()),
                            checkCast("Ljava/lang/Boolean;", location = MatchAfterImmediately()),
                            methodCall(smali = "Ljava/lang/Boolean;->booleanValue()Z", location = MatchAfterImmediately()),
                            opcode(Opcode.MOVE_RESULT, location = MatchAfterImmediately()),
                        )
                    }.flatten(),
                ).matchAll(1..1).single()
                val getter = match.instructionMatches[1].methodReference
                require(match.method.instructions.count { it.getReference<MethodReference>() == getter } == reads)
                val receiver = match.instructionMatches.first().instruction.registersUsed.first()
                for (read in match.instructionMatches.drop(1).chunked(5).asReversed()) {
                    require(read.first().instruction.registersUsed.single() == receiver)
                    val register = read.last().instruction.registersUsed.single()
                    match.method.addInstructions(
                        read.last().index + 1,
                        """
                        invoke-static/range {v$register .. v$register}, $PROFILE_EXTRAS->profileReelsMostViewed(Z)Z
                        move-result v$register
                        """.trimIndent(),
                    )
                }
            }

            enableSettings("profileReelsSort")
        }
    }
