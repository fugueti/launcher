/*
 * Fugueti Launcher
 * Copyright (C) 2026 Fugueti Launcher contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package app.fugueti.feed

import android.content.Context
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Whether the Google app refused the Fugueti Feed bridge. Since its 17.84 release (December 2026)
 * the Google app only serves its feed to system apps; Fugueti Feed 0.0.3+ records the refusal and
 * exposes it through its `app.fugueti.feed.status` provider. Older Fugueti Feed versions have no
 * provider and read as "not blocked".
 */
object FuguetiFeedStatus {
    private const val TAG = "FuguetiFeedStatus"
    private val STATUS_URI: Uri = Uri.parse("content://app.fugueti.feed.status")

    /** Blocking provider call: never on the main thread. */
    fun isBlockedByGoogle(context: Context): Boolean = try {
        context.contentResolver.query(STATUS_URI, null, null, null, null)?.use { cursor ->
            cursor.moveToFirst() && cursor.getString(0) == "blocked"
        } ?: false
    } catch (e: Exception) {
        // Fugueti Feed missing, too old, or refusing this build.
        Log.w(TAG, "Could not read the Fugueti Feed status", e)
        false
    }

    /** Reads the status off the main thread while [enabled]; false until it is known. */
    @Composable
    fun rememberBlockedByGoogle(enabled: Boolean): State<Boolean> {
        val context = LocalContext.current
        return produceState(initialValue = false, enabled) {
            value = enabled && withContext(Dispatchers.IO) { isBlockedByGoogle(context) }
        }
    }
}
