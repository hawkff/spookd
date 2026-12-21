/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.download

import app.spookd.patches.instagram.entity.decoder.decoderEntity
import app.spookd.patches.instagram.entity.dialogbox.instagramDialogBoxEntity
import app.spookd.patches.instagram.entity.mediadata.mediaDataEntity
import app.spookd.patches.instagram.entity.originalSoundDataIntf.originalSoundDataIntfEntity
import app.spookd.patches.instagram.entity.trackDataIntf.trackDataIntfEntity
import app.spookd.patches.instagram.entity.videoData.videoDataEntity
import app.spookd.patches.instagram.misc.dm.enableSaveOptionPatch
import app.spookd.patches.instagram.misc.hookFlags.hookFlagsPatch
import app.spookd.patches.instagram.misc.overflowMenuButton.posts.addOverflowMenuButtonAttributes
import app.spookd.patches.instagram.misc.overflowMenuButton.posts.debugOverflowButton.debugOverflowMenuButtonPatch
import app.spookd.patches.instagram.misc.overflowMenuButton.posts.hookOverflowMenuButton
import app.spookd.patches.instagram.misc.overflowMenuButton.reels.hookReelOverflowMenuButton
import app.spookd.patches.instagram.misc.settings.accountSettingsPatch
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.misc.stories.handleStoryButtonPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.DOWNLOAD_DESCRIPTOR
import app.spookd.patches.instagram.utils.addFlags
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.p0Register
import app.morphe.patcher.util.smali.ExternalLabel
import com.android.tools.smali.dexlib2.AccessFlags

internal val downloadCachePatch = patch {
    dependsOn(instagramImageCachePatch, instagramVideoCachePatch)
}

internal val directMessageDownloadPatch = patch {
    dependsOn(settingsPatch, enableSaveOptionPatch, downloadCachePatch)

    execute {
        val saverClass = GetDirectThreadMediaSaverModuleNameFingerprint.originalClassDef
        val activity = saverClass.fields.singleOrNull {
            it.type == "Landroid/app/Activity;" && !AccessFlags.STATIC.isSet(it.accessFlags)
        } ?: throw PatchException("Expected one DM saver activity field")
        val save = DirectThreadMediaSaveFingerprint.matchOrNull(saverClass)
            ?: DirectThreadMediaPermissionCheckFingerprint.match(saverClass)
        save.method.apply {
            if (p0Register < 2 || parameterTypes[1].toString() != activity.definingClass) {
                throw PatchException("Unexpected DM media saver parameters or local registers")
            }
            addInstructions(
                0,
                """
                move-object/from16 v0, p1
                iget-object v0, v0, $activity
                move-object/from16 v1, p2
                invoke-static {v0, v1}, $DOWNLOAD_DESCRIPTOR/MessageUtils;->messageDownloadCheck(Landroid/content/Context;Ljava/lang/Object;)Z
                move-result v1
                if-nez v1, :native_save
                return-void
                """.trimIndent(),
                ExternalLabel("native_save", getInstruction(0)),
            )
        }
        hookDirectViewerActionButton()
    }
}

@Suppress("unused")
val downloadMediaPatch =
    patch(
        name = "Download media",
        description = "Adds ability to download posts, reels, stories and highlights",
    ) {
        dependsOn(
            settingsPatch,
            accountSettingsPatch,
            instagramDialogBoxEntity,
            mediaDataEntity,
            carouselImageDownloadPatch,
            videoDataEntity,
            originalSoundDataIntfEntity,
            trackDataIntfEntity,
            decoderEntity,
            handleStoryButtonPatch,
            hookFlagsPatch,
            directMessageDownloadPatch,
            hookOverflowMenuButton,
            debugOverflowMenuButtonPatch,
            hookReelOverflowMenuButton,
            // Unnamed, so it is not selectable: adds the download button to feed posts.
            feedDownloadButtonPatch,
            reelDownloadButtonPatch,
            storyDownloadButtonPatch,
            storyAutoSavePatch,
            audioPageDownloadButtonPatch,
        )
        compatibleWith(COMPATIBILITY_INSTAGRAM)

        execute {

            addOverflowMenuButtonAttributes("SPOOKD_DOWNLOAD", "downloadOverflowButton")

            enableSettings("downloadMedia")
            addFlags("simpleOverflowMenuFlags")
        }
    }
