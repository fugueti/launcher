/*
 * Fugueti Launcher, an Android launcher based on Lawnchair.
 * Copyright (C) 2026 Fugueti Launcher contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package app.fugueti.backup

import android.app.Application
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.SupportSQLiteOpenHelper
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.android.launcher3.LauncherPrefs
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class BackupStoreTest {
    private val context: Application = ApplicationProvider.getApplicationContext()

    @Test
    fun sharedPrefsXmlReplacesLiveValues() {
        val prefs = LauncherPrefs.getPrefs(context)
        // Values the app holds in memory before the restore; "stale" is not in the backup.
        prefs.edit().putString("pref_iconPackPackage", "old.pack").putBoolean("stale", true).commit()

        val xml = File.createTempFile("prefs", ".xml").apply {
            writeText(
                """
                <?xml version='1.0' encoding='utf-8' standalone='yes' ?>
                <map>
                    <string name="pref_iconPackPackage">com.example.icons</string>
                    <string name="pref_font">Sans &amp; "Serif"</string>
                    <int name="pref_workspaceColumns" value="5" />
                    <long name="pref_lastUpdate" value="1732147200000" />
                    <float name="pref_iconSizeFactor" value="1.15" />
                    <boolean name="pref_showStatusBar" value="false" />
                    <set name="pref_hiddenApps">
                        <string>com.example.a/.Main#0</string>
                        <string>com.example.b/.Main#0</string>
                    </set>
                </map>
                """.trimIndent(),
            )
        }
        BackupStore.applySharedPrefs(context, xml)

        assertEquals("com.example.icons", prefs.getString("pref_iconPackPackage", null))
        assertEquals("Sans & \"Serif\"", prefs.getString("pref_font", null))
        assertEquals(5, prefs.getInt("pref_workspaceColumns", 0))
        assertEquals(1732147200000L, prefs.getLong("pref_lastUpdate", 0))
        assertEquals(1.15f, prefs.getFloat("pref_iconSizeFactor", 0f), 0.0001f)
        assertFalse(prefs.getBoolean("pref_showStatusBar", true))
        assertEquals(setOf("com.example.a/.Main#0", "com.example.b/.Main#0"), prefs.getStringSet("pref_hiddenApps", null))
        // Restoring replaces the whole set of preferences.
        assertFalse(prefs.contains("stale"))
    }

    @Test
    fun extraFilesRoundTripAndRejectUnsafeNames() {
        val fonts = File(context.filesDir, "customFonts").apply { mkdirs() }
        File(fonts, "My Font.ttf").writeText("font")
        val entries = BackupStore.extraFiles(context)
        assertTrue("files/customFonts/My Font.ttf" in entries)

        File(fonts, "My Font.ttf").delete()
        val staging = File(context.cacheDir, "staging").apply { mkdirs() }
        BackupStore.stageExtraFile(staging, "files/customFonts/My Font.ttf", "font".byteInputStream())
        // Nothing live changes until the restore applies them.
        assertFalse(File(fonts, "My Font.ttf").exists())
        BackupStore.applyExtraFiles(context, staging)
        assertEquals("font", File(fonts, "My Font.ttf").readText())

        // Unknown folders and path tricks are ignored.
        BackupStore.stageExtraFile(staging, "files/../evil.txt", "x".byteInputStream())
        BackupStore.stageExtraFile(staging, "files/databases/evil.db", "x".byteInputStream())
        BackupStore.stageExtraFile(staging, "files/customFonts/a/b.ttf", "x".byteInputStream())
        assertFalse(File(staging, "evil.txt").exists())
        BackupStore.applyExtraFiles(context, staging)
        assertFalse(File(context.filesDir.parentFile, "evil.txt").exists())
        assertFalse(File(context.filesDir, "databases/evil.db").exists())
        assertFalse(File(fonts, "a/b.ttf").exists())
    }

    @Test
    fun xmlWithADtdIsRefused() {
        val xml = File.createTempFile("prefs", ".xml").apply {
            writeText("<?xml version='1.0'?><!DOCTYPE map [<!ENTITY a \"b\">]><map><string name=\"x\">&a;</string></map>")
        }
        assertThrows(IllegalArgumentException::class.java) { BackupStore.requireReadablePrefs(xml) }
    }

    @Test
    fun importedWallpapersStayInTheirFolder() {
        val callback = object : SupportSQLiteOpenHelper.Callback(1) {
            override fun onCreate(db: SupportSQLiteDatabase) =
                db.execSQL("CREATE TABLE Wallpapers (id INTEGER PRIMARY KEY, imagePath TEXT NOT NULL)")

            override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit
        }
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            SupportSQLiteOpenHelper.Configuration.builder(context).callback(callback).build(),
        )
        val db = helper.writableDatabase
        listOf(
            "/data/user/0/app.lawnchair/files/wallpapers/wallpaper_1.jpg",
            "/data/user/0/app.lawnchair/files/wallpapers/../../databases/launcher.db",
            "/data/user/0/app.lawnchair/files/wallpapers/..",
            "/data/user/0/app.lawnchair/files/wallpapers/",
            "/data/user/0/app.fugueti.launcher/databases/launcher.db",
        ).forEach { db.execSQL("INSERT INTO Wallpapers (imagePath) VALUES (?)", arrayOf<Any>(it)) }

        val dir = File(context.filesDir, "wallpapers")
        BackupStore.moveWallpaperPaths(db, dir)

        val paths = db.query("SELECT imagePath FROM Wallpapers").use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        assertEquals(listOf(File(dir, "wallpaper_1.jpg").path), paths)
        helper.close()
    }
}
