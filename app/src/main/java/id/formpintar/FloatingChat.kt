
package id.formpintar

import android.content.Context
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.WindowManager
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class FloatingChat(private val context: Context) {

    private val wm = context.getSystemService(
        Context.WINDOW_SERVICE
    ) as WindowManager

    private var chatView: LinearLayout? = null
    private var messagesView: TextView? = null
    private var input: EditText? = null
    private var params: WindowManager.LayoutParams? = null

    private val history = JSONArray()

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

        val send = Button(context).apply {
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

        root.addView(send)

        val screenWidth =
            context.resources.displayMetrics.widthPixels

        params = WindowManager.LayoutParams(
            minOf(dp(340), screenWidth - dp(24)),
            dp(440),
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        chatView = root
        wm.addView(root, params)
    }

    private fun addMessage(text: String) {
        messagesView?.append("\n\n$text")
    }

    private fun sendMessage() {
        val question = input?.text.toString().trim()

        if (question.isEmpty()) return

        val key = prefs.getString("openai_key", "") ?: ""

        if (key.isBlank()) {
            addMessage("Masukkan OpenAI API Key melalui Atur AI.")
            return
        }

        input?.setText("")
        addMessage("Kamu: $question")
        addMessage("AI sedang berpikir...")

        history.put(
            JSONObject()
                .put("role", "user")
                .put("content", question)
        )

        val model = prefs.getString("model", "")
            .takeUnless { it.isNullOrBlank() }
            ?: "gpt-4o-mini"

        val body = JSONObject()
            .put("model", model)
            .put("max_tokens", 1500)
            .put("messages", history)

        thread {
            try {
                val connection =
                    URL("https://api.openai.com/v1/chat/completions")
                        .openConnection() as HttpURLConnection

                connection.requestMethod = "POST"
                connection.connectTimeout = 20000
                connection.readTimeout = 60000
                connection.doOutput = true

                connection.setRequestProperty(
                    "Content-Type", "application/json"
                )

                connection.setRequestProperty(
                    "Authorization", "Bearer $key"
                )

                connection.outputStream.use {
                    it.write(body.toString().toByteArray())
                }

                val code = connection.responseCode

                val response = (
                    if (code in 200..299)
                        connection.inputStream
                    else
                        connection.errorStream
                ).bufferedReader().use { it.readText() }

                connection.disconnect()

                if (code !in 200..299) {
                    throw Exception("API Error $code: ${response.take(200)}")
                }

                val answer = JSONObject(response)
                    .getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")

                history.put(
                    JSONObject()
                        .put("role", "assistant")
                        .put("content", answer)
                )

                context.mainExecutor.execute {
                    addMessage("AI: $answer")
                }

            } catch (e: Exception) {
                context.mainExecutor.execute {
                    addMessage(
                        "Gagal: ${e.message ?: "Koneksi bermasalah"}"
                    )
                }
            }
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
        params = null
    }
}
