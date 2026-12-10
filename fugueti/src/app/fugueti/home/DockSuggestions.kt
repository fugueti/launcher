/*
 * Fugueti Launcher, an Android launcher based on Lawnchair.
 * Copyright (C) 2026 Fugueti Launcher contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package app.fugueti.home

import android.app.prediction.AppTarget
import android.content.Context
import app.lawnchair.preferences2.PreferenceManager2
import app.lawnchair.preferences2.firstCached
import com.android.launcher3.LauncherSettings.Favorites.CONTAINER_HOTSEAT_PREDICTION

/**
 * "Suggested apps in dock" switch. Predictions reach the dock through `PredictionUpdateTask`
 * (both the system and the Lawnchair predictor), so the dock's list is emptied there and the
 * app drawer keeps its suggestions.
 */
object DockSuggestions {

    @JvmStatic
    fun filter(context: Context, containerId: Int, targets: List<AppTarget>): List<AppTarget> {
        if (containerId != CONTAINER_HOTSEAT_PREDICTION || targets.isEmpty()) return targets
        val prefs2 = PreferenceManager2.getInstance(context)
        return if (prefs2.dockSuggestions.firstCached(prefs2)) targets else emptyList()
    }
}
