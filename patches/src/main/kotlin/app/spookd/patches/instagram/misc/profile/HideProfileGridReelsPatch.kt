package app.spookd.patches.instagram.misc.profile

import app.spookd.patches.instagram.entity.decoder.MEDIA_CLASS_NAME
import app.spookd.patches.instagram.entity.mediadata.mediaDataEntity
import app.spookd.patches.instagram.misc.settings.settingsPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PATCHES_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.InstructionLocation.MatchAfterImmediately
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.extensions.InstructionExtensions.instructions
import app.morphe.patcher.fieldAccess
import app.morphe.patcher.literal
import app.morphe.patcher.methodCall
import app.morphe.patcher.opcode
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.classDefBy
import app.morphe.patcher.patch.classDefByOrNull
import app.morphe.patcher.patch.patch
import app.morphe.patcher.util.addInstructionsAtControlFlowLabel
import app.morphe.patcher.util.findFreeRegister
import app.morphe.patcher.util.getReference
import app.morphe.patcher.util.p0Register
import app.morphe.patcher.util.smali.ExternalLabel
import app.morphe.util.indexOfFirstInstructionOrThrow
import app.morphe.util.indexOfFirstInstructionReversedOrThrow
import app.morphe.util.insertLiteralOverride
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.Reference

internal const val PROFILE_EXTRAS = "$PATCHES_DESCRIPTOR/userprofile/ProfileExtras;"

private const val MAP_GET = "Ljava/util/Map;->get(Ljava/lang/Object;)Ljava/lang/Object;"
private const val PROFILE_GRID_COUNT_REPAIR_FLAG = 36326713130505228L
private const val PROFILE_GRID_PIN_SYNC_FLAG = 2324163209394682455L

// Older grid store: native checks on the wrapped post, then public visibility only.
internal object ProfileGridMediaFilterFingerprint : Fingerprint(
    definingClass = "LX/05CG;",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "Z",
    parameters = listOf("L"),
    filters = listOf(
        literal(-1091052443),
        methodCall(opcode = Opcode.INVOKE_SUPER, returnType = "Z"),
        // Visibility field of the post.
        literal(1941332754),
        methodCall(smali = MAP_GET),
    ),
)

// Profile grid filter over grid items (newer grid store): the same checks on the item's post.
internal object ProfileGridItemFilterFingerprint : Fingerprint(
    definingClass = "LX/0Bhf;",
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
    returnType = "Z",
    parameters = listOf("L"),
    filters = listOf(
        methodCall(opcode = Opcode.INVOKE_SUPER, returnType = "Z"),
        // The item's post.
        fieldAccess(opcode = Opcode.IGET_OBJECT, type = MEDIA_CLASS_NAME),
        // The visibility getter is inlined through the post's data field.
        fieldAccess(definingClass = MEDIA_CLASS_NAME, type = "LX/05xE;", opcode = Opcode.IGET_OBJECT),
        fieldAccess(definingClass = "LX/05xE;", type = "Ljava/lang/String;", opcode = Opcode.IGET_OBJECT, location = MatchAfterImmediately()),
        fieldAccess(opcode = Opcode.SGET_OBJECT, type = "Ljava/util/Map;"),
        methodCall(smali = MAP_GET),
    ),
)

private const val PROFILE_MEDIA_TAB = "Lcom/instagram/profile/fragment/ProfileMediaTabFragment;"
private const val USER_DETAIL = "Lcom/instagram/profile/fragment/UserDetailFragment;"

// Runs after each grid data change. Once the whole main grid loaded, a server switch read here
// rewrites the profile's post count to the grid size.
internal object ProfileGridChangedFingerprint : Fingerprint(
    definingClass = PROFILE_MEDIA_TAB,
    returnType = "V",
    filters = listOf(literal(PROFILE_GRID_COUNT_REPAIR_FLAG)),
)

// Own grid: moves posts you just pinned to the top, and fails on a pinned post the grid filter left out.
internal object ProfileGridPinSyncFingerprint : Fingerprint(
    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.STATIC, AccessFlags.FINAL),
    returnType = "Z",
    parameters = listOf("L"),
    filters = listOf(literal(PROFILE_GRID_PIN_SYNC_FLAG)),
)

// Profile grid request succeeded; Instagram cleared its loading state just before.
internal object ProfileGridRequestFinishedFingerprint : Fingerprint(
    definingClass = USER_DETAIL,
    returnType = "V",
    strings = listOf("FeedRequestCallback.onMediaFeedRequestFinish"),
)

internal object RerunProfileGridChangeFingerprint : Fingerprint(
    definingClass = PROFILE_EXTRAS,
    name = "rerunProfileGridChange",
)

@Suppress("unused")
val hideProfileGridReelsPatch =
    patch(
        name = "Hide reels in profile grids",
        description = "Adds an option to show only photo and carousel posts in profile grids.",
    ) {
        compatibleWith(COMPATIBILITY_INSTAGRAM)
        dependsOn(settingsPatch, mediaDataEntity)

        execute {
            val wrappedFilter = ProfileGridMediaFilterFingerprint.matchAll(1..1).single()
            val superFilter = wrappedFilter.instructionMatches[1].methodReference
            val bridge = Fingerprint(
                definingClass = superFilter.definingClass,
                accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL, AccessFlags.BRIDGE, AccessFlags.SYNTHETIC),
                returnType = "Z",
                parameters = listOf("Ljava/lang/Object;"),
                filters = listOf(
                    methodCall(returnType = superFilter.parameterTypes.single().toString(), parameters = listOf(MEDIA_CLASS_NAME)),
                    methodCall(smali = superFilter.toString(), opcode = Opcode.INVOKE_VIRTUAL),
                    opcode(Opcode.MOVE_RESULT, location = MatchAfterImmediately()),
                    opcode(Opcode.RETURN, location = MatchAfterImmediately()),
                ),
            ).matchAll(1..1).single()
            // The bridge still has the original Media in p1. Do not change the other filters sharing this bridge.
            bridge.method.apply {
                val returnIndex = bridge.instructionMatches.last().index
                val keep = getInstruction<OneRegisterInstruction>(returnIndex).registerA
                if (p0Register !in 1..14 || keep >= p0Register) throw PatchException("Unexpected profile grid filter bridge")
                addInstructions(
                    returnIndex,
                    """
                    instance-of p0, p0, ${wrappedFilter.originalClassDef.type}
                    if-eqz p0, :spookd_grid_keep
                    invoke-static {v$keep, p1}, $PROFILE_EXTRAS->keepInProfileGrid(ZLjava/lang/Object;)Z
                    move-result v$keep
                    """.trimIndent(),
                    ExternalLabel("spookd_grid_keep", getInstruction(returnIndex)),
                )
            }

            val itemFilter = ProfileGridItemFilterFingerprint.matchAll(1..1).single()
            itemFilter.method.apply {
                val returnIndex = instructions.indices.singleOrNull { instructions[it].opcode == Opcode.RETURN }
                    ?: throw PatchException("Unexpected profile grid item filter")
                val keep = getInstruction<OneRegisterInstruction>(returnIndex).registerA
                if (p0Register !in 1..14 || keep >= p0Register) throw PatchException("Unexpected profile grid item filter registers")
                val media = findFreeRegister(returnIndex, listOf(keep, p0Register, p0Register + 1))
                addInstructionsAtControlFlowLabel(
                    returnIndex,
                    """
                    iget-object v$media, p1, ${itemFilter.instructionMatches[1].fieldReference}
                    invoke-static {v$keep, v$media}, $PROFILE_EXTRAS->keepInProfileGrid(ZLjava/lang/Object;)Z
                    move-result v$keep
                    """.trimIndent(),
                )
            }

            ProfileGridPinSyncFingerprint.method.insertLiteralOverride(
                PROFILE_GRID_PIN_SYNC_FLAG,
                "$PROFILE_EXTRAS->offWhileGridReelsHidden(Z)Z",
            )

            ProfileGridChangedFingerprint.method.apply {
                insertLiteralOverride(PROFILE_GRID_COUNT_REPAIR_FLAG, "$PROFILE_EXTRAS->offWhileGridReelsHidden(Z)Z")

                // Instagram's next-page loader, as this method reads it: has more pages, then is loading.
                val loadingIndex = indexOfFirstInstructionOrThrow {
                    opcode == Opcode.INVOKE_INTERFACE && getReference<MethodReference>()?.name == "isLoading"
                }
                val isLoading = getInstruction(loadingIndex).getReference<MethodReference>()!!
                val loader = isLoading.definingClass
                val hasMore = getInstruction(
                    indexOfFirstInstructionReversedOrThrow(loadingIndex - 1) {
                        opcode == Opcode.INVOKE_INTERFACE && getReference<MethodReference>()?.definingClass == loader
                    },
                ).getReference<MethodReference>()!!
                // Failed: what Instagram's load-more row checks right after loading, to show Retry.
                val failed = Fingerprint(
                    definingClass = "LX/0BHi;",
                    accessFlags = listOf(AccessFlags.PUBLIC, AccessFlags.FINAL),
                    parameters = listOf("LX/0B10;"),
                    returnType = "LX/03MG;",
                    filters = listOf(
                        methodCall(smali = isLoading.toString()),
                        methodCall(definingClass = loader, returnType = "Z"),
                    ),
                ).matchAll(1..1).single().instructionMatches.last().methodReference
                val loadMore = classDefBy(loader).methods.single { it.returnType == "V" && it.parameterTypes.isEmpty() }
                val loaderField = classDefBy(PROFILE_MEDIA_TAB).fields.single { it.type == loader }

                // Next-page cursors, read the way Instagram's loader reads its failed state: the profile's
                // feed source for the tab, through the fragment's holder of the profile screen.
                val failedCheck = Fingerprint(
                    name = failed.name,
                    returnType = "Z",
                    parameters = listOf(),
                    // The profile tab's own loader holds both the tab and the profile screen.
                    custom = { _, classDef ->
                        loader in classDef.interfaces &&
                            classDef.fields.any { it.type == USER_DETAIL } &&
                            classDef.fields.any { it.type == PROFILE_MEDIA_TAB }
                    },
                ).matchAll(1..1).single().method.instructions.mapNotNull { it.getReference<Reference>() }
                val tabField = failedCheck.filterIsInstance<FieldReference>().first { it.definingClass == PROFILE_MEDIA_TAB }
                val tabKeyField = failedCheck.filterIsInstance<FieldReference>().first { it.definingClass == tabField.type }
                val feedSource = failedCheck.filterIsInstance<MethodReference>().first { it.definingClass == USER_DETAIL }
                val cursors = classDefBy(feedSource.returnType).methods.filter {
                    it.returnType == "Ljava/lang/String;" && it.parameterTypes.map { type -> type.toString() } == listOf(tabKeyField.type)
                }.map { "${it.definingClass}->${it.name}(${tabKeyField.type})Ljava/lang/String;" }
                val holderField = classDefBy(PROFILE_MEDIA_TAB).fields.single { field ->
                    field.type.startsWith("L") && classDefByOrNull(field.type)?.fields?.any { it.type == USER_DETAIL } == true
                }
                val userDetailField = classDefBy(holderField.type).fields.single { it.type == USER_DETAIL }
                if (cursors.size != 3 || hasMore.returnType != "Z" || p0Register !in 9..15 ||
                    parameterTypes.map { it.toString() } != listOf(PROFILE_MEDIA_TAB)
                ) {
                    throw PatchException("Unexpected profile grid loader")
                }

                // An emptied page leaves nothing to scroll, so Instagram's scroll-driven loader never asks for the next.
                addInstructions(
                    0,
                    """
                    iget-object v0, p0, $PROFILE_MEDIA_TAB->${loaderField.name}:$loader
                    if-eqz v0, :spookd_grid_changed
                    iget-object v1, p0, $PROFILE_MEDIA_TAB->${holderField.name}:${holderField.type}
                    if-eqz v1, :spookd_grid_changed
                    iget-object v1, v1, ${holderField.type}->${userDetailField.name}:$USER_DETAIL
                    if-eqz v1, :spookd_grid_changed
                    invoke-static {v1}, $feedSource
                    move-result-object v1
                    if-eqz v1, :spookd_grid_changed
                    iget-object v8, p0, $tabField
                    if-eqz v8, :spookd_grid_changed
                    iget-object v8, v8, $tabKeyField
                    invoke-interface {v1, v8}, ${cursors[0]}
                    move-result-object v6
                    invoke-interface {v1, v8}, ${cursors[1]}
                    move-result-object v7
                    invoke-interface {v1, v8}, ${cursors[2]}
                    move-result-object v8
                    move-object v1, p0
                    iget-object v2, p0, $PROFILE_MEDIA_TAB->recyclerView:Landroidx/recyclerview/widget/RecyclerView;
                    invoke-interface {v0}, $isLoading
                    move-result v3
                    invoke-interface {v0}, $failed
                    move-result v4
                    invoke-interface {v0}, $hasMore
                    move-result v5
                    invoke-static/range {v1 .. v8}, $PROFILE_EXTRAS->profileGridNeedsNextPage(Ljava/lang/Object;Landroid/view/View;ZZZLjava/lang/String;Ljava/lang/String;Ljava/lang/String;)Z
                    move-result v1
                    if-eqz v1, :spookd_grid_changed
                    invoke-interface {v0}, $loader->${loadMore.name}()V
                    """.trimIndent(),
                    ExternalLabel("spookd_grid_changed", getInstruction(0)),
                )

                // A page arrives while its request still counts as loading, so the grid is checked again once it succeeds.
                RerunProfileGridChangeFingerprint.method.addInstructions(
                    0,
                    """
                    check-cast p0, $PROFILE_MEDIA_TAB
                    invoke-static {p0}, $PROFILE_MEDIA_TAB->$name($PROFILE_MEDIA_TAB)V
                    return-void
                    """.trimIndent(),
                )
            }

            ProfileGridRequestFinishedFingerprint.method.addInstruction(
                0,
                "invoke-static {}, $PROFILE_EXTRAS->onProfileGridRequestFinished()V",
            )

            enableSettings("hideProfileGridReels")
        }
    }
