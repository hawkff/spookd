package app.morphe.extension.instagram.patches.download.gallery;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.text.format.DateUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import app.morphe.extension.instagram.patches.dm.vault.PlainMedia;
import app.morphe.extension.instagram.patches.dm.vault.VaultViewer;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;
import app.morphe.extension.instagram.settings.preference.widgets.SpookdType;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * Recent downloads, newest first, built in code inside the app's modal activity. The UI runs on the
 * main thread; the history is read and cleared on one background thread.
 */
public final class DownloadHistoryActivity {
    private static final Executor JOBS = Executors.newSingleThreadExecutor();

    private DownloadHistoryActivity() {
    }

    /** Main thread, from the launch dispatch. */
    public static void open(Activity activity) {
        GalleryScreen.open(activity, Screen::new);
    }

    private static final class Screen extends GalleryScreen {
        private final Handler ui = new Handler(Looper.getMainLooper());
        private final Runnable refresh = this::reload;
        private final AtomicBoolean changePosted = new AtomicBoolean();
        // Runs on the writing thread; a burst of changes posts one reload.
        private final Runnable onChange = () -> {
            if (changePosted.compareAndSet(false, true)) {
                ui.post(() -> {
                    changePosted.set(false);
                    // Qualified: a simple name here would be a forward reference.
                    if (!this.closed) reload();
                });
            }
        };
        // Only after the credential was confirmed; the screen-lock notice reads no history.
        private boolean unlocked;
        private final Adapter adapter = new Adapter();
        private List<DownloadHistory.Entry> entries = new ArrayList<>();
        private TextView empty;
        private ListView list;
        private TextView filter;
        // Main thread; null shows every status or kind.
        private String statusFilter;
        private String kindFilter;
        private int loads;
        private boolean closed;

        Screen(Activity activity) {
            super(activity);
        }

        @Override
        String title() {
            return str("spookd_download_history");
        }

        @Override
        void showNotice() {
            super.showNotice();
            watchLifecycle();
        }

        @Override
        void setup() {
            unlocked = true;
            filter = action(str("spookd_gallery_filter"), v -> chooseFilter());
            LinearLayout root = buildRoot(filter, action(str("spookd_download_history_clear"), v -> confirmClear()));
            empty = message(str("spookd_download_history_empty"));
            empty.setVisibility(View.GONE);
            root.addView(empty, filling());
            list = new ListView(activity);
            list.setAdapter(adapter);
            list.setOnItemClickListener((parent, view, position, id) -> openSaved(entries.get(position)));
            root.addView(list, filling());
            watchLifecycle();
            DownloadHistory.setListener(onChange);
            reload();
        }

        private TextView action(String label, View.OnClickListener click) {
            TextView view = text(label, SpookdType.BODY, InstagramPreferenceStyle.primaryTextColor());
            view.setPadding(dp(12), dp(8), dp(4), dp(8));
            view.setMinHeight(dp(SpookdType.MIN_TOUCH));
            view.setGravity(Gravity.CENTER_VERTICAL);
            view.setOnClickListener(click);
            return view;
        }

        @Override
        void onResumed() {
            if (!unlocked || closed) return;
            DownloadHistory.setListener(onChange);
            reload();
        }

        @Override
        void onPaused() {
            DownloadHistory.removeListener(onChange);
        }

        @Override
        void close() {
            VaultViewer.close(activity);
            DownloadHistory.removeListener(onChange);
            closed = true;
            ui.removeCallbacksAndMessages(null);
        }

        /** Main thread; the store's changes reload it, and Retry goes when its link expires. */
        private void reload() {
            int generation = ++loads;
            String status = statusFilter;
            String kind = kindFilter;
            JOBS.execute(() -> {
                List<DownloadHistory.Entry> loaded;
                try {
                    loaded = DownloadHistory.get().list(status, kind);
                } catch (Exception e) {
                    Logger.printException(() -> "Download history: cannot list", e);
                    loaded = new ArrayList<>();
                }
                List<DownloadHistory.Entry> result = loaded;
                ui.post(() -> {
                    if (closed || generation != loads) return;
                    entries = result;
                    adapter.notifyDataSetChanged();
                    empty.setText(str(status == null && kind == null
                            ? "spookd_download_history_empty" : "spookd_download_history_no_match"));
                    empty.setVisibility(result.isEmpty() ? View.VISIBLE : View.GONE);
                    list.setVisibility(result.isEmpty() ? View.GONE : View.VISIBLE);
                    ui.removeCallbacks(refresh);
                    long now = System.currentTimeMillis();
                    long next = Long.MAX_VALUE;
                    for (DownloadHistory.Entry entry : result) {
                        long expiresAt = DownloadHistory.retryExpiresAt(entry.id);
                        if (expiresAt > now) next = Math.min(next, expiresAt);
                    }
                    if (next != Long.MAX_VALUE) ui.postDelayed(refresh, next - now);
                });
            });
        }

        /** One list for both filters: a status row sets the status, a type row the type. */
        private void chooseFilter() {
            String[] statuses = {null, DownloadHistory.FAILED, DownloadHistory.CANCELLED, DownloadHistory.SAVED};
            String[] kinds = {null, GalleryItem.PHOTO, GalleryItem.VIDEO, GalleryItem.AUDIO};
            String[] labels = {str("spookd_download_history_filter_all"), str("spookd_download_history_filter_failed"),
                    str("spookd_download_history_filter_cancelled"),
                    str("spookd_download_history_filter_done"), str("spookd_gallery_all_types"),
                    str("spookd_gallery_photos"), str("spookd_gallery_videos"),
                    str("spookd_download_history_filter_audio")};
            CharSequence[] shown = new CharSequence[labels.length];
            for (int i = 0; i < labels.length; i++) {
                boolean checked = i < statuses.length ? TextUtils.equals(statuses[i], statusFilter)
                        : TextUtils.equals(kinds[i - statuses.length], kindFilter);
                shown[i] = (checked ? "✓ " : "") + labels[i];
            }
            new AlertDialog.Builder(InstagramPreferenceStyle.dialogContext(activity))
                    .setItems(shown, (d, which) -> {
                        if (which < statuses.length) statusFilter = statuses[which];
                        else kindFilter = kinds[which - statuses.length];
                        int active = (statusFilter == null ? 0 : 1) + (kindFilter == null ? 0 : 1);
                        filter.setText(active == 0 ? str("spookd_gallery_filter")
                                : str("spookd_gallery_filter") + " (" + active + ")");
                        reload();
                    })
                    .show();
        }

        private void confirmClear() {
            new AlertDialog.Builder(InstagramPreferenceStyle.dialogContext(activity))
                    .setMessage(str("spookd_download_history_clear_confirm"))
                    .setPositiveButton(str("spookd_download_history_clear"), (d, which) -> JOBS.execute(() -> {
                        try {
                            DownloadHistory.get().clear();
                        } catch (Exception e) {
                            Logger.printException(() -> "Download history: cannot clear", e);
                        }
                    }))
                    .setNegativeButton(str("spookd_cancel"), null)
                    .show();
        }

        /** Opens a saved gallery item in the gallery's viewer, or a download folder file in another app. */
        private void openSaved(DownloadHistory.Entry entry) {
            if (!DownloadHistory.SAVED.equals(entry.status)) return;
            try {
                if (entry.galleryFile != null) {
                    VaultViewer.showFor(activity,
                            () -> new VaultViewer.Opened(new PlainMedia(entry.galleryFile), entry.kind));
                } else if (entry.document != null) {
                    String name = entry.fileName == null ? "" : entry.fileName;
                    activity.startActivity(new Intent(Intent.ACTION_VIEW)
                            .setDataAndType(Uri.parse(entry.document), GalleryActions.mimeType(name, entry.kind))
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                } else {
                    Utils.showToastShort(str("spookd_download_history_gone"));
                }
            } catch (Exception e) {
                Logger.printException(() -> "Download history: cannot open " + entry.id, e);
                Utils.showToastShort(str("spookd_gallery_action_failed"));
            }
        }

        private void retry(DownloadHistory.Entry entry) {
            if (!Utils.isNetworkConnected()) {
                Utils.showToastShort(str("spookd_no_internet"));
                return;
            }
            try {
                if (!DownloadHistory.retry(activity, entry.id, System.currentTimeMillis())) {
                    Utils.showToastShort(str("spookd_download_history_expired"));
                }
            } catch (Exception e) {
                Logger.printException(() -> "Download history: cannot retry " + entry.id, e);
                Utils.showToastShort(str("spookd_gallery_action_failed"));
            }
            adapter.notifyDataSetChanged();
        }

        private static String status(DownloadHistory.Entry entry) {
            if (DownloadHistory.DOWNLOADING.equals(entry.status)) return str("spookd_download_history_downloading");
            if (DownloadHistory.CANCELLED.equals(entry.status)) return str("spookd_download_history_cancelled");
            if (DownloadHistory.SAVED.equals(entry.status)) {
                return str(entry.inGallery ? "spookd_download_history_saved_gallery" : "spookd_download_history_saved_folder");
            }
            return entry.error == null ? str("spookd_download_history_interrupted")
                    : str("spookd_download_history_failed", entry.error);
        }

        private final class Adapter extends BaseAdapter {
            @Override
            public int getCount() {
                return entries.size();
            }

            @Override
            public Object getItem(int position) {
                return entries.get(position);
            }

            @Override
            public long getItemId(int position) {
                return entries.get(position).id;
            }

            @Override
            public View getView(int position, View convertView, ViewGroup parent) {
                RowView row = convertView instanceof RowView ? (RowView) convertView : new RowView();
                row.bind(entries.get(position));
                return row;
            }
        }

        /** Owner and details, Cancel while it downloads, and Retry while a failed or cancelled download can run again. */
        private final class RowView extends LinearLayout {
            private final TextView name = text(null, SpookdType.BODY, InstagramPreferenceStyle.primaryTextColor());
            private final TextView details =
                    text(null, SpookdType.SECONDARY, InstagramPreferenceStyle.secondaryTextColor());
            private final TextView file =
                    text(null, SpookdType.SECONDARY, InstagramPreferenceStyle.secondaryTextColor());
            private final TextView actionButton =
                    text(null, SpookdType.LABEL, InstagramPreferenceStyle.primaryTextColor());

            RowView() {
                super(activity);
                setOrientation(HORIZONTAL);
                setGravity(Gravity.CENTER_VERTICAL);
                setPadding(dp(SpookdType.SPACE_L), dp(SpookdType.SPACE_M),
                        dp(SpookdType.SPACE_S), dp(SpookdType.SPACE_M));
                LinearLayout texts = new LinearLayout(activity);
                texts.setOrientation(VERTICAL);
                name.setSingleLine(true);
                name.setEllipsize(TextUtils.TruncateAt.END);
                details.setMaxLines(3);
                details.setEllipsize(TextUtils.TruncateAt.END);
                file.setSingleLine(true);
                file.setEllipsize(TextUtils.TruncateAt.MIDDLE);
                texts.addView(name);
                texts.addView(details);
                texts.addView(file);
                addView(texts, weighted());
                actionButton.setPadding(dp(12), dp(8), dp(8), dp(8));
                actionButton.setMinHeight(dp(SpookdType.MIN_TOUCH));
                actionButton.setGravity(Gravity.CENTER_VERTICAL);
                // A clickable child that takes focus would stop the row's own taps.
                actionButton.setFocusable(false);
                addView(actionButton);
            }

            void bind(DownloadHistory.Entry entry) {
                boolean owner = !TextUtils.isEmpty(entry.ownerUsername);
                // Under the owner, the file name tells that owner's downloads apart.
                file.setText(owner ? entry.fileName : null);
                file.setVisibility(owner && !TextUtils.isEmpty(entry.fileName) ? View.VISIBLE : View.GONE);
                name.setText(owner ? entry.ownerUsername
                        : !TextUtils.isEmpty(entry.fileName) ? entry.fileName : str("spookd_unknown"));
                String kind = str(GalleryItem.VIDEO.equals(entry.kind) ? "spookd_media_video"
                        : GalleryItem.AUDIO.equals(entry.kind) ? "spookd_gallery_audio" : "spookd_media_photo");
                String time = DateUtils.formatDateTime(activity, entry.startedAt,
                        DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_MONTH);
                details.setText(kind + " · " + time + " · " + status(entry));
                boolean canCancel = DownloadHistory.DOWNLOADING.equals(entry.status) && DownloadHistory.canCancel(entry.id);
                boolean canRetry = (DownloadHistory.FAILED.equals(entry.status) || DownloadHistory.CANCELLED.equals(entry.status))
                        && DownloadHistory.canRetry(entry.id, System.currentTimeMillis());
                actionButton.setText(str(canCancel ? "spookd_cancel" : "spookd_download_history_retry"));
                actionButton.setVisibility(canCancel || canRetry ? View.VISIBLE : View.GONE);
                actionButton.setOnClickListener(v -> {
                    if (canCancel) {
                        DownloadHistory.cancel(entry.id);
                        adapter.notifyDataSetChanged();
                    } else {
                        retry(entry);
                    }
                });
            }
        }
    }
}
