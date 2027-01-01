package app.spookd.patches.instagram.misc.profile

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.writeRegister
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import app.spookd.patches.instagram.utils.replaceBody
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction

private const val JUST_WATCHED = "$PATCHES_DESCRIPTOR/userprofile/ProfileJustWatched;"
private const val RECYCLER = "Landroidx/recyclerview/widget/RecyclerView;"

@Suppress("unused")
val profileJustWatchedPatch = patch(
    name = "Profile just watched reel",
    description = "Adds a button to jump to the reel a profile was opened from once its Reels tab has loaded it.",
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch)

    execute {
        val setup = Fingerprint(
            strings = listOf("ClipsProfileTabFragment.ensureViewSetup", "clipsGridAdapter"),
            isStatic = false,
            filters = listOf(
                fieldAccess(opcode = Opcode.IGET_OBJECT, type = "LX/02VL;"),
                methodCall(definingClass = RECYCLER, name = "setAdapter", location = MatchAfterImmediately()),
            ),
        ).matchAll(1..1).single()
        val source = Fingerprint(
            definingClass = setup.originalClassDef.type, name = "onCreate",
            filters = listOf(
                string("source_media_id"),
                methodCall(name = "getString", location = MatchAfterImmediately()),
                opcode(Opcode.MOVE_RESULT_OBJECT, location = MatchAfterImmediately()),
                fieldAccess(opcode = Opcode.IPUT_OBJECT, type = "Ljava/lang/String;", location = MatchAfterImmediately()),
            ),
        ).instructionMatches.last().fieldReference
        val setAdapter = setup.instructionMatches.last()
        val call = setAdapter.getInstruction<FiveRegisterInstruction>()
        val temp = call.registerD
        require(setup.method.getInstruction(setAdapter.index + 1).writeRegister == temp)
        setup.method.addInstructions(setAdapter.index + 1, """
            move-object/from16 v$temp, p0
            iget-object v$temp, v$temp, $source
            invoke-static {v${call.registerC}, v$temp}, $JUST_WATCHED->onGridReady(Landroid/view/View;Ljava/lang/String;)V
        """.trimIndent())

        // The clip row's getKey() returns the bare media ID. Adapter positions include headers and drafts.
        val adapter = classDefBy(RECYCLER).instanceFields.single { it.type == setAdapter.methodReference.parameterTypes.single().toString() }
        val position = Fingerprint(
            definingClass = setup.instructionMatches.first().fieldReference.type,
            parameters = listOf("Ljava/lang/Object;"), returnType = "I",
            filters = listOf(methodCall(name = "getKey")),
        ).originalMethod
        val scroll = Fingerprint(
            definingClass = RECYCLER, parameters = listOf("I"), returnType = "V",
            strings = listOf("Cannot scroll to position a LayoutManager set. Call setLayoutManager with a non-null argument."),
            filters = listOf(methodCall(name = "scrollToPosition")),
        ).originalMethod
        Fingerprint(definingClass = JUST_WATCHED, name = "position").method.replaceBody("""
            check-cast p0, $RECYCLER
            iget-object p0, p0, $adapter
            if-eqz p0, :missing
            check-cast p0, ${position.definingClass}
            invoke-virtual {p0, p1}, $position
            move-result p0
            return p0
            :missing
            const/4 p0, -0x1
            return p0
        """)
        Fingerprint(definingClass = JUST_WATCHED, name = "scroll").method.replaceBody("""
            check-cast p0, $RECYCLER
            invoke-virtual {p0, p1}, $scroll
            return-void
        """)
        enableSettings("profileJustWatched")
    }
}
