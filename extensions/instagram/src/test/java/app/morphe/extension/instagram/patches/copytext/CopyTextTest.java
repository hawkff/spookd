package app.morphe.extension.instagram.patches.copytext;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.SystemClock;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.text.style.ReplacementSpan;
import android.view.MotionEvent;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE)
public class CopyTextTest {

    static final class CaptionSpan extends ClickableSpan {
        @Override
        public void onClick(View widget) {
        }
    }

    static final class MentionSpan extends ClickableSpan {
        @Override
        public void onClick(View widget) {
        }
    }

    static final class BadgeSpan extends ReplacementSpan {
        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            return 0;
        }

        @Override
        public void draw(Canvas canvas, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint paint) {
        }
    }

    private static final String[] CAPTION_SPANS = {CaptionSpan.class.getName()};

    @Test
    public void findsTheCaptionSpanUnderAMentionInIt() {
        SpannableString text = new SpannableString("hello @friend and more");
        CaptionSpan caption = new CaptionSpan();
        text.setSpan(caption, 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new MentionSpan(), 6, 13, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        assertSame(caption, CopyText.captionSpanAt(text, 8, CAPTION_SPANS));
        assertSame(caption, CopyText.captionSpanAt(text, text.length(), CAPTION_SPANS));
    }

    @Test
    public void ignoresTextWithoutTheCaptionSpan() {
        SpannableString text = new SpannableString("a comment with @friend");
        text.setSpan(new MentionSpan(), 15, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        assertNull(CopyText.captionSpanAt(text, 17, CAPTION_SPANS));
        assertNull(CopyText.captionSpanAt(new SpannableString("plain"), 2, CAPTION_SPANS));
    }

    @Test
    public void plainTextDropsCharactersDrawnAsImages() {
        SpannableString name = new SpannableString(" Jane Doe \u2713");
        name.setSpan(new BadgeSpan(), name.length() - 1, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        assertEquals("Jane Doe", CopyText.plainText(name));
        assertEquals("Jane Doe", CopyText.plainText(" Jane Doe "));
        assertEquals("", CopyText.plainText(null));
    }

    @Test
    public void touchesPassThroughWhenNoPressIsHeld() {
        View view = new View(RuntimeEnvironment.getApplication());
        long now = SystemClock.uptimeMillis();
        MotionEvent down = MotionEvent.obtain(now, now, MotionEvent.ACTION_DOWN, 1f, 1f, 0);
        MotionEvent up = MotionEvent.obtain(now, now + 50, MotionEvent.ACTION_UP, 1f, 1f, 0);

        // Off, or no layout to read: Instagram handles the whole stream.
        assertFalse(CopyText.onTextTouch(view, down, null, CAPTION_SPANS, true));
        assertFalse(CopyText.onTextTouch(view, up, null, CAPTION_SPANS, true));
        assertFalse(CopyText.onTextTouch(view, down, null, CAPTION_SPANS, false));
        assertFalse(CopyText.onTextTouch(view, up, null, CAPTION_SPANS, false));
        down.recycle();
        up.recycle();
    }
}
