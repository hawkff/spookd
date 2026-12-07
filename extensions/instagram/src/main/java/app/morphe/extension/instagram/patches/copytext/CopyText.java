package app.morphe.extension.instagram.patches.copytext;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.os.Build;
import android.text.Layout;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.text.style.ReplacementSpan;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.TextView;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.Set;
import java.util.WeakHashMap;

import app.morphe.extension.instagram.entity.ProfileInfo;
import app.morphe.extension.instagram.patches.TextLinks;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.ResourceType;
import app.morphe.extension.shared.ResourceUtils;
import app.morphe.extension.shared.Utils;

/** Copies a post caption, or the name in a profile header, when it is long-pressed. */
@SuppressWarnings("unused")
public final class CopyText {
    private static final Set<Layout> FEED_CAPTIONS = Collections.synchronizedSet(
            Collections.newSetFromMap(new WeakHashMap<>()));
    private static final View.OnLongClickListener COPY_TEXT_VIEW = CopyText::copyTextView;
    // The caption press being held, with only its text and a weak view; touches arrive one stream at a time on the main thread.
    private static CaptionPress press;
    private static int fullNameId;

    private CopyText() {
    }

    /** Rewritten at patch time to read the full text from the media's caption model. */
    private static String originalCaption(Object media) {
        return null;
    }

    /** Called by the feed caption binders; IgTextLayoutView also displays other text. */
    public static void onCaptionLayout(Layout layout) {
        try {
            if (layout != null && Pref.copyTextOnLongPress()) FEED_CAPTIONS.add(layout);
        } catch (Throwable t) {
            Logger.printException(() -> "CopyText.onCaptionLayout failed", t);
        }
    }

    /**
     * Called on the main thread at the start of IgTextLayoutView.onTouchEvent.
     *
     * @return true to consume the event, once a long press has copied the caption.
     */
    public static boolean onTextTouch(View view, MotionEvent event, Layout layout) {
        try {
            String caption = null;
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN && layout != null && !view.isLongClickable()
                    && Pref.copyTextOnLongPress() && FEED_CAPTIONS.contains(layout)) {
                ClickableSpan span = shortestSpanAt(view, layout, event.getX(), event.getY());
                Object media = span == null ? null : TextLinks.captionMedia(span);
                if (media != null) caption = originalCaption(media);
            }
            return onTextTouch(view, event, caption);
        } catch (Throwable t) {
            cancelPress();
            Logger.printException(() -> "CopyText.onTextTouch failed", t);
            return false;
        }
    }

    /** {@code caption} is the text a touch down would copy, or null to leave the press to Instagram. */
    static boolean onTextTouch(View view, MotionEvent event, String caption) {
        int action = event.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) {
            cancelPress();
            if (caption != null && !caption.trim().isEmpty()) {
                CaptionPress started = new CaptionPress(view, caption, event.getX(), event.getY());
                press = started;
                view.addOnAttachStateChangeListener(started);
                view.postDelayed(started, ViewConfiguration.getLongPressTimeout());
            }
            return false;
        }
        CaptionPress current = press;
        if (current == null || current.view.get() != view) return false;
        boolean copied = current.copied;
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL
                || (!copied && (action != MotionEvent.ACTION_MOVE || current.movedAway(event)))) {
            cancelPress();
        }
        // After the copy, the release must not also tap the caption.
        return copied;
    }

    /** Only text-area touches may copy; leave native mentions, links, and padding to Instagram. */
    private static ClickableSpan shortestSpanAt(View view, Layout layout, float x, float y) {
        CharSequence text = layout.getText();
        if (!(text instanceof Spanned) || layout.getLineCount() == 0) return null;
        int line = layout.getLineForVertical((int) y - view.getPaddingTop() + view.getScrollY());
        int horizontal = (int) x - view.getPaddingLeft() + view.getScrollX();
        if (horizontal < layout.getLineLeft(line) || horizontal > layout.getLineRight(line)) return null;
        return shortestSpanAt((Spanned) text, layout.getOffsetForHorizontal(line, horizontal));
    }

    static ClickableSpan shortestSpanAt(Spanned text, int offset) {
        if (offset < 0) return null;
        ClickableSpan shortest = null;
        int length = Integer.MAX_VALUE;
        for (ClickableSpan span : text.getSpans(offset, offset, ClickableSpan.class)) {
            int spanLength = text.getSpanEnd(span) - text.getSpanStart(span);
            if (spanLength < length) {
                shortest = span;
                length = spanLength;
            }
        }
        return shortest;
    }

    static boolean hasPendingPress() {
        return press != null;
    }

    private static void cancelPress() {
        CaptionPress current = press;
        press = null;
        View view = current == null ? null : current.view.get();
        if (view != null) {
            view.removeCallbacks(current);
            view.removeOnAttachStateChangeListener(current);
        }
    }

    private static final class CaptionPress implements Runnable, View.OnAttachStateChangeListener {
        final WeakReference<View> view;
        final String caption;
        final float downX;
        final float downY;
        final int touchSlop;
        boolean copied;

        CaptionPress(View view, String caption, float downX, float downY) {
            this.view = new WeakReference<>(view);
            this.caption = caption;
            this.downX = downX;
            this.downY = downY;
            this.touchSlop = ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
        }

        boolean movedAway(MotionEvent event) {
            return Math.abs(event.getX() - downX) > touchSlop || Math.abs(event.getY() - downY) > touchSlop;
        }

        /** Runs on the main thread when the caption has been held for the long-press time. */
        @Override
        public void run() {
            try {
                if (press != this) return;
                View target = view.get();
                if (target == null) {
                    press = null;
                    return;
                }
                copy(caption);
                copied = true;
                target.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
            } catch (Throwable t) {
                if (!copied) cancelPress();
                Logger.printException(() -> "Copying the caption failed", t);
            }
        }

        @Override
        public void onViewAttachedToWindow(View v) {
        }

        // A view that leaves the screen mid-press gets no release, so the press ends here.
        @Override
        public void onViewDetachedFromWindow(View v) {
            if (press == this) cancelPress();
        }
    }

    /**
     * Called on the main thread with the header view ProfileUserInfoViewBinder.newView returns.
     * While the switch is off the name is left as Instagram made it; turning it on takes a restart.
     */
    public static void onProfileHeaderView(View header, Object profile) {
        try {
            if (header == null || !Pref.copyTextOnLongPress()) return;
            if (fullNameId == 0) {
                fullNameId = ResourceUtils.getIdentifier(ResourceType.ID, "profile_header_full_name_above_vanity");
            }
            View name = fullNameId == 0 ? null : header.findViewById(fullNameId);
            if (name instanceof TextView) installNameCopy((TextView) name, profile);
        } catch (Throwable t) {
            Logger.printException(() -> "CopyText.onProfileHeaderView failed", t);
        }
    }

    /** The name view keeps its profile model under its own id, so the listener holds nothing. */
    static void installNameCopy(TextView name, Object profile) {
        if (hasLongPress(name)) return;
        if (profile != null) name.setTag(name.getId(), profile);
        name.setOnLongClickListener(COPY_TEXT_VIEW);
    }

    private static boolean hasLongPress(View view) {
        return view.isLongClickable() || (Build.VERSION.SDK_INT >= 30 && view.hasOnLongClickListeners());
    }

    /** Main thread, from a long press on a text view this class set up. */
    private static boolean copyTextView(View view) {
        try {
            if (!Pref.copyTextOnLongPress()) return false;
            String text = nameToCopy(fullName(view.getTag(view.getId())), ((TextView) view).getText());
            if (text.isEmpty()) return false;
            copy(text);
            return true;
        } catch (Throwable t) {
            Logger.printException(() -> "Copying the text failed", t);
            return false;
        }
    }

    private static String fullName(Object profile) {
        if (profile == null) return null;
        try {
            return new ProfileInfo(profile).getUserData().getRawFullName();
        } catch (Throwable t) {
            Logger.printException(() -> "Reading the profile's full name failed", t);
            return null;
        }
    }

    /** The model's full name, else the shown text unless Instagram cut it with an ellipsis to fit. */
    static String nameToCopy(String fullName, CharSequence shown) {
        if (fullName != null && !fullName.trim().isEmpty()) return fullName.trim();
        String text = plainText(shown);
        return text.endsWith("\u2026") ? "" : text;
    }

    /** The text without the characters drawn as images, such as a verified badge. */
    static String plainText(CharSequence text) {
        if (text == null) return "";
        if (!(text instanceof Spanned)) return text.toString().trim();
        Spanned spanned = (Spanned) text;
        boolean[] drawn = new boolean[text.length()];
        for (ReplacementSpan span : spanned.getSpans(0, text.length(), ReplacementSpan.class)) {
            for (int i = spanned.getSpanStart(span); i < spanned.getSpanEnd(span); i++) drawn[i] = true;
        }
        StringBuilder plain = new StringBuilder(text.length());
        for (int i = 0; i < text.length(); i++) {
            if (!drawn[i]) plain.append(text.charAt(i));
        }
        return plain.toString().trim();
    }

    /** A toast that fails to show does not undo the copy, so the release is still consumed. */
    private static void copy(String text) {
        Utils.setClipboard(text);
        try {
            Utils.showToastShort(str("spookd_copied"));
        } catch (Throwable t) {
            Logger.printException(() -> "Showing the copied toast failed", t);
        }
    }
}
