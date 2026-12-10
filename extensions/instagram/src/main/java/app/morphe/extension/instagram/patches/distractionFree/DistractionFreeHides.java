/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.distractionFree;

import android.view.View;
import android.view.ViewTreeObserver;

import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.BooleanSupplier;

import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;

@SuppressWarnings("unused")
public final class DistractionFreeHides {
    // Reels tab headers that stay hidden; views are only touched on the main thread.
    private static final Set<View> REELS_TAB_HEADERS = Collections.newSetFromMap(new WeakHashMap<>());
    // Comment Gifts views already kept hidden; views are only touched on the main thread.
    private static final Set<View> COMMENT_GIFT_VIEWS = Collections.newSetFromMap(new WeakHashMap<>());
    private static int[] commentGiftIds;

    private DistractionFreeHides() {
    }

    public static boolean hideRecentSearches() {
        try {
            return Pref.hideRecentSearches();
        } catch (Throwable t) {
            Logger.printException(() -> "hideRecentSearches failure", t);
            return false;
        }
    }

    /** Called when a profile builds its Muse banner; true skips the banner. */
    public static boolean hideMuseBanner() {
        try {
            return Pref.hideMuse();
        } catch (Throwable t) {
            Logger.printException(() -> "hideMuseBanner failure", t);
            return false;
        }
    }

    /** Takes whether the share sheet action being built is Muse's; false leaves Muse out. */
    public static boolean buildMuseShareAction(boolean isMuse) {
        return isMuse && !hideMuseBanner();
    }

    /** Takes Instagram's own "hide the comment bar" switch for the Reels viewer. */
    public static boolean hideReelsCommentBar(boolean hidden) {
        try {
            return hidden || Pref.hideReelsCommentBar();
        } catch (Throwable t) {
            Logger.printException(() -> "hideReelsCommentBar failure", t);
            return hidden;
        }
    }

    /** Whether the Reels comment bar's direct show call takes its hide branch instead. */
    public static boolean hideReelsCommentBar() {
        return hideReelsCommentBar(false);
    }

    /** Takes the visibility Instagram picked for the CTA container next to the comment bar. */
    public static int reelsCommentBarCtaVisibility(int visibility) {
        return commentBarVisibility(hideReelsCommentBar(), visibility);
    }

    static int commentBarVisibility(boolean hidden, int visibility) {
        return hidden ? View.GONE : visibility;
    }

    /** Takes whether the inbox shows its Instants stack. */
    public static boolean showInboxInstants(boolean show) {
        try {
            return show && !Pref.hideInboxInstants();
        } catch (Throwable t) {
            Logger.printException(() -> "showInboxInstants failure", t);
            return show;
        }
    }

    /** Called when a Reels header is bound to the viewer it belongs to. */
    public static void bindReelsHeader(View header, Object source) {
        try {
            if (!Pref.hideReelsTabHeader()) return;
            if (isReelsTab(source)) {
                REELS_TAB_HEADERS.add(header);
                header.setVisibility(View.GONE);
            } else {
                REELS_TAB_HEADERS.remove(header);
            }
        } catch (Throwable t) {
            Logger.printException(() -> "bindReelsHeader failure", t);
        }
    }

    /** Every visibility change of a Reels header passes through here. */
    public static int reelsHeaderVisibility(View header, int visibility) {
        try {
            if (REELS_TAB_HEADERS.isEmpty() || !Pref.hideReelsTabHeader()) return visibility;
            return REELS_TAB_HEADERS.contains(header) ? View.GONE : visibility;
        } catch (Throwable t) {
            Logger.printException(() -> "reelsHeaderVisibility failure", t);
            return visibility;
        }
    }

    /** Called with each view the comment composer looks up; hides the Gifts button and its hint. */
    public static void commentComposerView(View view) {
        try {
            if (view == null || !Pref.hideCommentGiftsButton()) return;
            if (commentGiftIds == null) {
                commentGiftIds = new int[]{
                        ResourceUtils.getIdentifier(ResourceType.ID, "comment_composer_gift_button"),
                        ResourceUtils.getIdentifier(ResourceType.ID, "comment_composer_gift_hint"),
                        ResourceUtils.getIdentifier(ResourceType.ID, "layout_comment_thread_gift_button"),
                };
            }
            if (isCommentGiftId(view.getId(), commentGiftIds) && COMMENT_GIFT_VIEWS.add(view)) {
                keepGone(view, Pref::hideCommentGiftsButton);
            }
        } catch (Throwable t) {
            Logger.printException(() -> "commentComposerView failure", t);
        }
    }

    static boolean isCommentGiftId(int id, int[] giftIds) {
        if (id == View.NO_ID) return false;
        for (int giftId : giftIds) {
            if (giftId != 0 && giftId == id) return true;
        }
        return false;
    }

    // Instagram can show the button again on a later bind, so it is put back to GONE before every draw
    // while the switch stays on; once it is off, Instagram's own visibility changes stand.
    static void keepGone(View view, BooleanSupplier hidden) {
        view.setVisibility(View.GONE);
        ViewTreeObserver.OnPreDrawListener guard = () -> {
            try {
                if (view.getVisibility() == View.GONE || !hidden.getAsBoolean()) return true;
                view.setVisibility(View.GONE);
                return false;
            } catch (Throwable t) {
                Logger.printException(() -> "comment Gifts guard failure", t);
                return true;
            }
        };
        view.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                v.getViewTreeObserver().addOnPreDrawListener(guard);
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                v.getViewTreeObserver().removeOnPreDrawListener(guard);
            }
        });
        if (view.isAttachedToWindow()) view.getViewTreeObserver().addOnPreDrawListener(guard);
    }

    static boolean isReelsTab(Object source) {
        if (!(source instanceof Enum)) return false;
        String name = ((Enum<?>) source).name();
        return "CLIPS_TAB".equals(name) || "CLIPS_TAB_HOMECOMING".equals(name);
    }
}
