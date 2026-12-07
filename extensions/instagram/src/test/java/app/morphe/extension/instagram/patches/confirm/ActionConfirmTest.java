package app.morphe.extension.instagram.patches.confirm;

import static app.morphe.extension.instagram.patches.confirm.ActionConfirm.StoryLikeAction.LIKE;
import static app.morphe.extension.instagram.patches.confirm.ActionConfirm.StoryLikeAction.UNKNOWN;
import static app.morphe.extension.instagram.patches.confirm.ActionConfirm.StoryLikeAction.UNLIKE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

public class ActionConfirmTest {
    @Test
    public void onlyFollowLabelsAreFollows() {
        assertTrue(ActionConfirm.isFollow("FOLLOW"));
        assertTrue(ActionConfirm.isFollow("FOLLOW_BACK"));
        assertFalse(ActionConfirm.isFollow("FOLLOWING"));
        assertFalse(ActionConfirm.isFollow("UNFOLLOW"));
        assertFalse(ActionConfirm.isFollow("REQUESTED"));
        assertFalse(ActionConfirm.isFollow(null));
    }

    @Test
    public void followApprovalSurvivesARebindForTheSameAccountOnly() {
        Object button = new Object();
        List<Object> asked = ActionConfirm.followState("17841400000000001", 2, "alice", "FOLLOW");
        List<Boolean> seen = new ArrayList<>();

        boolean done = ActionConfirm.runConfirmed(button, asked, () -> seen.add(ActionConfirm.replayVerdict(button,
                ActionConfirm.followState("17841400000000001", 4, "alice", "FOLLOW"))));
        boolean dropped = ActionConfirm.runConfirmed(button, asked, () -> seen.add(ActionConfirm.replayVerdict(button,
                ActionConfirm.followState("17841400000000002", 2, "alice", "FOLLOW"))));

        assertEquals(Arrays.asList(true, false), seen);
        assertTrue(done);
        assertFalse(dropped);
        assertFalse(ActionConfirm.sameState(ActionConfirm.followState(null, 2, "alice", "FOLLOW"),
                ActionConfirm.followState(null, 4, "alice", "FOLLOW")));
    }

    @Test
    public void onlyDirectUnfollowsAndWithdrawnRequestsAreAsked() {
        assertEquals(ActionConfirm.UNFOLLOW, ActionConfirm.unfollowAction("FOLLOWSTATUSFOLLOWING", "PrivacyStatusPublic"));
        assertEquals(ActionConfirm.WITHDRAW, ActionConfirm.unfollowAction("FOLLOWSTATUSREQUESTED", "PrivacyStatusPrivate"));
        assertNull(ActionConfirm.unfollowAction("FOLLOWSTATUSFOLLOWING", "PrivacyStatusPrivate"));
        assertNull(ActionConfirm.unfollowAction("FOLLOWSTATUSFOLLOWING", "PrivacyStatusUnknown"));
        assertNull(ActionConfirm.unfollowAction("FOLLOWSTATUSNOTFOLLOWING", "PrivacyStatusPublic"));
        assertNull(ActionConfirm.unfollowAction(null, null));
    }

    @Test
    public void onlyStandaloneCallButtonsAreAsked() {
        assertEquals("spookd_confirm_audio_call_title", ActionConfirm.callTitle("AUDIO_CALL"));
        assertEquals("spookd_confirm_video_call_title", ActionConfirm.callTitle("VIDEO_CALL"));
        assertNull(ActionConfirm.callTitle("COMBINED_CALL_V1"));
        assertNull(ActionConfirm.callTitle("ONGOING_AUDIO_CALL"));
        assertNull(ActionConfirm.callTitle("INFO"));
        assertNull(ActionConfirm.callTitle(null));
    }

    private static final class StoryHeart {
        final Object view = new Object();
        final Object click = new Object();
        final Object component = new Object();
        final Object presenter = new Object();
        final Object session = new Object();
        final Object uiModel = new Object();
        final Object item = new Object();
        final List<Object> state = Arrays.asList(component, presenter, session, uiModel, item, 0, false);
        final ActionConfirm.StoryLikePrompt prompt = new ActionConfirm.StoryLikePrompt(view, click, component, presenter, state);
    }

    @Test
    public void storyLikeReplayRequiresTheOriginalClickAndIsConsumedOnce() {
        StoryHeart heart = new StoryHeart();
        assertFalse(heart.prompt.isOrigin(heart.view, new Object()));
        assertFalse(heart.prompt.isOrigin(new Object(), heart.click));
        assertTrue(heart.prompt.isOrigin(heart.view, heart.click));
        heart.prompt.rebind(new Object());
        assertTrue(heart.prompt.consume(heart.state, true));
        assertFalse(heart.prompt.consume(heart.state, true));
    }

    @Test
    public void storyLikeReplayDropsChangedOriginSessionStoryBindingOrSelection() {
        int selection = new StoryHeart().state.size() - 1;
        for (int changed = 0; changed <= selection; changed++) {
            StoryHeart heart = new StoryHeart();
            List<Object> current = new ArrayList<>(heart.state);
            current.set(changed, changed == selection ? Boolean.TRUE : new Object());
            assertFalse(heart.prompt.consume(current, true));
            assertFalse(heart.prompt.consume(heart.state, true));
        }
    }

    @Test
    public void storyLikeReplayDropsSameModelRebindAndDetach() {
        StoryHeart reboundPresenter = new StoryHeart();
        reboundPresenter.prompt.rebind(reboundPresenter.presenter);
        assertFalse(reboundPresenter.prompt.consume(reboundPresenter.state, true));

        StoryHeart reboundComponent = new StoryHeart();
        reboundComponent.prompt.rebind(reboundComponent.component);
        assertFalse(reboundComponent.prompt.consume(reboundComponent.state, true));

        StoryHeart detached = new StoryHeart();
        detached.prompt.onViewDetachedFromWindow(null);
        detached.prompt.onViewAttachedToWindow(null);
        assertFalse(detached.prompt.consume(detached.state, true));
    }

    @Test
    public void storyLikeClickUsesRepositoryStateNotSelectionToIdentifyUnlike() {
        StoryHeart heart = new StoryHeart();
        assertEquals(LIKE, ActionConfirm.storyLikeAction(true, false, false, heart.session, heart.uiModel, heart.item, heart.item));
        assertEquals(UNLIKE, ActionConfirm.storyLikeAction(true, true, true, heart.session, heart.uiModel, heart.item, heart.item));
        assertEquals(UNKNOWN, ActionConfirm.storyLikeAction(true, false, true, heart.session, heart.uiModel, heart.item, heart.item));

        List<String> calls = new ArrayList<>();
        assertFalse(ActionConfirm.initialStoryLikeClickGoesOn(() -> true,
                () -> ActionConfirm.storyLikeAction(true, true, false, heart.session, heart.uiModel, heart.item, heart.item),
                () -> calls.add("show prompt"), () -> calls.add("not done")));
        assertEquals(Arrays.asList("show prompt"), calls);
    }

    @Test
    public void storyLikeClickRequiresItemIdentityNotValueEquality() {
        StoryHeart heart = new StoryHeart();
        Object displayedItem = new String("story");
        Object presenterItem = new String("story");
        assertEquals(UNKNOWN, ActionConfirm.storyLikeAction(true, true, true,
                heart.session, heart.uiModel, presenterItem, displayedItem));
    }

    @Test
    public void storyLikeClickRejectsMissingSessionModelOrItemAndDetachedView() {
        StoryHeart heart = new StoryHeart();
        for (ActionConfirm.StoryLikeAction action : Arrays.asList(
                ActionConfirm.storyLikeAction(true, false, false, null, heart.uiModel, heart.item, heart.item),
                ActionConfirm.storyLikeAction(true, false, false, heart.session, null, heart.item, heart.item),
                ActionConfirm.storyLikeAction(true, false, false, heart.session, heart.uiModel, null, heart.item),
                ActionConfirm.storyLikeAction(true, false, false, heart.session, heart.uiModel, heart.item, null),
                ActionConfirm.storyLikeAction(true, false, true, heart.session, heart.uiModel, heart.item, heart.item),
                ActionConfirm.storyLikeAction(false, false, false, heart.session, heart.uiModel, heart.item, heart.item),
                ActionConfirm.storyLikeAction(false, true, true, heart.session, heart.uiModel, heart.item, heart.item))) {
            List<String> calls = new ArrayList<>();
            assertFalse(ActionConfirm.initialStoryLikeClickGoesOn(() -> true, () -> action,
                    () -> calls.add("show prompt"), () -> calls.add("not done")));
            assertEquals(Arrays.asList("not done"), calls);
        }
    }

    @Test
    public void storyLikeClickHoldsTheNativeActionWhenThePromptIsShown() {
        List<String> calls = new ArrayList<>();
        if (ActionConfirm.initialStoryLikeClickGoesOn(() -> true, () -> LIKE,
                () -> calls.add("show prompt"), () -> calls.add("not done"))) {
            calls.add("native click");
        }
        assertEquals(Arrays.asList("show prompt"), calls);
    }

    @Test
    public void storyLikeClickRejectsUnavailableOrThrowingPromptAndInitialExceptions() {
        List<String> calls = new ArrayList<>();
        Runnable notDone = () -> calls.add("not done");
        assertFalse(ActionConfirm.initialStoryLikeClickGoesOn(() -> true, () -> LIKE, () -> false, notDone));
        assertFalse(ActionConfirm.initialStoryLikeClickGoesOn(() -> true, () -> LIKE,
                () -> { throw new IllegalStateException("prompt"); }, notDone));
        assertFalse(ActionConfirm.initialStoryLikeClickGoesOn(() -> true,
                () -> { throw new IllegalStateException("initial state"); }, () -> calls.add("show prompt"), notDone));
        assertFalse(ActionConfirm.initialStoryLikeClickGoesOn(() -> { throw new IllegalStateException("pref"); },
                () -> LIKE, () -> calls.add("show prompt"), notDone));
        assertEquals(Arrays.asList("not done", "not done", "not done", "not done"), calls);
    }

    @Test
    public void storyLikeClickOffAndVerifiedUnlikeStayNative() {
        List<String> calls = new ArrayList<>();
        assertTrue(ActionConfirm.initialStoryLikeClickGoesOn(() -> false, () -> {
            calls.add("read state");
            return UNKNOWN;
        }, () -> calls.add("show prompt"), () -> calls.add("not done")));
        assertTrue(ActionConfirm.initialStoryLikeClickGoesOn(() -> true, () -> UNLIKE,
                () -> calls.add("show prompt"), () -> calls.add("not done")));
        assertTrue(calls.isEmpty());
    }

    @Test
    public void storyLikeReplayDropsWhenTheNativeTapWouldNoLongerLike() {
        StoryHeart heart = new StoryHeart();
        assertFalse(heart.prompt.consume(heart.state, false));
        assertFalse(heart.prompt.consume(heart.state, true));
    }

    @Test
    public void followRequestReplayIsDroppedWhenTheRowIsReboundToAnotherRequester() {
        Object acceptButton = new Object();
        Object requesterA = new Object();
        Object requesterB = new Object();
        List<Boolean> seen = new ArrayList<>();

        ActionConfirm.runConfirmed(acceptButton, Arrays.asList(requesterA), () -> {
            seen.add(ActionConfirm.replayVerdict(acceptButton, Arrays.asList(requesterA)));
            seen.add(ActionConfirm.replayVerdict(acceptButton, Arrays.asList(requesterB)));
        });

        assertEquals(Arrays.asList(true, false), seen);
    }

    @Test
    public void onlyTheAcceptCaseOfAFollowRequestCallbackIsAskedAndOnlyOnce() {
        assertTrue(ActionConfirm.asksFollowRequestCallback(2, 2));
        assertFalse(ActionConfirm.asksFollowRequestCallback(1, 2));
        List<Boolean> seen = new ArrayList<>();
        ActionConfirm.runConfirmed(new Object(), Arrays.asList("arg"),
                () -> seen.add(ActionConfirm.asksFollowRequestCallback(2, 2)));
        assertEquals(Arrays.asList(false), seen);
    }

    @Test
    public void reelLikesWithAStoredReactionAreNotAsked() {
        Object[] plainTap = new Object[10];
        Object[] reaction = new Object[10];
        reaction[8] = "reaction_asset";
        assertFalse(ActionConfirm.isReaction(plainTap));
        assertTrue(ActionConfirm.isReaction(reaction));
    }

    @Test
    public void onlyPullToRefreshIsAskedAmongRefreshReasons() {
        assertTrue(ActionConfirm.isPullToRefresh("PULL_TO_REFRESH"));
        assertFalse(ActionConfirm.isPullToRefresh("AUTO_REFRESH"));
        assertFalse(ActionConfirm.isPullToRefresh("PILL_REFRESH"));
        assertFalse(ActionConfirm.isPullToRefresh(null));
    }

    @Test
    public void likedCommentsAreUnlikedSoNotAsked() {
        assertTrue(ActionConfirm.isLiked("LIKE"));
        assertFalse(ActionConfirm.isLiked("NONE"));
        assertFalse(ActionConfirm.isLiked("DISLIKE"));
        assertFalse(ActionConfirm.isLiked(null));
    }

    private enum Reaction { NONE, LIKE }

    /** Stands in for the like tap lambda and the cached comment preview it updates once it goes on. */
    private static final class CommentLikeTap {
        final Reaction bound;
        boolean previewLiked;
        int previewLikes;
        List<Object> asked;
        Boolean actionSawReplay;

        CommentLikeTap(Reaction bound) {
            this.bound = bound;
        }

        void invoke(Object post) {
            if (!ActionConfirm.commentLikeTapGoesOn(this, bound, post, () -> true, state -> {
                asked = state;
                return true;
            })) {
                return;
            }
            previewLiked = true;
            previewLikes++;
            actionSawReplay = ActionConfirm.isReplaying();
        }
    }

    @Test
    public void cancelledCommentLikeLeavesTheCachedPreviewUnchanged() {
        Object post = new Object();
        CommentLikeTap tap = new CommentLikeTap(Reaction.NONE);

        tap.invoke(post);

        assertEquals(Arrays.asList(Reaction.NONE, post), tap.asked);
        assertFalse(tap.previewLiked);
        assertEquals(0, tap.previewLikes);
        assertNull(tap.actionSawReplay);
    }

    @Test
    public void approvedCommentLikeUpdatesThePreviewOnceAndTheActionIsNotAskedAgain() {
        Object post = new Object();
        CommentLikeTap tap = new CommentLikeTap(Reaction.NONE);
        tap.invoke(post);

        assertTrue(ActionConfirm.runConfirmed(tap, tap.asked, () -> tap.invoke(post)));

        assertTrue(tap.previewLiked);
        assertEquals(1, tap.previewLikes);
        assertEquals(Boolean.TRUE, tap.actionSawReplay);
        assertFalse(ActionConfirm.isReplaying());
    }

    @Test
    public void unlikeTapIsNotAsked() {
        CommentLikeTap tap = new CommentLikeTap(Reaction.LIKE);
        tap.invoke(new Object());
        assertNull(tap.asked);
        assertEquals(Boolean.FALSE, tap.actionSawReplay);
    }

    @Test
    public void commentLikeReplayMatchesOnlyTheCommentAskedAbout() {
        Object comments = new Object();
        Object post = new Object();
        Object noReaction = new Object();
        List<Object> asked = Arrays.asList(noReaction, post, "17900000000000001", null, true);
        List<Boolean> seen = new ArrayList<>();

        ActionConfirm.runConfirmed(comments, asked, () -> {
            seen.add(ActionConfirm.replayVerdict(comments,
                    Arrays.asList(noReaction, post, new String("17900000000000001"), null, true)));
            seen.add(ActionConfirm.replayVerdict(comments, Arrays.asList(noReaction, post, "17900000000000002", null, true)));
        });

        assertEquals(Arrays.asList(true, false), seen);
    }

    @Test
    public void blankCommentsAreNotAsked() {
        assertTrue(ActionConfirm.isBlank(null));
        assertTrue(ActionConfirm.isBlank(" \n "));
        assertFalse(ActionConfirm.isBlank(" nice "));
    }

    @Test
    public void unchangedStateMatchesByValueAndIdentity() {
        Object media = new Object();
        assertTrue(ActionConfirm.sameState(Arrays.asList(2, "alice", "FOLLOW"), Arrays.asList(2, "alice", "FOLLOW")));
        assertTrue(ActionConfirm.sameState(Arrays.asList("nice", media), Arrays.asList(new String("nice"), media)));
        assertTrue(ActionConfirm.sameState(Arrays.asList(false, null), Arrays.asList(false, null)));
    }

    @Test
    public void changedStateDoesNotMatch() {
        assertFalse(ActionConfirm.sameState(Arrays.asList(2, false), Arrays.asList(3, false)));
        assertFalse(ActionConfirm.sameState(Arrays.asList(2, false), Arrays.asList(2, true)));
        assertFalse(ActionConfirm.sameState(Arrays.asList(1, "alice", "FOLLOW"), Arrays.asList(1, "bob", "FOLLOW")));
        assertFalse(ActionConfirm.sameState(Arrays.asList("nice", new Object()), Arrays.asList("nice", new Object())));
        assertFalse(ActionConfirm.sameState(Arrays.asList("nice"), Arrays.asList("nice!")));
        assertFalse(ActionConfirm.sameState(Arrays.asList("a"), Arrays.asList("a", "b")));
        assertFalse(ActionConfirm.sameState(null, Arrays.asList("a")));
    }

    @Test
    public void replayGoesThroughOnlyForItsTargetWhileUnchanged() {
        Object target = new Object();
        Object other = new Object();
        List<Object> asked = Arrays.asList(1, false);
        List<Boolean> seen = new ArrayList<>();

        assertNull(ActionConfirm.replayVerdict(target, asked));
        ActionConfirm.runConfirmed(target, asked, () -> {
            seen.add(ActionConfirm.replayVerdict(target, Arrays.asList(1, false)));
            seen.add(ActionConfirm.replayVerdict(target, Arrays.asList(2, false)));
            seen.add(ActionConfirm.replayVerdict(other, asked));
            seen.add(ActionConfirm.replayVerdict(null, asked));
        });

        assertEquals(Arrays.asList(true, false, null, null), seen);
        assertNull(ActionConfirm.replayVerdict(target, asked));
    }

    @Test
    public void reelsRefreshReplayRequiresBothOriginalFlagsInOrder() {
        Object refresh = new Object();
        List<Object> asked = Arrays.asList(true, false);
        List<Boolean> allowed = new ArrayList<>();
        assertTrue(ActionConfirm.runConfirmed(refresh, asked, () ->
                allowed.add(ActionConfirm.allowReelsRefresh(refresh, true, false, null, "refresh"))));
        assertFalse(ActionConfirm.runConfirmed(refresh, asked, () ->
                allowed.add(ActionConfirm.allowReelsRefresh(refresh, false, true, null, "refresh"))));
        assertFalse(ActionConfirm.runConfirmed(refresh, asked, () ->
                allowed.add(ActionConfirm.allowReelsRefresh(refresh, true, true, null, "refresh"))));
        assertEquals(Arrays.asList(true, false, false), allowed);
    }

    @Test
    public void replayEndsWhenItFails() {
        Object target = new Object();
        List<Object> asked = Arrays.asList("nice");
        ActionConfirm.runConfirmed(target, asked, () -> {
            throw new IllegalStateException("rerun failed");
        });
        assertNull(ActionConfirm.replayVerdict(target, asked));
    }
}
