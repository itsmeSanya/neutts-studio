package com.neutts.studio

import android.app.Activity
import android.os.Bundle
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.widget.*
import android.text.Editable
import android.text.TextWatcher
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import java.io.File
import java.io.FileOutputStream

class MainActivity : Activity() {

    private val bg = Color.rgb(13, 17, 27)
    private val card = Color.rgb(25, 31, 45)
    private val accent = Color.rgb(111, 126, 255)
    private val white = Color.WHITE
    private val muted = Color.rgb(155, 165, 185)

    private lateinit var textInput: EditText
    private lateinit var charCount: TextView
    private lateinit var modelStatus: TextView
    private lateinit var voiceSpinner: Spinner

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
        startActivityForResult(intent, 1001)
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
        modelStatus.text = "Importing files…"

        Thread {
            try {
                if (!modelFolder.exists()) modelFolder.mkdirs()

                var imported = 0
                val errors = mutableListOf<String>()

                for (uri in uris) {
                    val name = getDisplayName(uri)
                    val lower = name.lowercase()

                    val allowed =
                        lower == "neutts-backbone-q8_0.gguf" ||
                        lower == "neutts-decoder-q8_0.gguf" ||
                        lower.endsWith(".mtv")

                    if (!allowed) continue

                    val destination = File(modelFolder, name)

                    contentResolver.openInputStream(uri).use { input ->
                        if (input == null) {
                            errors.add(name)
                        } else {
                            FileOutputStream(destination).use { output ->
                                input.copyTo(output)
                            }
                            imported++
                        }
                    }
                }

                runOnUiThread {
                    refreshModelStatus()

                    val message = if (errors.isEmpty()) {
                        "$imported file(s) imported."
                    } else {
                        "$imported imported. Could not read: ${errors.joinToString()}"
                    }

                    Toast.makeText(
                        this,
                        message,
                        Toast.LENGTH_LONG
                    ).show()
                }

            } catch (e: Exception) {
                runOnUiThread {
                    modelStatus.text =
                        "Import failed: ${e.message ?: "Unknown error"}"

                    Toast.makeText(
                        this,
                        "Could not import the selected files.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }

    private fun refreshModelStatus() {
        val backbone = File(
            modelFolder,
            "neutts-backbone-q8_0.gguf"
        ).exists()

        val decoder = File(
            modelFolder,
            "neutts-decoder-q8_0.gguf"
        ).exists()

        val voices = modelFolder.listFiles()
            ?.filter {
                it.isFile && it.name.lowercase().endsWith(".mtv")
            }
            ?.map { it.name }
            ?: emptyList()

        val status = when {
            backbone && decoder && voices.isNotEmpty() ->
                "Model files and ${voices.size} voice(s) imported."

            backbone && decoder ->
                "Model files imported. Import an .mtv voice file."

            backbone || decoder ->
                "One model file found. Import both GGUF files."

            else ->
                "No model files imported yet."
        }

        modelStatus.text = status

        val voiceNames = if (voices.isEmpty()) {
            listOf("No voice imported")
        } else {
            voices
        }

        voiceSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            voiceNames
        )
    }

    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == 1001 &&
            resultCode == RESULT_OK &&
            data != null
        ) {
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
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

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

        addSpace(content, 28)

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

        content.addView(textCard)

        addSpace(content, 24)

        section(
            content,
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

        content.addView(
            importButton,
            LinearLayout.LayoutParams(-1, dp(52))
        )

        addSpace(content, 10)

        modelStatus = label(
            "No model files imported yet.",
            12f,
            muted
        )

        content.addView(modelStatus)

        addSpace(content, 24)

        section(
            content,
            "Voice selection",
            "Choose an imported voice for your speech"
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

        content.addView(
            voiceSpinner,
            LinearLayout.LayoutParams(-1, dp(52))
        )

        addSpace(content, 24)

        section(
            content,
            "Speech settings",
            "Customize your output"
        )

        val speedRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        speedRow.addView(
            label("Speech speed", 14f, white, true),
            LinearLayout.LayoutParams(0, -2, 1f)
        )

        speedRow.addView(
            label("1.0x", 13f, accent, true)
        )

        content.addView(speedRow)

        val speed = SeekBar(this).apply {
            max = 20
            progress = 10
        }

        content.addView(speed)
        addSpace(content, 20)

        val generateButton = TextView(this).apply {
            text = "✦     Generate speech"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(accent, 14)

            setOnClickListener {
                Toast.makeText(
                    this@MainActivity,
                    "Speech generation will be connected next.",
                    Toast.LENGTH_LONG
                ).show()
            }
        }

        content.addView(
            generateButton,
            LinearLayout.LayoutParams(-1, dp(56))
        )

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

        outputCard.addView(
            label(
                "Your generated audio will appear here.",
                12f,
                muted
            )
        )

        addSpace(outputCard, 18)

        val player = TextView(this).apply {
            text = "▶     00:00                         00:00"
            textSize = 14f
            setTextColor(muted)
            gravity = Gravity.CENTER
            setPadding(dp(12), dp(16), dp(12), dp(16))
            background = rounded(Color.rgb(17, 23, 36), 12)
        }

        outputCard.addView(player)
        addSpace(outputCard, 12)

        val export = TextView(this).apply {
            text = "↓     Export WAV"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(muted)
            setPadding(dp(12), dp(13), dp(12), dp(13))
            background = rounded(Color.rgb(35, 42, 59), 12)
            alpha = 0.65f
        }

        outputCard.addView(export)
        content.addView(outputCard)

        addSpace(content, 25)

        val footer = label(
            "NeuTTS Studio  •  Powered by NeuTTS",
            11f,
            muted
        )

        footer.gravity = Gravity.CENTER
        content.addView(footer)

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
