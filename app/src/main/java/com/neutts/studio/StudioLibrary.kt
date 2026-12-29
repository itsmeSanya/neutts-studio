package com.neutts.studio

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.DataOutputStream
import java.io.File
import java.io.IOException

class StudioLibrary(private val context: Context) {
    companion object {
        private const val DB_NAME = "neutts-studio-history.db"
        private const val DB_VERSION = 1
        private val FOLDERS = listOf(
            "Voice Bundles", "Created Voices", "Generated Audios",
            "Imported Audios", "History"
        )
    }

    private val db = object : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {
        override fun onCreate(database: SQLiteDatabase) {
            database.execSQL(
                "CREATE TABLE history (" +
                    "id INTEGER PRIMARY KEY AUTOINCREMENT," +
                    "kind TEXT NOT NULL," +
                    "title TEXT NOT NULL," +
                    "details TEXT NOT NULL," +
                    "file_name TEXT NOT NULL," +
                    "created_at INTEGER NOT NULL)"
            )
        }
        override fun onUpgrade(database: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
            // Keep user history intact when the app is upgraded.
        }
    }

    fun ensureFolders() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        for (folder in FOLDERS) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, ".nomedia")
                put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "NeuTTS Studio/$folder/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(
                MediaStore.Files.getContentUri("external"), values
            ) ?: continue
            context.contentResolver.delete(uri, null, null)
        }
    }

    fun saveWav(samples: FloatArray, requestedName: String, folder: String = "Generated Audios"): String {
        if (samples.isEmpty()) throw IOException("There is no audio to save.")
        val safeName = requestedName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            .removeSuffix(".wav").take(70).ifBlank { "NeuTTS-audio" } +
            "-" + System.currentTimeMillis() + ".wav"
        val uri = createFile(safeName, "audio/wav", folder)
        try {
            context.contentResolver.openOutputStream(uri)?.use { stream ->
                DataOutputStream(stream.buffered()).use { out ->
                    val dataSize = samples.size * 2
                    out.writeBytes("RIFF"); writeIntLE(out, 36 + dataSize)
                    out.writeBytes("WAVE"); out.writeBytes("fmt ")
                    writeIntLE(out, 16); writeShortLE(out, 1); writeShortLE(out, 1)
                    writeIntLE(out, 24000); writeIntLE(out, 48000)
                    writeShortLE(out, 2); writeShortLE(out, 16)
                    out.writeBytes("data"); writeIntLE(out, dataSize)
                    for (sample in samples) writeShortLE(out, (sample.coerceIn(-1f, 1f) * 32767f).toInt())
                }
            } ?: throw IOException("Could not open the audio destination.")
        } catch (e: Exception) {
            context.contentResolver.delete(uri, null, null)
            throw e
        }
        return safeName
    }

    fun saveVoice(source: File): String {
        if (!source.isFile || source.length() == 0L) throw IOException("Voice file is missing.")
        val uri = createFile(source.name, "application/octet-stream", "Created Voices")
        try {
            context.contentResolver.openOutputStream(uri)?.use { output ->
                source.inputStream().buffered().use { it.copyTo(output) }
            } ?: throw IOException("Could not open the voice destination.")
            val transcript = File(source.parentFile, source.name + ".transcript")
            if (transcript.isFile) {
                val transcriptUri = createFile(transcript.name, "text/plain", "Created Voices")
                context.contentResolver.openOutputStream(transcriptUri)?.use { output ->
                    transcript.inputStream().use { it.copyTo(output) }
                }
            }
        } catch (e: Exception) {
            context.contentResolver.delete(uri, null, null)
            throw e
        }
        return source.name
    }

    fun record(kind: String, title: String, details: String, fileName: String) {
        val values = ContentValues().apply {
            put("kind", kind); put("title", title); put("details", details)
            put("file_name", fileName); put("created_at", System.currentTimeMillis())
        }
        db.writableDatabase.insert("history", null, values)
    }

    fun historyText(): String {
        val lines = mutableListOf<String>()
        db.readableDatabase.rawQuery(
            "SELECT kind,title,file_name,created_at FROM history ORDER BY created_at DESC LIMIT 100",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val date = java.text.SimpleDateFormat(
                    "dd MMM yyyy, hh:mm a", java.util.Locale.getDefault()
                ).format(java.util.Date(cursor.getLong(3)))
                lines.add("• ${cursor.getString(0)} — ${cursor.getString(1)}\n  ${cursor.getString(2)}  •  $date")
            }
        }
        return if (lines.isEmpty()) "No activity yet." else lines.joinToString("\n\n")
    }

    private fun createFile(name: String, mime: String, folder: String): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "NeuTTS Studio/$folder/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val uri = context.contentResolver.insert(MediaStore.Files.getContentUri("external"), values)
                ?: throw IOException("Could not create a file in Internal Storage/NeuTTS Studio/$folder.")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            context.contentResolver.update(uri, values, null, null)
            return uri
        }
        val root = File(context.getExternalFilesDir(null), "NeuTTS Studio/$folder")
        if (!root.exists() && !root.mkdirs()) throw IOException("Could not create app storage folder.")
        val file = File(root, name)
        return Uri.fromFile(file)
    }

    private fun writeIntLE(out: DataOutputStream, value: Int) {
        out.writeByte(value and 255); out.writeByte((value shr 8) and 255)
        out.writeByte((value shr 16) and 255); out.writeByte((value shr 24) and 255)
    }
    private fun writeShortLE(out: DataOutputStream, value: Int) {
        out.writeByte(value and 255); out.writeByte((value shr 8) and 255)
    }
}
