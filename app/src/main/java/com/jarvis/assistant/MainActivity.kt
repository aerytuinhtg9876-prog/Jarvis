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
            setPadding(dp(20), dp(14), dp(20), dp(12))
            setBackgroundColor(bg)
        }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val brand = TextView(this).apply {
            text = "J A R V I S"
            textSize = 21f
            letterSpacing = 0.18f
            setTextColor(Color.WHITE)
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
        }
        top.addView(brand, LinearLayout.LayoutParams(0, dp(48), 1f))
        val topStatus = TextView(this).apply {
            text = "● ONLINE"
            textSize = 10f
            letterSpacing = 0.1f
            setTextColor(cyan)
            setPadding(dp(12), dp(8), dp(12), dp(8))
            background = rounded(panel, 18)
        }
        top.addView(topStatus)
        root.addView(top)

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val eyebrow = TextView(this).apply {
            text = "YOUR PERSONAL AI COMPANION"
            textSize = 10f
            letterSpacing = 0.2f
            setTextColor(cyan)
            gravity = Gravity.CENTER
        }
        content.addView(eyebrow, marginParams(-1, dp(26), top = 12))

        val avatarFrame = LinearLayout(this).apply {
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.rgb(8, 25, 48))
                setStroke(dp(3), cyan)
            }
            elevation = dp(14).toFloat()
            setPadding(dp(5), dp(5), dp(5), dp(5))
        }
        avatarFrame.addView(AvatarView(), LinearLayout.LayoutParams(dp(188), dp(188)))
        content.addView(avatarFrame, LinearLayout.LayoutParams(dp(202), dp(202)).apply {
            topMargin = dp(12)
            bottomMargin = dp(18)
        })

        val title = TextView(this).apply {
            text = "Hello, I'm JARVIS"
            textSize = 27f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
        }
        content.addView(title)
        val subtitle = TextView(this).apply {
            text = "I'm always ready to help you"
            textSize = 13f
            setTextColor(muted)
            gravity = Gravity.CENTER
        }
        content.addView(subtitle, marginParams(-1, dp(24), top = 5))

        status = TextView(this).apply {
            text = "READY • GEMINI LIVE"
            textSize = 11f
            letterSpacing = 0.13f
            setTextColor(cyan)
            gravity = Gravity.CENTER
        }
        content.addView(status, marginParams(-1, dp(30)))

        micButton = TextView(this).apply {
            text = "🎙"
            textSize = 35f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR,
                intArrayOf(Color.rgb(0, 190, 225), Color.rgb(25, 75, 180))).apply {
                shape = GradientDrawable.OVAL
                setStroke(dp(3), Color.rgb(140, 245, 255))
            }
            elevation = dp(12).toFloat()
            setOnClickListener { toggleLive() }
        }
        content.addView(micButton, LinearLayout.LayoutParams(dp(88), dp(88)).apply {
            topMargin = dp(4)
            bottomMargin = dp(6)
        })
        val hint = TextView(this).apply {
            text = "TAP TO TALK WITH JARVIS"
            textSize = 10f
            letterSpacing = 0.14f
            setTextColor(muted)
            gravity = Gravity.CENTER
        }
        content.addView(hint, marginParams(-1, dp(28)))

        val conversationCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(15), dp(12), dp(15), dp(12))
            background = rounded(panel, 18)
        }
        val cardLabel = TextView(this).apply {
            text = "✦  LIVE CONVERSATION"
            textSize = 10f
            letterSpacing = 0.12f
            setTextColor(cyan)
        }
        conversationCard.addView(cardLabel)
        transcript = TextView(this).apply {
            text = "Your conversation will appear here. Add your Gemini API key in Settings to begin."
            textSize = 13f
            setTextColor(Color.rgb(220, 232, 245))
            setLineSpacing(dp(3).toFloat(), 1f)
        }
        conversationCard.addView(transcript, marginParams(-1, -2, top = 8))
        content.addView(conversationCard, marginParams(-1, -2, top = 8, bottom = 12))

        val scroll = ScrollView(this)
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            background = rounded(panel, 22)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }
        fun navItem(icon: String, label: String, action: () -> Unit): LinearLayout {
            return LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(8), dp(5), dp(8), dp(5))
                val glyph = TextView(this@MainActivity).apply {
                    text = icon
                    textSize = 20f
                    gravity = Gravity.CENTER
                    setTextColor(cyan)
                }
                addView(glyph)
                addView(TextView(this@MainActivity).apply {
                    text = label
                    textSize = 9f
                    letterSpacing = 0.05f
                    gravity = Gravity.CENTER
                    setTextColor(Color.WHITE)
                })
                setOnClickListener { action() }
            }
        }
        nav.addView(navItem("🎙", "MIC", { toggleLive() }), LinearLayout.LayoutParams(0, dp(54), 1f))
        nav.addView(navItem("▤", "CHAT", {
            scroll.post { scroll.smoothScrollTo(0, content.height) }
            Toast.makeText(this, "Live conversation is shown above", Toast.LENGTH_SHORT).show()
        }), LinearLayout.LayoutParams(0, dp(54), 1f))
        nav.addView(navItem("⚙", "SETTINGS", { showApiDialog() }), LinearLayout.LayoutParams(0, dp(54), 1f))
        root.addView(nav, LinearLayout.LayoutParams(-1, dp(64)))
        setContentView(root)
    }

    private inner class AvatarView : View(this@MainActivity) {
        private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
        override fun onDraw(canvas: android.graphics.Canvas) {
            super.onDraw(canvas)
            val w = width.toFloat()
            val h = height.toFloat()
            val cx = w / 2f
            val cy = h / 2f
            p.shader = android.graphics.RadialGradient(cx, cy, w * 0.7f,
                intArrayOf(Color.rgb(15, 88, 145), Color.rgb(8, 25, 55), bg), null,
                android.graphics.Shader.TileMode.CLAMP)
            canvas.drawCircle(cx, cy, w / 2f, p)
            p.shader = null
            p.color = Color.rgb(10, 15, 35)
            canvas.drawOval(w*.15f,h*.08f,w*.85f,h*.98f,p)
            p.color = Color.rgb(25, 72, 150)
            canvas.drawOval(w*.18f,h*.04f,w*.82f,h*.86f,p)
            p.color = Color.rgb(12, 23, 52)
            canvas.drawOval(w*.28f,h*.18f,w*.72f,h*.78f,p)
            p.color = Color.rgb(245, 190, 174)
            canvas.drawOval(w*.30f,h*.23f,w*.70f,h*.72f,p)
            p.color = Color.rgb(18, 31, 72)
            canvas.drawOval(w*.25f,h*.13f,w*.75f,h*.39f,p)
            canvas.drawOval(w*.18f,h*.22f,w*.36f,h*.76f,p)
            canvas.drawOval(w*.64f,h*.22f,w*.82f,h*.76f,p)
            p.color = Color.WHITE
            canvas.drawOval(w*.39f,h*.43f,w*.46f,h*.47f,p)
            canvas.drawOval(w*.54f,h*.43f,w*.61f,h*.47f,p)
            p.color = Color.rgb(20, 35, 65)
            canvas.drawCircle(w*.425f,h*.45f,w*.018f,p)
            canvas.drawCircle(w*.575f,h*.45f,w*.018f,p)
            p.color = Color.rgb(170, 55, 95)
            p.style = android.graphics.Paint.Style.STROKE
            p.strokeWidth = w*.018f
            canvas.drawArc(w*.43f,h*.49f,w*.58f,h*.59f,15f,150f,false,p)
            p.style = android.graphics.Paint.Style.FILL
            p.color = cyan
            p.style = android.graphics.Paint.Style.STROKE
            p.strokeWidth = w*.035f
            canvas.drawArc(w*.13f,h*.20f,w*.87f,h*.88f,190f,160f,false,p)
            p.style = android.graphics.Paint.Style.FILL
            p.color = Color.rgb(7, 18, 42)
            canvas.drawRoundRect(w*.16f,h*.37f,w*.28f,h*.61f,w*.06f,w*.06f,p)
            p.color = cyan
            p.style = android.graphics.Paint.Style.STROKE
            p.strokeWidth = w*.025f
            canvas.drawCircle(w*.22f,h*.49f,w*.08f,p)
            p.style = android.graphics.Paint.Style.FILL
            p.color = Color.WHITE
            p.textSize = w*.09f
            p.typeface = Typeface.DEFAULT_BOLD
            canvas.drawText("J",w*.195f,h*.52f,p)
        }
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
