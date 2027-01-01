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
import app.spookd.patches.instagram.misc.confirm.CAPTURED_ACCOUNT_ACTION
import app.spookd.patches.instagram.misc.confirm.installCapturedAccountActionHooks
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.Constants.USER_SESSION_CLASS
import app.spookd.patches.instagram.utils.enableSettings
import app.spookd.patches.instagram.utils.replaceBody
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction

private const val JUST_WATCHED = "$PATCHES_DESCRIPTOR/userprofile/ProfileJustWatched;"
private const val PAGE = "$PATCHES_DESCRIPTOR/userprofile/ProfileJustWatched\$Page;"
private const val RECYCLER = "Landroidx/recyclerview/widget/RecyclerView;"

@Suppress("unused")
val profileJustWatchedPatch = patch(
    name = "Profile just watched reel",
    description = "Finds the Reel that led you to a profile by loading up to five more pages when you tap Find Reel.",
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
                fieldAccess(opcode = Opcode.IGET_OBJECT, type = RECYCLER, location = MatchAfterImmediately()),
            ),
        ).matchAll(1..1).single()
        val tab = setup.originalClassDef.type
        require(tab == "LX/09U6;")
        val source = Fingerprint(
            definingClass = tab, name = "onCreate",
            filters = listOf(
                string("source_media_id"),
                methodCall(name = "getString", location = MatchAfterImmediately()),
                opcode(Opcode.MOVE_RESULT_OBJECT, location = MatchAfterImmediately()),
                fieldAccess(opcode = Opcode.IPUT_OBJECT, type = "Ljava/lang/String;", location = MatchAfterImmediately()),
            ),
        ).instructionMatches.last().fieldReference
        val setAdapter = setup.instructionMatches[1]
        val call = setAdapter.getInstruction<FiveRegisterInstruction>()
        val grid = setup.instructionMatches.last().fieldReference
        val read = setup.instructionMatches.last().getInstruction<TwoRegisterInstruction>()
        val temp = call.registerD
        require(read.registerA == temp && read.registerB != temp && grid.definingClass == tab)
        setup.method.addInstructions(setAdapter.index + 1, """
            iget-object v$temp, v${read.registerB}, $source
            invoke-static {v${call.registerC}, v$temp, v${read.registerB}}, $JUST_WATCHED->onGridReady(Landroid/view/View;Ljava/lang/String;Ljava/lang/Object;)V
        """.trimIndent())

        // GU6 clears the active-tab flag without necessarily detaching the grid.
        for (name in listOf("GU6", "onPause")) {
            val hidden = Fingerprint(
                definingClass = tab, name = name, isStatic = false, parameters = emptyList(), returnType = "V",
            ).method
            require(hidden.implementation!!.registerCount in 2..16)
            hidden.addInstructions(0, """
                iget-object v0, p0, $grid
                invoke-static {v0}, $JUST_WATCHED->onTabHidden(Landroid/view/View;)V
            """.trimIndent())
        }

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
        installCapturedAccountActionHooks()
        // A06 submits A09 before the fetcher clears its final cursor. Wait until the
        // adapter's key lookup sees those rows, even if a removed footer kept the count flat.
        Fingerprint(definingClass = JUST_WATCHED, name = "currentPage").method.replaceBody(10, """
            check-cast p0, $tab
            iget-object v0, p0, $grid
            if-ne v0, p1, :inactive
            iget-object v0, p0, $source
            if-ne v0, p2, :inactive
            iget-object v1, p0, $tab->A09:LX/0B5O;
            if-eqz v1, :inactive
            iget-object v2, p0, $tab->A0C:Ljava/lang/String;
            if-eqz v2, :inactive
            invoke-static {}, $CAPTURED_ACCOUNT_ACTION->currentSession()Ljava/lang/Object;
            move-result-object v0
            iget-object v3, v1, LX/0D57;->A06:$USER_SESSION_CLASS
            if-eqz v3, :inactive
            if-ne v0, v3, :inactive
            invoke-virtual {v3}, $USER_SESSION_CLASS->isStopped()Z
            move-result v0
            if-nez v0, :inactive
            iget-object v0, p0, $tab->A08:LX/0B6Q;
            if-eqz v0, :inactive
            iget-object v4, v0, LX/0B6Q;->A0I:$USER_SESSION_CLASS
            if-ne v4, v3, :inactive
            iget-object v0, v0, ${setup.instructionMatches.first().fieldReference}
            check-cast p1, $RECYCLER
            iget-object v4, p1, $adapter
            if-ne v0, v4, :inactive
            invoke-virtual {v0}, ${position.definingClass}->getItemCount()I
            move-result v4
            iget-boolean v5, v1, LX/0D57;->A02:Z
            const/4 v3, 0x0
            if-nez v5, :snapshot
            iget-object v0, v1, LX/0D57;->A07:LX/083f;
            iget-object v6, v0, LX/083f;->A03:LX/083g;
            iget-object p1, v6, LX/083g;->A04:Ljava/lang/Integer;
            sget-object p2, LX/0008;->A00:Ljava/lang/Integer;
            if-ne p1, p2, :idle
            const/4 v5, 0x1
            goto :snapshot
            :idle
            invoke-virtual {v0}, LX/083f;->A09()Z
            move-result p2
            if-eqz p2, :final_page
            iget-object v3, v6, LX/083g;->A08:Ljava/lang/String;
            if-nez v3, :snapshot
            :final_page
            iget-object v0, p0, $tab->A08:LX/0B6Q;
            iget-object v6, v0, LX/0B6Q;->A09:Ljava/util/List;
            iget-object v0, v0, ${setup.instructionMatches.first().fieldReference}
            iget-object v0, v0, LX/02VL;->A08:LX/0Sam;
            invoke-interface {v0}, LX/0Sam;->BbE()Ljava/util/List;
            move-result-object v0
            invoke-virtual {v6, v0}, Ljava/lang/Object;->equals(Ljava/lang/Object;)Z
            move-result v5
            xor-int/lit8 v5, v5, 0x1
            :snapshot
            iget-boolean v6, p0, $tab->A0I:Z
            if-eqz v6, :ready
            invoke-virtual {p0}, Landroidx/fragment/app/Fragment;->isResumed()Z
            move-result v6
            :ready
            new-instance v0, $PAGE
            invoke-direct/range {v0 .. v6}, $PAGE-><init>(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;IZZ)V
            return-object v0
            :inactive
            const/4 v0, 0x0
            return-object v0
        """)
        // Same empty-list next-page call as the profile grid's scroll listener, never a refresh.
        val next = Fingerprint(
            definingClass = "LX/0D57;", isStatic = true, parameters = listOf("LX/0D57;"), returnType = "V",
            filters = listOf(methodCall(smali = "LX/0D57;->A0F(Ljava/util/List;)V")),
        ).originalMethod
        Fingerprint(definingClass = JUST_WATCHED, name = "nextPage").method.replaceBody("""
            check-cast p0, LX/0D57;
            invoke-static {p0}, $next
            return-void
        """)
        enableSettings("profileJustWatched")
    }
}
