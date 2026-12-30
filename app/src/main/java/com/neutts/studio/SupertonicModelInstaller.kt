package com.neutts.studio

import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.UUID

/** Safely installs the seven audited Supertonic files from the pinned release archive. */
object SupertonicModelInstaller {
    private const val MAX_EXTRACTED_BYTES = 400L * 1024L * 1024L
    private val expectedFiles = setOf(
        "duration_predictor.int8.onnx",
        "text_encoder.int8.onnx",
        "vector_estimator.int8.onnx",
        "vocoder.int8.onnx",
        "tts.json",
        "unicode_indexer.bin",
        "voice.bin"
    )

    @Throws(IOException::class)
    fun install(archive: File, modelRoot: File): List<File> {
        if (!archive.isFile || archive.length() != SupertonicRegistry.ARCHIVE_SIZE) {
            throw IOException("Supertonic archive is missing or has an unexpected size.")
        }
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(archive).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        val actualHash = digest.digest().joinToString("") { "%02x".format(it.toInt() and 0xff) }
        if (!actualHash.equals(SupertonicRegistry.ARCHIVE_SHA256, ignoreCase = true)) {
            throw IOException("Supertonic archive SHA-256 verification failed.")
        }
        if (!modelRoot.exists() && !modelRoot.mkdirs()) {
            throw IOException("Could not create model storage.")
        }
        val root = modelRoot.canonicalFile
        val token = UUID.randomUUID().toString()
        val staged = linkedMapOf<String, File>()
        val backups = linkedMapOf<File, File>()
        val installed = mutableListOf<File>()
        var extractedBytes = 0L

        try {
            TarArchiveInputStream(
                BZip2CompressorInputStream(BufferedInputStream(FileInputStream(archive)))
            ).use { tar ->
                while (true) {
                    val entry = tar.nextTarEntry ?: break
                    val rawName = entry.name.replace('\\', '/')
                    if (rawName.startsWith("/") || rawName.split('/').any { it == ".." }) {
                        throw IOException("The model archive contains an unsafe path.")
                    }
                    if (!entry.isFile) continue
                    val name = rawName.substringAfterLast('/')
                    if (name !in expectedFiles) continue
                    if (staged.containsKey(name)) {
                        throw IOException("The model archive contains a duplicate asset: $name")
                    }
                    if (entry.size <= 0L || entry.size > MAX_EXTRACTED_BYTES - extractedBytes) {
                        throw IOException("The model archive contains an invalid or oversized asset.")
                    }
                    val temp = File(root, ".supertonic-$token-$name.part")
                    FileOutputStream(temp).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var copied = 0L
                        while (true) {
                            val count = tar.read(buffer)
                            if (count < 0) break
                            copied += count
                            extractedBytes += count
                            if (copied > entry.size || extractedBytes > MAX_EXTRACTED_BYTES) {
                                throw IOException("The model archive expanded beyond its declared limits.")
                            }
                            output.write(buffer, 0, count)
                        }
                        output.fd.sync()
                        if (copied != entry.size) throw IOException("Incomplete model asset: $name")
                    }
                    staged[name] = temp
                }
            }

            val missing = expectedFiles - staged.keys
            if (missing.isNotEmpty()) {
                throw IOException("The model archive is incomplete. Missing: ${missing.joinToString()}")
            }

            for (name in expectedFiles.sorted()) {
                val destination = File(root, SupertonicRegistry.installedFileName(name)).canonicalFile
                if (destination.parentFile != root) throw IOException("Unsafe model destination.")
                if (destination.exists()) {
                    val backup = File(root, ".supertonic-$token-${destination.name}.backup")
                    if (!destination.renameTo(backup)) {
                        throw IOException("Could not back up existing asset: ${destination.name}")
                    }
                    backups[destination] = backup
                }
                val temp = staged.getValue(name)
                if (!temp.renameTo(destination)) {
                    throw IOException("Could not install model asset: ${destination.name}")
                }
                installed.add(destination)
            }
            backups.values.forEach { it.delete() }
            return installed
        } catch (e: Exception) {
            installed.forEach { it.delete() }
            backups.forEach { (destination, backup) ->
                if (backup.exists()) backup.renameTo(destination)
            }
            if (e is IOException) throw e
            throw IOException(e.message ?: "Could not install Supertonic model pack.", e)
        } finally {
            staged.values.forEach { it.delete() }
        }
    }
}
