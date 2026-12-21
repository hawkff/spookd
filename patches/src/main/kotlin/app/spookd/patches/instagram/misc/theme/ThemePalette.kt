/*
 * Copyright (C) 2026 piko <https://github.com/crimera/piko>
 *
 * See the included NOTICE file for GPLv3 §7(b) terms that apply to this code.
 */

package app.spookd.patches.instagram.misc.theme

internal const val MATERIAL_YOU_LIGHT_SWITCH_OFF_TRACK_FALLBACK = "#ffe2e6f0"
internal const val MATERIAL_YOU_DARK_SWITCH_OFF_TRACK_FALLBACK = "#ff2b3036"
internal const val MATERIAL_YOU_LIGHT_SWITCH_OFF_TRACK_DYNAMIC =
    "@android:color/system_neutral1_100"
internal const val MATERIAL_YOU_DARK_SWITCH_OFF_TRACK_DYNAMIC =
    "@android:color/system_neutral1_800"

internal val amoledSwitchMappings =
    mapOf(
        "material_unselected_track" to "#ff5e646d",
        "material_track_border" to "#ffa2aab4",
        "checkbox_unchecked_enabled" to "#ffa2aab4",
    )

// Static fallbacks used when Android dynamic colors are unavailable.
internal val materialYouLightFallbackAliases =
    mapOf(
        "spookd_dynamic_primary" to "#ff4557a5",
        "spookd_dynamic_primary_pressed" to "#ff36468c",
        "spookd_dynamic_primary_container" to "#ffdde1ff",
        "spookd_dynamic_primary_container_pressed" to "#ffc0c7ff",
        "spookd_dynamic_on_primary" to "#ffffffff",
        "spookd_dynamic_on_primary_container" to "#ff001456",
        "spookd_dynamic_background" to "#ffeef1f8",
        "spookd_dynamic_pressed_background" to "#ffe2e6f0",
        "spookd_dynamic_on_surface" to "#ff1a1c1f",
        "spookd_dynamic_on_surface_variant" to "#ff44474e",
        "spookd_dynamic_outline" to "#ff74777f",
        "spookd_dynamic_outline_variant" to "#ffc4c6d0",
        "spookd_dynamic_switch_off_track" to MATERIAL_YOU_LIGHT_SWITCH_OFF_TRACK_FALLBACK,
        "spookd_dynamic_prism_black" to "#ff121316",
        "spookd_dynamic_prism_white" to "#ffeef1f8",
    )

internal val materialYouDarkFallbackAliases =
    mapOf(
        "spookd_dynamic_primary" to "#ff8ea0ff",
        "spookd_dynamic_primary_pressed" to "#ffc0c7ff",
        "spookd_dynamic_primary_container" to "#ff31448f",
        "spookd_dynamic_primary_container_pressed" to "#ff3f55a8",
        "spookd_dynamic_on_primary" to "#ff101a3f",
        "spookd_dynamic_on_primary_container" to "#ffe0e0ff",
        "spookd_dynamic_background" to "#ff121316",
        "spookd_dynamic_pressed_background" to "#ff1d1f22",
        "spookd_dynamic_on_surface" to "#ffe1e3e6",
        "spookd_dynamic_on_surface_variant" to "#ffc1c7cf",
        "spookd_dynamic_outline" to "#ff8b929b",
        "spookd_dynamic_outline_variant" to "#ff3f4750",
        "spookd_dynamic_switch_off_track" to MATERIAL_YOU_DARK_SWITCH_OFF_TRACK_FALLBACK,
        "spookd_dynamic_prism_black" to "#ff121316",
        "spookd_dynamic_prism_white" to "#ffe1e3e6",
    )

private val materialYouLightDynamicAliases =
    mapOf(
        "spookd_dynamic_primary" to "@android:color/system_accent1_600",
        "spookd_dynamic_primary_pressed" to "@android:color/system_accent1_700",
        "spookd_dynamic_primary_container" to "@android:color/system_accent1_100",
        "spookd_dynamic_primary_container_pressed" to "@android:color/system_accent1_200",
        "spookd_dynamic_on_primary" to "@android:color/system_neutral1_10",
        "spookd_dynamic_on_primary_container" to "@android:color/system_accent1_900",
        "spookd_dynamic_background" to "@android:color/system_accent1_50",
        "spookd_dynamic_pressed_background" to "@android:color/system_accent1_100",
        "spookd_dynamic_on_surface" to "@android:color/system_neutral1_900",
        "spookd_dynamic_on_surface_variant" to "@android:color/system_neutral2_700",
        "spookd_dynamic_outline" to "@android:color/system_neutral2_500",
        "spookd_dynamic_outline_variant" to "@android:color/system_neutral2_200",
        "spookd_dynamic_switch_off_track" to MATERIAL_YOU_LIGHT_SWITCH_OFF_TRACK_DYNAMIC,
        "spookd_dynamic_prism_black" to "@android:color/system_neutral1_900",
        "spookd_dynamic_prism_white" to "@android:color/system_accent1_50",
    )

private val materialYouDarkDynamicAliases =
    mapOf(
        "spookd_dynamic_primary" to "@android:color/system_accent1_200",
        "spookd_dynamic_primary_pressed" to "@android:color/system_accent1_100",
        "spookd_dynamic_primary_container" to "@android:color/system_accent1_800",
        "spookd_dynamic_primary_container_pressed" to "@android:color/system_accent1_700",
        "spookd_dynamic_on_primary" to "@android:color/system_neutral1_900",
        "spookd_dynamic_on_primary_container" to "@android:color/system_accent1_100",
        "spookd_dynamic_background" to "@android:color/system_neutral1_900",
        "spookd_dynamic_pressed_background" to "@android:color/system_neutral1_800",
        "spookd_dynamic_on_surface" to "@android:color/system_neutral1_10",
        "spookd_dynamic_on_surface_variant" to "@android:color/system_neutral2_200",
        "spookd_dynamic_outline" to "@android:color/system_neutral2_400",
        "spookd_dynamic_outline_variant" to "@android:color/system_neutral2_700",
        "spookd_dynamic_switch_off_track" to MATERIAL_YOU_DARK_SWITCH_OFF_TRACK_DYNAMIC,
        "spookd_dynamic_prism_black" to "@android:color/system_neutral1_900",
        "spookd_dynamic_prism_white" to "@android:color/system_neutral1_10",
    )

// Instagram reuses literal greys for opposite roles across themes, so these stay mode-invariant.
internal val materialYouNeutralConstantsHex =
    mapOf(
        "spookd_dynamic_neutral_light" to "#ffc1c7cf",
        "spookd_dynamic_neutral_mid" to "#ff8b929b",
        "spookd_dynamic_neutral_dark" to "#ff3f4750",
        "spookd_dynamic_neutral_deep" to "#ff2b3036",
        "spookd_dynamic_prism_gray_09" to "#ff25292e",
    )

private val materialYouNeutralConstantsDynamic =
    mapOf(
        "spookd_dynamic_neutral_light" to "@android:color/system_neutral2_200",
        "spookd_dynamic_neutral_mid" to "@android:color/system_neutral2_400",
        "spookd_dynamic_neutral_dark" to "@android:color/system_neutral2_700",
        "spookd_dynamic_neutral_deep" to "@android:color/system_neutral2_800",
        "spookd_dynamic_prism_gray_09" to "@android:color/system_neutral1_800",
    )

// Instagram 458 shares the Prism grey scale with camera settings.
internal const val PRISM_BLACK = "camera_settings_background"
internal const val PRISM_GRAY_09 = "camera_settings_secondary_background"

private val materialYouBaseMappings =
    mapOf(
        "bds_black" to "@color/spookd_dynamic_prism_black",
        // Direct reads bds_white for outgoing text and the camera glyph. Only tint the greys.
        "bds_grey_0" to "@color/spookd_dynamic_prism_white",
        "bds_grey_1" to "@color/spookd_dynamic_prism_white",
        "bds_grey_2" to "@color/spookd_dynamic_neutral_light",
        "bds_grey_3" to "@color/spookd_dynamic_neutral_light",
        "bds_grey_4" to "@color/spookd_dynamic_neutral_mid",
        "bds_grey_6" to "@color/spookd_dynamic_neutral_dark",
        "bds_grey_7" to "@color/spookd_dynamic_prism_black",
        "bds_grey_8" to "@color/spookd_dynamic_prism_black",
        "bds_grey_9" to "@color/spookd_dynamic_prism_black",
        "bds_grey_10" to "@color/spookd_dynamic_prism_black",
        "bds_grey_11" to "@color/spookd_dynamic_prism_black",
        "bds_grey_12" to "@color/spookd_dynamic_prism_black",
        "bds_grey_16" to "@color/spookd_dynamic_prism_black",
        "bds_grey_18" to "@color/spookd_dynamic_prism_black",
        "bds_grey_21" to "@color/spookd_dynamic_prism_black",
        "bds_grey_22" to "@color/spookd_dynamic_prism_black",
        "bds_grey_24" to "@color/spookd_dynamic_prism_black",
        "camera_settings_control_selected" to "@color/spookd_dynamic_prism_white",
        "camera_settings_switch_track_off" to "@color/spookd_dynamic_neutral_deep",
        "igds_prism_gray_10" to "@color/spookd_dynamic_prism_black",
        "bds_blue_0" to "@color/spookd_dynamic_primary",
        "bds_blue_1" to "@color/spookd_dynamic_primary_pressed",
        "bds_blue_2" to "@color/spookd_dynamic_primary_container",
        "badge_color" to "@color/spookd_dynamic_primary",
        // Prism and legacy styles use both aliases of Indigo 1000.
        "gallerykit_selection_circle_selected" to "@color/spookd_dynamic_primary_container",
        "ai_command_from_others_end_color" to "@color/spookd_dynamic_primary_container",
        // Dark primary buttons use the container fill; keep their pressed shade in the same family.
        "igds_prism_indigo_06" to "@color/spookd_dynamic_primary_container_pressed",
        "bds_blue_1_70_transparent" to "@color/spookd_dynamic_primary_container",
        "baseline_primary_40" to "@color/spookd_dynamic_primary",
        "baseline_primary_80" to "@color/spookd_dynamic_primary",
        "default_control_color_active_light" to "@color/spookd_dynamic_primary",
        "default_control_color_active_dark" to "@color/spookd_dynamic_primary",
        "ripple_color_blue" to "@color/spookd_dynamic_primary",
        "default_text_color_link_baseline" to "@color/spookd_dynamic_primary",
        "default_text_color_link_disabled_baseline" to "@color/spookd_dynamic_on_surface_variant",
    )

private val materialYouAccentMappings =
    mapOf(
        "igds_primary_button" to "@color/spookd_dynamic_primary",
        "igds_link" to "@color/spookd_dynamic_primary",
        PRISM_BLACK to "@color/spookd_dynamic_prism_black",
        "fds_blue_60" to "@color/spookd_dynamic_primary",
        "igds_prism_bright_text_link_light" to "@color/spookd_dynamic_primary",
        "igds_prism_bright_text_link_dark" to "@color/spookd_dynamic_primary",
        "igds_prism_blue_05" to "@color/spookd_dynamic_primary",
        "igds_prism_blue_01" to "@color/spookd_dynamic_primary_container",
        "igds_prism_blue_0100" to "@color/spookd_dynamic_primary_container",
        "igds_prism_blue_00" to "@color/spookd_dynamic_primary_container",
        "igds_prism_blue_0000" to "@color/spookd_dynamic_primary_container",
    )

private val materialYouThemeMappings =
    mapOf(
        "igds_primary_background" to "@color/spookd_dynamic_background",
        "igds_secondary_background" to "@color/spookd_dynamic_background",
        "igds_elevated_background" to "@color/spookd_dynamic_background",
        "igds_elevated_highlight_background" to "@color/spookd_dynamic_pressed_background",
        "igds_elevated_separator" to "@color/spookd_dynamic_outline_variant",
        "igds_separator" to "@color/spookd_dynamic_outline_variant",
        "igds_stroke" to "@color/spookd_dynamic_outline",
        "igds_primary_text" to "@color/spookd_dynamic_on_surface",
        "igds_secondary_text" to "@color/spookd_dynamic_on_surface_variant",
        "igds_primary_icon" to "@color/spookd_dynamic_on_surface",
        "igds_secondary_icon" to "@color/spookd_dynamic_on_surface_variant",
        "material_selected_track" to "@color/spookd_dynamic_primary",
        "checkbox_image_tint" to "@color/spookd_dynamic_on_primary",
        "material_unselected_track" to "@color/spookd_dynamic_switch_off_track",
        "material_track_border" to "@color/spookd_dynamic_outline",
        "checkbox_unchecked_enabled" to "@color/spookd_dynamic_outline",
    )

// Some surfaces resolve through GM3/AppCompat leaves instead of the IGDS aliases above.
private val materialYouSurfaceBaselineMappings =
    mapOf(
        "gm3_baseline_surface_dark" to "@color/spookd_dynamic_background",
        "gm3_baseline_surface_container_dark" to "@color/spookd_dynamic_background",
        "baseline_neutral_10_with_surface_tint_dark_alpha_5" to "@color/spookd_dynamic_background",
        "baseline_neutral_10_with_surface_tint_dark_alpha_11" to "@color/spookd_dynamic_background",
        "baseline_neutral_10_with_surface_tint_dark_alpha_14" to "@color/spookd_dynamic_background",
        "basel_bottom_sheet_background_color" to "@color/spookd_dynamic_background",
        "igds_context_menu_background_color" to "@color/spookd_dynamic_background",
        "igds_creation_menu_background" to "@color/spookd_dynamic_background",
        "design_dark_default_color_background" to "@color/spookd_dynamic_background",
        "cardview_dark_background" to "@color/spookd_dynamic_background",
        "material_grey_850" to "@color/spookd_dynamic_background",
        "material_grey_900" to "@color/spookd_dynamic_background",
        "igds_prism_gray_07" to "@color/spookd_dynamic_prism_black",
        // Reels reads this color directly for its dark tab bar, even in light mode.
        PRISM_GRAY_09 to "@color/spookd_dynamic_prism_gray_09",
        "igds_prism_gray_13" to "@color/spookd_dynamic_prism_black",
        "igds_prism_gray_14" to "@color/spookd_dynamic_prism_black",
        "igds_prism_gray_1500" to "@color/spookd_dynamic_prism_black",
        "igds_prism_gray_09_alpha_95" to "@color/spookd_dynamic_prism_black",
        "igds_prism_gray_10_alpha_95" to "@color/spookd_dynamic_prism_black",
        "bds_grey_9_95_transparent" to "@color/spookd_dynamic_prism_black",
        "bds_grey_10_90_transparent" to "@color/spookd_dynamic_prism_black",
        "gm3_baseline_surface_container" to "@color/spookd_dynamic_background",
        "gm3_baseline_surface_container_light" to "@color/spookd_dynamic_background",
        "baseline_neutral_100_with_surface_tint_light_alpha_12" to "@color/spookd_dynamic_background",
        "material_grey_100" to "@color/spookd_dynamic_background",
        // This shared surface/foreground token must follow the surface to preserve dark mode.
        "abc_decor_view_status_guard_light" to "@color/spookd_dynamic_background",
        "background_floating_material_light" to "@color/spookd_dynamic_background",
        "igds_prism_gray_01" to "@color/spookd_dynamic_prism_white",
        "igds_prism_gray_02" to "@color/spookd_dynamic_prism_white",
        "igds_prism_gray_03" to "@color/spookd_dynamic_neutral_light",
    )

internal val amoledSurfaceBaselineMappings =
    materialYouSurfaceBaselineMappings
        .filterValues { value ->
            value == "@color/spookd_dynamic_background" ||
                value == "@color/spookd_dynamic_prism_black"
        }
        .mapValues { "@color/bds_black" }

private val materialYouSplashMappings =
    mapOf(
        "ig_splash_screen_background" to "@color/spookd_dynamic_background",
        "main_activity_splash_background" to "@color/spookd_dynamic_background",
        "basel_splash_screen_background" to "@color/spookd_dynamic_background",
    )

internal val materialYouNamedMappings =
    materialYouBaseMappings +
        materialYouAccentMappings +
        materialYouThemeMappings +
        materialYouSurfaceBaselineMappings +
        materialYouSplashMappings

private val amoledMaterialYouAliases =
    materialYouDarkDynamicAliases +
        materialYouNeutralConstantsDynamic +
        mapOf(
            "spookd_dynamic_background" to "#ff000000",
            "spookd_dynamic_prism_black" to "#ff000000",
        )

internal fun amoledMaterialYouOverlayMappings(): Map<String, String> =
    materialYouNamedMappings.mapValues { (name, value) ->
        if (name == "igds_elevated_highlight_background") {
            amoledMaterialYouAliases.getValue("spookd_dynamic_pressed_background")
        } else {
            val alias = value.removePrefix("@color/")
            amoledMaterialYouAliases[alias] ?: value
        }
    }

internal val amoledSplashMappings =
    mapOf(
        "ig_splash_screen_background" to "@color/bds_black",
        "main_activity_splash_background" to "@color/bds_black",
        "basel_splash_screen_background" to "@color/bds_black",
    )

internal fun dynamicOverlayMappings(night: Boolean, whiteBackground: Boolean = false): Map<String, String> {
    val aliases =
        if (night) {
            materialYouDarkDynamicAliases + materialYouNeutralConstantsDynamic
        } else {
            materialYouLightDynamicAliases + materialYouNeutralConstantsDynamic
        }

    return materialYouNamedMappings.mapValues { (_, value) ->
        val alias = value.removePrefix("@color/")
        if (!night && whiteBackground && alias == "spookd_dynamic_background") "#ffffffff" else aliases[alias] ?: value
    }
}
