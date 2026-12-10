package com.outflow.data

import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.util.Base64
import androidx.room.withTransaction
import androidx.sqlite.db.SupportSQLiteDatabase
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStreamWriter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** Deliberately NOT a normal backup. Preserve invalid legacy values for manual recovery. */
internal object RescueArchive {
    suspend fun exportReadable(context: Context, uri: Uri, database: OutflowDatabase) {
        database.withTransaction {
            write(context, uri, "sqlite-table-snapshot") { zip ->
                val db = database.openHelper.writableDatabase
                writeTable(zip, db, "subscriptions")
                writeTable(zip, db, "renewal_history")
                preferences(context, zip)
            }
        }
    }

    /** Best-effort byte copies without opening, repairing or deleting the database. */
    fun exportUnreadable(context: Context, uri: Uri, databaseName: String = "outflow.db") {
        val base = context.getDatabasePath(databaseName)
        val files = listOf("", "-wal", "-shm", "-journal").map { File(base.path + it) }
        val privateFiles = listOf("pre_restore_full.json", "pre_restore_full.json.bak",
            "pending_full_restore.json", "pending_full_restore.json.bak", "pre_import_backup.csv",
            "pre_restore_full.json.previous", "pre_restore_full.json.previous.bak").map { File(context.filesDir, it) }
        require(files.any { it.isFile } || privateFiles.any { it.isFile }) { "No recovery files found" }
        write(context, uri, "raw-files-best-effort") { zip ->
            val sources = (files + privateFiles).filter { it.isFile }
            val metadata = sources.associateWith { it.length() to it.lastModified() }
            sources.forEach { file ->
                zip.putNextEntry(ZipEntry((if (file in files) "database/" else "recovery/") + file.name))
                file.inputStream().use { it.copyTo(zip) }
                zip.closeEntry()
            }
            check(sources.all { it.isFile && metadata[it] == (it.length() to it.lastModified()) }) {
                "Source files changed during rescue; retry"
            }
            preferences(context, zip)
        }
    }

    private fun write(context: Context, uri: Uri, kind: String, body: (ZipOutputStream) -> Unit) {
        requireNotNull(context.contentResolver.openOutputStream(uri, "wt")).use { stream ->
            ZipOutputStream(stream).use { zip ->
                entry(zip, "README.txt", "Outflow rescue archive v1\nMode: $kind\nPrivate, unencrypted data. For manual recovery only; not importable into Outflow. Raw database files may be corrupt or inconsistent. Typed table rows preserve original values without ordinary backup validation.\n")
                body(zip)
            }
        }
    }

    private fun preferences(context: Context, zip: ZipOutputStream) {
        val prefs = context.getSharedPreferences("outflow_prefs", Context.MODE_PRIVATE)
        val json = JSONObject()
        prefs.all.forEach { (key, value) ->
            json.put(key, if (value is Set<*>) JSONArray(value.toList()) else value ?: JSONObject.NULL)
        }
        entry(zip, "preferences.json", json.toString())
    }

    private fun entry(zip: ZipOutputStream, name: String, text: String) {
        zip.putNextEntry(ZipEntry(name))
        zip.write(text.toByteArray(Charsets.UTF_8))
        zip.closeEntry()
    }

    private fun writeTable(zip: ZipOutputStream, db: SupportSQLiteDatabase, table: String) {
        zip.putNextEntry(ZipEntry("$table.jsonl"))
        val writer = OutputStreamWriter(zip, Charsets.UTF_8).buffered()
        db.query("SELECT * FROM $table ORDER BY id").use { cursor ->
            writer.write(JSONObject().put("columns", JSONArray(cursor.columnNames.toList())).toString())
            writer.newLine()
            while (cursor.moveToNext()) {
                val cells = JSONArray()
                for (column in 0 until cursor.columnCount) {
                    val type = cursor.getType(column)
                    val value: Any = when (type) {
                        Cursor.FIELD_TYPE_NULL -> JSONObject.NULL
                        Cursor.FIELD_TYPE_INTEGER -> cursor.getLong(column).toString()
                        Cursor.FIELD_TYPE_FLOAT -> cursor.getDouble(column).toString()
                        Cursor.FIELD_TYPE_BLOB -> Base64.encodeToString(cursor.getBlob(column), Base64.NO_WRAP)
                        else -> cursor.getString(column)
                    }
                    cells.put(JSONObject().put("type", type).put("value", value))
                }
                writer.write(cells.toString()); writer.newLine()
            }
        }
        writer.flush()
        zip.closeEntry()
    }
}
