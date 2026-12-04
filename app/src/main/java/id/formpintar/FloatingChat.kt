
package id.formpintar

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.concurrent.thread

class FloatingChat(private val context: Context) {

    private val wm = context.getSystemService(
        Context.WINDOW_SERVICE
    ) as WindowManager

    private val mainHandler = Handler(Looper.getMainLooper())

    private var chatView: LinearLayout? = null
    private var messagesView: TextView? = null
    private var input: EditText? = null
    private var sendButton: Button? = null

    private val history = mutableListOf<Pair<String, String>>()

    private val prefs = context.getSharedPreferences(
        "formpintar",
        Context.MODE_PRIVATE
    )

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun show() {
        if (chatView != null) return

        val root = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(12), dp(12), dp(12))
            background = GradientDrawable().apply {
                setColor(Color.WHITE)
                cornerRadius = dp(18).toFloat()
            }
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val title = TextView(context).apply {
            text = "Floating AI"
            textSize = 18f
            setTextColor(Color.rgb(14, 107, 99))
            setTypeface(null, android.graphics.Typeface.BOLD)
        }

        val close = Button(context).apply {
            text = "X"
            setOnClickListener { dismiss() }
        }

        header.addView(
            title,
            LinearLayout.LayoutParams(0, dp(48), 1f)
        )
        header.addView(close)

        messagesView = TextView(context).apply {
            text = "Halo! Ada yang bisa saya bantu?"
            textSize = 14f
            setTextColor(Color.DKGRAY)
            setPadding(dp(8), dp(8), dp(8), dp(8))
        }

        val scroll = ScrollView(context).apply {
            addView(messagesView)
        }

        input = EditText(context).apply {
            hint = "Tulis pertanyaan..."
            setSingleLine()
        }

        sendButton = Button(context).apply {
            text = "Kirim"
            setOnClickListener { sendMessage() }
        }

        root.addView(header)
        root.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )
        root.addView(input)
        root.addView(sendButton)

        val screenWidth =
            context.resources.displayMetrics.widthPixels

        val overlayType =
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_PHONE
            }

        val params = WindowManager.LayoutParams(
            minOf(dp(340), screenWidth - dp(24)),
            dp(440),
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        chatView = root

        try {
            wm.addView(root, params)
        } catch (e: Exception) {
            chatView = null
            messagesView = null
            input = null
            sendButton = null
        }
    }

    private fun addMessage(text: String) {
        messagesView?.append("\n\n$text")
    }

    private fun sendMessage() {
        val question = input?.text?.toString()?.trim() ?: ""
        if (question.isEmpty()) return

        val provider = prefs.getString("provider", "openai") ?: "openai"

        val keyName = when (provider) {
            "gemini" -> "gemini_key"
            "claude" -> "claude_key"
            else -> "openai_key"
        }

        val key = prefs.getString(keyName, "") ?: ""

        if (key.isBlank()) {
            addMessage("Masukkan API Key $provider melalui Atur AI.")
            return
        }

        val model = prefs.getString("model", "") ?: ""
        val ctx = prefs.getString("ctx", "") ?: ""

        input?.setText("")
        sendButton?.isEnabled = false

        addMessage("Kamu: $question")
        addMessage("AI sedang berpikir...")

        history.add("user" to question)

        while (history.size > 20) {
            history.removeAt(0)
            if (history.firstOrNull()?.first == "assistant") {
                history.removeAt(0)
            }
        }

        thread {
            try {
                val answer = when (provider) {
                    "gemini" -> callGemini(key, model, ctx)
                    "claude" -> callClaude(key, model, ctx)
                    else -> callOpenAI(key, model, ctx)
                }

                history.add("assistant" to answer)

                while (history.size > 20) {
                    history.removeAt(0)
                    if (history.firstOrNull()?.first == "assistant") {
                        history.removeAt(0)
                    }
                }

                mainHandler.post {
                    addMessage("AI: $answer")
                    sendButton?.isEnabled = true
                }

            } catch (e: Exception) {
                if (history.lastOrNull()?.first == "user" &&
                    history.lastOrNull()?.second == question
                ) {
                    history.removeAt(history.lastIndex)
                }

                mainHandler.post {
                    addMessage(
                        "Gagal: ${e.message ?: "Koneksi bermasalah"}"
                    )
                    sendButton?.isEnabled = true
                }
            }
        }
    }

    private fun makePrompt(ctx: String): String {
        val prompt = StringBuilder()

        if (ctx.isNotBlank()) {
            prompt.append("Konteks:\n")
            prompt.append(ctx)
            prompt.append("\n\n")
        }

        prompt.append(
            "Kamu adalah asisten AI Form Pintar. " +
                "Jawab dengan jelas dan gunakan bahasa Indonesia " +
                "kecuali pengguna meminta bahasa lain."
        )

        return prompt.toString()
    }

    private fun callOpenAI(
        key: String,
        model: String,
        ctx: String
    ): String {
        val messages = JSONArray()

        messages.put(
            JSONObject()
                .put("role", "system")
                .put("content", makePrompt(ctx))
        )

        history.forEach { (role, content) ->
            messages.put(
                JSONObject()
                    .put("role", role)
                    .put("content", content)
            )
        }

        val body = JSONObject()
            .put("model", model.ifBlank { "gpt-4o-mini" })
            .put("max_tokens", 2000)
            .put("messages", messages)

        val response = request(
            "https://api.openai.com/v1/chat/completions",
            key,
            body,
            "Bearer"
        )

        val result = JSONObject(response)
            .getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .optString("content", "")

        if (result.isBlank()) throw Exception("Jawaban OpenAI kosong.")
        return result
    }

    private fun callGemini(
        key: String,
        model: String,
        ctx: String
    ): String {
        val contents = JSONArray()

        history.forEach { (role, content) ->
            contents.put(
                JSONObject()
                    .put(
                        "role",
                        if (role == "assistant") "model" else "user"
                    )
                    .put(
                        "parts",
                        JSONArray().put(
                            JSONObject().put("text", content)
                        )
                    )
            )
        }

        val body = JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(
                        JSONObject().put("text", makePrompt(ctx))
                    )
                )
            )
            .put("contents", contents)
            .put(
                "generationConfig",
                JSONObject().put("maxOutputTokens", 2000)
            )

        val selectedModel = model.ifBlank { "gemini-2.5-flash" }

        val encodedKey = URLEncoder.encode(
            key,
            StandardCharsets.UTF_8.name()
        )

        val response = request(
            "https://generativelanguage.googleapis.com/v1beta/models/" +
                selectedModel + ":generateContent?key=" + encodedKey,
            "",
            body,
            ""
        )

        val result = JSONObject(response)
            .getJSONArray("candidates")
            .getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")
            .getJSONObject(0)
            .optString("text", "")

        if (result.isBlank()) throw Exception("Jawaban Gemini kosong.")
        return result
    }

    private fun callClaude(
        key: String,
        model: String,
        ctx: String
    ): String {
        val messages = JSONArray()

        history.forEach { (role, content) ->
            messages.put(
                JSONObject()
                    .put("role", role)
                    .put("content", content)
            )
        }

        val body = JSONObject()
            .put(
                "model",
                model.ifBlank { "claude-sonnet-4-5-20250929" }
            )
            .put("max_tokens", 2000)
            .put("system", makePrompt(ctx))
            .put("messages", messages)

        val response = request(
            "https://api.anthropic.com/v1/messages",
            key,
            body,
            "Claude"
        )

        val result = JSONObject(response)
            .getJSONArray("content")
            .getJSONObject(0)
            .optString("text", "")

        if (result.isBlank()) throw Exception("Jawaban Claude kosong.")
        return result
    }

    private fun request(
        url: String,
        key: String,
        body: JSONObject,
        authType: String
    ): String {
        val connection =
            URL(url).openConnection() as HttpURLConnection

        try {
            connection.requestMethod = "POST"
            connection.connectTimeout = 20000
            connection.readTimeout = 90000
            connection.doOutput = true

            connection.setRequestProperty(
                "Content-Type",
                "application/json; charset=UTF-8"
            )

            when (authType) {
                "Bearer" -> connection.setRequestProperty(
                    "Authorization",
                    "Bearer $key"
                )

                "Claude" -> {
                    connection.setRequestProperty("x-api-key", key)
                    connection.setRequestProperty(
                        "anthropic-version",
                        "2023-06-01"
                    )
                }
            }

            connection.outputStream.use {
                it.write(
                    body.toString().toByteArray(StandardCharsets.UTF_8)
                )
            }

            val code = connection.responseCode

            val stream = if (code in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
                    ?: throw Exception("API Error $code")
            }

            val response = stream
                .bufferedReader(StandardCharsets.UTF_8)
                .use { it.readText() }

            if (code !in 200..299) {
                throw Exception("API Error $code: ${response.take(300)}")
            }

            return response
        } finally {
            connection.disconnect()
        }
    }

    fun dismiss() {
        chatView?.let {
            try {
                wm.removeView(it)
            } catch (_: Exception) {
            }
        }

        chatView = null
        messagesView = null
        input = null
        sendButton = null
    }
}
