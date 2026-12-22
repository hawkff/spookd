/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.settings.preference.widgets;

import android.content.Context;

import app.morphe.extension.instagram.patches.focusLock.FocusLockDuration;

/**
 * The lock duration, as a slider sitting in the screen rather than behind a dialog.
 *
 * The steps are the ones in {@link FocusLockDuration}, which run from a minute to a few months,
 * so the slider moves in even notches while the time it represents grows quickly.
 */
public final class FocusLockDurationPreference extends SliderRowPreference {
    public FocusLockDurationPreference(Context context) {
        super(context, FocusLockDuration.stepCount() - 1, FocusLockDuration::labelForStep, () -> {});
    }

    @Override
    int saved() {
        return FocusLockDuration.currentStep();
    }

    @Override
    void save(int step) {
        FocusLockDuration.setStep(step);
    }
}
