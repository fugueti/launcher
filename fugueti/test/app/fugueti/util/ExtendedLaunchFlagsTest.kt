/*
 * Fugueti Launcher, an Android launcher based on Lawnchair.
 * Copyright (C) 2026 Fugueti Launcher contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package app.fugueti.util

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ExtendedLaunchFlagsTest {
    private val clean = "#Intent;action=android.intent.action.MAIN;launchFlags=0x10200000;component=a.b/.C;end"
    private val withFlags = "#Intent;action=android.intent.action.MAIN;launchFlags=0x10200000;extendedLaunchFlags=0x4;component=a.b/.C;end"

    @Test
    fun onlyTheUnknownKeyIsRemoved() {
        assertEquals(clean, ExtendedLaunchFlags.remove(withFlags))
        assertEquals(clean, ExtendedLaunchFlags.remove(clean))
        assertEquals("#Intent;end", ExtendedLaunchFlags.remove("#Intent;extendedLaunchFlags=0x4;end"))
        val extra = "#Intent;S.note=a%3BextendedLaunchFlags%3D0x4;S.extendedLaunchFlags=x;end"
        assertEquals(extra, ExtendedLaunchFlags.remove(extra))
    }

    @Test
    fun restoredHomeScreenIsCleaned() {
        SQLiteDatabase.create(null).use { db ->
            db.execSQL("CREATE TABLE favorites (_id INTEGER PRIMARY KEY, title TEXT, intent TEXT)")
            db.execSQL("INSERT INTO favorites VALUES (1, 'flags', ?), (2, 'clean', ?), (3, 'folder', NULL)", arrayOf(withFlags, clean))
            ExtendedLaunchFlags.removeFromFavorites(db)
            val rows = db.rawQuery("SELECT title, intent FROM favorites ORDER BY _id", null).use {
                buildList { while (it.moveToNext()) add(it.getString(0) to it.getString(1)) }
            }
            assertEquals(listOf("flags" to clean, "clean" to clean, "folder" to null), rows)
        }
    }
}
