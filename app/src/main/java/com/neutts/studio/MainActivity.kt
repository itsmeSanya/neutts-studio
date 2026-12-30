package com.neutts.studio

import android.app.Activity
import android.app.AlertDialog
import android.os.Bundle
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.StatFs
import android.content.ContentValues
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.view.Gravity
import android.view.View
import android.widget.*
import android.text.Editable
import android.text.TextWatcher
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.provider.MediaStore
import java.io.File
import java.io.FileOutputStream
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

class MainActivity : Activity() {

    companion object {
        private const val SAMPLE_RATE = 24000
        private const val REQUEST_IMPORT = 1001
        private const val REQUEST_EXPORT = 1002
        private const val REQUEST_IMPORT_AUDIO = 1003
        private const val REQUEST_IMPORT_VOICE_BUNDLE = 1004
        private const val REQUEST_EXPORT_VOICE_BUNDLE = 1005
        private const val REQUEST_EXPORT_MODEL = 1006
        private const val REQUEST_EXPORT_HISTORY_AUDIO = 1007
    }

    private val bg = Color.rgb(13, 17, 27)
    private val card = Color.rgb(25, 31, 45)
    private val accent = Color.rgb(111, 126, 255)
    private val white = Color.WHITE
    private val muted = Color.rgb(155, 165, 185)

    private lateinit var textInput: EditText
    private lateinit var charCount: TextView
    private lateinit var modelStatus: TextView
    private lateinit var voiceSpinner: Spinner
    private lateinit var audioVoiceSpinner: Spinner
    private lateinit var engineSpinner: Spinner
    private lateinit var speakingStyleSpinner: Spinner
    private lateinit var supertonicLanguageSpinner: Spinner
    private lateinit var androidTtsLanguageSpinner: Spinner
    private lateinit var supertonicSpeedSpinner: Spinner
    private lateinit var outputFormatSpinner: Spinner
    private lateinit var mp3BitrateSpinner: Spinner
    private lateinit var cpuThreadsSpinner: Spinner
    private lateinit var chunkSizeSpinner: Spinner
    private lateinit var generateButton: TextView
    private lateinit var outputStatus: TextView
    private lateinit var playButton: TextView
    private lateinit var exportButton: TextView
    private lateinit var speedLabel: TextView
    private lateinit var generationProgress: ProgressBar
    private lateinit var progressLabel: TextView
    private lateinit var pauseButton: TextView
    private lateinit var stopButton: TextView
    private lateinit var playbackSeekBar: SeekBar
    private lateinit var playbackTimeLabel: TextView
    private lateinit var studioLibrary: StudioLibrary
    private lateinit var historyListContainer: LinearLayout
    private lateinit var historyCountLabel: TextView
    private lateinit var fileListContainer: LinearLayout
    private lateinit var fileCountLabel: TextView
    private lateinit var libraryInfoLabel: TextView
    private val selectedFileUris = linkedSetOf<String>()
    private val selectedHistoryIds = linkedSetOf<Long>()
    @Volatile private var generatedAudioFileName: String? = null
    private var pendingModelExportFile: File? = null
    private var pendingHistoryExportUri: Uri? = null
    private var showPageAction: ((Int) -> Unit)? = null

    private lateinit var customVoiceNameInput: EditText
    private lateinit var customTranscriptInput: EditText
    private lateinit var recordingStatus: TextView
    private lateinit var createVoiceButton: TextView

    private var selectedRecordingUri: Uri? = null
    private var generatedAudio: FloatArray? = null
    @Volatile private var audioTrack: AudioTrack? = null
    @Volatile private var playbackStopRequested = false
    @Volatile private var playbackPaused = false
    @Volatile private var playbackBaseSamples = 0
    @Volatile private var playbackSession = 0
    private var pendingPlaybackStartSample = 0
    private var userSeekingPlayback = false
    private val playbackHandler = Handler(Looper.getMainLooper())
    private var playbackThread: Thread? = null
    private var isGenerating = false
    private var isCreatingVoice = false
    private var isSavingAudio = false
    @Volatile private var supertonicInstallInProgress = false
    private var playbackSpeed = 1.0f
    @Volatile private var cancelGenerationRequested = false
    @Volatile private var activeEngine: TtsEngine? = null
    private lateinit var cancelGenerationButton: TextView
    private val studioPreferences by lazy { getSharedPreferences("studio_settings", MODE_PRIVATE) }

    private val playbackUiUpdater = object : Runnable {
        override fun run() {
            if (!::playbackSeekBar.isInitialized || !::playbackTimeLabel.isInitialized) return
            val total = generatedAudio?.size ?: 0
            if (total <= 0) return
            val track = audioTrack
            val current = (playbackBaseSamples.toLong() + (track?.playbackHeadPosition?.toLong() ?: 0L))
                .coerceIn(0L, total.toLong()).toInt()
            if (!userSeekingPlayback) {
                playbackSeekBar.progress = (current.toLong() * playbackSeekBar.max / total).toInt()
                playbackTimeLabel.text = formatPlaybackTime(current) + " / " + formatPlaybackTime(total)
            }
            if (track != null && !playbackStopRequested) playbackHandler.postDelayed(this, 200)
        }
    }

    private fun formatPlaybackTime(samples: Int): String {
        val secondsTotal = samples.coerceAtLeast(0) / SAMPLE_RATE
        val hours = secondsTotal / 3600
        val minutes = (secondsTotal % 3600) / 60
        val seconds = secondsTotal % 60
        return if (hours > 0) "%d:%02d:%02d".format(hours, minutes, seconds)
        else "%02d:%02d".format(minutes, seconds)
    }

    private val modelFolder: File
        get() = File(filesDir, "neutts-models")

    private val voiceTranscripts = mapOf(
        "amelia.mtv" to "It is part of the National Underground Railroad Network",
        "oscar.mtv" to "Bitcoin mining can be done with graphics cards"
    )

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int): GradientDrawable {
        return GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radius).toFloat()
        }
    }

    private fun label(
        value: String,
        size: Float,
        color: Int = white,
        bold: Boolean = false
    ): TextView {
        return TextView(this).apply {
            text = value
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
        }
    }

    private fun addSpace(parent: LinearLayout, height: Int) {
        parent.addView(View(this), LinearLayout.LayoutParams(1, dp(height)))
    }

    private fun section(
        parent: LinearLayout,
        heading: String,
        subtitle: String? = null
    ) {
        parent.addView(label(heading, 16f, white, true))
        if (subtitle != null) {
            addSpace(parent, 5)
            parent.addView(label(subtitle, 12f, muted))
        }
        addSpace(parent, 12)
    }

    private fun buttonStyle(view: TextView) {
        view.setTextColor(white)
        view.textSize = 14f
        view.gravity = Gravity.CENTER
        view.setPadding(dp(14), dp(14), dp(14), dp(14))
        view.background = rounded(accent, 12)
    }

    private fun createInput(
        hintText: String,
        multiline: Boolean = false
    ): EditText {
        return EditText(this).apply {
            hint = hintText
            setHintTextColor(Color.rgb(105, 115, 137))
            setTextColor(white)
            textSize = 14f
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(Color.rgb(17, 23, 36), 12)
            if (multiline) {
                gravity = Gravity.TOP
                minLines = 3
                maxLines = 7
                setSingleLine(false)
            } else {
                setSingleLine(true)
            }
        }
    }

    private fun copyAssetFolder(
        assetPath: String,
        destination: File
    ) {
        val children = assets.list(assetPath) ?: emptyArray()

        if (children.isEmpty()) {
            destination.parentFile?.mkdirs()

            assets.open(assetPath).use { input ->
                FileOutputStream(destination).use { output ->
                    input.copyTo(output)
                }
            }
            return
        }

        if (!destination.exists() && !destination.mkdirs()) {
            throw IllegalStateException(
                "Could not create directory: ${destination.absolutePath}"
            )
        }

        for (child in children) {
            copyAssetFolder(
                "$assetPath/$child",
                File(destination, child)
            )
        }
    }

    private fun prepareEngineData() {
        Thread {
            try {
                if (!modelFolder.exists() && !modelFolder.mkdirs()) {
                    throw IllegalStateException(
                        "Could not create model directory."
                    )
                }

                val dataFolder = File(modelFolder, "neutts-data")
                val marker = File(modelFolder, ".neutts-data-ready")

                val needsCopy =
                    !marker.exists() ||
                    !dataFolder.isDirectory ||
                    dataFolder.list().isNullOrEmpty()

                if (needsCopy) {
                    dataFolder.deleteRecursively()
                    marker.delete()

                    val entries = assets.list("neutts-data")
                        ?: emptyArray()

                    if (entries.isEmpty()) {
                        throw IllegalStateException(
                            "NeuTTS data was not found inside the engine package."
                        )
                    }

                    for (entry in entries) {
                        copyAssetFolder(
                            "neutts-data/$entry",
                            File(dataFolder, entry)
                        )
                    }

                    if (dataFolder.list().isNullOrEmpty()) {
                        throw IllegalStateException(
                            "NeuTTS data copy was incomplete."
                        )
                    }

                    marker.writeText("ready")
                }

                runOnUiThread {
                    Toast.makeText(
                        this,
                        "NeuTTS engine data is ready.",
                        Toast.LENGTH_LONG
                    ).show()
                }

            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Engine data setup failed: ${e.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }

    private fun chooseModelFiles() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
        }
        startActivityForResult(intent, REQUEST_IMPORT)
    }

    private fun chooseRecording() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "audio/*"
        }
        startActivityForResult(intent, REQUEST_IMPORT_AUDIO)
    }

    private fun getDisplayName(uri: Uri): String {
        var name = "unknown_file"

        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)

            if (index >= 0 && cursor.moveToFirst()) {
                name = cursor.getString(index) ?: name
            }
        }

        return name
    }

    private fun importFiles(uris: List<Uri>) {
        modelStatus.text = "Importing files safely…"
        Thread {
            var imported = 0
            val errors = mutableListOf<String>()
            try {
                if (!modelFolder.exists() && !modelFolder.mkdirs()) {
                    throw IOException("Could not create the private model folder.")
                }
                for (uri in uris) {
                    val name = getDisplayName(uri)
                    val lower = name.lowercase()
                    try {
                        if (name.isBlank() || File(name).name != name || name.contains("/") ||
                            name.contains("\\") || name == "." || name == "..") {
                            throw IOException("Unsafe or invalid filename.")
                        }
                        val allowed = lower == "neutts-backbone-q8_0.gguf" ||
                            lower == "neutts-decoder-q8_0.gguf" ||
                            lower == "neutts-voice-encoder-q8_0.gguf" ||
                            lower == TinyVocaHindiRegistry.MODEL_FILE ||
                            (lower.startsWith("sherpa-supertonic3-") && (lower.endsWith(".onnx") || lower.endsWith(".bin") || lower.endsWith(".json"))) ||
                            lower.endsWith(".mtv") || lower.endsWith(".mtv.transcript") ||
                            lower.endsWith(".zip")
                        if (!allowed) throw IOException("Unsupported file type.")
                        if (lower.endsWith(".zip")) {
                            imported += importVoiceBundle(uri)
                        } else {
                            copyUriToPrivateFileAtomically(uri, File(modelFolder, name))
                            imported++
                        }
                    } catch (e: Exception) {
                        errors.add("$name: ${e.message ?: "Import failed"}")
                    }
                }
                runOnUiThread {
                    refreshModelStatus()
                    refreshLibraryFiles()
                    val message = buildString {
                        append("$imported file(s) imported.")
                        if (errors.isNotEmpty()) append(" Failed: ${errors.joinToString("; ")}")
                    }
                    Toast.makeText(this, message, Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    modelStatus.text = "Import failed: ${e.message ?: "Unknown error"}"
                    Toast.makeText(this, modelStatus.text, Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun copyUriToPrivateFileAtomically(uri: Uri, destination: File) {
        val stamp = System.currentTimeMillis()
        val temporary = File(modelFolder, ".${destination.name}.$stamp.importing")
        val backup = File(modelFolder, ".${destination.name}.$stamp.backup")
        try {
            val input = contentResolver.openInputStream(uri)
                ?: throw IOException("Android could not open the selected file.")
            input.use { source ->
                FileOutputStream(temporary).use { output ->
                    source.copyTo(output)
                    output.fd.sync()
                }
            }
            if (!temporary.isFile || temporary.length() <= 0L) {
                throw IOException("The selected file is empty.")
            }
            if (destination.exists() && !destination.renameTo(backup)) {
                throw IOException("Could not safely replace the existing file.")
            }
            if (!temporary.renameTo(destination)) {
                if (backup.exists()) backup.renameTo(destination)
                throw IOException("Could not move the imported file into place.")
            }
            backup.delete()
        } finally {
            temporary.delete()
            if (backup.exists() && !destination.exists()) backup.renameTo(destination)
            else backup.delete()
        }
    }

    private fun selectedVoiceFileName(): String? {
        if (!::voiceSpinner.isInitialized) return null
        val name = voiceSpinner.selectedItem?.toString() ?: return null
        if (!name.lowercase().endsWith(".mtv")) return null
        return name.takeIf { File(modelFolder, it).isFile }
    }

    private fun chooseVoiceBundleImport() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
        }
        startActivityForResult(intent, REQUEST_IMPORT_VOICE_BUNDLE)
    }

    private fun createVoiceBundleFile(voiceName: String): File {
        val voiceFile = File(modelFolder, voiceName)
        if (!voiceFile.isFile || voiceFile.length() <= 0L) {
            throw IOException("The selected voice file is missing or empty.")
        }
        val transcriptFile = File(modelFolder, "$voiceName.transcript")
        val bundle = File(cacheDir, voiceName.removeSuffix(".mtv") + "-NeuTTS-Voice.zip")
        ZipOutputStream(bundle.outputStream().buffered()).use { zip ->
            zip.putNextEntry(ZipEntry(voiceName))
            voiceFile.inputStream().buffered().use { it.copyTo(zip) }
            zip.closeEntry()
            if (transcriptFile.isFile) {
                zip.putNextEntry(ZipEntry(transcriptFile.name))
                transcriptFile.inputStream().buffered().use { it.copyTo(zip) }
                zip.closeEntry()
            }
        }
        return bundle
    }

    private fun importVoiceBundle(uri: Uri): Int {
        val staging = File(modelFolder, ".voice-import-${System.currentTimeMillis()}")
        val backupFolder = File(staging, "backups")
        if (!staging.mkdirs()) throw IOException("Could not prepare a safe import workspace.")
        val stagedFiles = linkedMapOf<String, File>()
        val committed = mutableListOf<File>()
        val backups = linkedMapOf<File, File>()
        var totalBytes = 0L
        try {
            val raw = contentResolver.openInputStream(uri)
                ?: throw IOException("Could not open the voice bundle.")
            raw.use { source ->
                ZipInputStream(source.buffered()).use { zip ->
                    while (true) {
                        val entry = zip.nextEntry ?: break
                        if (entry.isDirectory) {
                            zip.closeEntry()
                            continue
                        }
                        val name = entry.name
                        val lower = name.lowercase()
                        val safeEntry = name.isNotBlank() && File(name).name == name &&
                            !name.contains("/") && !name.contains("\\") &&
                            name != "." && name != ".."
                        if (!safeEntry) throw IOException("The voice bundle contains an unsafe file path.")
                        val isVoice = lower.endsWith(".mtv")
                        val isTranscript = lower.endsWith(".mtv.transcript")
                        if (!isVoice && !isTranscript) {
                            zip.closeEntry()
                            continue
                        }
                        if (!Regex("^[A-Za-z0-9._-]+$").matches(name) || name.startsWith(".")) {
                            throw IOException("The voice bundle contains an invalid filename: $name")
                        }
                        if (stagedFiles.containsKey(name)) {
                            throw IOException("The voice bundle contains duplicate file: $name")
                        }
                        val staged = File(staging, name)
                        FileOutputStream(staged).use { output ->
                            val buffer = ByteArray(8192)
                            while (true) {
                                val count = zip.read(buffer)
                                if (count < 0) break
                                totalBytes += count
                                if (totalBytes > 100L * 1024L * 1024L) {
                                    throw IOException("Voice bundle is larger than 100 MB.")
                                }
                                output.write(buffer, 0, count)
                            }
                            output.fd.sync()
                        }
                        if (staged.length() <= 0L) throw IOException("The bundle contains an empty file: $name")
                        stagedFiles[name] = staged
                        zip.closeEntry()
                    }
                }
            }
            val voices = stagedFiles.keys.filter { it.lowercase().endsWith(".mtv") }
            if (voices.isEmpty()) throw IOException("No valid .mtv voice was found in the bundle.")
            for (voice in voices) {
                if (!stagedFiles.containsKey("$voice.transcript")) {
                    throw IOException("The voice $voice has no matching transcript.")
                }
            }
            val orphanTranscripts = stagedFiles.keys.filter {
                it.lowercase().endsWith(".mtv.transcript") &&
                    !voices.contains(it.removeSuffix(".transcript"))
            }
            if (orphanTranscripts.isNotEmpty()) {
                throw IOException("The bundle contains a transcript without its matching voice.")
            }
            if (!backupFolder.mkdirs()) throw IOException("Could not prepare import rollback.")
            for ((name, staged) in stagedFiles) {
                val destination = File(modelFolder, name)
                if (destination.exists()) {
                    val backup = File(backupFolder, name)
                    if (!destination.renameTo(backup)) {
                        throw IOException("Could not safely replace existing file: $name")
                    }
                    backups[destination] = backup
                }
                if (!staged.renameTo(destination)) throw IOException("Could not install imported file: $name")
                committed.add(destination)
            }
            backups.values.forEach { it.delete() }
            return voices.size
        } catch (e: Exception) {
            committed.forEach { it.delete() }
            for ((destination, backup) in backups) {
                if (backup.exists()) backup.renameTo(destination)
            }
            throw e
        } finally {
            staging.deleteRecursively()
        }
    }

    private fun exportSelectedVoiceBundle() {
        val voiceName = selectedVoiceFileName()
        if (voiceName == null) {
            Toast.makeText(this, "Select a custom or imported .mtv voice first.", Toast.LENGTH_LONG).show()
            return
        }
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "application/zip"
            putExtra(Intent.EXTRA_TITLE, voiceName.removeSuffix(".mtv") + "-NeuTTS-Voice.zip")
        }
        startActivityForResult(intent, REQUEST_EXPORT_VOICE_BUNDLE)
    }

    private fun shareSelectedVoiceBundle() {
        val voiceName = selectedVoiceFileName()
        if (voiceName == null) {
            Toast.makeText(this, "Select a custom or imported .mtv voice first.", Toast.LENGTH_LONG).show()
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Toast.makeText(this, "Direct sharing requires Android 10 or newer. Use Export Voice Bundle instead.", Toast.LENGTH_LONG).show()
            return
        }
        Toast.makeText(this, "Preparing voice bundle…", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val bundle = createVoiceBundleFile(voiceName)
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, bundle.name)
                    put(MediaStore.MediaColumns.MIME_TYPE, "application/zip")
                    put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/NeuTTS Studio")
                }
                val sharedUri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IOException("Could not create the shared bundle in Downloads.")
                contentResolver.openOutputStream(sharedUri).use { output ->
                    if (output == null) throw IOException("Could not write the voice bundle.")
                    bundle.inputStream().buffered().use { it.copyTo(output) }
                }
                runOnUiThread {
                    val send = Intent(Intent.ACTION_SEND).apply {
                        type = "application/zip"
                        putExtra(Intent.EXTRA_STREAM, sharedUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    startActivity(Intent.createChooser(send, "Share NeuTTS voice bundle"))
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Share failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun writeVoiceBundle(uri: Uri, voiceName: String) {
        Thread {
            try {
                val bundle = createVoiceBundleFile(voiceName)
                contentResolver.openOutputStream(uri).use { output ->
                    if (output == null) throw IOException("Could not open the selected destination.")
                    bundle.inputStream().buffered().use { it.copyTo(output) }
                }
                runOnUiThread {
                    Toast.makeText(this, "Voice bundle exported successfully.", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun refreshModelStatus() {
        val backbone = File(modelFolder, "neutts-backbone-q8_0.gguf").isFile
        val decoder = File(modelFolder, "neutts-decoder-q8_0.gguf").isFile
        val voices = modelFolder.listFiles()
            ?.filter { it.isFile && it.name.lowercase().endsWith(".mtv") }
            ?.map { it.name }
            ?.sorted()
            ?: emptyList()
        val tinyVocaPresent = File(modelFolder, TinyVocaHindiRegistry.MODEL_FILE).let { it.isFile && it.length() > 0L }
        val supertonicReady = ModelManager(modelFolder).inspect(SupertonicRegistry.manifest).readyForSynthesis
        modelStatus.text = when {
            backbone && decoder && voices.isNotEmpty() && tinyVocaPresent && supertonicReady -> "NeuTTS, Tiny Voca Hindi and Supertonic 3 are installed."
            backbone && decoder && voices.isNotEmpty() && tinyVocaPresent -> "NeuTTS models, voices and Tiny Voca Hindi are installed."
            backbone && decoder && voices.isNotEmpty() -> "NeuTTS models and ${voices.size} voice(s) imported."
            backbone && decoder -> "NeuTTS models imported. Import an .mtv voice file."
            backbone || decoder -> "One NeuTTS model file found. Import both NeuTTS GGUF files."
            tinyVocaPresent && supertonicReady -> "Tiny Voca Hindi and Supertonic 3 are installed."
            tinyVocaPresent -> "Tiny Voca Hindi model installed. NeuTTS assets can be imported separately."
            supertonicReady -> "Supertonic 3 model pack installed and ready."
            else -> "No model files imported yet."
        }

        if (selectedEngineId() == AndroidSystemTtsRegistry.ENGINE_ID) modelStatus.text = "Android System TTS uses device-installed offline voices; no separate model import is required."
        val voiceNames = if (voices.isEmpty()) listOf("No voice imported") else voices
        fun updateVoicePicker(picker: Spinner) {
            val isAudioPicker = picker === audioVoiceSpinner
            if (isAudioPicker && selectedEngineId() == "tiny-voca-hindi") {
                picker.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("Built-in female voice • Hindi"))
                picker.isEnabled = false
                return
            }
            if (isAudioPicker && selectedEngineId() == AndroidSystemTtsRegistry.ENGINE_ID) {
                picker.isEnabled = false
                picker.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, listOf("Automatically selected installed offline voice"))
                return
            }
            if (isAudioPicker && selectedEngineId() == "supertonic-3") {
                picker.isEnabled = true
                picker.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, SupertonicRegistry.SPEAKERS)
                picker.setSelection(studioPreferences.getInt("supertonic_speaker", 0).coerceIn(0, 9))
                picker.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                    override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                    override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                        studioPreferences.edit().putInt("supertonic_speaker", position).apply()
                    }
                }
                return
            }
            picker.isEnabled = true
            val previous = picker.selectedItem?.toString()
            val saved = if (isAudioPicker) studioPreferences.getString("selected_voice", null) else previous
            picker.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, voiceNames)
            val preferred = saved ?: previous
            val index = voiceNames.indexOf(preferred)
            if (index >= 0) picker.setSelection(index)
            if (isAudioPicker) picker.onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    studioPreferences.edit().putString("selected_voice", voiceNames[position]).apply()
                }
            }
        }
        if (::voiceSpinner.isInitialized) updateVoicePicker(voiceSpinner)
        if (::audioVoiceSpinner.isInitialized) updateVoicePicker(audioVoiceSpinner)
    }

    private fun selectedEngineId(): String {
        if (!::engineSpinner.isInitialized) return studioPreferences.getString("selected_engine", "neutts") ?: "neutts"
        return when (engineSpinner.selectedItemPosition) {
            1 -> "tiny-voca-hindi"
            2 -> "supertonic-3"
            3 -> AndroidSystemTtsRegistry.ENGINE_ID
            else -> "neutts"
        }
    }

    private fun validateTinyVocaHindiModel(): String? {
        val model = File(modelFolder, TinyVocaHindiRegistry.MODEL_FILE)
        return if (!model.isFile || model.length() <= 0L) {
            "Tiny Voca Hindi model is missing. Import ${TinyVocaHindiRegistry.MODEL_FILE} first."
        } else null
    }

    private fun validateSupertonicModel(): String? {
        val profile = ModelManager(modelFolder).inspect(SupertonicRegistry.manifest)
        if (!profile.compatible) return "Supertonic ONNX runtime is not compatible with this Android device."
        val missing = profile.assets.filter { !it.installed || it.problem != null }
        return if (missing.isEmpty()) null else "Supertonic 3 model pack is incomplete. Download and install it from Files → Model catalogue."
    }

    private fun selectedSupertonicLanguage(): String {
        if (!::supertonicLanguageSpinner.isInitialized) return studioPreferences.getString("supertonic_language", "hi") ?: "hi"
        return supertonicLanguageSpinner.selectedItem?.toString()?.substringAfter("•")?.trim()
            ?.takeIf { it in SupertonicRegistry.LANGUAGES } ?: "hi"
    }

    private fun selectedAndroidTtsLanguage(): String {
        if (!::androidTtsLanguageSpinner.isInitialized) return studioPreferences.getString("android_tts_language", "hi") ?: "hi"
        return androidTtsLanguageSpinner.selectedItem?.toString()?.substringAfter("•")?.trim()
            ?.takeIf { it in AndroidSystemTtsRegistry.LANGUAGES } ?: "hi"
    }

    private fun selectedSupertonicSpeed(): Float {
        if (!::supertonicSpeedSpinner.isInitialized) return studioPreferences.getFloat("supertonic_speed", 1.0f).coerceIn(0.5f, 2.0f)
        return supertonicSpeedSpinner.selectedItem?.toString()?.substringBefore('×')?.trim()
            ?.toFloatOrNull()?.coerceIn(0.5f, 2.0f) ?: 1.0f
    }

    private fun installSupertonicModelPack(status: TextView, button: TextView) {
        if (supertonicInstallInProgress) return
        val availableBytes = try { StatFs(modelFolder.absolutePath).availableBytes } catch (_: Exception) { 0L }
        val requiredBytes = 512L * 1024L * 1024L
        if (availableBytes < requiredBytes) {
            status.text = "Not enough free space. At least 512 MB is recommended before installing this model pack."
            Toast.makeText(this, status.text, Toast.LENGTH_LONG).show()
            return
        }
        supertonicInstallInProgress = true
        button.isEnabled = false
        button.text = "Downloading model pack…"
        status.text = "Preparing verified download (about 129 MB)…"
        Thread {
            try {
                val manager = ModelManager(modelFolder)
                val archive = manager.downloadAsset(SupertonicRegistry.archiveRequirement) { downloaded, total ->
                    val percent = if (total != null && total > 0L) (downloaded * 100L / total).toInt().coerceIn(0, 100) else 0
                    runOnUiThread {
                        status.text = "Downloading verified Supertonic pack… $percent% (${downloaded / (1024L * 1024L)} MB)"
                    }
                }
                runOnUiThread { status.text = "Checksum verified. Safely installing seven ONNX model assets…" }
                val installed = SupertonicModelInstaller.install(archive, modelFolder)
                archive.delete()
                runOnUiThread {
                    supertonicInstallInProgress = false
                    refreshModelStatus()
                    refreshLibraryFiles()
                    Toast.makeText(this, "Supertonic 3 installed: ${installed.size} verified model assets.", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread {
                    supertonicInstallInProgress = false
                    button.isEnabled = true
                    button.text = "Retry download & install"
                    status.text = "Install failed: ${e.message ?: "Unknown error"}. A verified partial download can resume."
                    Toast.makeText(this, status.text, Toast.LENGTH_LONG).show()
                    refreshModelStatus()
                }
            }
        }.start()
    }

    private fun selectedThreadCount(): Int {
        if (!::cpuThreadsSpinner.isInitialized) return studioPreferences.getInt("cpu_threads", 4).coerceIn(1, 8)
        return (cpuThreadsSpinner.selectedItem?.toString()?.substringBefore(' ')?.toIntOrNull() ?: 4).coerceIn(1, 8)
    }

    private fun selectedChunkSize(): Int {
        if (!::chunkSizeSpinner.isInitialized) return studioPreferences.getInt("chunk_size", 1000).coerceIn(500, 1500)
        return (chunkSizeSpinner.selectedItem?.toString()?.substringBefore(' ')?.toIntOrNull() ?: 1000).coerceIn(500, 1500)
    }

    private fun selectedMp3Bitrate(): Int {
        if (!::mp3BitrateSpinner.isInitialized) return studioPreferences.getInt("mp3_bitrate", 128).coerceIn(96, 256)
        return (mp3BitrateSpinner.selectedItem?.toString()?.substringBefore(' ')?.toIntOrNull() ?: 128).coerceIn(96, 256)
    }

    private fun validateModels(): String? {
        if (!File(modelFolder, "neutts-backbone-q8_0.gguf").isFile) {
            return "Backbone model is missing. Import it first."
        }

        if (!File(modelFolder, "neutts-decoder-q8_0.gguf").isFile) {
            return "Decoder model is missing. Import it first."
        }

        if (!File(modelFolder, "neutts-data").isDirectory) {
            return "NeuTTS engine data is missing. Restart the app."
        }

        return null
    }

    private fun validateVoiceEncoder(): String? {
        val modelError = validateModels()
        if (modelError != null) return modelError

        if (!File(
                modelFolder,
                "neutts-voice-encoder-q8_0.gguf"
            ).isFile
        ) {
            return "Voice encoder is missing. Import neutts-voice-encoder-q8_0.gguf first."
        }

        return null
    }

    private fun transcriptForVoice(voiceFile: String): String? {
        val known = voiceTranscripts[voiceFile.lowercase()]
        if (known != null) return known

        val metadataFile = File(
            modelFolder,
            "$voiceFile.transcript"
        )

        if (!metadataFile.isFile) return null

        return try {
            metadataFile.readText().trim().takeIf { it.isNotEmpty() }
        } catch (_: Exception) {
            null
        }
    }

    private fun createCustomVoice() {
        if (isCreatingVoice) return

        val modelError = validateVoiceEncoder()
        if (modelError != null) {
            Toast.makeText(this, modelError, Toast.LENGTH_LONG).show()
            return
        }

        val recordingUri = selectedRecordingUri

        if (recordingUri == null) {
            Toast.makeText(
                this,
                "Choose an audio recording first.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val voiceName = customVoiceNameInput.text.toString().trim()
        val transcript = customTranscriptInput.text.toString().trim()

        if (voiceName.isBlank()) {
            customVoiceNameInput.error = "Enter a voice name"
            return
        }

        if (transcript.isBlank()) {
            customTranscriptInput.error = "Enter the exact spoken words"
            return
        }

        val safeName = voiceName
            .lowercase()
            .replace(Regex("[^a-z0-9_-]+"), "_")
            .trim('_', '-')
            .take(40)

        if (safeName.isBlank()) {
            customVoiceNameInput.error = "Enter a valid voice name"
            return
        }

        val outputName = "$safeName.mtv"
        val outputFile = File(modelFolder, outputName)
        val transcriptFile = File(modelFolder, "$outputName.transcript")
        val temporaryVoiceFile = File(modelFolder, "$outputName.creating")

        if (outputFile.exists()) {
            Toast.makeText(
                this,
                "A voice with this name already exists. Choose another name.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val voiceCreationThreadCount = selectedThreadCount()
        isCreatingVoice = true
        createVoiceButton.text = "Creating custom voice…"
        createVoiceButton.isEnabled = false
        createVoiceButton.alpha = 0.6f
        recordingStatus.text = "Decoding your recording…"

        Thread {
            var voiceEngine: VoiceCreationCapableEngine? = null

            try {
                val samples = AudioFileDecoder.decode(
                    this,
                    recordingUri
                )

                if (samples.isEmpty()) {
                    throw IllegalStateException(
                        "The selected recording contains no audio."
                    )
                }

                runOnUiThread {
                    recordingStatus.text =
                        "Recording decoded. Creating voice on CPU…"
                }

                val capableEngine = EngineRegistry.create("neutts") as? VoiceCreationCapableEngine
                    ?: throw IllegalStateException("The selected engine does not support custom voice creation.")
                voiceEngine = capableEngine

                val created = capableEngine.createVoice(
                    VoiceCreationRequest(
                        modelDirectory = modelFolder,
                        samples = samples,
                        sampleRate = SAMPLE_RATE,
                        transcript = transcript,
                        outputFileName = outputName,
                        language = "en",
                        threadCount = voiceCreationThreadCount
                    )
                )

                if (!created) {
                    throw IllegalStateException(
                        capableEngine.lastError().ifBlank {
                            "NeuTTS could not create the custom voice."
                        }
                    )
                }

                if (!outputFile.isFile || outputFile.length() <= 0L) {
                    throw IllegalStateException(
                        "Voice creation returned success, but the voice file is missing or empty."
                    )
                }

                transcriptFile.writeText(transcript)
                try {
                    studioLibrary.saveVoice(outputFile)
                    studioLibrary.record("Voice", safeName, transcript, outputName)
                } catch (_: Exception) {
                    // Keep the private working voice even if shared storage is unavailable.
                }

                runOnUiThread {
                    refreshHistory()
                    refreshModelStatus()
                    recordingStatus.text =
                        "Custom voice created: $outputName"

                    Toast.makeText(
                        this,
                        "Your custom voice has been created!",
                        Toast.LENGTH_LONG
                    ).show()

                    customVoiceNameInput.text.clear()
                    customTranscriptInput.text.clear()
                    selectedRecordingUri = null
                }

            } catch (e: Exception) {
                outputFile.delete()
                transcriptFile.delete()
                temporaryVoiceFile.delete()
                val error = e.message ?: "Unknown custom voice error."

                runOnUiThread {
                    recordingStatus.text =
                        "Voice creation failed: $error"

                    Toast.makeText(
                        this,
                        "Custom voice error: $error",
                        Toast.LENGTH_LONG
                    ).show()
                }

            } finally {
                try {
                    voiceEngine?.close()
                } catch (_: Exception) {
                }

                runOnUiThread {
                    isCreatingVoice = false
                    createVoiceButton.text = "✦     Create custom voice"
                    createVoiceButton.isEnabled = true
                    createVoiceButton.alpha = 1f
                }
            }
        }.start()
    }


    private fun splitTextIntoChunks(text: String, maxChunkLength: Int = 1000): List<String> {
        val chunks = mutableListOf<String>()
        val paragraphs = text.replace("\\r", "").split(Regex("\\n+"))
        var current = StringBuilder()

        fun flush() {
            val value = current.toString().trim()
            if (value.isNotEmpty()) chunks.add(value)
            current = StringBuilder()
        }

        fun appendPiece(piece: String) {
            val clean = piece.trim()
            if (clean.isEmpty()) return
            if (clean.length <= maxChunkLength) {
                if (current.isNotEmpty() && current.length + clean.length + 1 > maxChunkLength) flush()
                if (current.isNotEmpty()) current.append(" ")
                current.append(clean)
            } else {
                val words = clean.split(Regex("\\s+"))
                for (word in words) {
                    if (word.length > maxChunkLength) {
                        flush()
                        var offset = 0
                        while (offset < word.length) {
                            val end = (offset + maxChunkLength).coerceAtMost(word.length)
                            chunks.add(word.substring(offset, end))
                            offset = end
                        }
                    } else {
                        if (current.isNotEmpty() && current.length + word.length + 1 > maxChunkLength) flush()
                        if (current.isNotEmpty()) current.append(" ")
                        current.append(word)
                    }
                }
            }
        }

        for (paragraph in paragraphs) {
            val sentences = paragraph.trim().split(Regex("(?<=[.!?])\\s+"))
            for (sentence in sentences) appendPiece(sentence)
            if (current.isNotEmpty()) flush()
        }
        flush()
        return chunks
    }

    private fun updateGenerationProgress(done: Int, total: Int, message: String) {
        runOnUiThread {
            val percent = if (total <= 0) 0 else (done * 100 / total).coerceIn(0, 100)
            generationProgress.progress = percent
            progressLabel.text = "$message  •  $percent%"
        }
    }

    private fun generateSpeech() {
        if (isGenerating) return

        val script = textInput.text.toString().trim()

        if (script.isEmpty()) {
            Toast.makeText(
                this,
                "Please enter some text first.",
                Toast.LENGTH_SHORT
            ).show()
            return
        }

        val engineId = selectedEngineId()
        if (engineId == "supertonic-3" && !studioPreferences.getBoolean("supertonic_openrail_accepted", false)) {
            AlertDialog.Builder(this)
                .setTitle("Supertonic 3 model license")
                .setMessage("Supertonic 3 is distributed under the OpenRAIL-M license, which includes use-based restrictions. Do not use it for unlawful activity, impersonation without consent, harmful misinformation, harassment or other prohibited uses. You must comply with the full license at huggingface.co/Supertone/supertonic-3/blob/main/LICENSE.\n\nDo you agree to follow these terms?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("I agree") { _, _ ->
                    studioPreferences.edit().putBoolean("supertonic_openrail_accepted", true).apply()
                    generateSpeech()
                }
                .show()
            return
        }
        val modelError = when (engineId) {
            "tiny-voca-hindi" -> validateTinyVocaHindiModel()
            "supertonic-3" -> validateSupertonicModel()
            AndroidSystemTtsRegistry.ENGINE_ID -> null
            else -> validateModels()
        }
        if (modelError != null) {
            Toast.makeText(this, modelError, Toast.LENGTH_LONG).show()
            return
        }

        val selectedVoice = when (engineId) {
            "tiny-voca-hindi" -> "female-hi"
            "supertonic-3" -> "speaker-" + (((audioVoiceSpinner.selectedItem?.toString()?.substringAfterLast(' ')?.toIntOrNull() ?: 1) - 1).coerceIn(0, 9))
            AndroidSystemTtsRegistry.ENGINE_ID -> "auto"
            else -> audioVoiceSpinner.selectedItem?.toString() ?: ""
        }
        val selectedStyle = if (engineId == "tiny-voca-hindi") speakingStyleSpinner.selectedItem?.toString() ?: "neutral" else null
        val language = when (engineId) {
            "tiny-voca-hindi" -> "hi"
            "supertonic-3" -> selectedSupertonicLanguage()
            AndroidSystemTtsRegistry.ENGINE_ID -> selectedAndroidTtsLanguage()
            else -> "en"
        }
        val selectedSpeed = if (engineId == "supertonic-3" || engineId == AndroidSystemTtsRegistry.ENGINE_ID) selectedSupertonicSpeed() else null
        val selectedOutputFormat = outputFormatSpinner.selectedItem?.toString() ?: "WAV"
        val transcript = if (engineId == "neutts") transcriptForVoice(selectedVoice) else null

        if (engineId == "neutts" && transcript == null) {
            Toast.makeText(
                this,
                "This voice has no transcript information. Create it again using the custom voice section.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        if (script.length > 30000) {
            Toast.makeText(
                this,
                "Please keep the script within 30,000 characters.",
                Toast.LENGTH_LONG
            ).show()
            return
        }

        val availableBytes = try { StatFs(modelFolder.absolutePath).availableBytes } catch (_: Exception) { Long.MAX_VALUE }
        val minimumFreeBytes = maxOf(64L * 1024L * 1024L, script.length.toLong() * 4096L)
        if (availableBytes < minimumFreeBytes) {
            val freeMb = availableBytes / (1024L * 1024L)
            val neededMb = minimumFreeBytes / (1024L * 1024L)
            Toast.makeText(this, "Not enough free storage for a safe generation. Available: ${freeMb} MB; recommended: ${neededMb} MB. Free some space and retry.", Toast.LENGTH_LONG).show()
            outputStatus.text = "Generation not started: low storage (${freeMb} MB available)."
            return
        }

        val chunks = splitTextIntoChunks(script, selectedChunkSize())
        if (chunks.isEmpty()) {
            Toast.makeText(this, "No readable text was found.", Toast.LENGTH_LONG).show()
            return
        }

        val generationThreadCount = selectedThreadCount()
        val generationMp3Bitrate = selectedMp3Bitrate()
        isGenerating = true
        cancelGenerationRequested = false
        cancelGenerationButton.isEnabled = true
        cancelGenerationButton.alpha = 1f
        cancelGenerationButton.text = "Cancel generation"
        generateButton.text = "Generating speech…"
        generateButton.alpha = 0.65f
        outputStatus.text = "Loading $engineId CPU engine…"
        progressLabel.text = "Preparing ${chunks.size} sections…"
        generationProgress.progress = 0
        generatedAudio = null
        generatedAudioFileName = null
        playButton.isEnabled = false
        exportButton.isEnabled = false
        if (::playbackSeekBar.isInitialized) playbackSeekBar.isEnabled = false
        pauseButton.isEnabled = false
        stopButton.isEnabled = false
        playButton.alpha = 0.5f
        exportButton.alpha = 0.5f
        pauseButton.alpha = 0.5f
        stopButton.alpha = 0.5f
        stopPlayback()

        Thread {
            var engine: TtsEngine? = null

            try {
                val openedEngine = EngineRegistry.create(engineId, applicationContext)
                engine = openedEngine

                val opened = openedEngine.open(
                    EngineSessionRequest(
                        modelDirectory = modelFolder,
                        voiceId = selectedVoice,
                        voiceReference = if (engineId == "neutts") EngineVoiceReference(
                            assetFileName = selectedVoice,
                            transcript = transcript,
                            language = "en"
                        ) else null,
                        language = language,
                        threadCount = generationThreadCount
                    )
                )

                if (!opened) {
                    throw IllegalStateException(openedEngine.lastError())
                }
                activeEngine = openedEngine
                if (cancelGenerationRequested) {
                    openedEngine.cancel()
                    throw java.util.concurrent.CancellationException("Generation cancelled by user.")
                }

                val audioParts = ArrayList<FloatArray>(chunks.size)
                var totalSamples = 0

                for ((index, chunk) in chunks.withIndex()) {
                    if (cancelGenerationRequested) throw java.util.concurrent.CancellationException("Generation cancelled by user.")
                    updateGenerationProgress(
                        index,
                        chunks.size,
                        "Generating section ${index + 1}/${chunks.size}"
                    )

                    val audio = openedEngine.synthesize(
                        SpeechRequest(
                            text = chunk,
                            language = language,
                            voiceId = selectedVoice,
                            speakingStyle = selectedStyle,
                            speed = selectedSpeed
                        )
                    )
                    if (cancelGenerationRequested) {
                        throw java.util.concurrent.CancellationException("Generation cancelled by user.")
                    }
                    if (audio == null || audio.samples.isEmpty()) {
                        throw IllegalStateException(
                            openedEngine.lastError().ifBlank {
                                "The selected engine returned no audio for section ${index + 1}."
                            }
                        )
                    }
                    if (audio.sampleRate != SAMPLE_RATE || audio.channels != 1) {
                        throw IllegalStateException(
                            "The selected engine returned an unsupported audio format: ${audio.sampleRate} Hz, ${audio.channels} channel(s)."
                        )
                    }
                    val part = audio.samples
                    if (part.size > Int.MAX_VALUE - totalSamples) {
                        throw IllegalStateException("Generated audio is too large to process safely. Try a shorter script or smaller chunks.")
                    }
                    audioParts.add(part)
                    totalSamples += part.size
                    if (cancelGenerationRequested) throw java.util.concurrent.CancellationException("Generation cancelled by user.")
                    updateGenerationProgress(
                        index + 1,
                        chunks.size,
                        "Completed section ${index + 1}/${chunks.size}"
                    )
                }

                val samples = FloatArray(totalSamples)
                var destinationOffset = 0
                for (part in audioParts) {
                    System.arraycopy(part, 0, samples, destinationOffset, part.size)
                    destinationOffset += part.size
                }

                if (cancelGenerationRequested) throw java.util.concurrent.CancellationException("Generation cancelled by user.")
                var autoSaveError: String? = null
                val savedAudioName = try {
                    if (selectedOutputFormat.equals("MP3", ignoreCase = true)) {
                        studioLibrary.saveMp3(samples, "$engineId-$selectedVoice", bitrate = generationMp3Bitrate)
                    } else {
                        studioLibrary.saveWav(samples, "$engineId-$selectedVoice")
                    }
                } catch (e: Exception) {
                    autoSaveError = e.message ?: "Unknown storage error"
                    null
                }
                generatedAudioFileName = savedAudioName
                if (savedAudioName != null) {
                    studioLibrary.record("Audio", selectedVoice, script, savedAudioName)
                }

                runOnUiThread {
                    generatedAudio = samples
                    pendingPlaybackStartSample = 0
                    playbackBaseSamples = 0
                    if (::playbackSeekBar.isInitialized) {
                        playbackSeekBar.progress = 0
                        playbackSeekBar.isEnabled = true
                    }
                    if (::playbackTimeLabel.isInitialized) {
                        playbackTimeLabel.text = "00:00 / " + formatPlaybackTime(samples.size)
                    }
                    refreshHistory()
                    outputStatus.text =
                        "Speech generated successfully. " +
                        "%.1f seconds of audio across ${chunks.size} section(s).".format(
                            samples.size.toFloat() / SAMPLE_RATE
                        ) + if (savedAudioName != null) " Saved: $savedAudioName" else " (Auto-save failed: ${autoSaveError ?: "unknown storage error"}. Use Save generated audio to retry.)"

                    generationProgress.progress = 100
                    progressLabel.text = "Generation complete  •  100%"
                    playButton.isEnabled = true
                    exportButton.isEnabled = true
                    playButton.alpha = 1f
                    exportButton.alpha = 1f

                    Toast.makeText(
                        this,
                        "Speech generation complete!",
                        Toast.LENGTH_LONG
                    ).show()
                }

            } catch (e: Exception) {
                val cancelled = e is java.util.concurrent.CancellationException
                val error = e.message ?: "Unknown generation error."

                runOnUiThread {
                    outputStatus.text = if (cancelled) "Generation cancelled. No partial audio was saved." else "Generation failed: $error"
                    progressLabel.text = if (cancelled) "Generation cancelled" else "Generation failed"

                    Toast.makeText(
                        this,
                        if (cancelled) "Generation cancelled." else "$engineId error: $error",
                        Toast.LENGTH_LONG
                    ).show()
                }

            } finally {
                if (activeEngine === engine) activeEngine = null
                try {
                    engine?.close()
                } catch (_: Exception) {
                }

                runOnUiThread {
                    isGenerating = false
                    cancelGenerationButton.isEnabled = false
                    cancelGenerationButton.alpha = 0.5f
                    cancelGenerationButton.text = "Cancel generation"
                    generateButton.text = "✦     Generate speech"
                    generateButton.alpha = 1f
                }
            }
        }.start()
    }

    private fun stopPlayback(resetPosition: Boolean = true) {
        playbackSession++
        playbackHandler.removeCallbacks(playbackUiUpdater)
        playbackStopRequested = true
        playbackPaused = false
        val track = audioTrack
        audioTrack = null
        try {
            track?.pause()
            track?.flush()
            track?.stop()
            track?.release()
        } catch (_: Exception) {
        }
        if (resetPosition) {
            pendingPlaybackStartSample = 0
            playbackBaseSamples = 0
        }
        runOnUiThread {
            if (resetPosition) {
                if (::playbackSeekBar.isInitialized) playbackSeekBar.progress = 0
                if (::playbackTimeLabel.isInitialized) {
                    val total = generatedAudio?.size ?: 0
                    playbackTimeLabel.text = "00:00 / " + formatPlaybackTime(total)
                }
            }
            if (::pauseButton.isInitialized) {
                pauseButton.text = "Ⅱ     Pause"
                pauseButton.isEnabled = false
                pauseButton.alpha = 0.5f
            }
            if (::stopButton.isInitialized) {
                stopButton.isEnabled = false
                stopButton.alpha = 0.5f
            }
        }
    }

    private fun pauseOrResumePlayback() {
        val track = audioTrack ?: return
        try {
            if (playbackPaused) {
                track.play()
                playbackPaused = false
                pauseButton.text = "Ⅱ     Pause"
                outputStatus.text = "Playback resumed…"
            } else {
                track.pause()
                playbackPaused = true
                pauseButton.text = "▶     Resume"
                outputStatus.text = "Playback paused."
            }
        } catch (e: Exception) {
            outputStatus.text = "Playback control error: ${e.message}"
        }
    }

    private fun playGeneratedAudio() {
        val samples = generatedAudio
        if (samples == null || samples.isEmpty()) {
            Toast.makeText(this, "Generate speech first.", Toast.LENGTH_SHORT).show()
            return
        }

        stopPlayback(resetPosition = false)
        playbackStopRequested = false
        playbackPaused = false
        val startOffset = pendingPlaybackStartSample.coerceIn(0, samples.size - 1)
        pendingPlaybackStartSample = startOffset
        playbackBaseSamples = startOffset
        val session = playbackSession

        try {
            val format = AudioFormat.Builder()
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                .build()

            val attributes = AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build()

            val minimumBuffer = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_FLOAT
            )
            if (minimumBuffer <= 0) {
                throw IllegalStateException("This device does not support float audio playback.")
            }

            val track = AudioTrack.Builder()
                .setAudioAttributes(attributes)
                .setAudioFormat(format)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .setBufferSizeInBytes(maxOf(minimumBuffer, 16384))
                .build()

            if (track.state != AudioTrack.STATE_INITIALIZED) {
                track.release()
                throw IllegalStateException("Could not initialize audio playback.")
            }

            track.setPlaybackRate((SAMPLE_RATE * playbackSpeed).toInt())
            audioTrack = track
            track.play()
            playButton.text = "▶     Playing audio…"
            pauseButton.text = "Ⅱ     Pause"
            pauseButton.isEnabled = true
            stopButton.isEnabled = true
            pauseButton.alpha = 1f
            stopButton.alpha = 1f
            outputStatus.text = "Playing generated audio…"
            playbackHandler.removeCallbacks(playbackUiUpdater)
            playbackHandler.post(playbackUiUpdater)

            playbackThread = Thread {
                try {
                    var offset = startOffset
                    val blockSize = 4096
                    while (offset < samples.size && !playbackStopRequested && session == playbackSession) {
                        val activeTrack = audioTrack ?: break
                        val count = minOf(blockSize, samples.size - offset)
                        val written = activeTrack.write(
                            samples,
                            offset,
                            count,
                            AudioTrack.WRITE_BLOCKING
                        )
                        if (written < 0) {
                            throw IllegalStateException("Audio output error: $written")
                        }
                        if (written == 0) {
                            Thread.sleep(10)
                        } else {
                            offset += written
                        }
                    }

                    if (!playbackStopRequested && session == playbackSession) {
                        val activeTrack = audioTrack
                        if (activeTrack != null) {
                            while (!playbackStopRequested && session == playbackSession &&
                                activeTrack.playbackHeadPosition.toLong() < (samples.size - startOffset).toLong()
                            ) {
                                Thread.sleep(40)
                            }
                        }
                    }

                    if (!playbackStopRequested && session == playbackSession) {
                        runOnUiThread {
                            outputStatus.text = "Playback finished."
                            playButton.text = "▶     Play generated audio"
                            pendingPlaybackStartSample = 0
                            playbackBaseSamples = samples.size
                            playbackSeekBar.progress = playbackSeekBar.max
                            playbackTimeLabel.text = formatPlaybackTime(samples.size) + " / " + formatPlaybackTime(samples.size)
                        }
                        stopPlayback(resetPosition = false)
                    }
                } catch (e: Exception) {
                    if (!playbackStopRequested && session == playbackSession) {
                        runOnUiThread {
                            outputStatus.text = "Playback error: " + e.message
                            Toast.makeText(
                                this,
                                "Playback error: ${e.message}",
                                Toast.LENGTH_LONG
                            ).show()
                        }
                        stopPlayback()
                    }
                }
            }.apply {
                name = "NeuTTS-Audio-Playback"
                start()
            }
        } catch (e: Exception) {
            stopPlayback()
            Toast.makeText(this, "Playback error: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun saveGeneratedAudio() {
        val samples = generatedAudio
        if (samples == null || samples.isEmpty()) { Toast.makeText(this, "Generate or load audio before saving.", Toast.LENGTH_SHORT).show(); return }
        val format = outputFormatSpinner.selectedItem?.toString() ?: "WAV"
        val extension = if (format.equals("MP3", ignoreCase = true)) ".mp3" else ".wav"
        val existing = generatedAudioFileName
        if (existing != null && existing.endsWith(extension, ignoreCase = true)) {
            outputStatus.text = "Already saved in NeuTTS Studio/Generated Audios/$existing"
            Toast.makeText(this, "This audio is already saved in the selected format.", Toast.LENGTH_LONG).show()
            return
        }
        if (isSavingAudio) return
        isSavingAudio = true
        exportButton.isEnabled = false
        exportButton.alpha = 0.5f
        val voice = audioVoiceSpinner.selectedItem?.toString() ?: "NeuTTS"
        val script = textInput.text.toString().trim()
        val bitrate = selectedMp3Bitrate()
        Thread {
            try {
                val name = if (extension == ".mp3") studioLibrary.saveMp3(samples, "NeuTTS-$voice", bitrate = bitrate) else studioLibrary.saveWav(samples, "NeuTTS-$voice")
                studioLibrary.record("Audio", voice, script, name)
                generatedAudioFileName = name
                runOnUiThread {
                    outputStatus.text = "Saved: NeuTTS Studio/Generated Audios/$name"
                    refreshHistory()
                    Toast.makeText(this, "$format saved to NeuTTS Studio/Generated Audios.", Toast.LENGTH_LONG).show()
                }
            } catch (e: Exception) {
                runOnUiThread { outputStatus.text = "Save failed: ${e.message}"; Toast.makeText(this, "Could not save $format: ${e.message}", Toast.LENGTH_LONG).show() }
            } finally {
                runOnUiThread {
                    isSavingAudio = false
                    exportButton.isEnabled = generatedAudio?.isNotEmpty() == true
                    exportButton.alpha = if (exportButton.isEnabled) 1f else 0.5f
                }
            }
        }.start()
    }

    private fun writeIntLE(
        output: DataOutputStream,
        value: Int
    ) {
        output.writeByte(value and 0xff)
        output.writeByte((value shr 8) and 0xff)
        output.writeByte((value shr 16) and 0xff)
        output.writeByte((value shr 24) and 0xff)
    }

    private fun writeShortLE(
        output: DataOutputStream,
        value: Int
    ) {
        output.writeByte(value and 0xff)
        output.writeByte((value shr 8) and 0xff)
    }

    private fun writeWav(uri: Uri, samples: FloatArray) {
        Thread {
            try {
                val outputStream = contentResolver.openOutputStream(uri)
                    ?: throw IOException("Could not open output file.")

                outputStream.use { stream ->
                    DataOutputStream(
                        BufferedOutputStream(stream)
                    ).use { output ->

                        val dataSize = samples.size * 2

                        output.writeBytes("RIFF")
                        writeIntLE(output, 36 + dataSize)
                        output.writeBytes("WAVE")
                        output.writeBytes("fmt ")
                        writeIntLE(output, 16)
                        writeShortLE(output, 1)
                        writeShortLE(output, 1)
                        writeIntLE(output, SAMPLE_RATE)
                        writeIntLE(output, SAMPLE_RATE * 2)
                        writeShortLE(output, 2)
                        writeShortLE(output, 16)
                        output.writeBytes("data")
                        writeIntLE(output, dataSize)

                        for (sample in samples) {
                            val clipped = sample.coerceIn(-1f, 1f)
                            val pcm = (clipped * 32767f).toInt()
                            writeShortLE(output, pcm)
                        }
                    }
                }

                runOnUiThread {
                    outputStatus.text = "WAV file exported successfully."

                    Toast.makeText(
                        this,
                        "WAV export complete.",
                        Toast.LENGTH_LONG
                    ).show()
                }

            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(
                        this,
                        "Export failed: ${e.message}",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (resultCode != RESULT_OK || data == null) return

        if (requestCode == REQUEST_IMPORT) {
            val selected = mutableListOf<Uri>()

            data.clipData?.let { clip ->
                for (i in 0 until clip.itemCount) {
                    selected.add(clip.getItemAt(i).uri)
                }
            } ?: data.data?.let {
                selected.add(it)
            }

            if (selected.isNotEmpty()) {
                importFiles(selected)
            }
        }

        if (requestCode == REQUEST_IMPORT_VOICE_BUNDLE) {
            val uri = data.data ?: return
            importFiles(listOf(uri))
        }

        if (requestCode == REQUEST_EXPORT_VOICE_BUNDLE) {
            val uri = data.data ?: return
            val voiceName = selectedVoiceFileName() ?: return
            writeVoiceBundle(uri, voiceName)
        }

        if (requestCode == REQUEST_IMPORT_AUDIO) {
            val uri = data.data ?: return
            selectedRecordingUri = uri

            val name = getDisplayName(uri)
            recordingStatus.text = "Selected recording: $name"
        }

        if (requestCode == REQUEST_EXPORT) {
            val uri = data.data ?: return
            val samples = generatedAudio ?: return
            writeWav(uri, samples)
        }
        if (requestCode == REQUEST_EXPORT_MODEL) {
            val destination = data.data ?: return
            val source = pendingModelExportFile
            pendingModelExportFile = null
            if (source != null) copyFileToUri(source, destination, "Model exported successfully.")
        }
        if (requestCode == REQUEST_EXPORT_HISTORY_AUDIO) {
            val destination = data.data ?: return
            val source = pendingHistoryExportUri
            pendingHistoryExportUri = null
            if (source != null) copyUriToUri(source, destination, "Audio exported successfully.")
        }
    }

    private fun copyFileToUri(source: File, destination: Uri, successMessage: String) {
        Thread { try {
            contentResolver.openOutputStream(destination).use { output ->
                if (output == null) throw IOException("Could not open destination file.")
                source.inputStream().buffered().use { input -> input.copyTo(output) }
            }
            runOnUiThread { Toast.makeText(this, successMessage, Toast.LENGTH_LONG).show() }
        } catch (e: Exception) { runOnUiThread { Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_LONG).show() } } }.start()
    }

    private fun copyUriToUri(source: Uri, destination: Uri, successMessage: String) {
        Thread { try {
            contentResolver.openInputStream(source).use { input ->
                if (input == null) throw IOException("Could not read the saved audio.")
                contentResolver.openOutputStream(destination).use { output ->
                    if (output == null) throw IOException("Could not open destination file.")
                    input.copyTo(output)
                }
            }
            runOnUiThread { Toast.makeText(this, successMessage, Toast.LENGTH_LONG).show() }
        } catch (e: Exception) { runOnUiThread { Toast.makeText(this, "Export failed: ${e.message}", Toast.LENGTH_LONG).show() } } }.start()
    }

    private fun exportPrivateFile(file: File) {
        if (!file.isFile) { Toast.makeText(this, "This file is no longer available.", Toast.LENGTH_SHORT).show(); return }
        pendingModelExportFile = file
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "*/*"; putExtra(Intent.EXTRA_TITLE, file.name) }
        try { startActivityForResult(intent, REQUEST_EXPORT_MODEL) } catch (e: Exception) { pendingModelExportFile = null; Toast.makeText(this, "Could not open export location: ${e.message}", Toast.LENGTH_LONG).show() }
    }

    private fun sharePrivateModel(file: File) {
        if (!file.isFile) { Toast.makeText(this, "This file is no longer available.", Toast.LENGTH_SHORT).show(); return }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) { exportPrivateFile(file); Toast.makeText(this, "Choose a destination; direct sharing is supported on Android 10 and newer.", Toast.LENGTH_LONG).show(); return }
        Thread {
            var sharedUri: Uri? = null
            try {
                val values = ContentValues().apply { put(MediaStore.MediaColumns.DISPLAY_NAME, file.name); put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream"); put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS + "/NeuTTS Studio") }
                sharedUri = contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values) ?: throw IOException("Could not prepare the model in Downloads.")
                contentResolver.openOutputStream(sharedUri).use { output -> if (output == null) throw IOException("Could not write the model copy."); file.inputStream().buffered().use { it.copyTo(output) } }
                val readyUri = sharedUri
                runOnUiThread { val send = Intent(Intent.ACTION_SEND).apply { type = "application/octet-stream"; putExtra(Intent.EXTRA_STREAM, readyUri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }; startActivity(Intent.createChooser(send, "Share ${file.name}")) }
            } catch (e: Exception) { sharedUri?.let { try { contentResolver.delete(it, null, null) } catch (_: Exception) {} }; runOnUiThread { Toast.makeText(this, "Share failed: ${e.message}", Toast.LENGTH_LONG).show() } }
        }.start()
    }

    private fun renamePrivateVoice(file: File) {
        val input = EditText(this).apply { setText(file.name); setTextColor(white); setPadding(dp(12), dp(10), dp(12), dp(10)) }
        AlertDialog.Builder(this).setTitle("Rename voice").setView(input).setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ -> try {
                var newName = input.text.toString().trim().replace(Regex("[^A-Za-z0-9._-]"), "_")
                if (!newName.endsWith(".mtv", ignoreCase = true)) newName += ".mtv"
                if (newName == ".mtv") throw IOException("Enter a valid voice name.")
                val target = File(modelFolder, newName)
                if (target.exists()) throw IOException("A voice with that name already exists.")
                val transcript = File(modelFolder, file.name + ".transcript")
                val transcriptTarget = File(modelFolder, newName + ".transcript")
                if (transcriptTarget.exists()) throw IOException("A transcript with that name already exists.")
                if (!file.renameTo(target)) throw IOException("Android could not rename this voice file.")
                if (transcript.isFile && !transcript.renameTo(transcriptTarget)) { target.renameTo(file); throw IOException("Could not rename the transcript; the original voice name was restored.") }
                studioLibrary.renameHistoryFile(file.name, newName)
                refreshModelStatus(); refreshLibraryFiles(); refreshHistory()
                Toast.makeText(this, "Voice renamed to $newName", Toast.LENGTH_LONG).show()
            } catch (e: Exception) { Toast.makeText(this, "Rename failed: ${e.message}", Toast.LENGTH_LONG).show() } }.show()
    }

    private fun confirmDeletePrivateResource(file: File, isVoice: Boolean) {
        if (isGenerating || isCreatingVoice) { Toast.makeText(this, "Wait until the current voice or audio task finishes.", Toast.LENGTH_LONG).show(); return }
        val message = if (isVoice) "Delete ${file.name} and its matching transcript? This removes it from the app voice library." else "Delete ${file.name}? The app will need this model again for offline generation."
        AlertDialog.Builder(this).setTitle("Delete resource?").setMessage(message).setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ -> try {
                if (!file.delete()) throw IOException("Android could not delete this file.")
                if (isVoice) File(modelFolder, file.name + ".transcript").delete()
                studioLibrary.removeHistoryForFile(file.name)
                selectedFileUris.clear(); refreshModelStatus(); refreshLibraryFiles(); refreshHistory()
                Toast.makeText(this, "${file.name} deleted.", Toast.LENGTH_LONG).show()
            } catch (e: Exception) { Toast.makeText(this, "Delete failed: ${e.message}", Toast.LENGTH_LONG).show() } }.show()
    }

    private fun selectVoiceForBundleAction(file: File) {
        val names = (0 until voiceSpinner.count).map { voiceSpinner.getItemAtPosition(it).toString() }
        val index = names.indexOf(file.name)
        if (index < 0) { Toast.makeText(this, "Voice is not currently loaded.", Toast.LENGTH_LONG).show(); return }
        voiceSpinner.setSelection(index)
    }

    private fun playHistoryEntry(entry: StudioHistoryEntry) {
        val uri = entry.fileUri
        if (entry.kind != "Audio" || uri == null) { Toast.makeText(this, "This history item has no playable audio file.", Toast.LENGTH_LONG).show(); return }
        outputStatus.text = "Loading saved audio…"
        Thread { try {
            val samples = AudioFileDecoder.decode(this, uri)
            if (samples.isEmpty()) throw IOException("The saved audio contains no samples.")
            runOnUiThread {
                stopPlayback(); generatedAudio = samples; generatedAudioFileName = entry.fileName
                pendingPlaybackStartSample = 0; playbackBaseSamples = 0
                playbackSeekBar.progress = 0; playbackSeekBar.isEnabled = true
                playbackTimeLabel.text = "00:00 / " + formatPlaybackTime(samples.size)
                playButton.isEnabled = true; playButton.alpha = 1f; exportButton.isEnabled = true; exportButton.alpha = 1f
                playButton.text = "▶     Play saved audio"; outputStatus.text = "Loaded from History: ${entry.fileName}"
                outputFormatSpinner.setSelection(if (entry.fileName.endsWith(".mp3", true)) 1 else 0)
                showPageAction?.invoke(1); playGeneratedAudio()
            }
        } catch (e: Exception) { runOnUiThread { outputStatus.text = "Could not play saved audio: ${e.message}"; Toast.makeText(this, "History playback failed: ${e.message}", Toast.LENGTH_LONG).show() } } }.start()
    }

    private fun shareHistoryEntry(entry: StudioHistoryEntry) {
        if (entry.kind == "Voice") { val voice = File(modelFolder, entry.fileName); if (voice.isFile) { selectVoiceForBundleAction(voice); shareSelectedVoiceBundle() } else Toast.makeText(this, "The voice is no longer loaded in the app.", Toast.LENGTH_LONG).show(); return }
        val uri = entry.fileUri ?: return
        try { val send = Intent(Intent.ACTION_SEND).apply { type = entry.mimeType ?: "audio/wav"; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION) }; startActivity(Intent.createChooser(send, "Share ${entry.fileName}")) }
        catch (e: Exception) { Toast.makeText(this, "Share failed: ${e.message}", Toast.LENGTH_LONG).show() }
    }

    private fun exportHistoryEntry(entry: StudioHistoryEntry) {
        if (entry.kind == "Voice") { val voice = File(modelFolder, entry.fileName); if (voice.isFile) { selectVoiceForBundleAction(voice); exportSelectedVoiceBundle() } else Toast.makeText(this, "The voice is no longer loaded in the app.", Toast.LENGTH_LONG).show(); return }
        val uri = entry.fileUri ?: return
        pendingHistoryExportUri = uri
        val intent = Intent(Intent.ACTION_CREATE_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = entry.mimeType ?: "audio/wav"; putExtra(Intent.EXTRA_TITLE, entry.fileName) }
        try { startActivityForResult(intent, REQUEST_EXPORT_HISTORY_AUDIO) } catch (e: Exception) { pendingHistoryExportUri = null; Toast.makeText(this, "Could not open export location: ${e.message}", Toast.LENGTH_LONG).show() }
    }

    private fun renameHistoryEntry(entry: StudioHistoryEntry) {
        val uri = entry.fileUri ?: return
        val input = EditText(this).apply { setText(entry.fileName); setTextColor(white); setPadding(dp(12), dp(10), dp(12), dp(10)) }
        AlertDialog.Builder(this).setTitle("Rename generated audio").setView(input).setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ -> try {
                val item = StudioLibraryFile(entry.fileName, "Generated Audios", entry.mimeType ?: "audio/wav", "", uri)
                val newName = studioLibrary.renameFile(item, input.text.toString())
                if (generatedAudioFileName == entry.fileName) generatedAudioFileName = newName
                refreshHistory(); Toast.makeText(this, "Audio renamed to $newName", Toast.LENGTH_LONG).show()
            } catch (e: Exception) { Toast.makeText(this, "Rename failed: ${e.message}", Toast.LENGTH_LONG).show() } }.show()
    }
    private fun openLibraryFile(uri: Uri, mimeType: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mimeType)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            })
        } catch (_: Exception) {
            Toast.makeText(this, "No compatible app can open this file.", Toast.LENGTH_SHORT).show()
        }
    }

    private fun refreshHistory() {
        if (!::historyListContainer.isInitialized) return
        historyListContainer.removeAllViews()
        try {
            val entries = studioLibrary.historyEntries()
            historyCountLabel.text = "${entries.size} history item(s) • ${selectedHistoryIds.size} selected"
            if (entries.isEmpty()) { historyListContainer.addView(label("No activity yet. Generated audio and created voices will appear here.", 12f, muted)); return }
            entries.forEach { entry ->
                val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(9), dp(9), dp(9), dp(9)); background = rounded(card, 12) }
                val top = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                val check = CheckBox(this).apply {
                    isChecked = selectedHistoryIds.contains(entry.id); buttonTintList = android.content.res.ColorStateList.valueOf(accent)
                    setOnCheckedChangeListener { _, checked -> if (checked) selectedHistoryIds.add(entry.id) else selectedHistoryIds.remove(entry.id); historyCountLabel.text = "${entries.size} history item(s) • ${selectedHistoryIds.size} selected" }
                }
                top.addView(check)
                val info = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(5), 0, 0, 0); setOnClickListener {
                    val file = entry.fileUri
                    if (file != null) openLibraryFile(file, entry.mimeType ?: "application/octet-stream") else Toast.makeText(this@MainActivity, "The original file is no longer in the NeuTTS Studio folder.", Toast.LENGTH_LONG).show()
                } }
                info.addView(label("${entry.kind} • ${entry.title}", 13f, white, true))
                info.addView(label(if (entry.fileUri != null) entry.fileName else "${entry.fileName} • file missing", 11f, if (entry.fileUri != null) muted else Color.rgb(255, 170, 120)))
                info.addView(label(entry.dateLabel, 10f, muted))
                if (entry.details.isNotBlank()) info.addView(label(entry.details.take(180), 10f, muted))
                top.addView(info, LinearLayout.LayoutParams(0, -2, 1f)); row.addView(top)
                if (entry.fileUri != null) {
                    val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                    fun actionButton(text: String, action: () -> Unit) = TextView(this).apply { this.text = text; textSize = 10f; gravity = Gravity.CENTER; setTextColor(white); setPadding(dp(7), dp(8), dp(7), dp(8)); background = rounded(Color.rgb(45, 54, 75), 8); setOnClickListener { action() } }
                    if (entry.kind == "Audio") {
                        actions.addView(actionButton("▶ Play") { playHistoryEntry(entry) }, LinearLayout.LayoutParams(0, dp(36), 1f))
                        actions.addView(actionButton("Rename") { renameHistoryEntry(entry) }, LinearLayout.LayoutParams(0, dp(36), 1f).apply { leftMargin = dp(4) })
                    }
                    actions.addView(actionButton("Export") { exportHistoryEntry(entry) }, LinearLayout.LayoutParams(0, dp(36), 1f).apply { leftMargin = dp(4) })
                    actions.addView(actionButton("Share") { shareHistoryEntry(entry) }, LinearLayout.LayoutParams(0, dp(36), 1f).apply { leftMargin = dp(4) })
                    row.addView(actions)
                }
                historyListContainer.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(7) })
            }
        } catch (e: Exception) { historyCountLabel.text = "History error: ${e.message}" }
    }

    private fun selectAllHistory() {
        selectedHistoryIds.clear()
        selectedHistoryIds.addAll(studioLibrary.historyEntries().map { it.id })
        refreshHistory()
    }

    private fun deleteSelectedHistory() {
        if (selectedHistoryIds.isEmpty()) {
            Toast.makeText(this, "Select at least one history item.", Toast.LENGTH_SHORT).show()
            return
        }
        val ids = selectedHistoryIds.toSet()
        AlertDialog.Builder(this)
            .setTitle("Delete selected history?")
            .setMessage("This deletes the selected history entries and their matching files from NeuTTS Studio storage.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                try {
                    studioLibrary.deleteHistoryEntries(ids, deleteFiles = true)
                    selectedHistoryIds.clear()
                    refreshHistory()
                    refreshLibraryFiles()
                    Toast.makeText(this, "Selected history and files deleted.", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "Delete failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }.show()
    }

    private fun confirmClearHistory() {
        AlertDialog.Builder(this)
            .setTitle("Clear history records?")
            .setMessage("This clears the History list only. Your audio and voice files in Internal Storage/NeuTTS Studio will remain untouched.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Clear history") { _, _ ->
                studioLibrary.clearHistory()
                selectedHistoryIds.clear()
                refreshHistory()
                Toast.makeText(this, "History records cleared. Files were kept.", Toast.LENGTH_LONG).show()
            }.show()
    }

    private fun selectAllFiles() {
        selectedFileUris.clear()
        selectedFileUris.addAll(studioLibrary.listFiles().map { it.uri.toString() })
        refreshLibraryFiles()
    }

    private fun renameSelectedFile() {
        if (selectedFileUris.size != 1) {
            Toast.makeText(this, "Select exactly one file to rename.", Toast.LENGTH_SHORT).show()
            return
        }
        val item = studioLibrary.listFiles().firstOrNull { selectedFileUris.contains(it.uri.toString()) }
        if (item == null) {
            Toast.makeText(this, "Selected file is no longer available.", Toast.LENGTH_SHORT).show()
            refreshLibraryFiles()
            return
        }
        val input = EditText(this).apply {
            setText(item.name)
            setTextColor(white)
            setPadding(dp(12), dp(10), dp(12), dp(10))
        }
        AlertDialog.Builder(this)
            .setTitle("Rename file")
            .setView(input)
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Save") { _, _ ->
                try {
                    val newName = studioLibrary.renameFile(item, input.text.toString())
                    selectedFileUris.clear()
                    refreshLibraryFiles()
                    refreshHistory()
                    Toast.makeText(this, "Renamed to $newName", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "Rename failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }.show()
    }

    private fun confirmDeleteSelectedFiles() {
        if (selectedFileUris.isEmpty()) {
            Toast.makeText(this, "Select one or more files first.", Toast.LENGTH_SHORT).show()
            return
        }
        val selected = selectedFileUris.toSet()
        AlertDialog.Builder(this)
            .setTitle("Delete selected files?")
            .setMessage("The selected files will be permanently deleted. Matching history entries will also be removed.")
            .setNegativeButton("Cancel", null)
            .setPositiveButton("Delete") { _, _ ->
                try {
                    val files = studioLibrary.listFiles().filter { selected.contains(it.uri.toString()) }
                    files.forEach { studioLibrary.deleteFile(it) }
                    selectedFileUris.clear()
                    selectedHistoryIds.clear()
                    refreshLibraryFiles()
                    refreshHistory()
                    Toast.makeText(this, "${files.size} file(s) deleted.", Toast.LENGTH_SHORT).show()
                } catch (e: Exception) {
                    Toast.makeText(this, "Delete failed: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }.show()
    }

    private fun refreshLibraryFiles() {
        if (!::fileListContainer.isInitialized) return
        fileListContainer.removeAllViews()
        try {
            val voices = modelFolder.listFiles()?.filter { it.isFile && it.name.lowercase().endsWith(".mtv") }?.sortedBy { it.name.lowercase() } ?: emptyList()
            val modelFiles = modelFolder.listFiles()?.filter {
                it.isFile && (it.name.lowercase().endsWith(".gguf") || it.name.startsWith("sherpa-supertonic3-"))
            }?.sortedBy { it.name.lowercase() } ?: emptyList()
            val engineDataFolder = File(modelFolder, "neutts-data")
            val engineDataFiles = if (engineDataFolder.isDirectory) engineDataFolder.walkTopDown().filter { it.isFile }.toList() else emptyList()
            fileCountLabel.text = "${voices.size + modelFiles.size + engineDataFiles.size} resource file(s) • ${voices.size} voice(s) • ${modelFiles.size} model(s)"
            val resourceBytes = voices.sumOf { it.length() } + modelFiles.sumOf { it.length() } + engineDataFiles.sumOf { it.length() }
            val freeBytes = try { StatFs(modelFolder.absolutePath).availableBytes } catch (_: Exception) { 0L }
            val appVersion = try { packageManager.getPackageInfo(packageName, 0).versionName ?: "unknown" } catch (_: Exception) { "unknown" }
            fun sizeLabel(bytes: Long): String = if (bytes >= 1024L * 1024L * 1024L) "%.2f GB".format(bytes / (1024f * 1024f * 1024f)) else "%.0f MB".format(bytes / (1024f * 1024f))
            if (::libraryInfoLabel.isInitialized) libraryInfoLabel.text = "App v$appVersion • Models, voices & engine data: ${sizeLabel(resourceBytes)} • Free internal storage: ${sizeLabel(freeBytes)}"
            fun addHeading(title: String, subtitle: String) { val h = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(2), dp(13), dp(2), dp(7)) }; h.addView(label(title, 15f, white, true)); h.addView(label(subtitle, 10f, muted)); fileListContainer.addView(h) }
            fun addResource(name: String, detail: String) { val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(11), dp(11), dp(11), dp(11)); background = rounded(card, 12) }; row.addView(label(name, 12f, white, true)); row.addView(label(detail, 10f, muted)); fileListContainer.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) }) }
            fun addManagedResource(file: File, detail: String, isVoice: Boolean) {
                val row = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(11), dp(11), dp(11), dp(11)); background = rounded(card, 12) }
                row.addView(label(file.name, 12f, white, true)); row.addView(label(detail, 10f, muted))
                val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
                fun action(text: String, callback: () -> Unit) = TextView(this).apply { this.text = text; textSize = 10f; gravity = Gravity.CENTER; setTextColor(white); setPadding(dp(6), dp(8), dp(6), dp(8)); background = rounded(Color.rgb(45, 54, 75), 8); setOnClickListener { callback() } }
                if (isVoice) actions.addView(action("Rename") { renamePrivateVoice(file) }, LinearLayout.LayoutParams(0, dp(36), 1f))
                actions.addView(action("Export") { if (isVoice) { selectVoiceForBundleAction(file); exportSelectedVoiceBundle() } else exportPrivateFile(file) }, LinearLayout.LayoutParams(0, dp(36), 1f).apply { leftMargin = dp(4) })
                actions.addView(action("Share") { if (isVoice) { selectVoiceForBundleAction(file); shareSelectedVoiceBundle() } else sharePrivateModel(file) }, LinearLayout.LayoutParams(0, dp(36), 1f).apply { leftMargin = dp(4) })
                actions.addView(action("Delete") { confirmDeletePrivateResource(file, isVoice) }, LinearLayout.LayoutParams(0, dp(36), 1f).apply { leftMargin = dp(4) })
                addSpace(row, 8); row.addView(actions); fileListContainer.addView(row, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(6) })
            }
            addHeading("Model catalogue & requirements", "Installed profiles, compatibility and required assets")
            val supertonicProfile = ModelManager(modelFolder).inspect(SupertonicRegistry.manifest)
            val supertonicCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(12), dp(12), dp(12))
                background = rounded(card, 12)
            }
            supertonicCard.addView(label("Supertonic 3 multilingual model pack", 13f, white, true))
            val supertonicStatus = label(
                if (supertonicProfile.readyForSynthesis) "Installed • 31 languages • 10 speakers"
                else "Not installed • approximately 129 MB download • SHA-256 verified",
                10f,
                muted
            )
            supertonicCard.addView(supertonicStatus)
            addSpace(supertonicCard, 8)
            val supertonicButton = TextView(this).apply {
                text = if (supertonicProfile.readyForSynthesis) "Reinstall / repair model pack" else "Download & install verified model pack"
                buttonStyle(this)
                textSize = 12f
                setOnClickListener { installSupertonicModelPack(supertonicStatus, this) }
            }
            supertonicCard.addView(supertonicButton, LinearLayout.LayoutParams(-1, dp(44)))
            fileListContainer.addView(supertonicCard, LinearLayout.LayoutParams(-1, -2).apply { bottomMargin = dp(8) })
            EngineRegistry.availableManifests().forEach { manifest ->
                val profile = ModelManager(modelFolder).inspect(manifest)
                val missing = profile.assets.filter { it.requirement.requiredForSynthesis && !it.installed }
                val state = when {
                    manifest.id == AndroidSystemTtsRegistry.ENGINE_ID -> "Device runtime • offline voice availability checked at generation time"
                    !profile.compatible -> "Not compatible with this device"
                    profile.readyForSynthesis -> "Ready for synthesis"
                    else -> "Needs ${missing.size} required asset(s)"
                }
                val requirementText = profile.assets.joinToString("\n") { asset ->
                    val label = when {
                        asset.problem != null -> "invalid: ${asset.problem}"
                        asset.installed -> "installed • ${asset.actualSizeBytes} bytes"
                        else -> "missing"
                    }
                    "• ${asset.requirement.fileName} — ${asset.requirement.role} — $label"
                }
                val capabilityText = "Languages: ${manifest.languages.joinToString()} • Runtime: ${manifest.runtimeId}\nABI: ${manifest.supportedAbis.joinToString()} • Android API ${manifest.minimumAndroidApi}+ • CPU: ${if (manifest.supportsCpu) "supported" else "not declared"}\nVoice cloning: ${if (manifest.supportsVoiceCloning) "yes" else "no"} • Streaming: ${if (manifest.supportsStreaming) "yes" else "no"} • Cancellation: ${if (manifest.supportsCancellation) "yes" else "no"}\nLicense: ${manifest.licenseId}\n${manifest.notes}\n\nAssets:\n${requirementText}"
                addResource(manifest.displayName, "${state}\n$capabilityText")
            }
            addResource("Download verification", "The manager supports resumable HTTPS downloads, atomic installation and SHA-256 verification. A download is enabled only when the catalogue contains a verified HTTPS URL and pinned SHA-256. NeuTTS currently has no audited download URL/hash in its manifest; import its assets from a trusted source.")
            addHeading("Created & loaded voices", "Rename, export, share or delete voice bundles")
            if (voices.isEmpty()) addResource("No voices loaded", "Import a voice bundle or create a custom voice.") else voices.forEach { voice ->
                val transcript = File(modelFolder, voice.name + ".transcript")
                val size = if (voice.length() >= 1048576L) "%.1f MB".format(voice.length() / 1048576f) else "${(voice.length() / 1024L).coerceAtLeast(1L)} KB"
                addManagedResource(voice, "${if (transcript.isFile) "Transcript available" else "Transcript missing"} • $size • App voice library", true)
            }
            addHeading("AI models", "Export, share or delete model files; keep their original filenames")
            if (modelFiles.isEmpty()) addResource("No GGUF model files found", "Import the backbone, decoder, and voice encoder models.") else modelFiles.forEach { model ->
                val size = if (model.length() >= 1048576L) "%.1f MB".format(model.length() / 1048576f) else "${(model.length() / 1024L).coerceAtLeast(1L)} KB"
                addManagedResource(model, "Available • $size • Required filename protected", false)
            }
            addHeading("NeuTTS engine data", "Runtime assets required by the offline engine")
            if (!engineDataFolder.isDirectory || engineDataFiles.isEmpty()) addResource("Engine data not found", "Restart the app to prepare bundled engine data.") else {
                val engineSize = "%.1f".format(engineDataFiles.sumOf { it.length() } / 1048576f)
                addResource("neutts-data/", "${engineDataFiles.size} supporting file(s) • $engineSize MB • Available")
                engineDataFiles.forEach { dataFile ->
                    val relative = dataFile.relativeTo(engineDataFolder).invariantSeparatorsPath
                    val size = if (dataFile.length() >= 1048576L) "%.1f MB".format(dataFile.length() / 1048576f) else "${(dataFile.length() / 1024L).coerceAtLeast(1L)} KB"
                    addResource(relative, size)
                }
            }
        } catch (e: Exception) { fileCountLabel.text = "Library error: ${e.message}" }
    }

    override fun onDestroy() {
        cancelGenerationRequested = true
        activeEngine?.cancel()
        stopPlayback()
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        studioLibrary = StudioLibrary(this)
        studioLibrary.ensureFolders()

        window.statusBarColor = bg
        window.navigationBarColor = bg

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(bg)
        }

        val scroll = ScrollView(this).apply {
            isFillViewport = true
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(22), dp(20), dp(30))
        }

        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, -2, 1f)
        }

        brand.addView(label("NeuTTS Studio", 25f, white, true))
        addSpace(brand, 4)
        brand.addView(label("OFFLINE AI VOICE STUDIO", 10f, muted))
        header.addView(brand)

        val status = TextView(this).apply {
            text = "●  CPU MODE"
            textSize = 10f
            setTextColor(Color.rgb(115, 225, 165))
            setPadding(dp(11), dp(8), dp(11), dp(8))
            background = rounded(Color.rgb(27, 61, 52), 20)
        }

        header.addView(status)
        content.addView(header)
        addSpace(content, 16)
        val navRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER }
        val voicePage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val audioPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val filesPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val historyPage = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val pages = listOf(voicePage, audioPage, filesPage, historyPage)
        fun showPage(selected: Int) {
            pages.forEachIndexed { index, page -> page.visibility = if (index == selected) View.VISIBLE else View.GONE }
            for (index in 0 until navRow.childCount) (navRow.getChildAt(index) as TextView).background = rounded(if (index == selected) accent else card, 10)
        }
        listOf("Voices", "Audio", "Files", "History").forEachIndexed { index, name ->
            val tab = TextView(this).apply {
                text = name; textSize = 12f; gravity = Gravity.CENTER; setTextColor(white)
                setPadding(dp(4), dp(13), dp(4), dp(13)); background = rounded(if (index == 1) accent else card, 10)
                setOnClickListener { showPage(index) }
            }
            navRow.addView(tab, LinearLayout.LayoutParams(0, dp(44), 1f).apply { if (index > 0) leftMargin = dp(5) })
        }
        content.addView(navRow)
        addSpace(content, 16)
        pages.forEach { content.addView(it) }
        showPage(1)
        showPageAction = { index -> showPage(index) }
        addSpace(audioPage, 12)

        content.addView(
            label("Create your voice", 23f, white, true)
        )

        addSpace(content, 6)

        content.addView(
            label(
                "Turn your text into natural-sounding speech.",
                13f,
                muted
            )
        )

        addSpace(content, 24)

        val textCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(14))
            background = rounded(card, 18)
        }

        section(
            textCard,
            "Your script",
            "Enter the text you want to convert into speech"
        )

        textInput = EditText(this).apply {
            hint = "Type or paste your text here..."
            setHintTextColor(Color.rgb(105, 115, 137))
            setTextColor(white)
            textSize = 15f
            gravity = Gravity.TOP
            minLines = 6
            maxLines = 12
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = rounded(Color.rgb(17, 23, 36), 12)
            setSingleLine(false)
        }

        section(audioPage, "TTS engine", "Select the model family for this generation")
        engineSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("NeuTTS • English / voice cloning", "Tiny Voca Hindi 5M • Hindi", "Supertonic 3 • 31 languages / 10 speakers", "Android System TTS • installed offline voices")
            )
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = rounded(card, 12)
            setSelection(when (studioPreferences.getString("selected_engine", "neutts")) {
                "tiny-voca-hindi" -> 1
                "supertonic-3" -> 2
                AndroidSystemTtsRegistry.ENGINE_ID -> 3
                else -> 0
            })
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    val engineId = when (position) {
                        1 -> "tiny-voca-hindi"
                        2 -> "supertonic-3"
                        3 -> AndroidSystemTtsRegistry.ENGINE_ID
                        else -> "neutts"
                    }
                    studioPreferences.edit().putString("selected_engine", engineId).apply()
                    if (::audioVoiceSpinner.isInitialized) refreshModelStatus()
                    if (::speakingStyleSpinner.isInitialized) speakingStyleSpinner.isEnabled = engineId == "tiny-voca-hindi"
                    if (::supertonicLanguageSpinner.isInitialized) supertonicLanguageSpinner.isEnabled = engineId == "supertonic-3"
                    if (::supertonicSpeedSpinner.isInitialized) supertonicSpeedSpinner.isEnabled = engineId == "supertonic-3" || engineId == AndroidSystemTtsRegistry.ENGINE_ID
                    if (::androidTtsLanguageSpinner.isInitialized) androidTtsLanguageSpinner.isEnabled = engineId == AndroidSystemTtsRegistry.ENGINE_ID
                }
            }
        }
        audioPage.addView(engineSpinner, LinearLayout.LayoutParams(-1, dp(50)))
        addSpace(audioPage, 12)
        audioPage.addView(label("Hindi speaking style (Tiny Voca only)", 13f, white, true))
        addSpace(audioPage, 5)
        speakingStyleSpinner = Spinner(this).apply {
            val styles = TinyVocaHindiRegistry.STYLES
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, styles)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = rounded(card, 12)
            setSelection(styles.indexOf(studioPreferences.getString("tiny_voca_style", "neutral")).takeIf { it >= 0 } ?: 0)
            isEnabled = selectedEngineId() == "tiny-voca-hindi"
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    studioPreferences.edit().putString("tiny_voca_style", styles[position]).apply()
                }
            }
        }
        audioPage.addView(speakingStyleSpinner, LinearLayout.LayoutParams(-1, dp(48)))
        addSpace(audioPage, 12)
        audioPage.addView(label("Supertonic 3 language (31 languages)", 13f, white, true))
        addSpace(audioPage, 5)
        supertonicLanguageSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, SupertonicRegistry.LANGUAGE_OPTIONS)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = rounded(card, 12)
            val saved = studioPreferences.getString("supertonic_language", "hi") ?: "hi"
            setSelection(SupertonicRegistry.LANGUAGE_OPTIONS.indexOfFirst { it.endsWith("• $saved") }.coerceAtLeast(0))
            isEnabled = selectedEngineId() == "supertonic-3"
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    val code = SupertonicRegistry.LANGUAGE_OPTIONS[position].substringAfter("•").trim()
                    studioPreferences.edit().putString("supertonic_language", code).apply()
                }
            }
        }
        audioPage.addView(supertonicLanguageSpinner, LinearLayout.LayoutParams(-1, dp(48)))
        addSpace(audioPage, 10)
        audioPage.addView(label("Generation speed (Supertonic 3 / Android TTS)", 13f, white, true))
        addSpace(audioPage, 5)
        supertonicSpeedSpinner = Spinner(this).apply {
            val speeds = listOf("0.75×", "1.0×", "1.25×", "1.5×", "1.75×")
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, speeds)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = rounded(card, 12)
            val saved = studioPreferences.getFloat("supertonic_speed", 1.0f)
            setSelection(speeds.indexOfFirst { it.substringBefore('×').toFloatOrNull() == saved }.let { if (it >= 0) it else 1 })
            isEnabled = selectedEngineId() == "supertonic-3" || selectedEngineId() == AndroidSystemTtsRegistry.ENGINE_ID
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    studioPreferences.edit().putFloat("supertonic_speed", speeds[position].substringBefore('×').toFloat()).apply()
                }
            }
        }
        audioPage.addView(supertonicSpeedSpinner, LinearLayout.LayoutParams(-1, dp(48)))
        addSpace(audioPage, 12)
        audioPage.addView(label("Android System TTS language (installed offline voices only)", 13f, white, true))
        addSpace(audioPage, 5)
        androidTtsLanguageSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, AndroidSystemTtsRegistry.LANGUAGE_OPTIONS)
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = rounded(card, 12)
            val saved = studioPreferences.getString("android_tts_language", "hi") ?: "hi"
            setSelection(AndroidSystemTtsRegistry.LANGUAGE_OPTIONS.indexOfFirst { it.endsWith("• $saved") }.coerceAtLeast(0))
            isEnabled = selectedEngineId() == AndroidSystemTtsRegistry.ENGINE_ID
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    val code = AndroidSystemTtsRegistry.LANGUAGE_OPTIONS[position].substringAfter("•").trim()
                    studioPreferences.edit().putString("android_tts_language", code).apply()
                }
            }
        }
        audioPage.addView(androidTtsLanguageSpinner, LinearLayout.LayoutParams(-1, dp(48)))
        addSpace(audioPage, 7)
        val installSystemVoiceData = TextView(this).apply {
            text = "Manage / install Android offline voice data"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(white)
            setPadding(dp(10), dp(11), dp(10), dp(11))
            background = rounded(Color.rgb(45, 54, 75), 10)
            setOnClickListener {
                try {
                    startActivity(Intent(android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA))
                } catch (_: Exception) {
                    try { startActivity(Intent("com.android.settings.TTS_SETTINGS")) } catch (_: Exception) {
                        Toast.makeText(this@MainActivity, "Open Android Settings → Text-to-speech output to install offline voices.", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        audioPage.addView(installSystemVoiceData, LinearLayout.LayoutParams(-1, dp(42)))
        addSpace(audioPage, 18)

        section(
            audioPage,
            "Voice for speech generation",
            "NeuTTS uses imported voices; Tiny Voca has one female voice; Supertonic has ten preset speakers; Android TTS auto-selects an installed offline voice"
        )
        audioVoiceSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("No voice imported")
            )
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = rounded(card, 12)
        }
        audioPage.addView(audioVoiceSpinner, LinearLayout.LayoutParams(-1, dp(52)))
        addSpace(audioPage, 18)

        textCard.addView(textInput)
        addSpace(textCard, 10)

        charCount = label("0 characters", 11f, muted).apply {
            gravity = Gravity.END
        }

        textCard.addView(charCount)

        textInput.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(
                s: CharSequence?,
                start: Int,
                count: Int,
                after: Int
            ) {}

            override fun onTextChanged(
                s: CharSequence?,
                start: Int,
                before: Int,
                count: Int
            ) {
                charCount.text = "${s?.length ?: 0} characters"
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        audioPage.addView(textCard)

        addSpace(content, 24)

        section(
            voicePage,
            "Model installation",
            "Import your downloaded NeuTTS model and voice files"
        )

        val importButton = TextView(this).apply {
            text = "＋     Import model files"
            buttonStyle(this)
            setOnClickListener {
                chooseModelFiles()
            }
        }

        voicePage.addView(
            importButton,
            LinearLayout.LayoutParams(-1, dp(52))
        )

        addSpace(content, 10)

        modelStatus = label(
            "No model files imported yet.",
            12f,
            muted
        )

        voicePage.addView(modelStatus)

        addSpace(content, 24)

        section(
            voicePage,
            "Voice file selection",
            "Choose which voice bundle to export or share"
        )

        voiceSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf("No voice imported")
            )

            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = rounded(card, 12)
        }

        voicePage.addView(
            voiceSpinner,
            LinearLayout.LayoutParams(-1, dp(52))
        )

        addSpace(content, 10)

        val voiceBundleImportButton = TextView(this).apply {
            text = "＋     Import voice bundle (.zip)"
            buttonStyle(this)
            setOnClickListener { chooseVoiceBundleImport() }
        }
        voicePage.addView(voiceBundleImportButton, LinearLayout.LayoutParams(-1, dp(48)))

        addSpace(content, 8)

        val voiceBundleExportButton = TextView(this).apply {
            text = "↓     Export selected voice bundle"
            buttonStyle(this)
            setOnClickListener { exportSelectedVoiceBundle() }
        }
        voicePage.addView(voiceBundleExportButton, LinearLayout.LayoutParams(-1, dp(48)))

        addSpace(content, 8)

        val voiceBundleShareButton = TextView(this).apply {
            text = "↗     Share selected voice bundle"
            buttonStyle(this)
            setOnClickListener { shareSelectedVoiceBundle() }
        }
        voicePage.addView(voiceBundleShareButton, LinearLayout.LayoutParams(-1, dp(48)))

        addSpace(content, 24)

        val customVoiceCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(card, 18)
        }

        customVoiceCard.addView(
            label("Create a custom voice", 18f, white, true)
        )

        addSpace(customVoiceCard, 6)

        customVoiceCard.addView(
            label(
                "Use a recording of the voice you want to clone. Enter exactly what is spoken in that recording.",
                12f,
                muted
            )
        )

        addSpace(customVoiceCard, 16)

        customVoiceCard.addView(
            label("Voice name", 13f, white, true)
        )

        addSpace(customVoiceCard, 7)

        customVoiceNameInput = createInput("Example: MyVoice")
        customVoiceCard.addView(customVoiceNameInput)

        addSpace(customVoiceCard, 14)

        customVoiceCard.addView(
            label("Voice recording", 13f, white, true)
        )

        addSpace(customVoiceCard, 7)

        val recordingButton = TextView(this).apply {
            text = "＋     Choose audio recording"
            buttonStyle(this)
            setOnClickListener {
                chooseRecording()
            }
        }

        customVoiceCard.addView(
            recordingButton,
            LinearLayout.LayoutParams(-1, dp(48))
        )

        addSpace(customVoiceCard, 8)

        recordingStatus = label(
            "No recording selected.",
            12f,
            muted
        )

        customVoiceCard.addView(recordingStatus)

        addSpace(customVoiceCard, 14)

        customVoiceCard.addView(
            label("Exact recording transcript", 13f, white, true)
        )

        addSpace(customVoiceCard, 7)

        customTranscriptInput = createInput(
            "Type every word spoken in the recording...",
            true
        )

        customVoiceCard.addView(customTranscriptInput)

        addSpace(customVoiceCard, 8)

        customVoiceCard.addView(
            label(
                "Use clear speech with minimal background noise. The transcript should match the recording accurately.",
                11f,
                muted
            )
        )

        addSpace(customVoiceCard, 16)

        createVoiceButton = TextView(this).apply {
            text = "✦     Create custom voice"
            buttonStyle(this)
            setOnClickListener {
                createCustomVoice()
            }
        }

        customVoiceCard.addView(
            createVoiceButton,
            LinearLayout.LayoutParams(-1, dp(52))
        )

        voicePage.addView(customVoiceCard)

        addSpace(content, 24)

        section(
            audioPage,
            "Speech settings",
            "Customize your output"
        )

        audioPage.addView(label("Output format", 13f, white, true))
        addSpace(audioPage, 6)
        outputFormatSpinner = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("WAV", "MP3"))
            setPadding(dp(10), dp(5), dp(10), dp(5)); background = rounded(card, 12)
            setSelection(if (studioPreferences.getString("output_format", "WAV") == "MP3") 1 else 0)
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) {
                    studioPreferences.edit().putString("output_format", if (position == 1) "MP3" else "WAV").apply()
                }
            }
        }
        audioPage.addView(outputFormatSpinner, LinearLayout.LayoutParams(-1, dp(48)))
        addSpace(audioPage, 12)
        audioPage.addView(label("MP3 quality (bitrate)", 13f, white, true))
        addSpace(audioPage, 5)
        mp3BitrateSpinner = Spinner(this).apply {
            val options = listOf(96, 128, 192, 256)
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, options.map { "$it kbps" })
            setSelection(options.indexOf(studioPreferences.getInt("mp3_bitrate", 128)).takeIf { it >= 0 } ?: 1)
            setPadding(dp(10), dp(5), dp(10), dp(5)); background = rounded(card, 12)
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) { studioPreferences.edit().putInt("mp3_bitrate", options[position]).apply() }
            }
        }
        audioPage.addView(mp3BitrateSpinner, LinearLayout.LayoutParams(-1, dp(46)))
        addSpace(audioPage, 12)
        audioPage.addView(label("CPU threads (more may be faster, but uses more memory)", 13f, white, true))
        addSpace(audioPage, 5)
        cpuThreadsSpinner = Spinner(this).apply {
            val options = listOf(1, 2, 4, 6, 8)
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, options.map { "$it threads" })
            setSelection(options.indexOf(studioPreferences.getInt("cpu_threads", 4)).takeIf { it >= 0 } ?: 2)
            setPadding(dp(10), dp(5), dp(10), dp(5)); background = rounded(card, 12)
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) { studioPreferences.edit().putInt("cpu_threads", options[position]).apply() }
            }
        }
        audioPage.addView(cpuThreadsSpinner, LinearLayout.LayoutParams(-1, dp(46)))
        addSpace(audioPage, 12)
        audioPage.addView(label("Text chunk size (smaller chunks reduce per-section memory use)", 13f, white, true))
        addSpace(audioPage, 5)
        chunkSizeSpinner = Spinner(this).apply {
            val options = listOf(500, 750, 1000, 1250, 1500)
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, options.map { "$it characters" })
            setSelection(options.indexOf(studioPreferences.getInt("chunk_size", 1000)).takeIf { it >= 0 } ?: 2)
            setPadding(dp(10), dp(5), dp(10), dp(5)); background = rounded(card, 12)
            onItemSelectedListener = object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: View?, position: Int, id: Long) { studioPreferences.edit().putInt("chunk_size", options[position]).apply() }
            }
        }
        audioPage.addView(chunkSizeSpinner, LinearLayout.LayoutParams(-1, dp(46)))
        addSpace(audioPage, 16)
        val speedRow = LinearLayout(this).apply {            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        speedRow.addView(
            label("Speech speed", 14f, white, true),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        speedLabel = label("1.0x", 13f, accent, true)
        speedRow.addView(speedLabel)
        audioPage.addView(speedRow)

        val speed = SeekBar(this).apply {
            max = 20
            progress = studioPreferences.getInt("playback_speed_progress", 10).coerceIn(0, 20)

            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(
                        seekBar: SeekBar?,
                        progress: Int,
                        fromUser: Boolean
                    ) {
                        playbackSpeed = 0.5f + progress * 0.05f
                        speedLabel.text = "%.2fx".format(playbackSpeed)
                        if (fromUser) studioPreferences.edit().putInt("playback_speed_progress", progress).apply()

                        audioTrack?.let {
                            try {
                                it.setPlaybackRate(
                                    (SAMPLE_RATE * playbackSpeed).toInt()
                                )
                            } catch (_: Exception) {
                            }
                        }
                    }

                    override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                    override fun onStopTrackingTouch(seekBar: SeekBar?) {}
                }
            )
        }

        audioPage.addView(speed)
        addSpace(content, 20)

        generateButton = TextView(this).apply {
            text = "✦     Generate speech"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(accent, 14)

            setOnClickListener {
                generateSpeech()
            }
        }

        audioPage.addView(
            generateButton,
            LinearLayout.LayoutParams(-1, dp(56))
        )
        addSpace(audioPage, 8)
        cancelGenerationButton = TextView(this).apply {
            text = "Cancel generation"
            textSize = 13f
            gravity = Gravity.CENTER
            setTextColor(white)
            setPadding(dp(12), dp(11), dp(12), dp(11))
            background = rounded(Color.rgb(75, 48, 57), 12)
            isEnabled = false
            alpha = 0.5f
            setOnClickListener {
                if (isGenerating) {
                    cancelGenerationRequested = true
                    activeEngine?.cancel()
                    text = "Cancelling current section…"
                    isEnabled = false
                    outputStatus.text = "Cancellation requested. Stopping native synthesis…"
                }
            }
        }
        audioPage.addView(cancelGenerationButton, LinearLayout.LayoutParams(-1, dp(44)))

        addSpace(content, 28)

        val outputCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(card, 18)
        }

        outputCard.addView(
            label("Audio output", 17f, white, true)
        )

        addSpace(outputCard, 6)

        outputStatus = label(
            "Your generated audio will appear here.",
            12f,
            muted
        )

        outputCard.addView(outputStatus)
        addSpace(outputCard, 12)

        progressLabel = label("Waiting for generation…", 11f, muted)
        outputCard.addView(progressLabel)
        addSpace(outputCard, 6)

        generationProgress = ProgressBar(
            this,
            null,
            android.R.attr.progressBarStyleHorizontal
        ).apply {
            max = 100
            progress = 0
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
        }
        outputCard.addView(
            generationProgress,
            LinearLayout.LayoutParams(-1, dp(7))
        )
        addSpace(outputCard, 18)

        playButton = TextView(this).apply {
            text = "▶     Play generated audio"
            textSize = 14f
            setTextColor(muted)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(16), dp(12), dp(16))
            background = rounded(Color.rgb(17, 23, 36), 12)
            isEnabled = false
            alpha = 0.5f

            setOnClickListener {
                playGeneratedAudio()
            }
        }

        outputCard.addView(playButton)
        addSpace(outputCard, 6)

        playbackTimeLabel = label("00:00 / 00:00", 11f, muted).apply {
            gravity = Gravity.CENTER
        }
        outputCard.addView(playbackTimeLabel)
        addSpace(outputCard, 2)

        playbackSeekBar = SeekBar(this).apply {
            max = 1000
            progress = 0
            isEnabled = false
            progressTintList = android.content.res.ColorStateList.valueOf(accent)
            thumbTintList = android.content.res.ColorStateList.valueOf(white)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (!fromUser) return
                    val total = generatedAudio?.size ?: 0
                    if (total > 0) {
                        val target = (total.toLong() * progress / maxOf(1, max)).toInt()
                        playbackTimeLabel.text = formatPlaybackTime(target) + " / " + formatPlaybackTime(total)
                    }
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) {
                    userSeekingPlayback = true
                }

                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    userSeekingPlayback = false
                    val samples = generatedAudio ?: return
                    if (samples.isEmpty()) return
                    val finalProgress = seekBar?.progress ?: return
                    val maxProgress = seekBar.max
                    val target = (samples.size.toLong() * finalProgress / maxOf(1, maxProgress)).toInt()
                        .coerceIn(0, samples.size - 1)
                    pendingPlaybackStartSample = target
                    if (audioTrack != null) {
                        playGeneratedAudio()
                    } else {
                        playbackBaseSamples = target
                        playbackSeekBar.progress = finalProgress
                        playbackTimeLabel.text = formatPlaybackTime(target) + " / " + formatPlaybackTime(samples.size)
                        outputStatus.text = "Ready to play from " + formatPlaybackTime(target) + "."
                    }
                }
            })
        }
        outputCard.addView(playbackSeekBar)
        addSpace(outputCard, 8)

        val playbackControls = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        pauseButton = TextView(this).apply {
            text = "Ⅱ     Pause"
            textSize = 13f
            setTextColor(white)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(14), dp(10), dp(14))
            background = rounded(Color.rgb(35, 42, 59), 12)
            isEnabled = false
            alpha = 0.5f
            setOnClickListener { pauseOrResumePlayback() }
        }
        playbackControls.addView(
            pauseButton,
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )

        val controlGap = View(this)
        playbackControls.addView(
            controlGap,
            LinearLayout.LayoutParams(dp(10), 1)
        )

        stopButton = TextView(this).apply {
            text = "■     Stop"
            textSize = 13f
            setTextColor(white)
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(14), dp(10), dp(14))
            background = rounded(Color.rgb(75, 42, 52), 12)
            isEnabled = false
            alpha = 0.5f
            setOnClickListener {
                stopPlayback()
                playButton.text = "▶     Play generated audio"
                outputStatus.text = "Playback stopped."
            }
        }
        playbackControls.addView(
            stopButton,
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )

        outputCard.addView(playbackControls)
        addSpace(outputCard, 12)

        exportButton = TextView(this).apply {
            text = "↓     Save generated audio (WAV / MP3)"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(muted)
            setPadding(dp(12), dp(13), dp(12), dp(13))
            background = rounded(Color.rgb(35, 42, 59), 12)
            isEnabled = false
            alpha = 0.5f

            setOnClickListener {
                saveGeneratedAudio()
            }
        }

        outputCard.addView(exportButton)
        audioPage.addView(outputCard)

        addSpace(content, 22)
        val historyCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(card, 18)
        }
        historyCard.addView(label("Creation and generation history", 17f, white, true))
        addSpace(historyCard, 5)
        historyCountLabel = label("Loading history…", 11f, muted)
        historyCard.addView(historyCountLabel)
        addSpace(historyCard, 10)
        val historyActions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun historyAction(text: String, action: () -> Unit) = TextView(this).apply {
            this.text = text
            textSize = 11f
            gravity = Gravity.CENTER
            setTextColor(white)
            setPadding(dp(7), dp(11), dp(7), dp(11))
            background = rounded(Color.rgb(45, 54, 75), 10)
            setOnClickListener { action() }
        }
        historyActions.addView(historyAction("Select all") { selectAllHistory() }, LinearLayout.LayoutParams(0, dp(42), 1f))
        historyActions.addView(historyAction("Delete selected") { deleteSelectedHistory() }, LinearLayout.LayoutParams(0, dp(42), 1f).apply { leftMargin = dp(5) })
        historyActions.addView(historyAction("Clear records") { confirmClearHistory() }, LinearLayout.LayoutParams(0, dp(42), 1f).apply { leftMargin = dp(5) })
        historyCard.addView(historyActions)
        addSpace(historyCard, 10)
        historyListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        historyCard.addView(historyListContainer)
        historyPage.addView(historyCard)
        refreshHistory()

        addSpace(content, 25)

        val footer = label(
            "NeuTTS Studio  •  Powered by NeuTTS",
            11f,
            muted
        )

        footer.gravity = Gravity.CENTER
        historyPage.addView(footer)

        section(filesPage, "Voice & model library", "Created voices, loaded voices, and offline model files")
        libraryInfoLabel = label("Checking app version and storage…", 11f, muted)
        filesPage.addView(libraryInfoLabel)
        addSpace(filesPage, 7)
        fileCountLabel = label("Loading files…", 12f, muted)
        filesPage.addView(fileCountLabel)
        addSpace(filesPage, 10)
        val fileRefresh = TextView(this).apply {
            text = "↻     Refresh library"
            textSize = 12f
            gravity = Gravity.CENTER
            setTextColor(white)
            setPadding(dp(10), dp(11), dp(10), dp(11))
            background = rounded(Color.rgb(45, 54, 75), 10)
            setOnClickListener { refreshModelStatus(); refreshLibraryFiles() }
        }
        filesPage.addView(fileRefresh)
        addSpace(filesPage, 12)
        fileListContainer = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        filesPage.addView(fileListContainer)
        refreshLibraryFiles()
        scroll.addView(content)

        root.addView(
            scroll,
            LinearLayout.LayoutParams(-1, 0, 1f)
        )

        setContentView(root)

        refreshModelStatus()
        prepareEngineData()
    }
}
