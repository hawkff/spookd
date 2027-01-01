package app.morphe.extension.instagram.patches.longvideo;

import app.morphe.extension.instagram.utils.Pref;
import app.morphe.extension.shared.Logger;
import kotlin.Unit;
import kotlin.jvm.functions.Function0;

/** Marks only the standalone viewer's Send callback for Compose's combined click and long click. */
public final class LongVideoSend implements Function0<Unit> {
    private final Function0<Unit> tap;
    public final Function0<Unit> hold;

    private LongVideoSend(Object controller, String id, Function0<Unit> tap) {
        this.tap = tap;
        hold = () -> {
            try {
                // A failed or stale copy must never fall back to sharing.
                if (enabled()) LongVideo.copyLink(controller, id);
            } catch (Throwable t) {
                Logger.printException(() -> "Could not copy the long video link", t);
            }
            return Unit.INSTANCE;
        };
    }

    private static boolean enabled() {
        return LongVideo.enabled() && Pref.holdSendCopyLink();
    }

    public static Function0<Unit> bind(Object controller, String id, Function0<Unit> tap) {
        try {
            if (controller != null && id != null && !id.isEmpty() && enabled()) {
                return new LongVideoSend(controller, id, tap);
            }
        } catch (Throwable t) {
            Logger.printException(() -> "Could not bind long video Send", t);
        }
        return tap;
    }

    @Override
    public Unit invoke() {
        return tap.invoke();
    }
}
