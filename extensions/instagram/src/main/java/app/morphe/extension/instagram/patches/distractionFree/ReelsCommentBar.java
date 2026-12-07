/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.patches.distractionFree;

import android.view.View;
import android.view.ViewGroup;

import app.morphe.extension.shared.Logger;

public final class ReelsCommentBar {
    private ReelsCommentBar() {}

    public static void removePrompt(View prompt) {
        try {
            if (!(prompt.getParent() instanceof ViewGroup)) return;
            ViewGroup row = (ViewGroup) prompt.getParent();
            // Instagram can show the composer again when the active Reel changes.
            row.removeView(prompt);
            row.setVisibility(View.GONE);
            // The outer frame can still hold other controls.
            if (row.getParent() instanceof View) {
                View frame = (View) row.getParent();
                ViewGroup.LayoutParams params = frame.getLayoutParams();
                if (params == null) return;
                params.height = ViewGroup.LayoutParams.WRAP_CONTENT;
                frame.setLayoutParams(params);
            }
        } catch (Throwable t) {
            Logger.printException(() -> "Failed to hide the Reels comment prompt", t);
        }
    }
}
