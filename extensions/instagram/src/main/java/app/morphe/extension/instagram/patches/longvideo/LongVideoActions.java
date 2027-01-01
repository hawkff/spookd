package app.morphe.extension.instagram.patches.longvideo;

import static app.morphe.extension.instagram.utils.IgStr.str;

import android.content.Context;
import android.view.View;

import app.morphe.extension.instagram.patches.download.ActionButton;
import app.morphe.extension.shared.Logger;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;

public final class LongVideoActions implements Function0<Unit>, View.OnClickListener {
    private final Object controller;
    private final String mediaId;
    public final int icon;
    public final String label;

    private LongVideoActions(Object controller, String mediaId, int icon, String label) {
        this.controller = controller;
        this.mediaId = mediaId;
        this.icon = icon;
        this.label = label;
    }

    // Compose can render before the fragment resumes. Bind the row's own target and validate it on tap.
    public static LongVideoActions create(Context context, Object controller, String mediaId, boolean more) {
        try {
            if (!LongVideo.enabled() || context == null || controller == null || mediaId == null || mediaId.isEmpty()) {
                return null;
            }
            int icon = ActionButton.iconResource(context);
            if (icon == 0) return null;
            return new LongVideoActions(controller, mediaId, icon,
                    more ? str("spookd_long_video_actions") : ActionButton.description());
        } catch (Exception | LinkageError e) {
            Logger.printException(() -> "Could not add long video actions", e);
            return null;
        }
    }

    @Override public Unit invoke() {
        try {
            if (LongVideo.isCurrent(controller, mediaId)) LongVideo.openActions(controller, mediaId);
        } catch (Exception | LinkageError e) {
            Logger.printException(() -> "Could not open long video actions", e);
        }
        return Unit.INSTANCE;
    }

    @Override public void onClick(View view) {
        invoke();
    }
}
