/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.confirm;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Rect;
import android.os.Bundle;
import android.view.GestureDetector;
import android.view.MotionEvent;
import android.view.View;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

import app.morphe.extension.instagram.patches.dm.voice.VoiceUpload;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;

/**
 * Asks before a like, follow, unfollow, repost, comment, reaction, call, follow request approval, pull to
 * refresh, disappearing messages switch, chat reaction, voice message, new group chat, chat message or Instant video goes through. Every entry point runs on the main thread from
 * Instagram's own click, gesture and refresh handlers. Most allow the action to run on failure;
 * an enabled Story heart confirmation rejects clicks it cannot verify or ask about.
 */
@SuppressWarnings("unused")
public final class ActionConfirm {
    static final String LIKE = "like";
    static final String FOLLOW = "follow";
    static final String REPOST = "repost";
    static final String COMMENT = "comment";
    static final String UNFOLLOW = "unfollow";
    static final String WITHDRAW = "withdraw";
    static final String REACTION = "reaction";
    static final String CALL = "call";
    static final String FOLLOW_REQUEST = "follow_request";
    static final String FOLLOW_REQUEST_DELETE = "follow_request_delete";
    static final String REFRESH = "refresh";
    static final String DISAPPEARING = "disappearing";
    static final String INSTANT_VIDEO = "instant_video";
    static final String VOICE = "voice";
    // Values of the chat actions selection; it also lists REACTION and VOICE.
    static final String VANISH = "vanish";
    static final String GROUP = "group";
    static final String MESSAGE = "message";
    // Double tap like surfaces, as stored in confirm_double_tap_like.
    static final String POSTS = "posts";
    static final String REELS = "reels";

    // Set only while an approved action runs again: what it was about, and how it looked when asked.
    private static Object pendingToken;
    private static List<Object> pendingState;
    private static final WeakHashMap<View, String> followNames = new WeakHashMap<>();
    // The account id each follow button was last bound to.
    private static final WeakHashMap<View, String> followAccounts = new WeakHashMap<>();
    // Set when the running replay was dropped because what it was about changed.
    private static boolean pendingDropped;
    // Counts click listener changes, so a rebound button no longer matches an earlier prompt.
    private static final WeakHashMap<View, Integer> bindCounts = new WeakHashMap<>();
    private static int repostsUfiId;
    private static int followRequestAcceptId;
    private static int followRequestDeleteId;
    private static volatile StoryLikePrompt storyLikePrompt;
    private static final List<ReelLikeOrigin> pendingReelLikes = new CopyOnWriteArrayList<>();

    private ActionConfirm() {
    }

    /** From the follow button's click; {@code textType} is the label it shows. */
    public static boolean allowFollowClick(View button, Object textType) {
        try {
            String type = textType instanceof Enum ? ((Enum<?>) textType).name() : null;
            String name = followNames.get(button);
            List<Object> state = followState(followAccounts.get(button), bindCount(button), name, type);
            Boolean replay = replayVerdict(button, state);
            if (replay != null) return replay;
            if (!isFollow(type) || !Pref.confirmFollow()) return true;
            String title = name == null || name.isEmpty()
                    ? str("spookd_confirm_follow_title") : str("spookd_confirm_follow_user_title", name);
            return !ask(button, FOLLOW, title, button, state, button::performClick);
        } catch (Throwable t) {
            Logger.printException(() -> "allowFollowClick failure", t);
            return true;
        }
    }

    /** From the follow button's bind, before {@link #rememberFollowName}: the account id its helper holds. */
    public static void rememberFollowAccount(View button, String userId) {
        try {
            followAccounts.put(button, userId);
        } catch (Throwable t) {
            Logger.printException(() -> "rememberFollowAccount failure", t);
        }
    }

    /**
     * What a follow approval is about: the account when known, so a rebind for the same account keeps
     * it (the feed rebinds its headers while the dialog is open), else the bind count.
     */
    static List<Object> followState(String account, int bindCount, String name, String textType) {
        return Arrays.asList(account != null ? account : bindCount, name, textType);
    }

    /** From the follow button's bind; {@code name} is the account it follows. */
    public static void rememberFollowName(View button, Object status, Object session, String name) {
        try {
            followNames.put(button, name);
        } catch (Throwable t) {
            Logger.printException(() -> "rememberFollowName failure", t);
        }
    }

    /** From a confirmed button's setOnClickListener, which Instagram calls on every bind. */
    public static void onClickListenerSet(View button) {
        try {
            // Counts only tell a prompt from a later bind, so none are needed while nothing can ask.
            if (bindCounts.isEmpty() && !Pref.confirmFollow() && !Pref.confirmRepost() && !Pref.confirmStoryLike()) return;
            bindCounts.put(button, bindCount(button) + 1);
        } catch (Throwable t) {
            Logger.printException(() -> "onClickListenerSet failure", t);
        }
    }

    /** Every feed heart reaches this boundary after interception and before optimistic state. */
    public static boolean allowCapturedFeedLike(Object[] refs) {
        return CapturedPostConfirm.allowFeedLike(refs);
    }

    public static Object capturedFeedState(Object original) {
        return CapturedPostConfirm.feedState(original);
    }

    public static void requireCapturedPostStillValid(Object target) {
        CapturedPostConfirm.requireStillValid(target);
    }

    public static void stageFeedAccessibility(Object event) {
        CapturedPostConfirm.stageAccessibility(event);
    }

    public static void clearFeedAccessibility() {
        CapturedPostConfirm.clearAccessibility();
    }

    static boolean askCapturedPost(String action, String title, String target, CapturedPostConfirm.Pending pending) {
        Activity activity = Utils.getActivity();
        if (activity == null || activity.isFinishing()) return false;
        AlertDialog dialog = new AlertDialog.Builder(InstagramPreferenceStyle.dialogContext(activity))
                .setTitle(title)
                .setMessage(target)
                .setNegativeButton(str("spookd_cancel"), null)
                .setPositiveButton(str("spookd_confirm_" + action + "_action"), (shown, which) -> {
                    if (!((AlertDialog) shown).isShowing()) return;
                    try {
                        if (!pending.approve()) Utils.showToastShort(str("spookd_confirm_not_done"));
                    } catch (Throwable t) {
                        Logger.printException(() -> "Captured post continuation failed", t);
                        Utils.showToastShort(str("spookd_confirm_not_done"));
                    }
                }).create();
        Application application = activity.getApplication();
        CloseOnPause closeOnPause = new CloseOnPause(activity, dialog);
        application.registerActivityLifecycleCallbacks(closeOnPause);
        dialog.setOnDismissListener(shown -> {
            pending.cancel();
            application.unregisterActivityLifecycleCallbacks(closeOnPause);
        });
        try {
            dialog.show();
            return true;
        } catch (RuntimeException e) {
            pending.cancel();
            application.unregisterActivityLifecycleCallbacks(closeOnPause);
            throw e;
        }
    }

    /** From the Reel heart handler after the native guards, before any optimistic like or request. */
    public static boolean allowReelLike(Object[] refs, boolean enabled, boolean liked, Class<?> owner, String name) {
        View view = (View) refs[1];
        boolean replaying = view != null && pendingToken == view;
        try {
            if (!replaying && (!reelLikeNeedsConfirmation(refs, enabled, liked) || !Pref.confirmLike())) return true;
            ReelLikeOrigin origin = reelLikeOrigin(view, refs, enabled, liked);
            if (replaying) {
                return Boolean.TRUE.equals(reelLikeReplay(view, origin == null ? null : origin.state,
                        () -> Pref.confirmLike() && reelLikeStillUnliked(owner, refs)));
            }
            return holdReelLike(origin, () -> {
                Object[] args = Arrays.copyOfRange(refs, 1, refs.length + 2);
                args[args.length - 2] = enabled;
                args[args.length - 1] = liked;
                return askReelLike(view, origin, invoker(owner, name, refs[0], args));
            }, ActionConfirm::reelLikeNotDone);
        } catch (Throwable t) {
            Logger.printException(() -> "allowReelLike failure", t);
            if (replaying) pendingDropped = true;
            else reelLikeNotDone();
            return false;
        }
    }

    static boolean holdReelLike(ReelLikeOrigin origin, Callable<Boolean> prompt, Runnable notDone) {
        try {
            if (origin != null && prompt.call()) return false;
        } catch (Exception e) {
            Logger.printException(() -> "Reel like prompt failed", e);
        }
        notDone.run();
        return false;
    }

    private static void reelLikeNotDone() {
        Utils.showToastShort(str("spookd_confirm_not_done"));
    }

    private static boolean askReelLike(View view, ReelLikeOrigin origin, Runnable rerun) {
        Runnable close = once(() -> {
            origin.invalidated = true;
            pendingReelLikes.remove(origin);
            view.removeOnAttachStateChangeListener(origin);
        });
        boolean shown = false;
        try {
            view.addOnAttachStateChangeListener(origin);
            pendingReelLikes.add(origin);
            shown = ask(view, LIKE, str("spookd_confirm_like_title"), view, origin.state, once(() -> {
                try {
                    origin.replay(rerun);
                } finally {
                    close.run();
                }
            }), close);
            return shown;
        } finally {
            if (!shown) close.run();
        }
    }

    /** Stock Litho mount and unmount. Only an outstanding Reel heart can be invalidated. */
    public static void onReelLikeBindingChanged(Object view) {
        if (pendingReelLikes.isEmpty()) return;
        for (ReelLikeOrigin origin : pendingReelLikes) origin.bindingChanged(view);
    }

    /** Stock Litho memoized Function1 can change underneath the same mounted listener. */
    public static void onReelLikeDelegateChanged(Object holder, Object tap) {
        if (pendingReelLikes.isEmpty()) return;
        for (ReelLikeOrigin origin : pendingReelLikes) origin.delegateChanged(holder, tap);
    }

    static final class ReelLikeOrigin implements View.OnAttachStateChangeListener {
        final Object view;
        final Object holder;
        final Object tap;
        final List<Object> state;
        private volatile boolean invalidated;

        ReelLikeOrigin(Object view, Object holder, Object tap, List<Object> state) {
            this.view = view;
            this.holder = holder;
            this.tap = tap;
            this.state = state;
        }

        void bindingChanged(Object view) {
            if (this.view == view) invalidated = true;
        }

        void delegateChanged(Object holder, Object tap) {
            if (this.holder == holder && this.tap != tap) invalidated = true;
        }

        void replay(Runnable rerun) {
            if (invalidated) pendingDropped = true;
            else rerun.run();
        }

        @Override
        public void onViewAttachedToWindow(View view) {
        }

        @Override
        public void onViewDetachedFromWindow(View view) {
            invalidated = true;
        }
    }

    static boolean reelLikeNeedsConfirmation(Object[] refs, boolean enabled, boolean liked) {
        return enabled && !liked && !isReaction(refs);
    }

    static Boolean reelLikeReplay(Object view, List<Object> live, BooleanSupplier stillUnliked) {
        Boolean replay = replayVerdict(view, live);
        if (Boolean.TRUE.equals(replay) && !stillUnliked.getAsBoolean()) {
            pendingDropped = true;
            return false;
        }
        return replay;
    }

    private static boolean reelLikeStillUnliked(Class<?> owner, Object[] refs) {
        try {
            return Boolean.TRUE.equals(owner.getMethod("spookdReelLikeStillUnliked", refs[2].getClass())
                    .invoke(refs[0], refs[2]));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Read the click delegate the mounted heart uses now; its memoized wrapper can keep its identity on rebind. */
    private static ReelLikeOrigin reelLikeOrigin(View view, Object[] refs, boolean enabled, boolean liked)
            throws ReflectiveOperationException {
        if (view == null || !view.isAttachedToWindow() || !view.getGlobalVisibleRect(new Rect())) return null;
        Activity activity = activityFromContext(view.getContext());
        Object window = view.getWindowToken();
        if (activity == null || activity.isFinishing() || activity.isDestroyed() || window == null) return null;

        Object node = view.getTag(idOf(view, "component_node_info"));
        Object event = reelStockField(node, "A0K");
        if (!reelStockType(event, "X.03m5")) return null;
        Object callback = reelStockField(event, "A00");
        if (reelStockType(callback, "X.0KRm") && Integer.valueOf(0x2b).equals(reelStockField(callback, "$t"))) {
            callback = reelStockField(callback, "A00");
        }
        if (!reelStockType(callback, "X.03g2")) return null;
        Object holder = reelStockField(callback, "A00");
        Object tap = reelStockField(holder, "A00");
        if (!reelStockType(tap, "X.0KWA") || !Integer.valueOf(0x42).equals(reelStockField(tap, "$t"))) return null;

        Object component = reelStockField(tap, "A00");
        Object model = reelStockField(component, "A03");
        Object clip = reelStockField(model, "A00");
        Object media = reelStockField(clip, "A0g");
        Object session = reelStockField(component, "A02");
        Object handler = reelStockField(component, "A04");
        if (reelStockType(handler, "X.0Dkq")) handler = reelStockField(handler, "A00");
        if (reelStockType(handler, "X.0Phz")) handler = reelStockField(handler, "A00");
        if (media == null || session == null || handler != refs[0] || clip != refs[2]
                || reelStockField(model, "A01") != refs[3] || reelStockField(component, "A0A") != refs[9]
                || reelStockField(handler, "A05") != session || !Boolean.valueOf(enabled).equals(reelStockField(model, "A03"))
                || !Boolean.valueOf(liked).equals(reelStockField(model, "A04"))) return null;
        String account = CapturedPostConfirm.accountId(session);
        if (!CapturedPostConfirm.currentAccount(session, account)) return null;
        return new ReelLikeOrigin(view, holder, tap,
                Arrays.asList(activity, window, node, event, holder, tap, handler, session, account, clip, media, model, enabled, liked));
    }

    private static boolean reelStockType(Object value, String name) {
        return value != null && value.getClass().getName().equals(name);
    }

    private static Object reelStockField(Object value, String name) throws ReflectiveOperationException {
        return value == null ? null : value.getClass().getField(name).get(value);
    }

    public static boolean deferRepostOptimistic(String undoId) {
        return CapturedPostConfirm.deferRepostOptimistic(undoId);
    }

    /** Both plain repost paths supply their original optimistic callback and fixed native arguments. */
    public static void performCapturedRepost(Object[] refs, int last, Object optimistic) {
        CapturedPostConfirm.performRepost(refs, last, optimistic);
    }

    public static Object capturedRepostRequest() {
        return CapturedPostConfirm.takeRepostRequest();
    }

    /** From the classic comment box's static post method, with the text and post it holds. */
    public static boolean allowComment(Object composer, CharSequence text, Object media, Class<?> owner, String name) {
        try {
            List<Object> state = Arrays.asList(text == null ? null : text.toString(), media);
            Boolean replay = replayVerdict(composer, state);
            if (replay != null) return replay;
            if (composer == null || isBlank(text) || !Pref.confirmComment()) return true;
            return !ask(null, COMMENT, str("spookd_confirm_comment_title"), composer, state,
                    invoker(owner, name, null, new Object[]{composer}));
        } catch (Throwable t) {
            Logger.printException(() -> "allowComment failure", t);
            return true;
        }
    }

    /**
     * From the comment sheet's static send, before it touches the composer; {@code refs} holds its
     * reference arguments: the activity, the composer, the text at 9 and the post holder at 8.
     */
    public static boolean allowCommentSend(Object[] refs, boolean last, Class<?> owner, String name) {
        try {
            Object composer = refs[1];
            Object text = refs[9];
            List<Object> state = Arrays.asList(text, refs[8]);
            Boolean replay = replayVerdict(composer, state);
            if (replay != null) return replay;
            if (composer == null || !(text instanceof String) || isBlank((String) text) || !Pref.confirmComment()) return true;
            Object[] args = Arrays.copyOf(refs, refs.length + 1);
            args[refs.length] = last;
            Runnable send = invoker(owner, name, null, args);
            Activity activity = refs[0] instanceof Activity ? (Activity) refs[0] : null;
            return !ask(null, COMMENT, str("spookd_confirm_comment_title"), composer, state, () -> {
                if (activity == null || !activity.isFinishing()) send.run();
            });
        } catch (Throwable t) {
            Logger.printException(() -> "allowCommentSend failure", t);
            return true;
        }
    }

    /** From the follow button's click handler, once it knows the account's follow status and privacy. */
    public static boolean allowUnfollow(Object[] refs, Object status, Object privacy, String name) {
        try {
            Object controller = refs[2];
            List<Object> state = Arrays.asList(status, privacy);
            Boolean replay = replayVerdict(controller, state);
            if (replay != null) return replay;
            String action = unfollowAction(enumName(status), enumName(privacy));
            if (controller == null || action == null || !Pref.confirmUnfollow()) return true;
            return !ask(null, action, str("spookd_confirm_" + action + "_title"), controller, state,
                    invoker(controller.getClass(), name, null, refs));
        } catch (Throwable t) {
            Logger.printException(() -> "allowUnfollow failure", t);
            return true;
        }
    }

    /** From the bouncy UFI button's click; the feed repost button is identified by its resource ID. */
    public static boolean allowUfiClick(View button) {
        try {
            if (repostsUfiId == 0) repostsUfiId = idOf(button, "reposts_ufi_icon");
            if (button.getId() != repostsUfiId) return true;
            List<Object> state = Arrays.asList(bindCount(button), button.isSelected(), null);
            Boolean replay = replayVerdict(button, state);
            if (replay != null) return replay;
            if (button.isSelected() || !Pref.confirmRepost()) return true;
            return !ask(button, REPOST, str("spookd_confirm_repost_title"), button, state, button::performClick);
        } catch (Throwable t) {
            Logger.printException(() -> "allowUfiClick failure", t);
            return true;
        }
    }

    public static boolean shouldCheckStoryLikeClick() {
        try {
            return pendingToken instanceof StoryLikePrompt || Pref.confirmStoryLike();
        } catch (Throwable t) {
            Logger.printException(() -> "shouldCheckStoryLikeClick failure", t);
            return true;
        }
    }

    /** From the concrete heart listener, before it changes the button or calls its presenter. */
    public static boolean allowStoryLikeClick(View button, View.OnClickListener listener, Object component,
                                              Object presenter, Object session, Object viewModel, Object item,
                                              Object displayedItem, boolean presenterLiked) {
        Supplier<StoryLikeAction> action = () -> storyLikeAction(button.isAttachedToWindow(), button.isSelected(),
                presenterLiked, session, viewModel, item, displayedItem);
        StoryLikePrompt replay = pendingToken instanceof StoryLikePrompt ? (StoryLikePrompt) pendingToken : null;
        if (replay == null || !replay.isOrigin(button, listener)) {
            return initialStoryLikeClickGoesOn(Pref::confirmStoryLike, action,
                    () -> showStoryLikePrompt(button, listener, component, presenter, session, viewModel, item),
                    ActionConfirm::storyLikeNotDone);
        }
        try {
            List<Object> state = Arrays.asList(component, presenter, session, viewModel, item, bindCount(button), button.isSelected());
            if (replay.consume(state, Pref.confirmStoryLike() && action.get() == StoryLikeAction.LIKE)) return true;
        } catch (Throwable t) {
            Logger.printException(() -> "Story like replay check failed", t);
        }
        pendingDropped = true;
        return false;
    }

    enum StoryLikeAction { LIKE, UNLIKE, UNKNOWN }

    static StoryLikeAction storyLikeAction(boolean attached, boolean selected, boolean presenterLiked,
                                           Object session, Object viewModel, Object item, Object displayedItem) {
        if (!attached || session == null || viewModel == null || item == null || item != displayedItem) {
            return StoryLikeAction.UNKNOWN;
        }
        if (!presenterLiked) return StoryLikeAction.LIKE;
        // An unselected heart can take the native like-only animation or callback path.
        return selected ? StoryLikeAction.UNLIKE : StoryLikeAction.UNKNOWN;
    }

    static boolean initialStoryLikeClickGoesOn(BooleanSupplier enabled, Supplier<StoryLikeAction> action,
                                                BooleanSupplier showPrompt, Runnable notDone) {
        try {
            if (!enabled.getAsBoolean()) return true;
            StoryLikeAction current = action.get();
            if (current == StoryLikeAction.UNLIKE) return true;
            if (current == StoryLikeAction.LIKE && showPrompt.getAsBoolean()) return false;
        } catch (Throwable t) {
            Logger.printException(() -> "Story like confirmation failed", t);
        }
        notDone.run();
        return false;
    }

    private static void storyLikeNotDone() {
        try {
            Utils.showToastShort(str("spookd_confirm_not_done"));
        } catch (Throwable t) {
            Logger.printException(() -> "Story like feedback failed", t);
        }
    }

    private static boolean showStoryLikePrompt(View button, View.OnClickListener listener, Object component,
                                               Object presenter, Object session, Object viewModel, Object item) {
        int binding = bindCount(button);
        List<Object> state = Arrays.asList(component, presenter, session, viewModel, item, binding, button.isSelected());
        StoryLikePrompt prompt = new StoryLikePrompt(button, listener, component, presenter, state);
        bindCounts.put(button, binding);
        storyLikePrompt = prompt;
        Runnable close = () -> {
            if (storyLikePrompt == prompt) storyLikePrompt = null;
            button.removeOnAttachStateChangeListener(prompt);
        };
        boolean shown = false;
        try {
            button.addOnAttachStateChangeListener(prompt);
            shown = ask(button, LIKE, str("spookd_confirm_story_like_title"), prompt, state, () -> {
                try {
                    if (storyLikePrompt == prompt && !prompt.invalidated && binding == bindCount(button)
                            && button.isShown() && button.isEnabled()) {
                        // The view's native wrapper already ran for the tap; replay its original listener only.
                        listener.onClick(button);
                    }
                    if (!prompt.consumed) pendingDropped = true;
                } finally {
                    close.run();
                }
            }, close);
            return shown;
        } finally {
            if (!shown) close.run();
        }
    }

    public static void onStoryLikeRebind(Object source) {
        StoryLikePrompt prompt = storyLikePrompt;
        if (prompt != null) prompt.rebind(source);
    }

    static final class StoryLikePrompt implements View.OnAttachStateChangeListener {
        private final Object button;
        private final Object listener;
        private final Object component;
        private final Object presenter;
        private final List<Object> state;
        private volatile boolean invalidated;
        private boolean consumed;

        StoryLikePrompt(Object button, Object listener, Object component, Object presenter, List<Object> state) {
            this.button = button;
            this.listener = listener;
            this.component = component;
            this.presenter = presenter;
            this.state = state;
        }

        boolean isOrigin(Object button, Object listener) {
            return this.button == button && this.listener == listener;
        }

        void rebind(Object source) {
            if (source == component || source == presenter) invalidated = true;
        }

        boolean consume(List<Object> now, boolean canLike) {
            if (consumed) return false;
            consumed = true;
            return !invalidated && canLike && sameState(state, now);
        }

        @Override public void onViewAttachedToWindow(View view) { }
        @Override public void onViewDetachedFromWindow(View view) { invalidated = true; }
    }

    /** From the story reply bar's quick reaction send; {@code refs} holds the handler and its six arguments. */
    public static boolean allowStoryReaction(Object[] refs, Class<?> owner, String name) {
        try {
            Object emoji = refs[5];
            List<Object> state = Arrays.asList(emoji, refs[4]);
            Boolean replay = replayVerdict(refs[0], state);
            if (replay != null) return replay;
            if (refs[0] == null || !(emoji instanceof String) || ((String) emoji).isEmpty() || !Pref.confirmStoryLike()) return true;
            return !ask(null, REACTION, str("spookd_confirm_reaction_title", emoji), refs[0], state,
                    invoker(owner, name, refs[0], Arrays.copyOfRange(refs, 1, refs.length)));
        } catch (Throwable t) {
            Logger.printException(() -> "allowStoryReaction failure", t);
            return true;
        }
    }

    /** From the chat header's static button click; {@code refs} holds the view, the button and the header. */
    public static boolean allowCall(Object[] refs, Object type, Class<?> owner, String name) {
        try {
            View view = (View) refs[0];
            List<Object> state = Arrays.asList(type);
            Boolean replay = replayVerdict(view, state);
            if (replay != null) return replay;
            String title = callTitle(enumName(type));
            if (view == null || title == null || !Pref.confirmCall()) return true;
            return !ask(view, CALL, str(title), view, state, invoker(owner, name, null, refs));
        } catch (Throwable t) {
            Logger.printException(() -> "allowCall failure", t);
            return true;
        }
    }

    /**
     * From the follow requests list's row click; only its Accept and Delete buttons are asked. Each bind installs
     * a new {@code listener} holding its requester, so a recycled row no longer matches the prompt.
     */
    public static boolean allowFollowRequestClick(View button, Object listener) {
        try {
            if (followRequestAcceptId == 0) followRequestAcceptId = idOf(button, "row_requested_user_accept");
            if (followRequestDeleteId == 0) followRequestDeleteId = idOf(button, "row_requested_user_ignore");
            String action = followRequestAction(button.getId(), followRequestAcceptId, followRequestDeleteId);
            if (action == null) return true;
            List<Object> state = Arrays.asList(listener);
            Boolean replay = replayVerdict(button, state);
            if (replay != null) return replay;
            if (!Pref.confirmFollowRequest()) return true;
            return !ask(button, action, str("spookd_confirm_" + action + "_title"), button, state, button::performClick);
        } catch (Throwable t) {
            Logger.printException(() -> "allowFollowRequestClick failure", t);
            return true;
        }
    }

    /** What a follow requests list button asks, or null for its other buttons. */
    static String followRequestAction(int id, int acceptId, int deleteId) {
        if (id == acceptId) return FOLLOW_REQUEST;
        return id == deleteId ? FOLLOW_REQUEST_DELETE : null;
    }

    /**
     * From a callback that accepts a follow request and then raises cached counts itself; it runs for
     * every {@code callCase} of its class, and only {@code acceptCase} is asked.
     */
    public static boolean allowFollowRequestCallback(Object callback, int callCase, int acceptCase, Object arg, String name) {
        try {
            List<Object> state = Arrays.asList(arg);
            Boolean replay = replayVerdict(callback, state);
            if (replay != null) return replay;
            if (callback == null || !asksFollowRequestCallback(callCase, acceptCase) || !Pref.confirmFollowRequest()) return true;
            return !ask(null, FOLLOW_REQUEST, str("spookd_confirm_follow_request_title"), callback, state,
                    invoker(callback.getClass(), name, callback, new Object[]{arg}));
        } catch (Throwable t) {
            Logger.printException(() -> "allowFollowRequestCallback failure", t);
            return true;
        }
    }

    /** Whether a follow request callback case is asked: its accept case, unless an approved action replays. */
    static boolean asksFollowRequestCallback(int callCase, int acceptCase) {
        return callCase == acceptCase && pendingToken == null;
    }

    /** From the static accept of a follow request; {@code refs} holds the activity and the next four arguments. */
    public static boolean allowFollowRequest(Object[] refs, boolean last, Class<?> owner, String name) {
        try {
            // An approved replay, such as the requests list's Accept button, was asked already.
            if (pendingToken != null || !Pref.confirmFollowRequest()) return true;
            Object[] args = Arrays.copyOf(refs, refs.length + 1);
            args[refs.length] = last;
            Runnable accept = invoker(owner, name, null, args);
            Activity activity = refs[0] instanceof Activity ? (Activity) refs[0] : null;
            return !ask(null, FOLLOW_REQUEST, str("spookd_confirm_follow_request_title"), refs[4], Arrays.asList(refs[4]), () -> {
                if (activity == null || !activity.isFinishing()) accept.run();
            });
        } catch (Throwable t) {
            Logger.printException(() -> "allowFollowRequest failure", t);
            return true;
        }
    }

    /**
     * From Home's refresh with a reason, on the main thread; only a pull to refresh is asked. On cancel
     * {@code loading}, the spinner Instagram itself sets, stops loading.
     */
    public static boolean allowFeedRefresh(Object feed, Object reason, Object loading, String name) {
        try {
            List<Object> state = Arrays.asList(reason);
            Boolean replay = replayVerdict(feed, state);
            if (replay != null) return replay;
            if (feed == null || !isPullToRefresh(enumName(reason)) || !Pref.confirmRefresh()) return true;
            return !ask(null, REFRESH, str("spookd_confirm_refresh_title"), feed, state,
                    invoker(feed.getClass(), name, feed, new Object[]{reason}),
                    publicCall(loading, "setIsLoading", new Class<?>[]{boolean.class}, false));
        } catch (Throwable t) {
            Logger.printException(() -> "allowFeedRefresh failure", t);
            return true;
        }
    }

    static boolean isPullToRefresh(String reason) {
        return "PULL_TO_REFRESH".equals(reason);
    }

    /**
     * From Reels' refresh, on the main thread; {@code pull} is true for a pull to refresh, the only one
     * asked. On cancel {@code stopSpinner}, which Instagram runs itself when refreshes come too fast, runs.
     */
    public static boolean allowReelsRefresh(Object refresh, boolean pull, boolean refreshOption, Object stopSpinner, String name) {
        try {
            List<Object> state = Arrays.asList(pull, refreshOption);
            Boolean replay = replayVerdict(refresh, state);
            if (replay != null) return replay;
            if (refresh == null || !pull || !Pref.confirmRefresh()) return true;
            return !ask(null, REFRESH, str("spookd_confirm_refresh_title"), refresh, state,
                    invoker(refresh.getClass(), name, refresh, state.toArray()),
                    publicCall(stopSpinner, "invoke", new Class<?>[0]));
        } catch (Throwable t) {
            Logger.printException(() -> "allowReelsRefresh failure", t);
            return true;
        }
    }

    /**
     * From the inbox's pull-to-refresh runnable, on the main thread. On cancel {@code stopSpinner},
     * which Instagram posts itself when refreshes come too fast, runs.
     */
    public static boolean allowInboxRefresh(Runnable refresh, Runnable stopSpinner) {
        try {
            List<Object> state = Collections.emptyList();
            Boolean replay = replayVerdict(refresh, state);
            if (replay != null) return replay;
            if (refresh == null || !Pref.confirmRefresh()) return true;
            return !ask(null, REFRESH, str("spookd_confirm_refresh_title"), refresh, state, refresh::run, stopSpinner);
        } catch (Throwable t) {
            Logger.printException(() -> "allowInboxRefresh failure", t);
            return true;
        }
    }

    /**
     * From the comment list's like action, which only queues the change; {@code refs} holds the list,
     * the comment's current reaction, the post, the comment id and a String. Unliking is not asked.
     */
    public static boolean allowCommentLike(Object[] refs, boolean last, String name) {
        try {
            Object comments = refs[0];
            // The comment id makes a replay match only the comment that was asked about.
            List<Object> state = Arrays.asList(refs[1], refs[2], refs[3], refs[4], last);
            Boolean replay = replayVerdict(comments, state);
            if (replay != null) return replay;
            // The like tap that led here was asked already and is replaying.
            if (isReplaying()) return true;
            if (comments == null || isLiked(enumName(refs[1])) || !Pref.confirmCommentLike()) return true;
            Object[] args = Arrays.copyOfRange(refs, 1, refs.length + 1);
            args[args.length - 1] = last;
            return !ask(null, LIKE, str("spookd_confirm_comment_like_title"), comments, state,
                    invoker(comments.getClass(), name, comments, args));
        } catch (Throwable t) {
            Logger.printException(() -> "allowCommentLike failure", t);
            return true;
        }
    }

    static boolean isLiked(String reaction) {
        return "LIKE".equals(reaction);
    }

    /**
     * From the comment like button's tap lambda, before it updates the post's cached comment previews and
     * calls the like action. It runs for every {@code callCase} of its class; case 1 is the like tap.
     * {@code reaction} is the comment's reaction when its row was bound, and the lambda holds the comment
     * id, so a replay reaches only the comment that was asked about.
     */
    public static boolean allowCommentLikeTap(Object tap, int callCase, Object reaction, Object post, String name) {
        if (callCase != 1) return true;
        try {
            Runnable rerun = () -> {
                try {
                    invoker(tap.getClass(), name, tap, new Object[]{post}).run();
                } catch (NoSuchMethodException e) {
                    throw new RuntimeException(e);
                }
            };
            return commentLikeTapGoesOn(tap, reaction, post, Pref::confirmCommentLike,
                    state -> ask(null, LIKE, str("spookd_confirm_comment_like_title"), tap, state, rerun));
        } catch (Throwable t) {
            Logger.printException(() -> "allowCommentLikeTap failure", t);
            return true;
        }
    }

    /** Whether a comment like tap goes on now; {@code shown} shows the prompt and is true when it did. */
    static boolean commentLikeTapGoesOn(Object tap, Object reaction, Object post, BooleanSupplier enabled,
                                        Predicate<List<Object>> shown) {
        List<Object> state = Arrays.asList(reaction, post);
        Boolean replay = replayVerdict(tap, state);
        if (replay != null) return replay;
        if (tap == null || isLiked(enumName(reaction)) || !enabled.getAsBoolean()) return true;
        return !shown.test(state);
    }

    /** From a post's double tap, on the main thread, before Instagram likes the post. */
    public static boolean allowPostDoubleTap(GestureDetector.OnDoubleTapListener listener, MotionEvent event) {
        return allowDoubleTapLike(listener, event, POSTS, Pref::disableDoubleTapPost, "spookd_confirm_like_title");
    }

    /** From a Reel's double tap, on the main thread, before Instagram likes the Reel. */
    public static boolean allowReelDoubleTap(GestureDetector.OnDoubleTapListener listener, MotionEvent event) {
        return allowDoubleTapLike(listener, event, REELS, Pref::disableDoubleTapReel, "spookd_confirm_reel_like_title");
    }

    /**
     * Asks before a double tap like; approval replays the tap on {@code listener}. Double taps only like, so
     * none of them undoes a like. {@code disabled} is the surface's Disable double tap like switch.
     */
    private static boolean allowDoubleTapLike(GestureDetector.OnDoubleTapListener listener, MotionEvent event,
                                              String surface, BooleanSupplier disabled, String title) {
        try {
            List<Object> state = Collections.emptyList();
            Boolean replay = replayVerdict(listener, state);
            if (replay != null) return replay;
            if (listener == null || event == null || !asksDoubleTap(Pref.confirmDoubleTapLike(), surface,
                    () -> SettingsStatus.disableDoubleTapLike && disabled.getAsBoolean())) {
                return true;
            }
            // Instagram recycles the gesture's event once the tap is handled.
            MotionEvent tap = MotionEvent.obtain(event);
            Runnable recycle = once(tap::recycle);
            try {
                boolean shown = ask(null, LIKE, str(title), listener, state, () -> {
                    try {
                        listener.onDoubleTap(tap);
                    } finally {
                        recycle.run();
                    }
                }, recycle);
                if (!shown) recycle.run();
                return !shown;
            } catch (Throwable t) {
                recycle.run();
                throw t;
            }
        } catch (Throwable t) {
            Logger.printException(() -> "allowDoubleTapLike failure", t);
            return true;
        }
    }

    /** {@code action} the first time the result runs, nothing after. */
    static Runnable once(Runnable action) {
        boolean[] ran = {false};
        return () -> {
            if (ran[0]) return;
            ran[0] = true;
            action.run();
        };
    }

    /** Whether a double tap on {@code surface} is asked; a disabled double tap like does nothing, so it is not. */
    static boolean asksDoubleTap(Set<String> confirmed, String surface, BooleanSupplier disabled) {
        return confirmed.contains(surface) && !disabled.getAsBoolean();
    }

    /** Whether an approved action is running again right now. */
    static boolean isReplaying() {
        return pendingToken != null;
    }

    /**
     * From a chat's swipe-up switch of disappearing messages, on the main thread, which turns them on or
     * off. Each chat screen has its own {@code chat} controller, so a replay cannot reach another chat.
     */
    public static boolean allowDisappearingMessagesSwitch(Object chat, String name) {
        try {
            List<Object> state = Collections.emptyList();
            Boolean replay = replayVerdict(chat, state);
            if (replay != null) return replay;
            if (chat == null || !Pref.confirmDmActionsOn().contains(VANISH)) return true;
            return !ask(null, DISAPPEARING, str("spookd_confirm_disappearing_title"), chat, state,
                    invoker(chat.getClass(), name, chat, new Object[0]));
        } catch (Throwable t) {
            Logger.printException(() -> "allowDisappearingMessagesSwitch failure", t);
            return true;
        }
    }

    /** From the common double-tap and emoji-picker dispatcher, before Instagram changes the message. */
    public static boolean allowDmReaction(Object[] refs, boolean remove, boolean go, Class<?> messageType, String name) {
        Object requester = refs[0];
        boolean replaying = requester != null && requester == pendingToken;
        boolean checking = replaying;
        try {
            if (!replaying && (remove || !go || refs[2] == null || !Pref.confirmDmActionsOn().contains(REACTION))) {
                return true;
            }
            checking = true;
            Class<?> owner = requester.getClass();
            Object[] binding = (Object[]) owner.getMethod("spookdDmReactionBinding", String.class)
                    .invoke(requester, refs[2]);
            List<Object> state = dmReactionState(refs, remove, go, binding);
            if (replaying) return Boolean.TRUE.equals(replayVerdict(requester, state));
            if (state == null) return false;
            View anchor = (View) binding[0];
            if (activityOf(anchor.getContext()) != binding[3]) return false;

            Class<?>[] types = {messageType, String.class, String.class, String.class, String.class, String.class,
                    String.class, String.class, String.class, boolean.class, boolean.class};
            Runnable send = call(owner.getDeclaredMethod(name, types), requester, dmReactionArguments(refs, remove, go));
            return !ask(anchor, REACTION, str("spookd_confirm_reaction_title", dmReactionEmoji(refs)),
                    requester, state, dmReactionOnce(send));
        } catch (Throwable t) {
            Logger.printException(() -> "allowDmReaction failure", t);
            if (replaying) pendingDropped = true;
            return !checking;
        }
    }

    static String dmReactionEmoji(Object[] refs) {
        // The native "like" request omits emoji for a default heart; only the dialog supplies a label.
        return refs[4] == null ? "\u2764" : (String) refs[4];
    }

    static Object[] dmReactionArguments(Object[] refs, boolean remove, boolean go) {
        Object[] args = Arrays.copyOfRange(refs, 1, refs.length + 2);
        args[args.length - 2] = remove;
        args[args.length - 1] = go;
        return args;
    }

    static List<Object> dmReactionState(Object[] refs, boolean remove, boolean go, Object[] binding) {
        if (binding == null) return null;
        List<Object> state = new ArrayList<>(Arrays.asList(binding));
        state.addAll(Arrays.asList(refs));
        state.add(remove);
        state.add(go);
        return state;
    }

    static Runnable dmReactionOnce(Runnable send) {
        boolean[] used = {false};
        return () -> {
            if (used[0]) return;
            used[0] = true;
            send.run();
        };
    }

    /**
     * From a chat voice controller's static send of a finished recording, on the main thread, which a released
     * mic, the recording's send button and its preview's send reach. The audio file sheet asked already.
     */
    public static boolean allowVoiceSend(Object controller, Object recording, Class<?> owner, String name) {
        try {
            List<Object> state = Collections.emptyList();
            Boolean replay = replayVerdict(recording, state);
            if (replay != null) return replay;
            if (controller == null || recording == null || !Pref.confirmDmActionsOn().contains(VOICE)
                    || calledFromAudioFileSheet()) return true;
            return !ask(null, VOICE, str("spookd_confirm_voice_message_title"), recording, state,
                    invoker(owner, name, null, new Object[]{controller, recording}));
        } catch (Throwable t) {
            Logger.printException(() -> "allowVoiceSend failure", t);
            return true;
        }
    }

    /**
     * From New message's static create of a group chat, on the main thread, which its Chat button calls with two or
     * more people and no chat yet; {@code refs} holds the entry point, the chat type, the screen and the people.
     */
    public static boolean allowGroupChatCreate(Object[] refs, Class<?> owner, String name) {
        try {
            Object screen = refs[2];
            List<Object> state = Arrays.asList(refs[3]);
            Boolean replay = replayVerdict(screen, state);
            if (replay != null) return replay;
            if (screen == null || refs[3] == null || !Pref.confirmDmActionsOn().contains(GROUP)) return true;
            return !ask(null, GROUP, str("spookd_confirm_group_title"), screen, state, invoker(owner, name, null, refs));
        } catch (Throwable t) {
            Logger.printException(() -> "allowGroupChatCreate failure", t);
            return true;
        }
    }

    /**
     * From a chat composer's send method on the main thread, which its send button and the keyboard's send key
     * call. {@code edit} is set while a sent message is edited, which is not asked. The composer's text is read
     * through its {@code textField} and that field's {@code textGetter}.
     */
    public static boolean allowMessageSend(Object composer, boolean edit, String textField, String textGetter, String name) {
        try {
            // While nothing can be asked, the composer is not touched.
            if (composer == null || (composer != pendingToken
                    && (edit || !Pref.confirmDmActionsOn().contains(MESSAGE)))) return true;
            String text = composerText(composer, textField, textGetter);
            List<Object> state = Arrays.asList(text, edit);
            Boolean replay = replayVerdict(composer, state);
            if (replay != null) return replay;
            if (isBlank(text)) return true;
            return !ask(null, MESSAGE, str("spookd_confirm_message_title"), composer, state,
                    call(composer.getClass().getDeclaredMethod(name, boolean.class), composer, new Object[]{false}));
        } catch (Throwable t) {
            Logger.printException(() -> "allowMessageSend failure", t);
            return true;
        }
    }

    /** What {@code composer}'s {@code field} returns from its no-argument {@code getter}, when that is a String. */
    static String composerText(Object composer, String field, String getter) throws ReflectiveOperationException {
        Field input = composer.getClass().getDeclaredField(field);
        input.setAccessible(true);
        Method read = input.getType().getMethod(getter);
        read.setAccessible(true);
        Object text = read.invoke(input.get(composer));
        return text instanceof String ? (String) text : null;
    }

    private static boolean calledFromAudioFileSheet() {
        String sheet = VoiceUpload.class.getName();
        for (StackTraceElement frame : new Throwable().getStackTrace()) {
            if (sheet.equals(frame.getClassName()) && "sendRecording".equals(frame.getMethodName())) return true;
        }
        return false;
    }

    /**
     * From an Instant's video or emoji reaction send, on the main thread; {@code emoji} is null for a video.
     * False when nothing was asked, so the caller sends it now. Otherwise {@code send} runs on approval and
     * {@code cancel} once the dialog closes without it; the caller makes sure only the first of them acts.
     */
    public static boolean askInstantSend(String emoji, Object token, Runnable send, Runnable cancel) {
        try {
            String title = emoji == null
                    ? str("spookd_confirm_instant_video_title") : str("spookd_confirm_reaction_title", emoji);
            return ask(null, emoji == null ? INSTANT_VIDEO : REACTION, title, token, Collections.emptyList(), send, cancel);
        } catch (Throwable t) {
            Logger.printException(() -> "askInstantSend failure", t);
            return false;
        }
    }

    /**
     * From the audio file sheet's Send, on the main thread: {@code send} runs on approval and {@code cancel},
     * when set, once the dialog closes without it. False when the dialog cannot be shown.
     */
    public static boolean askVoiceSend(Runnable send, Runnable cancel) {
        try {
            return ask(null, VOICE, str("spookd_confirm_voice_title"), send, Collections.emptyList(), send, cancel);
        } catch (Throwable t) {
            Logger.printException(() -> "askVoiceSend failure", t);
            return false;
        }
    }

    /** What a tap on a follow button with this status asks, or null when it follows or Instagram asks itself. */
    static String unfollowAction(String status, String privacy) {
        if ("FOLLOWSTATUSREQUESTED".equals(status)) return WITHDRAW;
        // Instagram shows its own dialog before unfollowing an account that is not public.
        return "FOLLOWSTATUSFOLLOWING".equals(status) && "PrivacyStatusPublic".equals(privacy) ? UNFOLLOW : null;
    }

    /** The dialog title for a chat header button type, or null when the button starts no call. */
    static String callTitle(String buttonType) {
        if ("AUDIO_CALL".equals(buttonType)) return "spookd_confirm_audio_call_title";
        if ("VIDEO_CALL".equals(buttonType)) return "spookd_confirm_video_call_title";
        return null;
    }

    private static String enumName(Object value) {
        return value instanceof Enum ? ((Enum<?>) value).name() : null;
    }

    private static int idOf(View view, String name) {
        return ResourceUtils.getIdentifier(view.getContext(), ResourceType.ID, name);
    }

    static boolean isFollow(String textType) {
        return "FOLLOW".equals(textType) || "FOLLOW_BACK".equals(textType);
    }

    static boolean isReaction(Object[] reelLikeRefs) {
        return reelLikeRefs[8] != null;
    }

    static boolean isBlank(CharSequence text) {
        return text == null || text.toString().trim().isEmpty();
    }

    /**
     * While an approved action replays: true when {@code token} still looks as it did when asked,
     * false when it changed, so the replay is dropped. Null when this call is not that replay.
     */
    static Boolean replayVerdict(Object token, List<Object> state) {
        if (token == null || token != pendingToken) return null;
        boolean same = sameState(pendingState, state);
        if (!same) pendingDropped = true;
        return same;
    }

    /** Text, flags and counters compare by value; accounts, posts and views by identity. */
    static boolean sameState(List<Object> before, List<Object> now) {
        if (before == null || now == null || before.size() != now.size()) return false;
        for (int i = 0; i < before.size(); i++) {
            Object a = before.get(i);
            Object b = now.get(i);
            if (a == b) continue;
            boolean byValue = a instanceof String || a instanceof Boolean || a instanceof Integer;
            if (!byValue || !a.equals(b)) return false;
        }
        return true;
    }

    /**
     * Runs {@code action} once, letting {@code token} through only while it matches {@code state}.
     * False when the replay was dropped because that changed, or when it failed.
     */
    static boolean runConfirmed(Object token, List<Object> state, Runnable action) {
        pendingToken = token;
        pendingState = state;
        pendingDropped = false;
        try {
            action.run();
            return !pendingDropped;
        } catch (Throwable t) {
            Logger.printException(() -> "Confirmed action failed", t);
            return false;
        } finally {
            pendingToken = null;
            pendingState = null;
        }
    }

    private static int bindCount(View button) {
        Integer count = bindCounts.get(button);
        return count == null ? 0 : count;
    }

    private static boolean ask(View anchor, String action, String title, Object token, List<Object> state, Runnable rerun) {
        return ask(anchor, action, title, token, state, rerun, null);
    }

    /**
     * Shows the dialog; false when it cannot be shown, so the action goes ahead. {@code onCancel}, when
     * set, runs once the dialog closes without the action done.
     */
    private static boolean ask(View anchor, String action, String title, Object token, List<Object> state, Runnable rerun,
                               Runnable onCancel) {
        Activity activity = activityOf(anchor == null ? null : anchor.getContext());
        if (activity == null || activity.isFinishing()) return false;
        boolean[] done = {false};
        AlertDialog dialog = new AlertDialog.Builder(InstagramPreferenceStyle.dialogContext(activity))
                .setTitle(title)
                .setNegativeButton(str("spookd_cancel"), null)
                .setPositiveButton(str("spookd_confirm_" + action + "_action"), (shown, which) -> {
                    // A recycled or closed screen means the prompt no longer matches what is shown.
                    done[0] = (anchor == null || anchor.isAttachedToWindow()) && runConfirmed(token, state, rerun);
                    if (!done[0]) Utils.showToastShort(str("spookd_confirm_not_done"));
                })
                .create();
        // Leaving the screen, where Reels and the comment sheet may move on, withdraws the question.
        Application application = activity.getApplication();
        CloseOnPause closeOnPause = new CloseOnPause(activity, dialog);
        application.registerActivityLifecycleCallbacks(closeOnPause);
        dialog.setOnDismissListener(shown -> {
            application.unregisterActivityLifecycleCallbacks(closeOnPause);
            if (done[0] || onCancel == null) return;
            try {
                onCancel.run();
            } catch (Throwable t) {
                Logger.printException(() -> "Cancel cleanup failed", t);
            }
        });
        try {
            dialog.show();
        } catch (RuntimeException e) {
            // A dialog that never showed is never dismissed, so its callback would stay registered.
            application.unregisterActivityLifecycleCallbacks(closeOnPause);
            throw e;
        }
        return true;
    }

    private static final class CloseOnPause implements Application.ActivityLifecycleCallbacks {
        private final Activity activity;
        private final AlertDialog dialog;

        CloseOnPause(Activity activity, AlertDialog dialog) {
            this.activity = activity;
            this.dialog = dialog;
        }

        @Override
        public void onActivityPaused(Activity paused) {
            if (paused == activity) dialog.dismiss();
        }

        @Override
        public void onActivityCreated(Activity created, Bundle state) {
        }

        @Override
        public void onActivityStarted(Activity started) {
        }

        @Override
        public void onActivityResumed(Activity resumed) {
        }

        @Override
        public void onActivityStopped(Activity stopped) {
        }

        @Override
        public void onActivitySaveInstanceState(Activity saved, Bundle state) {
        }

        @Override
        public void onActivityDestroyed(Activity destroyed) {
        }
    }

    private static Runnable invoker(Class<?> owner, String name, Object receiver, Object[] args) throws NoSuchMethodException {
        for (Method method : owner.getDeclaredMethods()) {
            if (method.getName().equals(name) && method.getParameterTypes().length == args.length) {
                return call(method, receiver, args);
            }
        }
        throw new NoSuchMethodException(owner.getName() + "." + name);
    }

    /** Calls the public method {@code name} of {@code target}'s class, when there is a target. */
    private static Runnable publicCall(Object target, String name, Class<?>[] types, Object... args) {
        return () -> {
            if (target == null) return;
            try {
                Method method = target.getClass().getMethod(name, types);
                // Instagram's classes are often not public, which blocks even their public methods.
                method.setAccessible(true);
                method.invoke(target, args);
            } catch (InvocationTargetException e) {
                throw new RuntimeException(e.getCause());
            } catch (ReflectiveOperationException e) {
                throw new RuntimeException(e);
            }
        };
    }

    private static Runnable call(Method method, Object receiver, Object[] args) {
        method.setAccessible(true);
        return () -> {
            try {
                method.invoke(receiver, args);
            } catch (InvocationTargetException e) {
                throw new RuntimeException(e.getCause());
            } catch (IllegalAccessException e) {
                throw new RuntimeException(e);
            }
        };
    }

    private static Activity activityOf(Context context) {
        Activity activity = activityFromContext(context);
        return activity != null ? activity : Utils.getActivity();
    }

    private static Activity activityFromContext(Context context) {
        while (context instanceof ContextWrapper) {
            if (context instanceof Activity) return (Activity) context;
            Context base = ((ContextWrapper) context).getBaseContext();
            if (base == context) break;
            context = base;
        }
        return null;
    }
}
