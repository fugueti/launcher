/*
 * Fugueti Launcher, an Android launcher based on Lawnchair.
 * Copyright (C) 2026 Fugueti Launcher contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package app.fugueti.util

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import com.android.launcher3.LauncherSettings.Favorites

/**
 * Recent Android versions write `extendedLaunchFlags=0x…` into saved intents. Android 14 and older
 * do not know that key and refuse the whole intent, so the loader deleted every such icon after a
 * restore on an older phone. The flags are marks of the system for the original launch, not part of
 * what the shortcut opens, so they are dropped on every version.
 */
object ExtendedLaunchFlags {
    private const val KEY = ";extendedLaunchFlags="

    /** `;` inside a value is written as `%3B`, so this only matches the key itself. */
    private val ENTRY = Regex("$KEY[^;]*")

    @JvmStatic
    fun remove(intentUri: String): String = if (KEY in intentUri) intentUri.replace(ENTRY, "") else intentUri

    /** Cleans the intents of a restored home screen database. */
    @JvmStatic
    fun removeFromFavorites(db: SQLiteDatabase) {
        val cleaned = mutableMapOf<Long, String>()
        db.query(
            Favorites.TABLE_NAME,
            arrayOf(Favorites._ID, Favorites.INTENT),
            "${Favorites.INTENT} LIKE ?",
            arrayOf("%$KEY%"),
            null,
            null,
            null,
        ).use { while (it.moveToNext()) cleaned[it.getLong(0)] = remove(it.getString(1)) }
        cleaned.forEach { (id, intent) ->
            val values = ContentValues().apply { put(Favorites.INTENT, intent) }
            db.update(Favorites.TABLE_NAME, values, "${Favorites._ID} = ?", arrayOf(id.toString()))
        }
    }
}
