package com.neutts.studio

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.DataOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import net.qiujuer.lame.Lame
import net.qiujuer.lame.LameOutputStream

data class StudioLibraryFile(
    val name: String,
    val folder: String,
    val mimeType: String,
    val sizeLabel: String,
    val uri: Uri
)

data class StudioHistoryEntry(
    val id: Long,
    val kind: String,
    val title: String,
    val details: String,
    val fileName: String,
    val createdAt: Long,
    val fileUri: Uri?,
    val mimeType: String?
) {
    val dateLabel: String
        get() = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()).format(Date(createdAt))
}

class StudioLibrary(private val context: Context) {
    companion object {
        private const val DB_NAME = "neutts-studio-history.db"
        private const val DB_VERSION = 1
    }

    private val db = object : SQLiteOpenHelper(context, DB_NAME, null, DB_VERSION) {
        override fun onCreate(database: SQLiteDatabase) {
            database.execSQL("CREATE TABLE history (id INTEGER PRIMARY KEY AUTOINCREMENT,kind TEXT NOT NULL,title TEXT NOT NULL,details TEXT NOT NULL,file_name TEXT NOT NULL,created_at INTEGER NOT NULL)")
        }
        override fun onUpgrade(database: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}
    }

    fun ensureFolders() {}

    fun saveWav(samples: FloatArray, requestedName: String, folder: String = "Generated Audios"): String {
        if (samples.isEmpty()) throw IOException("There is no audio to save.")
        val safeName = requestedName.replace(Regex("[^A-Za-z0-9._-]"), "_").removeSuffix(".wav").take(70).ifBlank { "NeuTTS-audio" } + "-" + System.currentTimeMillis() + ".wav"
        val uri = createFile(safeName, "audio/wav", folder)
        try {
            openOutput(uri).use { stream ->
                DataOutputStream(stream.buffered()).use { out ->
                    val dataSize = samples.size * 2
                    out.writeBytes("RIFF"); writeIntLE(out, 36 + dataSize)
                    out.writeBytes("WAVE"); out.writeBytes("fmt "); writeIntLE(out, 16)
                    writeShortLE(out, 1); writeShortLE(out, 1); writeIntLE(out, 24000)
                    writeIntLE(out, 48000); writeShortLE(out, 2); writeShortLE(out, 16)
                    out.writeBytes("data"); writeIntLE(out, dataSize)
                    samples.forEach { writeShortLE(out, (it.coerceIn(-1f, 1f) * 32767f).toInt()) }
                }
            }
            finishFile(uri)
        } catch (e: Exception) {
            deleteFileUri(uri)
            throw e
        }
        return safeName
    }

    fun saveMp3(samples: FloatArray, requestedName: String, folder: String = "Generated Audios", bitrate: Int = 128): String {
        if (samples.isEmpty()) throw IOException("There is no audio to save.")
        val safeName = requestedName.replace(Regex("[^A-Za-z0-9._-]"), "_").removeSuffix(".mp3").removeSuffix(".wav").take(70).ifBlank { "NeuTTS-audio" } + "-" + System.currentTimeMillis() + ".mp3"
        val uri = createFile(safeName, "audio/mpeg", folder)
        var encoderStream: LameOutputStream? = null
        try {
            val output = openOutput(uri).buffered()
            val safeBitrate = bitrate.coerceIn(96, 256)
            val encoder = Lame(24000, 1, 24000, safeBitrate, Lame.LameModel.MONO, Lame.LameQuality.GOOD)
            encoderStream = LameOutputStream(encoder, output, 8192)
            var offset = 0
            while (offset < samples.size) {
                val count = minOf(8192, samples.size - offset)
                val pcm = ShortArray(count) { index -> (samples[offset + index].coerceIn(-1f, 1f) * 32767f).toInt().toShort() }
                encoderStream.write(pcm, count)
                offset += count
            }
            encoderStream.close()
            encoderStream = null
            finishFile(uri)
        } catch (e: Exception) {
            try { encoderStream?.close() } catch (_: Exception) {}
            deleteFileUri(uri)
            throw IOException("MP3 encoding failed: ${e.message}", e)
        }
        return safeName
    }

    fun saveVoice(source: File): String {
        if (!source.isFile || source.length() == 0L) throw IOException("Voice file is missing.")
        copyFile(source, source.name, "application/octet-stream", "Created Voices")
        val transcript = File(source.parentFile, source.name + ".transcript")
        if (transcript.isFile) copyFile(transcript, transcript.name, "text/plain", "Created Voices")
        return source.name
    }

    private fun copyFile(source: File, name: String, mime: String, folder: String) {
        val uri = createFile(name, mime, folder)
        try {
            openOutput(uri).use { output -> source.inputStream().use { it.copyTo(output) } }
            finishFile(uri)
        } catch (e: Exception) {
            deleteFileUri(uri)
            throw e
        }
    }

    fun record(kind: String, title: String, details: String, fileName: String) {
        val values = ContentValues().apply {
            put("kind", kind)
            put("title", title)
            put("details", details)
            put("file_name", fileName)
            put("created_at", System.currentTimeMillis())
        }
        db.writableDatabase.insert("history", null, values)
    }

    fun historyEntries(): List<StudioHistoryEntry> {
        val filesByName = listFiles().associateBy { it.name }
        val result = mutableListOf<StudioHistoryEntry>()
        db.readableDatabase.rawQuery(
            "SELECT id,kind,title,details,file_name,created_at FROM history ORDER BY created_at DESC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                val fileName = cursor.getString(4)
                val file = filesByName[fileName]
                result.add(
                    StudioHistoryEntry(
                        cursor.getLong(0),
                        cursor.getString(1),
                        cursor.getString(2),
                        cursor.getString(3),
                        fileName,
                        cursor.getLong(5),
                        file?.uri,
                        file?.mimeType
                    )
                )
            }
        }
        return result
    }

    fun historyText(): String = historyEntries().take(100).joinToString("\n\n") {
        "• ${it.kind} — ${it.title}\n  ${it.fileName}  •  ${it.dateLabel}"
    }.ifBlank { "No activity yet." }

    fun clearHistory() {
        db.writableDatabase.delete("history", null, null)
    }

    fun deleteHistoryEntries(ids: Set<Long>, deleteFiles: Boolean) {
        if (ids.isEmpty()) return
        val safeIds = ids.filter { it > 0L }.distinct()
        if (safeIds.isEmpty()) return
        val placeholders = safeIds.joinToString(",") { "?" }
        if (deleteFiles) {
            val names = mutableListOf<String>()
            db.readableDatabase.rawQuery(
                "SELECT file_name FROM history WHERE id IN ($placeholders)",
                safeIds.map { it.toString() }.toTypedArray()
            ).use { cursor ->
                while (cursor.moveToNext()) names.add(cursor.getString(0))
            }
            val nameSet = names.toSet()
            listFiles().filter { nameSet.contains(it.name) }.forEach { deleteFileUri(it.uri) }
        }
        db.writableDatabase.delete(
            "history",
            "id IN ($placeholders)",
            safeIds.map { it.toString() }.toTypedArray()
        )
    }

    fun renameHistoryFile(oldName: String, newName: String) {
        db.writableDatabase.update("history", ContentValues().apply { put("file_name", newName) }, "file_name=?", arrayOf(oldName))
    }

    fun removeHistoryForFile(fileName: String) {
        db.writableDatabase.delete("history", "file_name=?", arrayOf(fileName))
    }

    fun renameFile(file: StudioLibraryFile, requestedName: String): String {
        var newName = requestedName.trim().replace(Regex("[\\\\/:*?\"<>|]"), "_")
        if (newName.isBlank() || newName == "." || newName == "..") throw IOException("Enter a valid file name.")
        if (!newName.contains('.') && file.name.contains('.')) newName += "." + file.name.substringAfterLast('.')
        if (newName == file.name) return newName
        if (listFiles().any { it.name.equals(newName, ignoreCase = true) && it.uri != file.uri }) {
            throw IOException("A file with that name already exists in the NeuTTS Studio library.")
        }
        val updated = context.contentResolver.update(
            file.uri,
            ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, newName) },
            null,
            null
        )
        if (updated <= 0) throw IOException("Android could not rename this file.")
        val values = ContentValues().apply { put("file_name", newName) }
        db.writableDatabase.update("history", values, "file_name=?", arrayOf(file.name))
        return newName
    }

    fun deleteFile(file: StudioLibraryFile): Boolean {
        val deleted = context.contentResolver.delete(file.uri, null, null)
        if (deleted > 0) {
            db.writableDatabase.delete("history", "file_name=?", arrayOf(file.name))
            return true
        }
        return false
    }

    fun listFiles(): List<StudioLibraryFile> {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return emptyList()
        val result = mutableListOf<StudioLibraryFile>()
        val collection = MediaStore.Files.getContentUri("external")
        val projection = arrayOf(
            MediaStore.MediaColumns._ID,
            MediaStore.MediaColumns.DISPLAY_NAME,
            MediaStore.MediaColumns.MIME_TYPE,
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.RELATIVE_PATH
        )
        context.contentResolver.query(
            collection,
            projection,
            "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?",
            arrayOf("Documents/NeuTTS Studio/%"),
            "${MediaStore.MediaColumns.DATE_ADDED} DESC"
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.DISPLAY_NAME)
            val mimeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.MIME_TYPE)
            val sizeCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.SIZE)
            val pathCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns.RELATIVE_PATH)
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameCol) ?: continue
                if (name == ".nomedia") continue
                val folder = (cursor.getString(pathCol) ?: "").removePrefix("Documents/NeuTTS Studio/").trimEnd('/')
                val id = cursor.getLong(idCol)
                val size = cursor.getLong(sizeCol)
                val sizeText = if (size >= 1048576) "${"%.1f".format(size / 1048576f)} MB" else "${(size / 1024).coerceAtLeast(1)} KB"
                result.add(
                    StudioLibraryFile(
                        name,
                        folder,
                        cursor.getString(mimeCol) ?: "application/octet-stream",
                        sizeText,
                        Uri.withAppendedPath(collection, id.toString())
                    )
                )
            }
        }
        return result
    }

    private fun createFile(name: String, mime: String, folder: String): Uri {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Documents/NeuTTS Studio/$folder/")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            return context.contentResolver.insert(MediaStore.Files.getContentUri("external"), values)
                ?: throw IOException("Could not create Internal Storage/Documents/NeuTTS Studio/$folder.")
        }
        val root = File(context.getExternalFilesDir(null), "NeuTTS Studio/$folder")
        if (!root.exists() && !root.mkdirs()) throw IOException("Could not create storage folder.")
        return Uri.fromFile(File(root, name))
    }

    private fun openOutput(uri: Uri): java.io.OutputStream =
        if (uri.scheme == "file") FileOutputStream(File(uri.path ?: throw IOException("Invalid path.")))
        else context.contentResolver.openOutputStream(uri) ?: throw IOException("Could not open output file.")

    private fun finishFile(uri: Uri) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q && uri.scheme != "file") {
            val updated = context.contentResolver.update(
                uri,
                ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
                null,
                null
            )
            if (updated <= 0) throw IOException("Android could not finish saving the file.")
        }
    }

    private fun deleteFileUri(uri: Uri) {
        if (uri.scheme == "file") File(uri.path ?: return).delete()
        else context.contentResolver.delete(uri, null, null)
    }

    private fun writeIntLE(out: DataOutputStream, value: Int) {
        out.writeByte(value and 255)
        out.writeByte((value shr 8) and 255)
        out.writeByte((value shr 16) and 255)
        out.writeByte((value shr 24) and 255)
    }

    private fun writeShortLE(out: DataOutputStream, value: Int) {
        out.writeByte(value and 255)
        out.writeByte((value shr 8) and 255)
    }
}
