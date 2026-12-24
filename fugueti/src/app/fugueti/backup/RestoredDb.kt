/*
 * Fugueti Launcher, an Android launcher based on Lawnchair.
 * Copyright (C) 2026 Fugueti Launcher contributors
 * SPDX-License-Identifier: GPL-3.0-or-later
 */

package app.fugueti.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Process
import app.lawnchair.backup.LawnchairBackup
import com.android.launcher3.LauncherSettings.Favorites
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

/**
 * The home screen database a backup restore or a Nova import leaves for the next process
 * (`restored.db`, see docs/backup-restore.md).
 *
 * [prepare] does everything that can fail (a bad file, a full disk) while nothing of the running
 * setup has changed yet. [publish] is then a rename, so the next process sees either the whole
 * database or none.
 */
object RestoredDb {
    /** Starts with `restored.db`, so [discard] also removes one left by a killed process. */
    private const val TEMP_FILE_NAME = "${LawnchairBackup.RESTORED_DB_FILE_NAME}.tmp"

    /** Checks [source] and copies it next to the databases. Throws if it is not usable. */
    fun prepare(context: Context, source: File) {
        requireHomeScreenDb(source)
        discard(context)
        val temp = context.getDatabasePath(TEMP_FILE_NAME)
        temp.parentFile?.mkdirs()
        try {
            source.inputStream().use { input ->
                FileOutputStream(temp).use { output ->
                    input.copyTo(output)
                    output.fd.sync()
                }
            }
        } catch (t: Throwable) {
            temp.delete()
            throw t
        }
    }

    /** Makes the prepared database the one the next process takes. If it throws, none is left. */
    fun publish(context: Context) {
        try {
            // Owner first: this process restarts right after and must not take it.
            context.getDatabasePath(LawnchairBackup.RESTORED_DB_OWNER_FILE_NAME)
                .writeText(Process.myPid().toString())
            val temp = context.getDatabasePath(TEMP_FILE_NAME)
            if (!temp.renameTo(context.getDatabasePath(LawnchairBackup.RESTORED_DB_FILE_NAME))) {
                throw IOException("Could not publish ${LawnchairBackup.RESTORED_DB_FILE_NAME}")
            }
        } catch (t: Throwable) {
            discard(context)
            throw t
        }
    }

    /** Deletes a database that was prepared or published but must not be applied. */
    fun discard(context: Context) {
        context.getDatabasePath(LawnchairBackup.RESTORED_DB_FILE_NAME).parentFile?.listFiles()
            ?.filter { it.name.startsWith(LawnchairBackup.RESTORED_DB_FILE_NAME) }
            ?.forEach { it.delete() }
    }

    private fun requireHomeScreenDb(file: File) {
        if (!file.exists()) throw IOException("The backup has no home screen database")
        // Read-write: SQLite before 3.22 cannot open a WAL database read-only. It is a copy.
        SQLiteDatabase.openDatabase(
            file.path,
            null,
            SQLiteDatabase.OPEN_READWRITE or SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        ).use { db ->
            val check = db.rawQuery("PRAGMA quick_check(1)", null).use { if (it.moveToFirst()) it.getString(0) else null }
            if (!check.equals("ok", ignoreCase = true)) throw IOException("Damaged home screen database: $check")
            // Throws when the table is missing.
            db.rawQuery("SELECT COUNT(*) FROM ${Favorites.TABLE_NAME}", null).use { it.moveToFirst() }
        }
    }
}
