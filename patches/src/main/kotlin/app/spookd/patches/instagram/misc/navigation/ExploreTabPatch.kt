package app.spookd.patches.instagram.misc.navigation

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.patch
import app.morphe.patcher.string
import app.morphe.patcher.util.registersUsed
import app.morphe.patcher.util.smali.ExternalLabel
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import com.android.tools.smali.dexlib2.Opcode

private const val HOOK = "$PATCHES_DESCRIPTOR/confirm/ExploreTab;"
private const val EXPLORE = "LX/0IuX;"
private const val GRID = "LX/0C3S;"
private const val GRID_VIEW = "$GRID->A02:Lcom/instagram/common/ui/widget/recyclerview/FlywheelCompatibleRecyclerView;"
private const val SEARCH = "LX/0nRC;"
private const val REFRESH = "$HOOK->allowRefresh(Ljava/lang/Object;Ljava/lang/String;Landroid/view/View;Ljava/lang/Object;Ljava/lang/String;)Z"

@Suppress("unused")
val exploreTabPatch = patch(
    name = "Explore tab",
    description = "Choose what tapping Explore does and ask before refreshing its grid.",
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch)

    execute {
        // Use the tab enum and Instagram's own selected check, not a position or a view listener.
        val click = Fingerprint(
            name = "onClick",
            strings = listOf("mainActivityTabClick"),
            filters = listOf(
                methodCall(smali = "Lcom/instagram/mainactivity/InstagramMainActivity;->ENI(LX/05pY;)Z"),
                opcode(Opcode.MOVE_RESULT, MatchAfterImmediately()),
                methodCall(smali = "LX/01vN;->A00(Landroidx/fragment/app/Fragment;)V"),
            ),
        ).match()
        val (check, selected, dispatch) = click.instructionMatches
        val (activity, tab) = check.instruction.registersUsed
        val active = selected.instruction.registersUsed.single()
        click.method.addInstructions(dispatch.index + 1, "invoke-static {}, $HOOK->endRetap()V")
        click.method.addInstructions(
            selected.index + 1,
            "invoke-static {v$activity, v$tab, v$active}, $HOOK->onTabClick(Landroid/app/Activity;Ljava/lang/Object;Z)V",
        )

        // The Explore header builds the search fragment synchronously. Its one-shot flag controls both
        // requestFocus and showSoftInput. Leave it untouched for ordinary searches and long presses.
        val focus = Fingerprint(
            definingClass = "LX/0D8f;",
            name = "AWV",
            filters = listOf(
                fieldAccess(smali = "LX/0D8f;->A1A:Z", opcode = Opcode.IGET_BOOLEAN),
                methodCall(smali = "Landroid/view/View;->requestFocus()Z"),
                methodCall(smali = "LX/06Sz;->A0e(Landroid/view/View;)V", location = MatchAfterImmediately()),
            ),
        ).instructionMatches.first().fieldReference
        val open = Fingerprint(
            definingClass = SEARCH,
            parameters = emptyList(),
            returnType = "V",
            filters = listOf(
                methodCall(smali = "LX/0D8e;->A02()LX/0D8f;"),
                opcode(Opcode.MOVE_RESULT_OBJECT, MatchAfterImmediately()),
                string("composite_search_back_stack"),
            ),
        ).match()
        val fragment = open.instructionMatches[1]
        val next = fragment.index + 1
        // All four locals are live; the rest of the launch no longer reads its receiver.
        open.method.addInstructions(
            next,
            """
            invoke-static {}, $HOOK->showKeyboard()Z
            move-result p0
            if-nez p0, :native
            iput-boolean p0, v${fragment.instruction.registersUsed.single()}, $focus
            """.trimIndent(),
            ExternalLabel("native", open.method.getInstruction(next)),
        )

        val gridAndSearch = """
            iget-object v0, p0, $EXPLORE->A0C:$GRID
            if-eqz v0, :native
            iget-object v1, v0, $GRID_VIEW
            iget-object v2, p0, $EXPLORE->A0U:LX/0KXv;
            if-eqz v2, :native
            iget-object v2, v2, LX/0KXv;->A0K:$SEARCH
            const-string v3, "${open.method.name}"
        """.trimIndent()
        val resume = Fingerprint(
            definingClass = EXPLORE,
            name = "onResume",
            filters = listOf(string("ExploreSearchController.prefetchSearchState"), opcode(Opcode.RETURN_VOID)),
        ).match()
        // Explore feed can insert its restore step before the final trace call.
        val exit = resume.method.implementation!!.instructions.indexOfLast { it.opcode == Opcode.RETURN_VOID }
        require(exit >= 0)
        resume.method.addInstructions(
            exit,
            """
            $gridAndSearch
            invoke-static {v1, v2, v3}, $HOOK->onResume(Landroid/view/View;Ljava/lang/Object;Ljava/lang/String;)V
            """.trimIndent(),
            ExternalLabel("native", resume.method.getInstruction(exit)),
        )

        val tap = Fingerprint(
            definingClass = EXPLORE,
            name = "H9u",
            filters = listOf(
                methodCall(smali = "$GRID->A08()V"),
                methodCall(smali = "Ljava/lang/System;->currentTimeMillis()J"),
                opcode(Opcode.CMP_LONG),
                opcode(Opcode.CMP_LONG),
                opcode(Opcode.IF_LEZ, MatchAfterImmediately()),
            ),
        ).match()
        // The second comparison tests elapsed time against the cooldown. Ask only if it passed.
        val reload = tap.instructionMatches.last().index + 1
        tap.method.addInstructions(
            reload,
            """
            iget-object v0, p0, $EXPLORE->A0C:$GRID
            iget-object v0, v0, $GRID_VIEW
            const-string v1, "${tap.method.name}"
            const/4 v2, 0x0
            invoke-static {p0, v1, v0, v2, v2}, $REFRESH
            move-result v0
            if-nez v0, :native
            return-void
            """.trimIndent(),
            ExternalLabel("native", tap.method.getInstruction(reload)),
        )
        tap.method.addInstructions(
            0,
            """
            $gridAndSearch
            invoke-static {v1, v2, v3}, $HOOK->onRetap(Landroid/view/View;Ljava/lang/Object;Ljava/lang/String;)I
            move-result v1
            if-eqz v1, :native
            if-ltz v1, :searched
            invoke-virtual {v0}, $GRID->A08()V
            :searched
            return-void
            """.trimIndent(),
            ExternalLabel("native", tap.method.getInstruction(0)),
        )

        // The shared grid's pull listener delegates to this Explore-only callback on both layouts.
        val loading = Fingerprint(
            definingClass = GRID,
            name = "A0F",
            parameters = listOf("Z"),
            filters = listOf(methodCall(smali = "$GRID->A04(${GRID}ZZZ)V")),
        ).originalMethod
        val pull = Fingerprint(
            definingClass = "LX/0LIt;",
            name = "G78",
            filters = listOf(
                fieldAccess(type = EXPLORE, opcode = Opcode.IGET_OBJECT),
                methodCall(smali = "LX/0WZ6;->A09(Z)V"),
            ),
        ).match()
        pull.method.addInstructions(
            0,
            """
            iget-object v0, p0, ${pull.instructionMatches.first().fieldReference}
            iget-object v0, v0, $EXPLORE->A0C:$GRID
            if-eqz v0, :native
            iget-object v1, v0, $GRID_VIEW
            const-string v2, "${pull.method.name}"
            const-string v3, "${loading.name}"
            invoke-static {p0, v2, v1, v0, v3}, $REFRESH
            move-result v0
            if-nez v0, :native
            return-void
            """.trimIndent(),
            ExternalLabel("native", pull.method.getInstruction(0)),
        )
        enableSettings("exploreTab")
    }
}
