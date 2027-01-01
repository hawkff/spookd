package app.morphe.extension.instagram.patches.dm;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;
import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.instagram.common.session.UserSession;
import com.instagram.model.direct.DirectThreadKey;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;

import app.morphe.extension.crimera.sharedPreference.SharedPref;
import app.morphe.extension.instagram.entity.DirectItem;
import app.morphe.extension.instagram.settings.AccountSettings;
import app.morphe.extension.instagram.settings.Settings;
import app.morphe.extension.instagram.settings.SettingsStatus;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;
import app.morphe.extension.instagram.settings.preference.widgets.SpookdType;
import app.morphe.extension.instagram.utils.ActivityCallbacks;
import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.ui.Dim;

/** A snapshot of the inbox cache, never a live thread controller. */
public final class ChatPreview extends ActivityCallbacks {
    private static final int RECENT_ITEMS = 50;
    private static final ChatMenuEntry menu = new ChatMenuEntry();
    private static WeakReference<Activity> host = new WeakReference<>(null);
    private static WeakReference<DirectThreadKey> selected = new WeakReference<>(null);
    private static volatile WeakReference<UserSession> current = new WeakReference<>(null);
    private static volatile ChatPreview active;

    private final Activity activity;
    private final UserSession session;
    private final DirectThreadKey key;
    private final String chat;
    private AlertDialog dialog;

    private ChatPreview(Activity activity, UserSession session, DirectThreadKey key) {
        this.activity = activity;
        this.session = session;
        this.key = key;
        this.chat = key.A00;
    }

    public static void onCurrentSession(UserSession session) {
        current = new WeakReference<>(session);
        ChatPreview preview = active;
        if (preview != null && preview.session != session) Utils.runOnMainThread(preview::close);
    }

    static boolean allowed(UserSession session, DirectThreadKey key) {
        if (!SettingsStatus.chatPreview || !Pref.on(Settings.CHAT_PREVIEW) || session == null
                || session != current.get() || key == null || key.A00 == null || key.A00.isEmpty()
                || !InboxLock.allowsChatAccess()) return false;
        String account = HiddenChats.accountId(session);
        if (account == null || !account.equals(SharedPref.getStringPref(AccountSettings.OWNER_KEY, ""))
                || HiddenChats.isOpenFor(account) || HiddenChatsPref.ids(account).contains(key.A00)) return false;
        if (!HiddenChatsPref.hasPendingPeople(account)) return true;
        return key.A02 != null && !key.A02.isEmpty()
                && HiddenChatsShare.pendingPerson(key, account, HiddenChatsPref.hiddenUsers(account)) == null;
    }

    @SuppressWarnings("rawtypes")
    public static List menuOpening(List buttons, Context context, UserSession session, DirectThreadKey key) {
        menu.reset();
        try {
            if (!(context instanceof Activity) || buttons == null || buttons.isEmpty() || !allowed(session, key)) return buttons;
            for (Object button : buttons) if ("UNLOCKED_CHAT".equals(String.valueOf(button))) return buttons;
            host = new WeakReference<>((Activity) context);
            selected = new WeakReference<>(key);
            return menu.addTo(buttons, true, "NFB_SETTINGS", "SET_REMINDER");
        } catch (RuntimeException | LinkageError ignored) {
            return buttons;
        }
    }

    public static String[] menuLabels(List<?> buttons, String[] labels) {
        return menu.label(buttons, labels, "spookd_chat_preview_action", "spookd_chat_preview_action");
    }

    public static boolean onMenuButton(Object session, Object button, Object key) {
        if (!menu.owns(button)) return false;
        menu.reset();
        Activity activity = host.get();
        DirectThreadKey thread = selected.get();
        // Always consume our borrowed button, even if the account changed while the menu was open.
        try {
            if (activity != null && thread == key && allowed((UserSession) session, thread)) {
                new ChatPreview(activity, (UserSession) session, thread).start();
            }
        } catch (RuntimeException | LinkageError ignored) {
            if (active != null) active.close();
        }
        return true;
    }

    // ChatPreviewPatch supplies the session-, lock- and thread-checked cache lookup and sorted snapshot.
    private static Object cachedEntry(UserSession session, DirectThreadKey key) { return null; }
    private static List<?> messages(Object entry) { return null; }

    private void start() {
        if (active != null) active.close();
        active = this;
        activity.getApplication().registerActivityLifecycleCallbacks(this);
        Utils.runOnBackgroundThread(() -> {
            try {
                if (active != this || current.get() != session) return;
                Object entry = cachedEntry(session, key);
                List<Row> rows = new ArrayList<>();
                if (entry != null) {
                    List<?> items = messages(entry);
                    for (int i = Math.max(0, items.size() - RECENT_ITEMS); i < items.size(); i++) {
                        Row row = text(chat, new DirectItem(items.get(i)));
                        if (row != null) rows.add(row);
                    }
                }
                Utils.runOnMainThread(() -> show(entry, rows));
            } catch (RuntimeException | LinkageError ignored) {
                Utils.runOnMainThread(this::close);
            }
        });
    }

    static final class Row {
        final String id, text;
        final boolean mine;

        Row(String id, String text, boolean mine) {
            this.id = id;
            this.text = text;
            this.mine = mine;
        }
    }

    static Row text(String chat, DirectItem item) {
        if (!"text".equals(item.getItemType()) || item.isHideInThread()) return null;
        // Some inbox items omit their own key; the containing entry has already been checked.
        String thread = item.getThreadId();
        if (thread != null && !chat.equals(thread)) return null;
        String body = item.getText();
        return body == null || body.trim().isEmpty() ? null : new Row(item.getItemId(), body, item.isSentByViewer());
    }

    private boolean visible() {
        try {
            return active == this && !activity.isFinishing() && !activity.isDestroyed()
                    && chat.equals(key.A00) && allowed(session, key);
        } catch (RuntimeException | LinkageError ignored) {
            return false;
        }
    }

    private void show(Object entry, List<Row> rows) {
        try {
            if (!visible()) {
                close();
                return;
            }
            if (entry == null || entry != cachedEntry(session, key)) {
                Utils.showToastShort(str("spookd_chat_preview_empty"));
                close();
                return;
            }
            Context context = InstagramPreferenceStyle.dialogContext(activity);
            LinearLayout list = new LinearLayout(context);
            list.setOrientation(LinearLayout.VERTICAL);
            list.setGravity(Gravity.BOTTOM);
            for (Row row : rows) {
                TextView label = new TextView(context);
                SpookdType.apply(label, SpookdType.BODY);
                label.setPadding(Dim.dp24, Dim.dp4, Dim.dp24, Dim.dp4);
                label.setGravity(row.mine ? Gravity.END : Gravity.START);
                label.setText(row.text);
                label.setTag(row.id);
                list.addView(label, MATCH_PARENT, WRAP_CONTENT);
            }
            ScrollView viewport = viewport(list, Pref.on(Settings.CHAT_PREVIEW_SCROLL));
            FrameLayout frame = new FrameLayout(context);
            int height = activity.getWindow().getDecorView().getHeight();
            frame.addView(viewport, MATCH_PARENT, previewHeight(height, Pref.value(Settings.CHAT_PREVIEW_SIZE)));
            AlertDialog.Builder builder = new AlertDialog.Builder(context).setTitle(str("spookd_chat_preview"))
                    .setNegativeButton(str("spookd_close"), null)
                    .setPositiveButton(str("spookd_chat_preview_open"), (d, which) -> open(entry, viewport));
            if (rows.isEmpty()) builder.setMessage(str("spookd_chat_preview_empty"));
            else builder.setView(frame);
            dialog = builder.create();
            dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
            dialog.setOnDismissListener(d -> close());
            dialog.show();
            View decor = dialog.getWindow().getDecorView();
            decor.getViewTreeObserver().addOnPreDrawListener(() -> {
                if (visible()) return true;
                decor.post(this::close);
                return false;
            });
        } catch (RuntimeException | LinkageError ignored) {
            close();
        }
    }

    static int previewHeight(int height, String size) {
        return Math.round(height * ("small".equals(size) ? .30f : "medium".equals(size) ? .45f : .62f));
    }

    static ScrollView viewport(LinearLayout list, boolean scroll) {
        ScrollView viewport = new ScrollView(list.getContext());
        viewport.setImportantForAutofill(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS);
        viewport.setFillViewport(true);
        viewport.addView(list, MATCH_PARENT, WRAP_CONTENT);
        viewport.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
            if (oldB == oldT) v.scrollTo(0, list.getHeight());
        });
        if (!scroll) {
            viewport.setVerticalScrollBarEnabled(false);
            viewport.setOverScrollMode(View.OVER_SCROLL_NEVER);
            viewport.setOnScrollChangeListener((v, x, y, oldX, oldY) -> v.scrollTo(0, list.getHeight()));
        }
        return viewport;
    }

    static Intent chatIntent(String chat, ScrollView viewport) {
        Uri.Builder link = Uri.parse("instagram://direct-thread").buildUpon().appendQueryParameter("thread_id", chat);
        LinearLayout list = (LinearLayout) viewport.getChildAt(0);
        int middle = viewport.getScrollY() + viewport.getHeight() / 2;
        if (viewport.getHeight() > 0 && list.getHeight() - middle >= viewport.getHeight()) {
            for (int i = 0; i < list.getChildCount(); i++) {
                View row = list.getChildAt(i);
                if (row.getBottom() <= middle) continue;
                String id = (String) row.getTag();
                if (id != null && !id.isEmpty()) link.appendQueryParameter("scroll_to_message_id", id);
                break;
            }
        }
        return new Intent(Intent.ACTION_VIEW, link.build()).setPackage(viewport.getContext().getPackageName());
    }

    private void open(Object entry, ScrollView viewport) {
        try {
            if (visible() && entry == cachedEntry(session, key)) activity.startActivity(chatIntent(chat, viewport));
        } catch (RuntimeException | LinkageError ignored) {
            // Never fall back to another app or log a private link.
        }
    }

    @Override public void onActivityPaused(Activity paused) {
        if (paused == activity) close();
    }

    private void close() {
        if (active != this) return;
        active = null;
        activity.getApplication().unregisterActivityLifecycleCallbacks(this);
        if (dialog != null) dialog.dismiss();
    }
}
