/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.morphe.extension.instagram.settings.preference.widgets;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.preference.Preference;
import android.util.AttributeSet;
import android.view.View;
import android.view.ViewGroup;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.shared.Logger;
import app.morphe.extension.instagram.patches.customise.emoji.EmojiFontStorage;
import app.morphe.extension.instagram.settings.ActivityHook;
import app.morphe.extension.instagram.settings.SettingsReset;
import app.morphe.extension.instagram.constants.Constants;
import app.morphe.extension.instagram.settings.preference.fragments.FragmentHook;
import app.morphe.extension.instagram.patches.customise.font.FontStorage;
import app.morphe.extension.instagram.patches.download.DownloadMapping;
import app.morphe.extension.instagram.patches.devFlags.RecommendedFlags;
import app.morphe.extension.instagram.ui.InstagramUi;
import app.morphe.extension.instagram.utils.InstaUtils;
import app.morphe.extension.instagram.patches.focusLock.FocusLockDialogs;
import app.morphe.extension.instagram.patches.dm.SavedMessagesHook;
import app.morphe.extension.instagram.patches.analyzer.ProfileAnalyzer;

import static app.morphe.extension.instagram.utils.IgStr.str;

public class ButtonPref extends Preference {
    private final Context context;
    private boolean pressedHighlightEnabled;


    public ButtonPref(Context context) {
        super(context);
        this.context = context;
        init();
    }

    public ButtonPref(Context context, AttributeSet attrs) {
        super(context, attrs);
        this.context = context;
        init();
    }

    public ButtonPref(Context context, AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        this.context = context;
        init();
    }


    private void confirmFontDeletion(Runnable deleteFont) {
        new AlertDialog.Builder(InstagramPreferenceStyle.dialogContext(context))
                .setMessage(getTitle())
                .setNegativeButton(str("spookd_cancel"), null)
                .setPositiveButton(str("spookd_delete"), (dialog, which) -> deleteFont.run())
                .show();
    }

    private static void showFontDeleteResult(FontStorage.DeleteResult result) {
        Utils.showToastShort(str(
                result == FontStorage.DeleteResult.DELETED ? "spookd_pref_delete_font_success" :
                result == FontStorage.DeleteResult.NOT_FOUND ? "spookd_pref_delete_font_warn" :
                        "spookd_pref_delete_font_fail"));
    }

    private void init() {

        setOnPreferenceClickListener(new OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                try {
                    String key = getKey();
                    if (key == null) {
                        return true;
                    }

                    if (key.equals("spookd_export_dev_overrides") || key.equals("spookd_import_dev_overrides") || key.equals("spookd_import_id_mapping")
                            || key.equals("spookd_export_pref") || key.equals("spookd_import_pref")
                            || key.equals("spookd_download_set_path") || key.equals("spookd_pref_add_font")
                            || key.equals("spookd_pref_add_emoji")) {
                        ActivityHook.launchFragment((Activity) context, key);

                    } else if (key.equals("spookd_reset_pref")) {
                        SettingsReset.showConfirmationDialog(context);

                    } else if (key.equals("spookd_focus_lock_action")) {
                        FocusLockDialogs.onActionPressed(context, ButtonPref.this);

                    } else if (key.equals("spookd_pref_delete_font")) {
                        confirmFontDeletion(() -> showFontDeleteResult(FontStorage.delete()));
                    } else if (key.equals("spookd_pref_delete_emoji")) {
                        confirmFontDeletion(() -> Utils.runOnBackgroundThread(() -> {
                            FontStorage.DeleteResult result = EmojiFontStorage.delete();
                            Utils.runOnMainThread(() -> showFontDeleteResult(result));
                        }));

                    } else if (key.equals("spookd_export_experiment_list")) {
                        InstaUtils.exportExperiments(false);

                    } else if (key.equals("spookd_export_experiment_mappings")) {
                        InstaUtils.exportExperiments(true);

                    } else if (key.equals("spookd_download_id_mapping")) {
                        DownloadMapping.downloadMapping();

                    } else if (key.equals("spookd_view_saved_instants")) {
                        ActivityHook.launchActivity(context,
                                app.morphe.extension.instagram.patches.instants.InstantsVaultActivity.class);

                    } else if (key.equals("spookd_private_gallery")) {
                        ActivityHook.startPrivateGalleryActivity(context);

                    } else if (key.equals("spookd_download_history")) {
                        ActivityHook.startDownloadHistoryActivity(context);

                    } else if (key.equals("view_deleted_messages")) {
                        SavedMessagesHook.openDeletedMessages(context);

                    } else if (key.equals("profile_analyzer")) {
                        ActivityHook.startProfileAnalyzerActivity(context);

                    } else if (isFragmentNavigation(key)) {
                        FragmentHook.startFragment(key);

                    } else if (key.equals("spookd_rec_flags_refresh_file")) {
                        RecommendedFlags.downloadRecommendedFlagsFile();
                    }
                } catch (Exception e) {
                    Utils.showToastShort(String.valueOf(e));
                    Logger.printException(() -> "Preference button onclick failure", e);
                }
                return true;
            }
        });
    }

    @Override
    protected View onCreateView(ViewGroup parent) {
        return InstagramPreferenceStyle.createPreferenceView(context, InstagramPreferenceStyle.TRAILING_CHEVRON, iconResourceNameForKey(getKey()));
    }

    @Override
    protected void onBindView(View view) {
        String key = getKey();
        if ("profile_analyzer".equals(key)) ProfileAnalyzer.onRowDisplayed(this);
        InstagramPreferenceStyle.bindText(this, view);
        InstagramPreferenceStyle.bindIcon(view, iconResourceNameForKey(key));
        InstagramPreferenceStyle.setTrailingVisible(view, hasVisibleTrail(key));
        InstagramPreferenceStyle.setPressedHighlightEnabled(
                view,
                pressedHighlightEnabled
        );
    }

    private static boolean isFragmentNavigation(String key) {
        return key != null && key.startsWith("spookd_frag_");
    }

    private static boolean hasVisibleTrail(String key) {
        return isFragmentNavigation(key)
                || (key != null
                && (key.equals("spookd_export_dev_overrides")
                || key.equals("spookd_import_dev_overrides")
                || key.equals("spookd_import_id_mapping")
                || key.equals("spookd_export_pref")
                || key.equals("spookd_import_pref")
                || key.equals("spookd_reset_pref")
                || key.equals("spookd_focus_lock_action")
                || key.equals("spookd_download_set_path")
                || key.equals("spookd_export_experiment_list")
                || key.equals("spookd_export_experiment_mappings")
                || key.equals("spookd_download_id_mapping")
                || key.equals("spookd_rec_flags_refresh_file")
                || key.equals("spookd_view_saved_instants")
                || key.equals("spookd_private_gallery")
                || key.equals("spookd_download_history")
                || key.equals("spookd_pref_add_font")
                || key.equals("spookd_pref_delete_font")
                || key.equals("spookd_pref_add_emoji")
                || key.equals("spookd_pref_delete_emoji")
                || key.equals("view_deleted_messages")
                || key.equals("profile_analyzer")));
    }

    public void setPressedHighlightEnabled(boolean enabled) {
        if (pressedHighlightEnabled != enabled) {
            pressedHighlightEnabled = enabled;
            notifyChanged();
        }
    }

    public static String iconResourceNameForKey(String key) {
        if (key == null) {
            return null;
        }
        if (key.equals(Constants.SPOOKD_FRAGMENT_ADS)) {
            return InstagramUi.DRAWABLE_ADS_ICON;
        }
        if (key.equals(Constants.SPOOKD_FRAGMENT_GHOST)) {
            return InstagramUi.DRAWABLE_GHOST_ICON;
        }
        if (key.equals(Constants.SPOOKD_FRAGMENT_STORY)) {
            return InstagramUi.DRAWABLE_STORY_ICON;
        }
        if (key.equals(Constants.SPOOKD_FRAGMENT_LINKS)) {
            return InstagramUi.DRAWABLE_LINK_ICON;
        }
        if (key.equals(Constants.SPOOKD_FRAGMENT_DISTRACTION_FREE)) {
            return InstagramUi.DRAWABLE_TARGET_ICON;
        }
        if (key.equals(Constants.SPOOKD_FRAGMENT_MISC)) {
            return InstagramUi.DRAWABLE_APPEARANCE_ICON;
        }
        if (key.equals(Constants.SPOOKD_FRAGMENT_DOWNLOAD_MEDIA)) {
            return InstagramUi.DRAWABLE_DOWNLOAD_ICON;
        }
        if (key.equals(Constants.SPOOKD_FRAGMENT_NAV_BTNS)) {
            return InstagramUi.DRAWABLE_NAVIGATION_ICON;
        }
        if (key.equals(Constants.SPOOKD_FRAGMENT_DEV_OPTIONS)) {
            return InstagramUi.DRAWABLE_GEAR_ICON;
        }
        if (key.equals(Constants.SPOOKD_FRAGMENT_ABOUT)) {
            return InstagramUi.DRAWABLE_DEBUG_ICON;
        }
        if (key.equals(Constants.SPOOKD_FRAGMENT_ACTION_BAR)) {
            return InstagramUi.DRAWABLE_COLLECTIONS_ICON;
        }
        if (key.equals(Constants.SPOOKD_FRAGMENT_DM)) {
            return InstagramUi.DRAWABLE_SHARE_TO_DIRECT;
        }
        if (key.equals(Constants.SPOOKD_FRAGMENT_FILTER_CONTENT)) {
            return InstagramUi.DRAWABLE_FILTER_ICON;
        }
        if(key.equals(Constants.SPOOKD_FRAGMENT_INSTANTS)){
            return InstagramUi.DRAWABLE_INSTANTS_ICON;
        }
        if (key.equals(Constants.SPOOKD_FRAGMENT_PROFILE)) {
            return InstagramUi.DRAWABLE_PROFILE_ICON;
        }
        if (key.equals(Constants.SPOOKD_FRAGMENT_PLAYBACK)) {
            return InstagramUi.DRAWABLE_REELS_ICON;
        }
        return null;
    }

}
