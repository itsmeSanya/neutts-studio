package com.neutts.studio

import android.os.Build
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

data class ModelAssetStatus(
    val requirement: ModelAssetRequirement,
    val installed: Boolean,
    val actualSizeBytes: Long,
    val checksumVerified: Boolean?,
    val problem: String?
)

data class ModelProfileStatus(
    val manifest: TtsModelManifest,
    val compatible: Boolean,
    val assets: List<ModelAssetStatus>
) {
    val readyForSynthesis: Boolean
        get() = compatible && assets.filter { it.requirement.requiredForSynthesis }.all { it.installed && it.problem == null }
}

/**
 * Manifest-driven model storage. Downloads are deliberately refused unless an asset
 * has both a pinned HTTPS URL and a SHA-256 supplied by the audited catalogue.
 */
class ModelManager(private val modelRoot: File) {
    private val cancelled = AtomicBoolean(false)

    fun inspect(manifest: TtsModelManifest): ModelProfileStatus {
        val compatible = manifest.supportedAbis.any { abi -> Build.SUPPORTED_ABIS.contains(abi) } &&
            Build.VERSION.SDK_INT >= manifest.minimumAndroidApi
        val statuses = manifest.assets.map { requirement ->
            val file = safeAssetFile(requirement.fileName)
            if (!file.isFile || file.length() <= 0L) {
                ModelAssetStatus(requirement, false, 0L, null, null)
            } else {
                val sizeProblem = requirement.expectedSizeBytes?.let {
                    if (file.length() != it) "Size mismatch: expected $it bytes, found ${file.length()}." else null
                }
                val checksum = requirement.sha256?.let { expected ->
                    val actual = sha256(file)
                    actual.equals(expected, ignoreCase = true)
                }
                val checksumProblem = if (checksum == false) "SHA-256 verification failed." else null
                ModelAssetStatus(requirement, sizeProblem == null && checksumProblem == null, file.length(), checksum, sizeProblem ?: checksumProblem)
            }
        }
        return ModelProfileStatus(manifest, compatible, statuses)
    }

    fun cancelDownload() {
        cancelled.set(true)
    }

    @Throws(IOException::class)
    fun downloadAsset(
        requirement: ModelAssetRequirement,
        onProgress: (downloadedBytes: Long, totalBytes: Long?) -> Unit = { _, _ -> }
    ): File {
        cancelled.set(false)
        val remote = requirement.downloadUrl?.trim().orEmpty()
        val expectedHash = requirement.sha256?.trim().orEmpty()
        if (!remote.startsWith("https://", ignoreCase = true)) {
            throw IOException("A verified HTTPS download URL is not configured for ${requirement.fileName}.")
        }
        if (!expectedHash.matches(Regex("(?i)^[a-f0-9]{64}$"))) {
            throw IOException("A pinned SHA-256 is required before downloading ${requirement.fileName}.")
        }
        if (!modelRoot.exists() && !modelRoot.mkdirs()) throw IOException("Could not create model storage.")
        val destination = safeAssetFile(requirement.fileName)
        val partial = File(modelRoot, ".${requirement.fileName}.download")
        val backup = File(modelRoot, ".${requirement.fileName}.backup")
        var connection: HttpURLConnection? = null
        try {
            var existing = if (partial.isFile) partial.length() else 0L
            connection = (URL(remote).openConnection() as? HttpURLConnection)
                ?: throw IOException("Unsupported download connection.")
            connection.connectTimeout = 20000
            connection.readTimeout = 30000
            connection.instanceFollowRedirects = true
            connection.setRequestProperty("Accept-Encoding", "identity")
            if (existing > 0L) connection.setRequestProperty("Range", "bytes=$existing-")
            connection.connect()
            if (!connection.url.protocol.equals("https", ignoreCase = true)) throw IOException("Download redirected to a non-HTTPS address.")
            val code = connection.responseCode
            if (existing > 0L && code != HttpURLConnection.HTTP_PARTIAL) {
                connection.disconnect()
                existing = 0L
                partial.delete()
                connection = (URL(remote).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 20000
                    readTimeout = 30000
                    instanceFollowRedirects = true
                    setRequestProperty("Accept-Encoding", "identity")
                    connect()
                }
                if (!connection.url.protocol.equals("https", ignoreCase = true)) throw IOException("Download redirected to a non-HTTPS address.")
                if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                    throw IOException("Server returned HTTP ${connection.responseCode}.")
                }
            } else if (existing == 0L && code != HttpURLConnection.HTTP_OK) {
                throw IOException("Server returned HTTP $code.")
            }
            val responseLength = connection.contentLengthLong.takeIf { it >= 0L }
            val total = responseLength?.let { it + existing } ?: requirement.expectedSizeBytes
            connection.inputStream.use { input ->
                FileOutputStream(partial, existing > 0L).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var downloaded = existing
                    while (true) {
                        if (cancelled.get() || Thread.currentThread().isInterrupted) {
                            throw java.util.concurrent.CancellationException("Model download cancelled.")
                        }
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        downloaded += count
                        onProgress(downloaded, total)
                        if (requirement.expectedSizeBytes != null && downloaded > requirement.expectedSizeBytes) {
                            throw IOException("Downloaded file is larger than its declared size.")
                        }
                    }
                    output.fd.sync()
                }
            }
            if (!partial.isFile || partial.length() <= 0L) throw IOException("The downloaded file is empty.")
            if (requirement.expectedSizeBytes != null && partial.length() != requirement.expectedSizeBytes) {
                throw IOException("Downloaded size mismatch: expected ${requirement.expectedSizeBytes}, found ${partial.length()}.")
            }
            if (!sha256(partial).equals(expectedHash, ignoreCase = true)) {
                throw IOException("Downloaded SHA-256 does not match the verified catalogue value.")
            }
            if (destination.exists() && !destination.renameTo(backup)) {
                throw IOException("Could not safely back up the existing model asset.")
            }
            if (!partial.renameTo(destination)) {
                if (backup.exists()) backup.renameTo(destination)
                throw IOException("Could not install the downloaded model asset.")
            }
            backup.delete()
            return destination
        } catch (e: Exception) {
            if (e is java.util.concurrent.CancellationException) throw IOException(e.message ?: "Download cancelled.", e)
            throw e
        } finally {
            connection?.disconnect()
            if (backup.exists() && !destination.exists()) backup.renameTo(destination)
            else if (backup.exists()) backup.delete()
        }
    }

    @Throws(IOException::class)
    fun removeAsset(requirement: ModelAssetRequirement): Boolean {
        val file = safeAssetFile(requirement.fileName)
        if (!file.exists()) return false
        if (!file.delete()) throw IOException("Could not remove ${requirement.fileName}.")
        File(modelRoot, ".${requirement.fileName}.download").delete()
        return true
    }

    private fun safeAssetFile(name: String): File {
        if (name.isBlank() || File(name).name != name || name == "." || name == ".." ||
            name.contains('/') || name.contains('\\') || name.startsWith(".")) {
            throw IOException("Unsafe model asset filename.")
        }
        val root = modelRoot.canonicalFile
        val file = File(root, name).canonicalFile
        if (file.parentFile != root) throw IOException("Model asset path escapes model storage.")
        return file
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(Locale.ROOT, it.toInt() and 0xff) }
    }
}
