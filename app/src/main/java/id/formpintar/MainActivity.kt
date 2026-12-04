
package id.formpintar

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.inputmethod.EditorInfo
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import kotlin.concurrent.thread
import android.content.pm.PackageManager
import android.webkit.WebResourceRequest

class MainActivity : Activity() {

    private lateinit var web: WebView
    private lateinit var urlField: EditText
    private lateinit var status: TextView
    private lateinit var solveBtn: Button

    private val accent = Color.parseColor("#0E6B63")

    private val prefs by lazy {
        getSharedPreferences("formpintar", Context.MODE_PRIVATE)
    }

    private val injected by lazy {
        assets.open("formpintar.js")
            .bufferedReader()
            .use { it.readText() }
    }

    private fun dp(n: Int) =
        (n * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)

    buildUi()
    requestNotificationPermission()
    handleIntent(intent)
    checkOverlayPermission()
    }

    private fun requestNotificationPermission() {
    if (
        Build.VERSION.SDK_INT >= 33 &&
        checkSelfPermission(
            android.Manifest.permission.POST_NOTIFICATIONS
        ) != PackageManager.PERMISSION_GRANTED
    ) {
        requestPermissions(
            arrayOf(
                android.Manifest.permission.POST_NOTIFICATIONS
            ),
            1002
        )
    }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun checkOverlayPermission() {
        if (
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.M &&
            !Settings.canDrawOverlays(this)
        ) {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivityForResult(intent, 1001)
        } else {
            startFloatingService()
        }
    }

    private fun startFloatingService() {
        val serviceIntent = Intent(
            this,
            FloatingService::class.java
        )

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
        } catch (e: Exception) {
            setStatus(
                "Floating Service gagal dijalankan: ${e.message}",
                true
            )
        }
    }

    @Deprecated("Deprecated in Android")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode == 1001) {
            if (
                Build.VERSION.SDK_INT < Build.VERSION_CODES.M ||
                Settings.canDrawOverlays(this)
            ) {
                startFloatingService()
            } else {
                setStatus(
                    "Izin Floating Button belum diberikan.",
                    true
                )
            }
        }
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (::web.isInitialized && web.canGoBack()) {
            web.goBack()
        } else {
            super.onBackPressed()
        }
    }

    override fun onDestroy() {
        if (::web.isInitialized) {
            web.stopLoading()
            web.destroy()
        }
        super.onDestroy()
    }

    private fun buildUi() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        urlField = EditText(this).apply {
            hint = "Tempel link Google Form"
            setSingleLine()
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO

            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_GO) {
                    openUrl(text.toString())
                    true
                } else {
                    false
                }
            }
        }

        val openBtn = Button(this).apply {
            text = "Buka"
            setOnClickListener {
                openUrl(urlField.text.toString())
            }
        }

        val setBtn = Button(this).apply {
            text = "Atur AI"
            setOnClickListener {
                showSettings()
            }
        }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(8), dp(8), dp(4))

            addView(
                urlField,
                LinearLayout.LayoutParams(
                    0,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    1f
                )
            )

            addView(openBtn)
            addView(setBtn)
        }

        
web = WebView(this).apply {
    settings.javaScriptEnabled = true
    settings.domStorageEnabled = true

    webViewClient = object : WebViewClient() {

        private fun isTrustedPage(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            val uri = Uri.parse(url)

            return uri.scheme == "https" &&
                uri.host?.lowercase() == "docs.google.com" &&
                uri.path.orEmpty().startsWith("/forms")
        }

        private fun isAllowedNavigation(url: String?): Boolean {
            if (url.isNullOrBlank()) return false
            val uri = Uri.parse(url)

            if (uri.scheme != "https") return false

            val host = uri.host?.lowercase() ?: return false

            return host == "forms.gle" ||
                host == "accounts.google.com" ||
                (
                    host == "docs.google.com" &&
                    uri.path.orEmpty().startsWith("/forms")
                )
        }

        override fun shouldOverrideUrlLoading(
            view: WebView,
            request: WebResourceRequest
        ): Boolean {
            val target = request.url.toString()
            if (isAllowedNavigation(target)) return false

            setStatus("Navigasi diblokir.", true)
            return true
        }

        override fun shouldOverrideUrlLoading(
            view: WebView,
            url: String
        ): Boolean {
            if (isAllowedNavigation(url)) return false

            setStatus("Navigasi diblokir.", true)
            return true
        }

        override fun onPageStarted(
            view: WebView,
            url: String?,
            favicon: android.graphics.Bitmap?
        ) {
            view.removeJavascriptInterface("AndroidBridge")
        }

        override fun onPageFinished(
            view: WebView,
            url: String?
        ) {
            if (isTrustedPage(url)) {
                view.addJavascriptInterface(
                    Bridge(),
                    "AndroidBridge"
                )
                view.evaluateJavascript(injected, null)
                setStatus("Google Form siap dibaca.")
            } else {
                view.removeJavascriptInterface("AndroidBridge")
                setStatus("Halaman bukan Google Form.")
            }
        }
    }
        status = TextView(this).apply {
            setPadding(dp(12), dp(6), dp(12), dp(2))
            text = "Buka Google Form terlebih dahulu."
            setTextColor(Color.DKGRAY)
        }

        solveBtn = Button(this).apply {
            text = "Jawab dengan AI"
            setTextColor(Color.WHITE)
            setBackgroundColor(accent)

            setOnClickListener {
                solve()
            }
        }

        val solveWrap = LinearLayout(this).apply {
            setPadding(dp(12), dp(4), dp(12), dp(12))

            addView(
                solveBtn,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }

        root.addView(bar)

        root.addView(
            web,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                0,
                1f
            )
        )

        root.addView(status)
        root.addView(solveWrap)

        setContentView(root)
    }

    private fun setStatus(
        msg: String,
        error: Boolean = false
    ) {
        if (!::status.isInitialized) return

        status.text = msg
        status.setTextColor(
            if (error) Color.RED else Color.DKGRAY
        )
    }

    // PENGATURAN AI

    private fun showSettings() {

        fun field(
            hintText: String,
            value: String,
            password: Boolean = false
        ) = EditText(this).apply {
            hint = hintText
            setText(value)

            inputType = if (password) {
                InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_VARIATION_PASSWORD
            } else {
                InputType.TYPE_CLASS_TEXT
            }

            setSingleLine()
        }

        val provider = field(
            "AI: openai / gemini / claude",
            prefs.getString("provider", "openai")!!
        )

        val openaiKey = field(
            "OpenAI API Key",
            prefs.getString("openai_key", "")!!,
            true
        )

        val geminiKey = field(
            "Gemini API Key",
            prefs.getString("gemini_key", "")!!,
            true
        )

        val claudeKey = field(
            "Claude API Key",
            prefs.getString("claude_key", "")!!,
            true
        )

        val model = field(
            "Nama model AI",
            prefs.getString("model", "")!!
        )

        val ctx = EditText(this).apply {
            hint = "Konteks atau materi (opsional)"
            setText(prefs.getString("ctx", ""))
            minLines = 3
            gravity = Gravity.TOP

            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)

            addView(provider)
            addView(openaiKey)
            addView(geminiKey)
            addView(claudeKey)
            addView(model)
            addView(ctx)
        }

        AlertDialog.Builder(this)
            .setTitle("Pengaturan Multi-AI")
            .setView(
                ScrollView(this).apply {
                    addView(box)
                }
            )
            .setPositiveButton("Simpan") { _, _ ->

                val selected = provider.text
                    .toString()
                    .trim()
                    .lowercase()

                if (
                    selected !in listOf(
                        "openai",
                        "gemini",
                        "claude"
                    )
                ) {
                    setStatus("Pilihan AI tidak valid.", true)
                    return@setPositiveButton
                }

                prefs.edit()
                    .putString("provider", selected)
                    .putString(
                        "openai_key",
                        openaiKey.text.toString().trim()
                    )
                    .putString(
                        "gemini_key",
                        geminiKey.text.toString().trim()
                    )
                    .putString(
                        "claude_key",
                        claudeKey.text.toString().trim()
                    )
                    .putString(
                        "model",
                        model.text.toString().trim()
                    )
                    .putString(
                        "ctx",
                        ctx.text.toString()
                    )
                    .apply()

                setStatus("Pengaturan AI berhasil disimpan.")
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // BUKA GOOGLE FORM

    private fun handleIntent(intent: Intent?) {
        val link = when (intent?.action) {
            Intent.ACTION_VIEW -> intent.dataString

            Intent.ACTION_SEND ->
                intent.getStringExtra(Intent.EXTRA_TEXT)?.let {
                    Regex("https?://\\S+").find(it)?.value
                }

            else -> null
        }

        if (link != null) {
            openUrl(link)
        }
    }

    private fun isFormUrl(uri: Uri): Boolean {
    if (uri.scheme != "https") return false

    val host = uri.host?.lowercase() ?: return false

    return host == "forms.gle" ||
        (
            host == "docs.google.com" &&
            uri.path.orEmpty().startsWith("/forms")
        )
}

private fun openUrl(raw: String) {
    val value = raw.trim()

    if (value.isEmpty()) return

    val normalized = when {
        value.startsWith("https://") -> value
        value.startsWith("http://") ->
            "https://" + value.removePrefix("http://")
        else -> "https://$value"
    }

    val uri = Uri.parse(normalized)

    if (!isFormUrl(uri)) {
        setStatus("Gunakan link Google Form yang valid.", true)
        return
    }

    urlField.setText(normalized)
    web.loadUrl(normalized)
    setStatus("Memuat Google Form...")
}

    // PROSES AI

    private fun solve() {
        val provider = prefs.getString("provider", "openai")!!

        val keyName = when (provider) {
            "gemini" -> "gemini_key"
            "claude" -> "claude_key"
            else -> "openai_key"
        }

        val key = prefs.getString(keyName, "")!!

        if (key.isBlank()) {
            setStatus("Masukkan API Key di Atur AI.", true)
            showSettings()
            return
        }

        solveBtn.isEnabled = false
        setStatus("Membaca pertanyaan...")

        web.evaluateJavascript(
            "window.FormPintar ? FormPintar.scan() : null"
        ) { raw ->

            try {
                val scanResult =
                    JSONTokener(raw).nextValue() as? String
                        ?: throw Exception(
                            "Script Form Pintar belum tersedia."
                        )

                val all = JSONArray(scanResult)
                val send = JSONArray()

                for (i in 0 until all.length()) {
                    val q = all.getJSONObject(i)

                    if (q.optString("type") == "unsupported") {
                        continue
                    }

                    send.put(
                        JSONObject()
                            .put("id", q.getInt("id"))
                            .put("type", q.getString("type"))
                            .put("question", q.getString("question"))
                            .put(
                                "options",
                                q.optJSONArray("options") ?: JSONArray()
                            )
                    )
                }

                if (send.length() == 0) {
                    throw Exception(
                        "Tidak ada pertanyaan yang bisa dibaca."
                    )
                }

                val skipped = all.length() - send.length()

                setStatus("AI sedang menjawab...")

                val model = prefs.getString("model", "")!!
                val ctx = prefs.getString("ctx", "")!!

                thread {
                    try {
                        val result = when (provider) {
                            "gemini" ->
                                callGemini(key, model, ctx, send)

                            "claude" ->
                                callClaude(key, model, ctx, send)

                            else ->
                                callOpenAI(key, model, ctx, send)
                        }

                        runOnUiThread {
                            review(all, result, skipped)
                        }

                    } catch (e: Exception) {
                        runOnUiThread {
                            setStatus(
                                e.message ?: "AI gagal dihubungi.",
                                true
                            )
                        }
                    } finally {
                        runOnUiThread {
                            solveBtn.isEnabled = true
                        }
                    }
                }

                                    } catch (e: Exception) {
                runOnUiThread {
                    solveBtn.isEnabled = true
                    setStatus(
                        e.message ?: "Gagal membaca formulir.",
                        true
                    )
                }
            }
        }
    }
    }
    private fun makePrompt(
        ctx: String,
        questions: JSONArray
    ): String {
        return (
            if (ctx.isNotBlank()) {
                "Konteks:\n$ctx\n\n"
            } else {
                ""
            }
        ) + "Pertanyaan:\n$questions"
    }

    
private fun parseAnswers(text: String): JSONArray {
    val cleaned = text
        .replace("```json", "")
        .replace("```", "")
        .trim()

    val match = Regex("\\[[\\s\\S]*\\]")
        .find(cleaned)
        ?: throw Exception("Format jawaban AI tidak valid.")

    val array = JSONArray(match.value)

    for (i in 0 until array.length()) {
        val item = array.optJSONObject(i)
            ?: throw Exception("Format jawaban nomor ${i + 1} tidak valid.")

        if (!item.has("id") || !item.has("answer")) {
            throw Exception("Jawaban AI tidak lengkap.")
        }
    }

    return array
}

    // OPENAI

    private fun callOpenAI(
        key: String,
        model: String,
        ctx: String,
        questions: JSONArray
    ): JSONArray {

        val body = JSONObject()
            .put(
                "model",
                model.ifBlank { "gpt-4o-mini" }
            )
            .put("max_tokens", 4000)
            .put(
                "messages",
                JSONArray()
                    .put(
                        JSONObject()
                            .put("role", "system")
                            .put("content", SYSTEM)
                    )
                    .put(
                        JSONObject()
                            .put("role", "user")
                            .put(
                                "content",
                                makePrompt(ctx, questions)
                            )
                    )
            )

        val response = request(
            "https://api.openai.com/v1/chat/completions",
            key,
            body,
            "Bearer"
        )

        val content = JSONObject(response)
            .getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .optString("content", "")

        if (content.isBlank()) {
            throw Exception("OpenAI memberikan jawaban kosong.")
        }

        return parseAnswers(content)
    }

    // GEMINI

    private fun callGemini(
        key: String,
        model: String,
        ctx: String,
        questions: JSONArray
    ): JSONArray {

        val selectedModel = model.ifBlank {
            "gemini-2.5-flash"
        }

        val body = JSONObject()
            .put(
                "systemInstruction",
                JSONObject().put(
                    "parts",
                    JSONArray().put(
                        JSONObject().put("text", SYSTEM)
                    )
                )
            )
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put(
                            "parts",
                            JSONArray().put(
                                JSONObject().put(
                                    "text",
                                    makePrompt(ctx, questions)
                                )
                            )
                        )
                )
            )
            .put(
                "generationConfig",
                JSONObject().put("maxOutputTokens", 4000)
            )

        val encodedKey = URLEncoder.encode(
            key,
            StandardCharsets.UTF_8.name()
        )

        val response = request(
            "https://generativelanguage.googleapis.com/v1beta/models/" +
                selectedModel +
                ":generateContent?key=" +
                encodedKey,
            "",
            body,
            ""
        )

                val content = JSONObject(response)
    .getJSONArray("candidates")
    .getJSONObject(0)
    .getJSONObject("content")
    .getJSONArray("parts")
    .getJSONObject(0)
    .optString("text", "")

if (content.isBlank()) {
    throw Exception("Gemini memberikan jawaban kosong.")
}

return parseAnswers(content)
    }

    // CLAUDE

    private fun callClaude(
        key: String,
        model: String,
        ctx: String,
        questions: JSONArray
    ): JSONArray {

        val body = JSONObject()
            .put(
                "model",
                model.ifBlank {
                    "claude-sonnet-4-5-20250929"
                }
            )
            .put("max_tokens", 4000)
            .put("system", SYSTEM)
            .put(
                "messages",
                JSONArray().put(
                    JSONObject()
                        .put("role", "user")
                        .put(
                            "content",
                            makePrompt(ctx, questions)
                        )
                )
            )

        val response = request(
            "https://api.anthropic.com/v1/messages",
            key,
            body,
            "Claude"
        )

        val content = JSONObject(response)
    .getJSONArray("content")
    .getJSONObject(0)
    .optString("text", "")

if (content.isBlank()) {
    throw Exception("Claude memberikan jawaban kosong.")
}

return parseAnswers(content)
    }

    // HTTP REQUEST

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
                "Bearer" -> {
                    connection.setRequestProperty(
                        "Authorization",
                        "Bearer $key"
                    )
                }

                "Claude" -> {
                    connection.setRequestProperty(
                        "x-api-key",
                        key
                    )

                    connection.setRequestProperty(
                        "anthropic-version",
                        "2023-06-01"
                    )
                }
            }

            connection.outputStream.use {
                it.write(
                    body.toString().toByteArray(
                        StandardCharsets.UTF_8
                    )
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
                throw Exception(
                    "API Error $code: ${response.take(250)}"
                )
            }

            return response

        } finally {
            connection.disconnect()
        }
    }

    // PERIKSA JAWABAN

    private fun review(
        all: JSONArray,
        result: JSONArray,
        skipped: Int
    ) {
        val sb = StringBuilder()

        for (i in 0 until result.length()) {
            val answer = result.getJSONObject(i)

            var question = ""

            for (j in 0 until all.length()) {
                val q = all.getJSONObject(j)

                if (q.getInt("id") == answer.optInt("id", -1)) {
                    question = q.getString("question")
                    break
                }
            }

            val raw = answer.opt("answer")

            val answerText = if (raw is JSONArray) {
                (0 until raw.length()).joinToString(", ") {
                    raw.optString(it)
                }
            } else {
                raw?.toString() ?: ""
            }

            sb.append(question)
                .append("\n→ ")
                .append(answerText.ifBlank { "(dikosongkan)" })
                .append("\n")

            val reason = answer.optString("reason")

            if (reason.isNotBlank()) {
                sb.append(reason).append("\n")
            }

            sb.append("\n")
        }

        val tv = TextView(this).apply {
            text = sb.toString().trim()
            setPadding(dp(20), dp(12), dp(20), dp(12))
        }

        setStatus(
            "${result.length()} jawaban siap" +
                if (skipped > 0) ", $skipped dilewati." else "."
        )

        AlertDialog.Builder(this)
            .setTitle("Periksa jawaban")
            .setView(
                ScrollView(this).apply {
                    addView(tv)
                }
            )
            .setPositiveButton("Isi ke form") { _, _ ->
                setStatus("Mengisi form...")

                val script =
                    "if(window.FormPintar){" +
                    "FormPintar.fill($result);" +
                    "}else{" +
                    "AndroidBridge.onFilled(0,1);" +
                    "}"

                web.evaluateJavascript(script, null)
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // JAVASCRIPT BRIDGE

    inner class Bridge {

        @JavascriptInterface
        fun onFilled(done: Int, failed: Int) {
            runOnUiThread {
                setStatus(
                    "$done terisi" +
                        if (failed > 0) {
                            ", $failed gagal. Periksa manual."
                        } else {
                            ". Periksa lalu tekan Kirim sendiri."
                        }
                )
            }
        }
    }

    companion object {
        private const val SYSTEM = """
Kamu membantu mengisi formulir.

Jawab setiap pertanyaan secara akurat dan ringkas,
dalam bahasa yang sama dengan pertanyaannya.

Aturan:
- radio atau dropdown: satu string dari options.
- checkbox: array string dari options.
- text: string singkat dan langsung.
- Jangan mengarang data pribadi yang tidak diberikan.
- Jika informasi tidak tersedia, isi answer dengan "".
- Gunakan ID pertanyaan yang diberikan.
- Jangan menambahkan ID pertanyaan baru.

Balas HANYA dengan array JSON:
[{"id":0,"answer":"jawaban","reason":"alasan singkat"}]
"""
    }
}
