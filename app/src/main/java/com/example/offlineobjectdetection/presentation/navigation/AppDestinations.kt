package com.example.offlineobjectdetection.presentation.navigation

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.example.offlineobjectdetection.R

/** Navigation routes. */
object AppRoutes {
    const val HOME = "home"
    const val SCANNER = "scanner"
    const val HISTORY = "history"
    const val SETTINGS = "settings"

    const val IMAGE_DETECTION_PICK_ARG = "pick"
    const val IMAGE_DETECTION = "image?$IMAGE_DETECTION_PICK_ARG={$IMAGE_DETECTION_PICK_ARG}"

    /** Image Detection route; [pickOnOpen] opens the Photo Picker straight away. */
    fun imageDetection(pickOnOpen: Boolean): String = "image?$IMAGE_DETECTION_PICK_ARG=$pickOnOpen"

    /** Six-side 3D Object Scanner (capture, review and result steps inside one route). */
    const val SCANNER_3D = "scanner3d"

    const val SCAN_ID_ARG = "scanId"
    const val SCAN_DETAIL = "scan/{$SCAN_ID_ARG}"

    /** Detail screen of one saved scan. */
    fun scanDetail(scanId: Long): String = "scan/$scanId"
}

/** Destinations shown in the bottom navigation bar / navigation rail. */
enum class TopLevelDestination(
    val route: String,
    @param:StringRes val label: Int,
    @param:DrawableRes val icon: Int,
) {
    HOME(AppRoutes.HOME, R.string.nav_home, R.drawable.ic_home),
    SCANNER(AppRoutes.SCANNER, R.string.nav_scanner, R.drawable.ic_scanner),
    HISTORY(AppRoutes.HISTORY, R.string.nav_history, R.drawable.ic_history),
    SETTINGS(AppRoutes.SETTINGS, R.string.nav_settings, R.drawable.ic_settings),
}
