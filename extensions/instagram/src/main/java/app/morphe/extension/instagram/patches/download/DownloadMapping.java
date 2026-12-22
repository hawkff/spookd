/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */


package app.morphe.extension.instagram.patches.download;

import static app.morphe.extension.instagram.utils.IgStr.str;

import androidx.fragment.app.Fragment;

import java.io.File;

import android.content.Context;

import app.morphe.extension.shared.Utils;
import app.morphe.extension.crimera.PikoUtils;
import app.morphe.extension.instagram.entity.InstagramDialogBox;
import app.morphe.extension.instagram.utils.InstaUtils;
import app.morphe.extension.instagram.constants.Constants;

public class DownloadMapping {

    private static final Context context = Utils.getContext();
    private static final String mappingsPath = context.getFilesDir() + "/mobileconfig/id_name_mapping.json";

    private static void getMappingsDialogBox(Context context) {
        InstagramDialogBox dialog = new InstagramDialogBox(context);

        dialog.setNegativeButton(str("spookd_cancel"),null);

        dialog.setPositiveButton(str("spookd_download_id_mapping"), (d, which) -> downloadMapping());

        dialog.setTitle(str("spookd_missing_mapping_file"));
        dialog.setMessage(str("spookd_missing_mapping_file_desc"));
        dialog.setCancelable(false);
        dialog.setCanceledOnTouchOutside(false);

        dialog.getDialog().show();
    }

    private static boolean isMappingFileExists() {
        try {
            File mappingFile = new File(mappingsPath);
            // Sometimes the app creates a dummy mappings file.
            // So checking the file size.
            return mappingFile.isFile() && mappingFile.length() > 10 * 1024; // 10 KB
        } catch (Exception e) {
            PikoUtils.logger(e);
            PikoUtils.toast(e.getMessage());
        }
        return false;

    }

    public static void checkMappings(Fragment fragment) {
        try {
            if (!isMappingFileExists()) {
                getMappingsDialogBox(fragment.requireContext());
            }
        } catch (Exception e) {
            PikoUtils.logger(e);
        }
    }

    public static void downloadMapping() {
        InstaUtils.downloadFile(Constants.SPOOKD_MAPPINGS_PATH, Utils.getAppVersionName() + ".json",
                new File(mappingsPath), () -> InstaUtils.restartApp(context));
    }

}
