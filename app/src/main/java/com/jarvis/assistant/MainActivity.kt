package com.jarvis.assistant

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.util.Base64
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

class MainActivity : Activity() {
    private val bg = Color.rgb(5, 12, 27)
    private val panel = Color.rgb(12, 25, 47)
    private val cyan = Color.rgb(45, 220, 255)
    private val muted = Color.rgb(139, 164, 190)
    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private lateinit var micButton: TextView
    private lateinit var apiButton: TextView
    private var socket: WebSocket? = null
    private var recorder: AudioRecord? = null
    private var player: AudioTrack? = null
    @Volatile private var recording = false
    @Volatile private var ready = false
    private val client = OkHttpClient.Builder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .pingInterval(20, TimeUnit.SECONDS)
        .build()
    private val prefs by lazy { getSharedPreferences("jarvis_settings", MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = bg
        window.navigationBarColor = bg
        window.decorView.systemUiVisibility = 0
        buildScreen()
        updateStatus("READY • Gemini Live")
    }

    private fun buildScreen() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(18), dp(22), dp(18))
            setBackgroundColor(bg)
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = TextView(this).apply {
            text = "J A R V I S"
            textSize = 21f
            letterSpacing = 0.16f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        top.addView(brand, LinearLayout.LayoutParams(0, dp(48), 1f))
        apiButton = TextView(this).apply {
            text = "⚙  SETTINGS"
            textSize = 11f
            letterSpacing = 0.08f
            setTextColor(cyan)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = rounded(panel, 18)
            setOnClickListener { showApiDialog() }
        }
        top.addView(apiButton)
        root.addView(top)

        val scroll = ScrollView(this)
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val eyebrow = TextView(this).apply {
            text = "PERSONAL AI • GEMINI LIVE"
            textSize = 10f
            letterSpacing = 0.22f
            setTextColor(cyan)
            gravity = Gravity.CENTER
        }
        content.addView(eyebrow, marginParams(-1, dp(30), top = 30))

        val title = TextView(this).apply {
            text = "Hello, I'm JARVIS"
            textSize = 28f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        content.addView(title)
        val subtitle = TextView(this).apply {
            text = "Your intelligent voice companion"
            textSize = 14f
            setTextColor(muted)
            gravity = Gravity.CENTER
        }
        content.addView(subtitle, marginParams(-1, dp(32), top = 8))

        val orb = TextView(this).apply {
            text = "J"
            textSize = 62f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(8, 83, 130), Color.rgb(13, 35, 83), Color.rgb(95, 42, 130))).apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(2), cyan)
            }
            elevation = dp(12).toFloat()
        }
        content.addView(orb, LinearLayout.LayoutParams(dp(204), dp(204)).apply {
            topMargin = dp(18); bottomMargin = dp(20)
        })

        status = TextView(this).apply {
            text = "READY • Gemini Live"
            textSize = 12f
            letterSpacing = 0.12f
            setTextColor(cyan)
            gravity = Gravity.CENTER
        }
        content.addView(status, marginParams(-1, dp(34)))

        micButton = TextView(this).apply {
            text = "🎙"
            textSize = 34f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(0, 160, 210), Color.rgb(25, 75, 180))).apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(2), Color.rgb(120, 235, 255))
            }
            elevation = dp(8).toFloat()
            setOnClickListener { toggleLive() }
        }
        content.addView(micButton, LinearLayout.LayoutParams(dp(82), dp(82)).apply {
            topMargin = dp(4); bottomMargin = dp(8)
        })
        val hint = TextView(this).apply {
            text = "TAP TO START TALKING"
            textSize = 10f
            letterSpacing = 0.16f
            setTextColor(muted)
            gravity = Gravity.CENTER
        }
        content.addView(hint, marginParams(-1, dp(32)))

        val conversationCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = rounded(panel, 20)
        }
        val cardLabel = TextView(this).apply {
            text = "LIVE CONVERSATION"
            textSize = 10f
            letterSpacing = 0.14f
            setTextColor(cyan)
        }
        conversationCard.addView(cardLabel)
        transcript = TextView(this).apply {
            text = "Your conversation will appear here.\n\nAdd your Gemini API key in Settings to begin."
            textSize = 14f
            setTextColor(Color.rgb(220, 232, 245))
            setLineSpacing(dp(4).toFloat(), 1f)
        }
        conversationCard.addView(transcript, marginParams(-1, -2, top = 10))
        content.addView(conversationCard, marginParams(-1, -2, top = 12, bottom = 18))
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val footer = TextView(this).apply {
            text = "POWERED BY GEMINI LIVE"
            textSize = 9f
            letterSpacing = 0.18f
            setTextColor(Color.rgb(78, 111, 145))
            gravity = Gravity.CENTER
            setPadding(0, dp(12), 0, dp(4))
        }
        root.addView(footer)
        setContentView(root)
    }

    private fun toggleLive() {
        if (recording || socket != null) {
            stopLive("Session stopped")
            return
        }
        if (prefs.getString("api_key", "").isNullOrBlank()) {
            showApiDialog()
            return
        }
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            ActivityCompat.requestPermissions(this, arrayOf(Manifest.permission.RECORD_AUDIO), 41)
            return
        }
        connectGemini()
    }

    private fun connectGemini() {
        val key = prefs.getString("api_key", "") ?: return
        updateStatus("CONNECTING TO GEMINI…")
        transcript.text = "Connecting securely to Gemini Live…"
        val url = okhttp3.HttpUrl.Builder()
            .scheme("wss")
            .host("generativelanguage.googleapis.com")
            .addPathSegments("ws/google.ai.generativelanguage.v1beta.GenerativeService.BidiGenerateContent")
            .addQueryParameter("key", key)
            .addQueryParameter("alt", "ws")
            .build()
        val request = Request.Builder().url(url).build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                val setup = JSONObject().put("setup", JSONObject()
                    .put("model", "models/gemini-live-2.5-flash-native-audio")
                    .put("generationConfig", JSONObject()
                        .put("responseModalities", org.json.JSONArray().put("AUDIO"))
                        .put("speechConfig", JSONObject()
                            .put("languageCode", "hi-IN")
                            .put("voiceConfig", JSONObject().put("prebuiltVoiceConfig",
                                JSONObject().put("voiceName", "Aoede")))))
                    .put("systemInstruction", JSONObject().put("parts",
                        org.json.JSONArray().put(JSONObject().put("text",
                            "You are JARVIS, a friendly, intelligent personal AI assistant. Speak naturally in Hindi or Hinglish, matching the user's language. Keep answers clear, warm and concise. You are speaking aloud.")))))
                webSocket.send(setup.toString())
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                try {
                    val data = JSONObject(text)
                    if (data.has("setupComplete")) {
                        ready = true
                        runOnUiThread {
                            updateStatus("LIVE • LISTENING")
                            micButton.text = "■"
                            transcript.text = "JARVIS is listening. बोलिए, मैं सुन रहा हूँ…"
                        }
                        startAudioCapture(webSocket)
                    }
                    val serverContent = data.optJSONObject("serverContent")
                    val turn = serverContent?.optJSONObject("modelTurn")
                    val parts = turn?.optJSONArray("parts")
                    if (parts != null) {
                        for (i in 0 until parts.length()) {
                            val part = parts.optJSONObject(i) ?: continue
                            val inline = part.optJSONObject("inlineData")
                            val encoded = inline?.optString("data")
                            if (!encoded.isNullOrBlank()) playAudio(Base64.getDecoder().decode(encoded))
                            val spokenText = part.optString("text")
                            if (spokenText.isNotBlank()) runOnUiThread { transcript.text = spokenText }
                        }
                    }
                    val outputText = serverContent?.optJSONObject("outputTranscription")?.optString("text")
                    if (!outputText.isNullOrBlank()) runOnUiThread { transcript.text = outputText }
                    val inputText = serverContent?.optJSONObject("inputTranscription")?.optString("text")
                    if (!inputText.isNullOrBlank()) runOnUiThread {
                        transcript.text = "YOU: $inputText\n\n" + transcript.text
                    }
                } catch (_: Exception) { }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                runOnUiThread {
                    stopLive("Connection error: ${t.message ?: "Please check API key and internet"}")
                    Toast.makeText(this@MainActivity, "Gemini connection failed", Toast.LENGTH_LONG).show()
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                runOnUiThread { stopLive("Disconnected: $reason") }
            }
        })
    }

    private fun startAudioCapture(ws: WebSocket) {
        val minBuffer = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val bufferSize = maxOf(minBuffer, 4096)
        try {
            val audioRecord = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
                AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, bufferSize)
            recorder = audioRecord
            val outBuffer = AudioTrack.getMinBufferSize(24000, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
            player = AudioTrack.Builder()
                .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
                .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(24000).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                .setBufferSizeInBytes(maxOf(outBuffer, 8192))
                .setTransferMode(AudioTrack.MODE_STREAM).build()
            audioRecord.startRecording()
            player?.play()
            recording = true
            thread(name = "JarvisMic") {
                val buffer = ByteArray(2048)
                while (recording && ready) {
                    val count = audioRecord.read(buffer, 0, buffer.size)
                    if (count > 0) {
                        val chunk = ByteArray(count)
                        System.arraycopy(buffer, 0, chunk, 0, count)
                        val payload = JSONObject().put("realtimeInput", JSONObject().put("audio",
                            JSONObject().put("mimeType", "audio/pcm;rate=16000")
                                .put("data", Base64.getEncoder().encodeToString(chunk))))
                        ws.send(payload.toString())
                    }
                }
            }
        } catch (e: Exception) {
            runOnUiThread { stopLive("Microphone error: ${e.message}") }
        }
    }

    private fun playAudio(bytes: ByteArray) {
        try { player?.write(bytes, 0, bytes.size) } catch (_: Exception) { }
    }

    private fun stopLive(message: String) {
        recording = false
        ready = false
        try { recorder?.stop() } catch (_: Exception) { }
        try { recorder?.release() } catch (_: Exception) { }
        recorder = null
        try { player?.pause(); player?.flush(); player?.release() } catch (_: Exception) { }
        player = null
        socket?.close(1000, "User stopped")
        socket = null
        updateStatus(message)
        micButton.text = "🎙"
    }

    private fun showApiDialog() {
        val input = EditText(this).apply {
            hint = "Paste Gemini API key"
            setText(prefs.getString("api_key", ""))
            setTextColor(Color.WHITE)
            setHintTextColor(muted)
            inputType = 0x00000081
        }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(8), dp(22), 0)
            addView(input)
            addView(TextView(this@MainActivity).apply {
                text = "Your key stays on this device. Never share your API key."
                textSize = 11f
                setTextColor(muted)
                setPadding(0, dp(8), 0, 0)
            })
        }
        AlertDialog.Builder(this)
            .setTitle("Gemini API Settings")
            .setView(box)
            .setPositiveButton("SAVE") { _, _ ->
                val key = input.text.toString().trim()
                if (key.isNotEmpty()) {
                    prefs.edit().putString("api_key", key).apply()
                    Toast.makeText(this, "API key saved", Toast.LENGTH_SHORT).show()
                    updateStatus("READY • API KEY SAVED")
                }
            }
            .setNegativeButton("CANCEL", null)
            .show()
    }

    private fun updateStatus(value: String) {
        if (::status.isInitialized) {
            status.text = value.uppercase()
            status.setTextColor(if (value.contains("ERROR") || value.contains("FAILED")) Color.rgb(255, 105, 120) else cyan)
        }
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 41 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) connectGemini()
        else if (requestCode == 41) updateStatus("MICROPHONE PERMISSION REQUIRED")
    }

    override fun onDestroy() {
        stopLive("App closed")
        client.dispatcher.executorService.shutdown()
        super.onDestroy()
    }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
        setStroke(dp(1), Color.rgb(27, 65, 96))
    }

    private fun marginParams(width: Int, height: Int, top: Int = 0, bottom: Int = 0) =
        LinearLayout.LayoutParams(width, height).apply {
            topMargin = dp(top); bottomMargin = dp(bottom)
        }
}
