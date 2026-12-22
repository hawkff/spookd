package app.morphe.extension.instagram.patches.download.gallery.editor;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Bitmap;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.util.concurrent.Callable;
import java.util.concurrent.Executor;

import app.morphe.extension.instagram.patches.download.gallery.Gallery;
import app.morphe.extension.instagram.patches.download.gallery.GalleryItem;
import app.morphe.extension.instagram.patches.download.gallery.GalleryStore;
import app.morphe.extension.instagram.settings.preference.widgets.InstagramPreferenceStyle;
import app.morphe.extension.instagram.settings.preference.widgets.SpookdType;
import app.morphe.extension.instagram.ui.InstagramUi;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.shared.Utils;

/**
 * The full-screen window of the private gallery's editors, with Cancel and Save in its toolbar. Edits are saved as
 * new gallery items beside the untouched original.
 */
abstract class EditorDialog extends Dialog {
    private static final int JPEG_QUALITY = 95;

    /** One private gallery download to edit; {@code saved} runs on the main thread after each save. */
    static final class Source {
        final File file;
        final GalleryItem item;
        final String subFolder;
        final String fileName;
        final Runnable saved;

        Source(File file, GalleryItem item, String subFolder, String fileName, Runnable saved) {
            this.file = file;
            this.item = item;
            this.subFolder = subFolder;
            this.fileName = fileName;
            this.saved = saved;
        }
    }

    /** Background-thread work that writes a new item into {@code part}. */
    interface Output {
        void write(File part) throws Exception;
    }

    private final Activity activity;
    final Source source;
    final File file;
    final float density;
    final int primaryColor = InstagramPreferenceStyle.primaryTextColor();
    final int backgroundColor = InstagramPreferenceStyle.backgroundColor();
    /** The column under the toolbar. */
    final LinearLayout root;
    final TextView saveAction;

    EditorDialog(Activity activity, Source source, String title) {
        super(activity, InstagramUi.isDarkMode() ? android.R.style.Theme_DeviceDefault_NoActionBar_Fullscreen
                : android.R.style.Theme_DeviceDefault_Light_NoActionBar_Fullscreen);
        this.activity = activity;
        this.source = source;
        file = source.file;
        Context context = getContext();
        density = context.getResources().getDisplayMetrics().density;
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        getWindow().setNavigationBarColor(backgroundColor);
        if (!InstagramUi.isDarkMode()) {
            View decor = getWindow().getDecorView();
            decor.setSystemUiVisibility(decor.getSystemUiVisibility() | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        }

        root = new LinearLayout(context);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(backgroundColor);
        root.setOnApplyWindowInsetsListener((v, insets) -> {
            v.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                    insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            return insets;
        });

        LinearLayout toolbar = new LinearLayout(context);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setPadding(dp(SpookdType.SPACE_XS), 0, dp(SpookdType.SPACE_XS), 0);
        toolbar.addView(action(str("spookd_cancel"), v -> leave()));
        TextView titleView = new TextView(context);
        titleView.setText(title);
        InstagramPreferenceStyle.applyToolbarTitle(titleView);
        titleView.setTextColor(primaryColor);
        titleView.setGravity(Gravity.CENTER);
        toolbar.addView(titleView, weighted());
        saveAction = action(str("spookd_photo_editor_save"), v -> save());
        saveAction.setTextColor(InstagramPreferenceStyle.selectionColor());
        toolbar.addView(saveAction);
        toolbar.setMinimumHeight(dp(SpookdType.TOOLBAR_HEIGHT));
        root.addView(toolbar);
        setContentView(root);
    }

    /** Main thread: shows the editor and loads it on {@code worker}. Never throws; null when it cannot open. */
    static Dialog open(Callable<EditorDialog> create, Executor worker) {
        try {
            EditorDialog editor = create.call();
            editor.show();
            worker.execute(editor::load);
            return editor;
        } catch (Exception e) {
            Logger.printException(() -> "Cannot show the editor", e);
            Utils.showToastShort(str("spookd_gallery_action_failed"));
            return null;
        }
    }

    /** Background thread: reads the file and returns what then shows it on the main thread. */
    abstract Runnable read() throws Exception;

    /** The toolbar's Save. */
    abstract void save();

    /** Cancel and Back: asks first when there is something to lose. */
    abstract void leave();

    private void load() {
        try {
            Runnable loaded = read();
            Utils.runOnMainThread(() -> {
                if (isShowing()) loaded.run();
            });
        } catch (Exception | OutOfMemoryError e) {
            Logger.printException(() -> "Editor: cannot open " + file.getName(), e);
            Utils.runOnMainThread(() -> {
                if (!isShowing()) return;
                Utils.showToastShort(str("spookd_media_unreadable"));
                dismiss();
            });
        }
    }

    @Override
    public void onBackPressed() {
        leave();
    }

    final void confirmDiscard(String message, Runnable discard) {
        new AlertDialog.Builder(InstagramPreferenceStyle.dialogContext(activity))
                .setMessage(message)
                .setPositiveButton(str("spookd_photo_editor_discard"), (d, which) -> discard.run())
                .setNegativeButton(str("spookd_photo_editor_keep_editing"), null)
                .show();
    }

    /** Background thread: a new gallery item, dropped when the gallery was cleared after {@code epoch}, then the cleanup. */
    final void publish(GalleryItem item, String name, long epoch, Output output) throws Exception {
        GalleryStore store = GalleryStore.get();
        File part = store.partFile();
        try {
            output.write(part);
            store.publish(part, item, source.subFolder, name, GalleryStore.Conflict.RENAME, epoch);
        } finally {
            // Publishing moved the part to its item name, so this only removes a partial file.
            part.delete();
        }
        Gallery.prune();
    }

    static void writeImage(File part, Bitmap image, Bitmap.CompressFormat format) throws IOException {
        try (OutputStream out = new FileOutputStream(part)) {
            if (!image.compress(format, JPEG_QUALITY, out)) throw new IOException("Cannot encode the image");
        }
    }

    final int dp(int value) {
        return (int) (value * density);
    }

    final TextView text(CharSequence value, int role) {
        TextView view = new TextView(getContext());
        view.setText(value);
        SpookdType.apply(view, role);
        view.setTextColor(primaryColor);
        view.setSingleLine(true);
        view.setEllipsize(TextUtils.TruncateAt.END);
        return view;
    }

    final TextView action(String value, View.OnClickListener click) {
        TextView view = text(value, SpookdType.LABEL);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(dp(SpookdType.MIN_TOUCH));
        view.setPadding(dp(SpookdType.SPACE_M), 0, dp(SpookdType.SPACE_M), 0);
        view.setOnClickListener(click);
        return view;
    }

    static void enable(View view, boolean enabled) {
        view.setEnabled(enabled);
        view.setAlpha(enabled ? 1f : 0.4f);
    }

    /** As wide as the row leaves. */
    static LinearLayout.LayoutParams weighted() {
        return new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
    }

    /** As high as the column leaves. */
    static LinearLayout.LayoutParams filling() {
        return new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1);
    }

    static FrameLayout.LayoutParams centered() {
        return new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER);
    }
}
