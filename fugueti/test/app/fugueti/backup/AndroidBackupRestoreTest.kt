/*
 * Fugueti Launcher, an Android launcher based on Lawnchair.
 * Copyright (C) 2026 Fugueti Launcher contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package app.fugueti.backup

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.android.launcher3.LauncherFiles
import com.android.launcher3.provider.RestoreDbTask
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** The staged files are the only copy of an Android restore: no failure may lose them. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class AndroidBackupRestoreTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val staged = File(context.noBackupFilesDir, "android_restore")
    private val liveDb = File(context.dataDir, "databases/launcher_5_4_4.db")
    private val liveFont = File(context.dataDir, "files/customFonts/a.ttf")
    private val prefs = context.getSharedPreferences(LauncherFiles.SHARED_PREFERENCES_KEY, Context.MODE_PRIVATE)

    private fun write(file: File, text: String) {
        file.parentFile?.mkdirs()
        file.writeText(text)
    }

    @Before
    fun acceptedRestore() {
        write(liveDb, "first run")
        write(File(liveDb.path + "-wal"), "first run")
        prefs.edit().clear().putString("theme", "first run").commit()

        write(File(staged, "databases/${liveDb.name}"), "backup")
        write(File(staged, "files/customFonts/a.ttf"), "backup")
        write(File(staged, PREFS_XML), "<map><string name=\"theme\">backup</string></map>")
        write(File(staged, "staged"), "1")
        write(File(staged, "accepted"), "1")
    }

    private fun assertApplied() {
        assertEquals("backup", liveDb.readText())
        assertFalse(File(liveDb.path + "-wal").exists())
        assertEquals("backup", liveFont.readText())
        assertEquals("backup", prefs.getString("theme", null))
        assertTrue(prefs.contains(RestoreDbTask.RESTORED_DEVICE_TYPE))
        assertFalse(staged.exists())
    }

    @Test
    fun replacesTheFirstRun() {
        AndroidBackupRestore.applyIfAccepted(context)
        assertApplied()
    }

    @Test
    fun goesOnAfterTheProcessWasKilledHalfway() {
        // What a kill after moving the databases leaves.
        File(liveDb.path + "-wal").delete()
        File(staged, "databases/${liveDb.name}").copyTo(liveDb, overwrite = true)
        File(staged, "databases/${liveDb.name}").delete()
        write(File(staged, "cleared"), "")
        write(File(staged, "attempts"), "1")

        AndroidBackupRestore.applyIfAccepted(context)
        assertApplied()
    }

    @Test
    fun aFailureKeepsTheBackupForTheNextStart() {
        // A file where the fonts folder's parent should be: moving the fonts fails.
        val files = File(context.dataDir, "files")
        files.deleteRecursively()
        files.writeText("in the way")

        AndroidBackupRestore.applyIfAccepted(context)
        assertEquals("backup", File(staged, "databases/${liveDb.name}").readText())
        assertFalse(liveDb.exists())
        assertEquals("first run", prefs.getString("theme", null))

        files.delete()
        write(liveDb, "default layout")
        write(File(liveDb.path + "-wal"), "default layout")
        AndroidBackupRestore.applyIfAccepted(context)
        assertApplied()
    }

    @Test
    fun givesUpAfterThreeFailures() {
        write(File(staged, "attempts"), "3")
        AndroidBackupRestore.applyIfAccepted(context)
        assertEquals("first run", liveDb.readText())
        assertFalse(staged.exists())
    }

    @Test
    fun unreadablePreferencesDoNotWipeTheLiveOnes() {
        write(File(staged, PREFS_XML), "<map><string name=")
        AndroidBackupRestore.applyIfAccepted(context)
        assertEquals("first run", prefs.getString("theme", null))
        assertEquals("backup", liveDb.readText())
    }

    private companion object {
        const val PREFS_XML = "shared_prefs/${LauncherFiles.SHARED_PREFERENCES_KEY}.xml"
    }
}
