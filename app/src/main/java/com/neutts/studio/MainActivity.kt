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

class MainActivity : Activity() {

    private val bg = Color.rgb(13, 17, 27)
    private val card = Color.rgb(25, 31, 45)
    private val accent = Color.rgb(111, 126, 255)
    private val white = Color.WHITE
    private val muted = Color.rgb(155, 165, 185)

    private lateinit var textInput: EditText
    private lateinit var charCount: TextView
    private lateinit var generateButton: TextView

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
        parent.addView(View(this), LinearLayout.LayoutParams(
            1, dp(height)
        ))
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

        // Header
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val brand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                0, -2, 1f
            )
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

        // Welcome
        content.addView(label("Create your voice", 23f, white, true))
        addSpace(content, 6)
        content.addView(label(
            "Turn your text into natural-sounding speech.",
            13f, muted
        ))

        addSpace(content, 24)

        // Text input card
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
                s: CharSequence?, start: Int, count: Int, after: Int
            ) {}

            override fun onTextChanged(
                s: CharSequence?, start: Int, before: Int, count: Int
            ) {
                charCount.text = "${s?.length ?: 0} characters"
            }

            override fun afterTextChanged(s: Editable?) {}
        })

        content.addView(textCard)

        addSpace(content, 24)

        // Voice selection
        section(
            content,
            "Voice selection",
            "Choose a voice for your speech"
        )

        val voices = Spinner(this).apply {
            adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_spinner_dropdown_item,
                listOf(
                    "Default NeuTTS Voice",
                    "Voice cloning (coming soon)"
                )
            )
            setPadding(dp(10), dp(5), dp(10), dp(5))
            background = rounded(card, 12)
        }

        content.addView(voices, LinearLayout.LayoutParams(
            -1, dp(52)
        ))

        addSpace(content, 24)

        // Speech settings
        section(content, "Speech settings", "Customize your output")

        val speedRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        speedRow.addView(label("Speech speed", 14f, white, true),
            LinearLayout.LayoutParams(0, -2, 1f))

        speedRow.addView(label("1.0x", 13f, accent, true))

        content.addView(speedRow)

        val speed = SeekBar(this).apply {
            max = 20
            progress = 10
        }

        content.addView(speed)

        addSpace(content, 20)

        // Generate button
        generateButton = TextView(this).apply {
            text = "✦     Generate speech"
            textSize = 16f
            gravity = Gravity.CENTER
            setTextColor(white)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(accent, 14)
            setOnClickListener {
                if (textInput.text.isNullOrBlank()) {
                    Toast.makeText(
                        this@MainActivity,
                        "Please enter some text first.",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    Toast.makeText(
                        this@MainActivity,
                        "The AI engine will be connected in the next step.",
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }

        content.addView(generateButton, LinearLayout.LayoutParams(
            -1, dp(56)
        ))

        addSpace(content, 28)

        // Audio output card
        val outputCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(16), dp(16), dp(16))
            background = rounded(card, 18)
        }

        outputCard.addView(label("Audio output", 17f, white, true))
        addSpace(outputCard, 6)

        outputCard.addView(label(
            "Your generated audio will appear here.",
            12f, muted
        ))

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
            11f, muted
        )
        footer.gravity = Gravity.CENTER
        content.addView(footer)

        scroll.addView(content)

        root.addView(scroll, LinearLayout.LayoutParams(
            -1, 0, 1f
        ))

        setContentView(root)
    }
}
