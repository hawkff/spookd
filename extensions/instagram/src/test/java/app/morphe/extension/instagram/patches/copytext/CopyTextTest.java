package app.morphe.extension.instagram.patches.copytext;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.robolectric.Shadows.shadowOf;

import android.app.Activity;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Looper;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ClickableSpan;
import android.text.style.ReplacementSpan;
import android.text.style.URLSpan;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.TextView;

import java.lang.reflect.Field;
import java.time.Duration;

import org.junit.After;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.entity.ProfileInfo;
import app.morphe.extension.instagram.entity.UserData;
import app.morphe.extension.instagram.settings.SafeStartup;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.utils.Pref;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 29, manifest = Config.NONE,
        instrumentedPackages = "app.morphe.extension.instagram.entity",
        shadows = {CopyTextTest.ShadowProfileInfo.class, CopyTextTest.ShadowUserData.class})
public class CopyTextTest {
    private final boolean savedStatus = SettingsStatus.copyTextOnLongPress;
    private boolean switched;
    private Object savedFeaturesOff;
    private Object savedContext;

    @After
    public void restore() throws Exception {
        SettingsStatus.copyTextOnLongPress = savedStatus;
        field(CopyText.class, "fullNameId").set(null, 0);
        if (!switched) return;
        SharedPref.setBooleanPref(Settings.COPY_TEXT_ON_LONG_PRESS.key, false);
        Pref.invalidateCaches();
        field(SafeStartup.class, "featuresOff").set(null, savedFeaturesOff);
        field(Class.forName("app.morphe.extension.shared.Utils"), "context").set(null, savedContext);
    }

    private static Field field(Class<?> type, String name) throws NoSuchFieldException {
        Field field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private void switchOn() throws Exception {
        setSwitch(true);
    }

    /** The patch applied and the switch set, with features not turned off. */
    private void setSwitch(boolean on) throws Exception {
        Field featuresOff = field(SafeStartup.class, "featuresOff");
        Field context = field(Class.forName("app.morphe.extension.shared.Utils"), "context");
        savedFeaturesOff = featuresOff.get(null);
        savedContext = context.get(null);
        switched = true;
        featuresOff.set(null, Boolean.FALSE);
        context.set(null, RuntimeEnvironment.getApplication());
        SettingsStatus.copyTextOnLongPress = true;
        SharedPref.setBooleanPref(Settings.COPY_TEXT_ON_LONG_PRESS.key, on);
        Pref.invalidateCaches();
        assertEquals(on, Pref.copyTextOnLongPress());
    }

    private static String copiedText() {
        ClipboardManager clipboard = (ClipboardManager) RuntimeEnvironment.getApplication()
                .getSystemService(Context.CLIPBOARD_SERVICE);
        return clipboard.hasPrimaryClip() ? clipboard.getPrimaryClip().getItemAt(0).getText().toString() : null;
    }

    // 456's header model holds the view model; the active state holds the profile user.
    static final class HeaderModel {
        final ProfileViewModel fieldName;

        HeaderModel(ProfileViewModel viewModel) {
            this.fieldName = viewModel;
        }
    }

    static final class ProfileViewModel {
        final ProfileState activeState;

        ProfileViewModel(ProfileState activeState) {
            this.activeState = activeState;
        }
    }

    static final class ProfileState {
        final UserFixture user;

        ProfileState(UserFixture user) {
            this.user = user;
        }
    }

    static final class UserFixture {
        // The unpatched UserData accessor still reads a field; the patched accessor returns the user itself.
        final UserFixture fieldName = this;
        final String fullName;
        final String username = "jane_doename";

        UserFixture(String fullName) {
            this.fullName = fullName;
        }

        String methodName() {
            return fullName;
        }
    }

    @Implements(ProfileInfo.class)
    public static class ShadowProfileInfo {
        @Implementation
        protected static Object getProfileUser(Object viewModel) {
            ProfileState state = viewModel == null ? null : ((ProfileViewModel) viewModel).activeState;
            return state == null ? null : state.user;
        }
    }

    @Implements(UserData.class)
    public static class ShadowUserData {
        @RealObject private UserData data;

        @Implementation
        protected String getUsername() {
            return ((UserFixture) data.getObject()).username;
        }
    }

    private static Object profileWithFullName(String fullName) {
        return new HeaderModel(new ProfileViewModel(new ProfileState(new UserFixture(fullName))));
    }

    private static final int NAME_ID = 0x7f0b0001;

    /** A header with its name view, set up by the patch's hook. */
    private static TextView header(String shown, Object profile) throws Exception {
        field(CopyText.class, "fullNameId").set(null, NAME_ID);
        FrameLayout header = new FrameLayout(RuntimeEnvironment.getApplication());
        TextView name = new TextView(RuntimeEnvironment.getApplication());
        name.setId(NAME_ID);
        name.setText(shown);
        header.addView(name);
        CopyText.onProfileHeaderView(header, profile);
        return name;
    }

    @Test
    public void offLeavesTheNameUntouched() throws Exception {
        setSwitch(false);
        TextView name = header("Jane Doe", profileWithFullName("Jane Doe"));
        assertFalse(name.isLongClickable());
        assertNull(name.getTag(NAME_ID));
    }

    @Test
    public void onCopiesTheFullNameFromTheProfile() throws Exception {
        switchOn();
        TextView name = header("Jane Alex\u2026", profileWithFullName("Jane Alexandra Doe"));
        assertTrue(name.performLongClick());
        assertEquals("Jane Alexandra Doe", copiedText());
    }

    @Test
    public void withoutAFullNameTheShownNameIsCopied() throws Exception {
        switchOn();
        TextView name = header("Jane Doe", profileWithFullName(""));
        assertTrue(name.performLongClick());
        assertEquals("Jane Doe", copiedText());
    }

    @Test
    public void withoutAnActiveProfileATruncatedNameIsNotCopied() throws Exception {
        switchOn();
        TextView name = header("Jane Alex\u2026", new HeaderModel(new ProfileViewModel(null)));
        assertFalse(name.performLongClick());
        assertNull(copiedText());
    }

    @Test
    public void aNameWithItsOwnLongPressKeepsIt() {
        TextView name = new TextView(RuntimeEnvironment.getApplication());
        boolean[] own = {false};
        name.setOnLongClickListener(v -> own[0] = true);

        CopyText.installNameCopy(name, null);
        name.performLongClick();
        assertTrue(own[0]);
    }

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

    @Test
    public void nativeMentionsAndLinksWinOverTheCaption() {
        SpannableString text = new SpannableString("hello @friend and https://example.com");
        CaptionSpan caption = new CaptionSpan();
        MentionSpan mention = new MentionSpan();
        URLSpan link = new URLSpan("https://example.com");
        text.setSpan(caption, 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(mention, 6, 13, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(link, 18, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        assertSame(caption, CopyText.shortestSpanAt(text, 2));
        assertSame(mention, CopyText.shortestSpanAt(text, 8));
        assertSame(link, CopyText.shortestSpanAt(text, 20));
    }

    @Test
    public void equalRangesKeepTheNativeSpanOrder() {
        SpannableString text = new SpannableString("@friend");
        MentionSpan mention = new MentionSpan();
        text.setSpan(mention, 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        text.setSpan(new CaptionSpan(), 0, text.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        assertSame(mention, CopyText.shortestSpanAt(text, 2));
        assertNull(CopyText.shortestSpanAt(new SpannableString("plain"), 2));
    }

    @Test
    public void theModelNameWinsOverTheShownTextAndACutNameIsNotCopied() {
        assertEquals("Jane Alexandra Doe", CopyText.nameToCopy(" Jane Alexandra Doe ", "Jane Alex\u2026"));
        assertEquals("", CopyText.nameToCopy(null, "Jane Alex\u2026"));
        assertEquals("Jane Doe", CopyText.nameToCopy("", "Jane Doe"));
    }

    @Test
    public void plainTextDropsCharactersDrawnAsImages() {
        SpannableString name = new SpannableString(" Jane Doe \u2713");
        name.setSpan(new BadgeSpan(), name.length() - 1, name.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);

        assertEquals("Jane Doe", CopyText.plainText(name));
        assertEquals("Jane Doe", CopyText.plainText(" Jane Doe "));
        assertEquals("", CopyText.plainText(null));
    }

    private static MotionEvent event(int action, long time) {
        return event(action, time, 1f);
    }

    private static MotionEvent event(int action, long time, float x) {
        return MotionEvent.obtain(0, time, action, x, 1f, 0);
    }

    private static View attachedView() {
        Activity activity = Robolectric.buildActivity(Activity.class).setup().get();
        FrameLayout root = new FrameLayout(activity);
        View view = new View(activity);
        root.addView(view);
        activity.setContentView(root);
        shadowOf(Looper.getMainLooper()).idle();
        assertTrue(view.isAttachedToWindow());
        return view;
    }

    private static void holdFor(long millis) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(millis));
    }

    private static final long HELD = ViewConfiguration.getLongPressTimeout() + 50;

    @Test
    public void touchesPassThroughWithoutACaption() {
        View view = new View(RuntimeEnvironment.getApplication());
        assertFalse(CopyText.onTextTouch(view, event(MotionEvent.ACTION_DOWN, 0), (String) null));
        assertFalse(CopyText.hasPendingPress());
        assertFalse(CopyText.onTextTouch(view, event(MotionEvent.ACTION_UP, 50), (String) null));
    }

    @Test
    public void aHeldCaptionIsCopiedAndItsReleaseIsConsumed() throws Exception {
        switchOn();
        View view = attachedView();
        assertFalse(CopyText.onTextTouch(view, event(MotionEvent.ACTION_DOWN, 0), "the whole caption"));
        holdFor(HELD);
        assertEquals("the whole caption", copiedText());
        assertTrue(CopyText.onTextTouch(view, event(MotionEvent.ACTION_UP, HELD), (String) null));
        assertFalse(CopyText.hasPendingPress());
    }

    @Test
    public void aShortTapIsLeftToInstagram() throws Exception {
        switchOn();
        View view = attachedView();
        CopyText.onTextTouch(view, event(MotionEvent.ACTION_DOWN, 0), "caption");
        assertFalse(CopyText.onTextTouch(view, event(MotionEvent.ACTION_UP, 50), (String) null));
        assertFalse(CopyText.hasPendingPress());
        holdFor(HELD);
        assertNull(copiedText());
    }

    @Test
    public void aViewThatLeavesTheScreenMidPressEndsThePress() throws Exception {
        switchOn();
        View view = attachedView();
        CopyText.onTextTouch(view, event(MotionEvent.ACTION_DOWN, 0), "caption");
        assertTrue(CopyText.hasPendingPress());
        ((ViewGroup) view.getParent()).removeView(view);
        assertFalse(CopyText.hasPendingPress());
        holdFor(HELD);
        assertNull(copiedText());
    }

    private static int touchSlop(View view) {
        return ViewConfiguration.get(view.getContext()).getScaledTouchSlop();
    }

    /** A press interrupted by an {@code action} event at {@code x} copies nothing, and its events stay Instagram's. */
    private void assertInterruptedPressCopiesNothing(int action, float x) throws Exception {
        switchOn();
        View view = attachedView();
        CopyText.onTextTouch(view, event(MotionEvent.ACTION_DOWN, 0), "caption");
        assertFalse(CopyText.onTextTouch(view, event(action, 100, x), (String) null));
        assertFalse(CopyText.hasPendingPress());
        holdFor(HELD);
        assertNull(copiedText());
        assertFalse(CopyText.onTextTouch(view, event(MotionEvent.ACTION_UP, HELD), (String) null));
    }

    @Test
    public void aMoveBeyondTheTouchSlopEndsThePress() throws Exception {
        assertInterruptedPressCopiesNothing(MotionEvent.ACTION_MOVE,
                1f + touchSlop(new View(RuntimeEnvironment.getApplication())) + 10f);
    }

    @Test
    public void aCancelEndsThePress() throws Exception {
        assertInterruptedPressCopiesNothing(MotionEvent.ACTION_CANCEL, 1f);
    }

    @Test
    public void aSecondPointerEndsThePress() throws Exception {
        assertInterruptedPressCopiesNothing(MotionEvent.ACTION_POINTER_DOWN, 1f);
    }

    @Test
    public void aMoveWithinTheTouchSlopKeepsThePress() throws Exception {
        switchOn();
        View view = attachedView();
        CopyText.onTextTouch(view, event(MotionEvent.ACTION_DOWN, 0), "caption");
        assertFalse(CopyText.onTextTouch(view, event(MotionEvent.ACTION_MOVE, 100, 1f + touchSlop(view) / 2f), (String) null));
        assertTrue(CopyText.hasPendingPress());
        holdFor(HELD);
        assertEquals("caption", copiedText());
        assertTrue(CopyText.onTextTouch(view, event(MotionEvent.ACTION_UP, HELD), (String) null));
    }
}
