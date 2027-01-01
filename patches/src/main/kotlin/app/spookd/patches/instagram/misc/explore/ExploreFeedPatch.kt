package app.spookd.patches.instagram.misc.explore

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.literal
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
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction

private const val HOOK = "$PATCHES_DESCRIPTOR/ExploreFeed;"
private const val EXPLORE = "LX/0IuX;"
private const val BAR = "Lcom/instagram/discovery/actionbar/ExploreActionBar;"
private const val BUTTON = "Lcom/instagram/igds/components/imagebutton/IgImageButton;"

@Suppress("unused")
val exploreFeedPatch = patch(
    name = "Explore feed",
    description = "Choose the default Explore feed and control video autoplay and carousel badges in the grid.",
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(settingsPatch)

    execute {
        // Both menus switch the grid through this method. Its last argument means For you.
        val select = Fingerprint(
            definingClass = EXPLORE, isStatic = true, returnType = "V",
            parameters = listOf("LX/0WZ6;", EXPLORE, "Z"),
            filters = listOf(string("MEDIA_GRID"), fieldAccess(name = "A0Z", opcode = Opcode.IPUT_BOOLEAN)),
        ).match()
        select.method.addInstructions(
            0,
            """
            invoke-static {}, $HOOK->holdFeed()Z
            move-result v0
            if-eqz v0, :native
            move-object/from16 v0, p1
            iget-object v0, v0, $EXPLORE->A0U:LX/0KXv;
            if-eqz v0, :native
            move/from16 v1, p2
            iput-boolean v1, v0, LX/0KXv;->A0Q:Z
            invoke-static {v1}, $HOOK->onSelection(Z)V
            """.trimIndent(),
            ExternalLabel("native", select.method.getInstruction(0)),
        )
        val expiry = Fingerprint(
            returnType = "Z", parameters = emptyList(),
            filters = listOf(methodCall(reference = select.originalMethod), string("explore_dsa_experience_expired")),
        ).match()
        expiry.method.addInstructions(
            0,
            """
            invoke-static {}, $HOOK->holdFeed()Z
            move-result v0
            if-eqz v0, :native
            const/4 v0, 0x0
            return v0
            """.trimIndent(),
            ExternalLabel("native", expiry.method.getInstruction(0)),
        )

        // The native switch timestamp survives view recreation. Restore the checkmark, not the request.
        // Both menus show an explanation instead of the selector when the restriction string is set.
        val resume = Fingerprint(
            definingClass = EXPLORE, name = "onResume",
            filters = listOf(
                fieldAccess(smali = "LX/0KXv;->A0Q:Z", opcode = Opcode.IGET_BOOLEAN),
                methodCall(reference = expiry.originalMethod), string("autoplayManagerConnector"),
                literal(0x28cd2eda), methodCall(smali = "LX/049d;->A09(II)V", location = MatchAfterImmediately()),
            ),
        ).match()
        val exit = resume.instructionMatches.last()
        require(exit.instruction.registersUsed == listOf(0, 5))
        resume.method.addInstructions(
            exit.index,
            """
            invoke-static {}, $HOOK->holdFeed()Z
            move-result v1
            if-eqz v1, :done
            iget-object v1, p0, $EXPLORE->A0U:LX/0KXv;
            if-eqz v1, :done
            iget-object v2, p0, $EXPLORE->A0K:LX/0WZ6;
            if-eqz v2, :done
            iget-object v3, p0, $EXPLORE->A07:$BAR
            iget-object v4, v2, LX/0WZ6;->A0L:Ljava/lang/Long;
            if-eqz v4, :first
            if-eqz v3, :done
            iget-boolean v4, v1, LX/0KXv;->A0Q:Z
            iput-boolean v4, v3, $BAR->A0E:Z
            goto :done
            :first
            invoke-static {}, $HOOK->startNonPersonalized()Z
            move-result v4
            if-eqz v4, :done
            iget-object v4, v1, LX/0KXv;->A0E:LX/0W3U;
            iget-object v4, v4, LX/0W3U;->A00:LX/1Qa4;
            invoke-interface {v4}, LX/1Qa4;->getValue()Ljava/lang/Object;
            move-result-object v4
            check-cast v4, LX/0Avg;
            if-eqz v4, :done
            iget-object v4, v4, LX/0Avg;->A00:Ljava/lang/String;
            if-nez v4, :done
            const/4 v6, 0x0
            if-eqz v3, :classic
            iget-object v4, v3, $BAR->A09:LX/0W8C;
            if-eqz v4, :done
            iget-boolean v7, v4, LX/0W8C;->A0E:Z
            if-nez v7, :done
            iget-boolean v7, v4, LX/0W8C;->A0F:Z
            if-eqz v7, :done
            iget-object v4, v3, $BAR->A07:LX/0rcD;
            if-eqz v4, :done
            iput-boolean v6, v3, $BAR->A0E:Z
            invoke-interface {v4, v6}, LX/0rcD;->FLd(Z)V
            goto :done
            :classic
            iget-object v4, v1, LX/0KXv;->A04:Landroid/view/View;
            if-eqz v4, :done
            invoke-static {v2, p0, v6}, ${select.originalMethod}
            """.trimIndent(),
            ExternalLabel("done", resume.method.getInstruction(exit.index)),
        )

        // The shared grid player also serves search and profiles. Only Explore passes this host.
        val play = Fingerprint(
            definingClass = "LX/0Y8Q;", parameters = listOf("LX/0Y8r;"), returnType = "V",
            filters = listOf(
                fieldAccess(smali = "LX/0Y8Q;->A0L:LX/0Nxw;", opcode = Opcode.IGET_OBJECT),
                methodCall(name = "getModuleName", location = MatchAfterImmediately()),
                string("Required value was null."), string("itas-android"),
            ),
        ).match()
        play.method.addInstructions(
            0,
            """
            move-object/from16 v0, p0
            iget-object v0, v0, ${play.instructionMatches.first().fieldReference}
            instance-of v0, v0, $EXPLORE
            if-eqz v0, :native
            invoke-static {}, $HOOK->disableAutoplay()Z
            move-result v0
            if-eqz v0, :native
            return-void
            """.trimIndent(),
            ExternalLabel("native", play.method.getInstruction(0)),
        )

        // After binding, reuse the native ALBUM glyph. Never replace a custom drawable or another icon.
        val tile = Fingerprint(
            definingClass = "LX/0C9f;", returnType = "V", parameters = listOf("LX/0C9u;", "LX/0AdU;"),
            filters = listOf(
                string("itas-android"), fieldAccess(type = BUTTON, opcode = Opcode.IGET_OBJECT),
                methodCall(definingClass = "LX/0C9h;", opcode = Opcode.INVOKE_VIRTUAL_RANGE),
                opcode(Opcode.RETURN_VOID, MatchAfterImmediately()),
            ),
        ).match()
        val bind = tile.instructionMatches[2]
        val range = bind.instruction as RegisterRangeInstruction
        require(range.startRegister == 12 && range.registerCount == 12)
        tile.method.addInstructions(
            bind.index + 1,
            """
            iget-object v0, v12, LX/0C9h;->A00:LX/03E8;
            instance-of v0, v0, $EXPLORE
            if-eqz v0, :done
            invoke-static {}, $HOOK->carouselBadge()I
            move-result v0
            if-eqz v0, :done
            move-object/from16 v2, v18
            invoke-virtual {v2}, $BUTTON->getCurrentIconType()LX/0B0G;
            move-result-object v1
            sget-object v3, LX/0B0G;->A09:LX/0B0G;
            if-gtz v0, :show
            if-ne v1, v3, :done
            invoke-virtual {v2}, $BUTTON->A0S()V
            goto :done
            :show
            if-nez v1, :done
            iget-object v0, v2, $BUTTON->A06:Landroid/graphics/drawable/Drawable;
            if-nez v0, :done
            iget-object v0, v15, LX/0C9u;->A00:LX/05uN;
            if-eqz v0, :done
            invoke-static {v0}, LX/06Wz;->A1F(LX/05uN;)Ljava/util/List;
            move-result-object v0
            if-eqz v0, :done
            invoke-interface {v0}, Ljava/util/List;->size()I
            move-result v0
            const/4 v1, 0x1
            if-le v0, v1, :done
            invoke-virtual {v2, v3}, $BUTTON->setIcon(LX/0B0G;)V
            """.trimIndent(),
            ExternalLabel("done", tile.method.getInstruction(bind.index + 1)),
        )
        enableSettings("exploreFeed")
    }
}
