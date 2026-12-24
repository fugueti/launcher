/*
 * Fugueti Launcher, an Android launcher based on Lawnchair.
 * Copyright (C) 2026 Fugueti Launcher contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package app.fugueti.backup

import android.app.Application
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import app.lawnchair.LawnchairProto.BackupInfo
import app.lawnchair.backup.LawnchairBackup
import com.android.launcher3.LauncherPrefs
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** A restore that fails must leave the running setup as it was. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class RestoreFailureTest {
    private val context: Application = ApplicationProvider.getApplicationContext()
    private val prefs = LauncherPrefs.getPrefs(context)

    private val goodPrefs = "<?xml version='1.0' encoding='utf-8'?><map><string name=\"theme\">backup</string></map>"

    @Before
    fun setUp() {
        prefs.edit().clear().putString("theme", "mine").commit()
        RestoredDb.discard(context)
    }

    private fun homeScreenDb(): ByteArray {
        val file = File.createTempFile("launcher", ".db")
        file.delete()
        SQLiteDatabase.openOrCreateDatabase(file, null).use { db ->
            db.execSQL("CREATE TABLE favorites (_id INTEGER PRIMARY KEY, title TEXT)")
            db.beginTransaction()
            repeat(500) { db.execSQL("INSERT INTO favorites (title) VALUES ('some app name $it')") }
            db.setTransactionSuccessful()
            db.endTransaction()
        }
        return file.readBytes()
    }

    private fun restore(vararg entries: Pair<String, ByteArray>) = runBlocking {
        val zip = File.createTempFile("test", ".lawnchairbackup")
        ZipOutputStream(zip.outputStream()).use { out ->
            entries.forEach { (name, bytes) ->
                out.putNextEntry(ZipEntry(name))
                out.write(bytes)
            }
        }
        val backup = LawnchairBackup(context, Uri.fromFile(zip))
        backup.info = BackupInfo.newBuilder().setContents(LawnchairBackup.INCLUDE_LAYOUT_AND_SETTINGS).build()
        backup.restore(LawnchairBackup.INCLUDE_LAYOUT_AND_SETTINGS)
    }

    private fun assertNothingChanged() {
        assertEquals("mine", prefs.getString("theme", null))
        val left = context.getDatabasePath("x").parentFile?.list().orEmpty().filter { it.startsWith("restored.db") }
        assertEquals(emptyList<String>(), left)
        assertFalse(File(context.filesDir, "customFonts/font.ttf").exists())
    }

    @Test
    fun backupWithoutHomeScreenIsRefused() {
        assertThrows(Exception::class.java) {
            restore(PREFS to goodPrefs.toByteArray(), "files/customFonts/font.ttf" to byteArrayOf(1))
        }
        assertNothingChanged()
    }

    @Test
    fun truncatedHomeScreenIsRefused() {
        val db = homeScreenDb()
        assertThrows(Exception::class.java) {
            restore("launcher.db" to db.copyOf(db.size / 2), PREFS to goodPrefs.toByteArray())
        }
        assertNothingChanged()
    }

    @Test
    fun unreadablePreferencesAreRefused() {
        assertThrows(Exception::class.java) {
            restore("launcher.db" to homeScreenDb(), PREFS to "<map><string name=".toByteArray())
        }
        assertNothingChanged()
    }

    @Test
    fun preparedDatabaseIsOnlyTakenOncePublished() {
        val source = File.createTempFile("launcher", ".db").apply { writeBytes(homeScreenDb()) }
        val restored = context.getDatabasePath(LawnchairBackup.RESTORED_DB_FILE_NAME)
        RestoredDb.prepare(context, source)
        assertFalse(restored.exists())
        RestoredDb.publish(context)
        assertTrue(restored.exists())
        assertEquals(
            android.os.Process.myPid().toString(),
            context.getDatabasePath(LawnchairBackup.RESTORED_DB_OWNER_FILE_NAME).readText(),
        )
    }

    private companion object {
        const val PREFS = "com.android.launcher3.prefs.xml"
    }
}
