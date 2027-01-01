package app.spookd.patches.instagram.misc.reels

import app.spookd.patches.instagram.misc.navigation.reelsTabActionPatch
import app.spookd.patches.instagram.misc.playbackSpeed.reelsAutoScrollAvailabilityPatch
import app.spookd.patches.instagram.utils.Constants.COMPATIBILITY_INSTAGRAM
import app.spookd.patches.instagram.utils.Constants.PREF_CALL_DESCRIPTOR
import app.spookd.patches.instagram.utils.enableSettings
import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.patch

private object ClipsViewPagerImplGetViewAtIndexFingerprint : Fingerprint(
    strings = listOf("ClipsViewPagerImpl_getViewAtIndex")
)

private object ClipsSwipeRefreshLayoutOnInterceptTouchEventFingerprint : Fingerprint (
    name = "onInterceptTouchEvent",
    parameters = listOf("Landroid/view/MotionEvent;"),
    definingClass = "Linstagram/features/clips/viewer/ui/ClipsSwipeRefreshLayout;"
)

@Suppress("unused")
val disableReelsScrollingPatch = patch(
    name = "Disable Reels scrolling",
    description = "Stops swiping and pulling to refresh in Reels. You can also block tab re-taps and auto-scroll, " +
            "or lock the limit across accounts."
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)
    dependsOn(reelsTabActionPatch, reelsAutoScrollAvailabilityPatch)

    execute {
        val viewPagerField = ClipsViewPagerImplGetViewAtIndexFingerprint.classDef.fields.first {
            it.type == "Landroidx/viewpager2/widget/ViewPager2;"
        }

        // Disable user input on the ViewPager2 to prevent scrolling.
        ClipsViewPagerImplGetViewAtIndexFingerprint.method.addInstructions(
            0,
            """
                ${PREF_CALL_DESCRIPTOR}->disableReelsScrolling()Z
                move-result v0
                if-eqz v0, :spookd
                iget-object v0, p0, $viewPagerField
                const/4 v1, 0x0
                invoke-virtual { v0, v1 }, Landroidx/viewpager2/widget/ViewPager2;->setUserInputEnabled(Z)V
                :spookd
                nop
            """
        )

        // Return false in onInterceptTouchEvent to disable pull-to-refresh.
        ClipsSwipeRefreshLayoutOnInterceptTouchEventFingerprint.method.addInstructions(
            0,
            """
                ${PREF_CALL_DESCRIPTOR}->disableReelsScrolling()Z
                move-result v0
                if-eqz v0, :spookd
                const/4 v0, 0x0
                return v0
                :spookd
                nop
            """
        )

        enableSettings("disableReelsScrolling")
    }
}
