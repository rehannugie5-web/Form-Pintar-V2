package id.formpintar

import android.app.Activity
import android.net.Uri
import android.provider.Settings
import android.widget.ArrayAdapter
import android.widget.Spinner
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import java.security.KeyStore
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.webkit.JavascriptInterface
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.net.HttpURLConnection
import java.net.URL
import kotlin.concurrent.thread

class MainActivity : Activity() {

    private lateinit var web: WebView
    private lateinit var urlField: EditText
    private lateinit var status: TextView
    private lateinit var solveBtn: Button

    private val accent = Color.parseColor("#0E6B63")
    private val prefs by lazy { getSharedPreferences("formpintar", Context.MODE_PRIVATE) }
    private val injected by lazy { assets.open("formpintar.js").bufferedReader().use { it.readText() } }
    private var answers = JSONArray()

    private fun dp(n: Int) = (n * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        buildUi()
        handleIntent(intent)
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    @Suppress("OVERRIDE_DEPRECATION")
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else super.onBackPressed()
    }

    // ---------- UI ----------

    private fun buildUi() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        urlField = EditText(this).apply {
            hint = "Tempel link Google Form"
            setSingleLine()
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            setOnEditorActionListener { _, _, _ -> openUrl(text.toString()); true }
        }
        val openBtn = Button(this).apply { text = "Buka"; setOnClickListener { openUrl(urlField.text.toString()) } }
        val setBtn = Button(this).apply { text = "Atur"; setOnClickListener { showSettings() } }

        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(dp(8), dp(8), dp(8), dp(4))
            addView(urlField, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(openBtn)
            addView(setBtn)
        }

        web = WebView(this).apply {
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            addJavascriptInterface(Bridge(), "AndroidBridge")
            webViewClient = object : WebViewClient() {
                override fun onPageFinished(view: WebView, url: String?) {
                    view.evaluateJavascript(injected, null)
                }
            }
        }

        status = TextView(this).apply {
            setPadding(dp(12), dp(6), dp(12), dp(2))
            text = "Buka form dulu, lalu ketuk Jawab dengan AI."
            setTextColor(Color.parseColor("#5B6E77"))
        }

        solveBtn = Button(this).apply {
            text = "Jawab dengan AI"
            setTextColor(Color.WHITE)
            setBackgroundColor(accent)
            setOnClickListener { solve() }
        }
        val solveWrap = LinearLayout(this).apply {
            setPadding(dp(12), dp(4), dp(12), dp(12))
            addView(solveBtn, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        val floatingBtn = Button(this).apply {
            text = "Aktifkan Floating App"
            setOnClickListener { enableFloating() }
        }
        val floatingWrap = LinearLayout(this).apply {
            setPadding(dp(12), 0, dp(12), dp(8))
            addView(floatingBtn, LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT)
        }

        root.addView(bar)
        root.addView(web, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f))
        root.addView(status)
        root.addView(solveWrap)
        root.addView(floatingWrap)
        setContentView(root)
    }

    private fun setStatus(msg: String, error: Boolean = false) {
        status.text = msg
        status.setTextColor(if (error) Color.parseColor("#B3261E") else Color.parseColor("#5B6E77"))
    }

    private fun showSettings() {
        fun field(hint: String, value: String, type: Int, lines: Int = 1) = EditText(this).apply {
            this.hint = hint
            setText(value)
            inputType = type
            if (lines > 1) { minLines = lines; setSingleLine(false) } else setSingleLine()
        }
        val provider = Spinner(this).apply {
            adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item,
                listOf("OpenAI / ChatGPT", "Gemini", "Claude"))
            setSelection(when (prefs.getString("provider", "claude")) {
                "openai" -> 0; "gemini" -> 1; else -> 2
            })
        }
        val secretType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        val openAiKey = field("OpenAI API Key (sk-…)", readSecret("openai_key"), secretType)
        val geminiKey = field("Gemini API Key (AIza…)", readSecret("gemini_key"), secretType)
        val claudeKey = field("Claude API Key (sk-ant-…)", readSecret("claude_key").ifBlank { prefs.getString("key", "") ?: "" }, secretType)
        val openAiModel = field("Model OpenAI", prefs.getString("openai_model", "gpt-4.1-mini")!!, InputType.TYPE_CLASS_TEXT)
        val geminiModel = field("Model Gemini", prefs.getString("gemini_model", "gemini-2.5-flash")!!, InputType.TYPE_CLASS_TEXT)
        val claudeModel = field("Model Claude", prefs.getString("claude_model", prefs.getString("model", "claude-sonnet-4-5")!!)!!, InputType.TYPE_CLASS_TEXT)
        val ctx = field("Konteks atau materi (opsional)", prefs.getString("ctx", "")!!,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE, 3)

        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(8), dp(20), 0)
            addView(TextView(this@MainActivity).apply { text = "Pilih AI" }); addView(provider)
            addView(openAiKey); addView(openAiModel)
            addView(geminiKey); addView(geminiModel)
            addView(claudeKey); addView(claudeModel)
            addView(ctx)
        }
        AlertDialog.Builder(this)
            .setTitle("Pengaturan AI")
            .setView(ScrollView(this).apply { addView(box) })
            .setPositiveButton("Simpan") { _, _ ->
                writeSecret("openai_key", openAiKey.text.toString().trim())
                writeSecret("gemini_key", geminiKey.text.toString().trim())
                writeSecret("claude_key", claudeKey.text.toString().trim())
                prefs.edit()
                    .putString("provider", when (provider.selectedItemPosition) { 0 -> "openai"; 1 -> "gemini"; else -> "claude" })
                    .putString("openai_model", openAiModel.text.toString().trim())
                    .putString("gemini_model", geminiModel.text.toString().trim())
                    .putString("claude_model", claudeModel.text.toString().trim())
                    .putString("ctx", ctx.text.toString())
                    .remove("key").apply()
                setStatus("Pengaturan AI tersimpan.")
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    // API keys are encrypted with an Android Keystore AES-GCM key.
    private fun keystoreKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        val alias = "formpintar_api_keys"
        val existing = ks.getKey(alias, null) as? SecretKey
        if (existing != null) return existing
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        generator.init(KeyGenParameterSpec.Builder(alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setRandomizedEncryptionRequired(true).build())
        return generator.generateKey()
    }

    private fun writeSecret(name: String, value: String) {
        if (value.isBlank()) { prefs.edit().remove("enc_$name").apply(); return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keystoreKey())
        val encrypted = cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        val packed = cipher.iv + encrypted
        prefs.edit().putString("enc_$name", Base64.encodeToString(packed, Base64.NO_WRAP)).apply()
    }

    private fun readSecret(name: String): String {
        val packedText = prefs.getString("enc_$name", null) ?: return ""
        return try {
            val packed = Base64.decode(packedText, Base64.NO_WRAP)
            val iv = packed.copyOfRange(0, 12)
            val data = packed.copyOfRange(12, packed.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, keystoreKey(), GCMParameterSpec(128, iv))
            String(cipher.doFinal(data), Charsets.UTF_8)
        } catch (_: Exception) { "" }
    }

    private fun enableFloating() {
        if (!Settings.canDrawOverlays(this)) {
            val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
            startActivity(intent)
            setStatus("Izinkan tampil di atas aplikasi lain, lalu kembali dan tekan tombol Floating App.")
            return
        }
        val service = Intent(this, FloatingService::class.java)
        if (android.os.Build.VERSION.SDK_INT >= 26) startForegroundService(service) else startService(service)
        setStatus("Floating App aktif. Gelembung FormPintar bisa dipindahkan.")
    }

    // ---------- Buka form ----------

    private fun handleIntent(i: Intent?) {
        val link = when (i?.action) {
            Intent.ACTION_VIEW -> i.dataString
            Intent.ACTION_SEND -> i.getStringExtra(Intent.EXTRA_TEXT)?.let { Regex("https?://\\S+").find(it)?.value }
            else -> null
        }
        if (link != null) openUrl(link)
    }

    private fun openUrl(raw: String) {
        val s = raw.trim()
        if (s.isEmpty()) return
        val url = if (s.startsWith("http")) s else "https://$s"
        urlField.setText(url)
        web.loadUrl(url)
        setStatus("Memuat form…")
    }

    // ---------- Baca, jawab, isi ----------

    private fun solve() {
        val provider = prefs.getString("provider", "claude") ?: "claude"
        val keyName = when (provider) { "openai" -> "openai_key"; "gemini" -> "gemini_key"; else -> "claude_key" }
        val key = readSecret(keyName).ifBlank { if (provider == "claude") prefs.getString("key", "") ?: "" else "" }
        if (key.isBlank()) { setStatus("Isi API key AI yang dipilih di Atur dulu.", true); showSettings(); return }

        setStatus("Membaca form…")
        web.evaluateJavascript("window.FormPintar ? FormPintar.scan() : null") { raw ->
            val str = try { JSONTokener(raw).nextValue() as? String } catch (e: Exception) { null }
            if (str == null) { setStatus("Buka halaman Google Form dulu.", true); return@evaluateJavascript }

            val all = JSONArray(str)
            val send = JSONArray()
            for (i in 0 until all.length()) {
                val q = all.getJSONObject(i)
                if (q.getString("type") == "unsupported") continue
                send.put(JSONObject()
                    .put("id", q.getInt("id"))
                    .put("type", q.getString("type"))
                    .put("question", q.getString("question"))
                    .put("options", q.optJSONArray("options") ?: JSONArray()))
            }
            if (send.length() == 0) { setStatus("Tidak ada pertanyaan yang bisa dibaca di halaman ini.", true); return@evaluateJavascript }
            val skipped = all.length() - send.length()

            setStatus("Menjawab ${send.length()} pertanyaan…")
            solveBtn.isEnabled = false
            val model = when (provider) {
                "openai" -> prefs.getString("openai_model", "gpt-4.1-mini")!!
                "gemini" -> prefs.getString("gemini_model", "gemini-2.5-flash")!!
                else -> prefs.getString("claude_model", "claude-sonnet-4-5")!!
            }
            val ctx = prefs.getString("ctx", "")!!
            thread {
                try {
                    val res = when (provider) {
                        "openai" -> callOpenAi(key, model, ctx, send)
                        "gemini" -> callGemini(key, model, ctx, send)
                        else -> callClaude(key, model, ctx, send)
                    }
                    runOnUiThread { answers = res; review(all, res, skipped) }
                } catch (e: Exception) {
                    runOnUiThread { setStatus(e.message ?: "Gagal menghubungi layanan AI.", true) }
                } finally {
                    runOnUiThread { solveBtn.isEnabled = true }
                }
            }
        }
    }

    private fun review(all: JSONArray, res: JSONArray, skipped: Int) {
        val sb = StringBuilder()
        for (i in 0 until res.length()) {
            val a = res.getJSONObject(i)
            var question = ""
            for (j in 0 until all.length()) {
                val q = all.getJSONObject(j)
                if (q.getInt("id") == a.optInt("id", -1)) question = q.getString("question")
            }
            val raw = a.opt("answer")
            val ans = if (raw is JSONArray) (0 until raw.length()).joinToString(", ") { raw.getString(it) } else raw?.toString() ?: ""
            sb.append(question).append("\n→ ").append(ans.ifBlank { "(dikosongkan)" }).append("\n")
            val reason = a.optString("reason")
            if (reason.isNotBlank()) sb.append(reason).append("\n")
            sb.append("\n")
        }
        val tv = TextView(this).apply { text = sb.toString().trim(); setPadding(dp(20), dp(12), dp(20), dp(12)) }
        setStatus("${res.length()} jawaban siap" + (if (skipped > 0) ", $skipped dilewati" else "") + ".")
        AlertDialog.Builder(this)
            .setTitle("Periksa jawaban")
            .setView(ScrollView(this).apply { addView(tv) })
            .setPositiveButton("Isi ke form") { _, _ ->
                setStatus("Mengisi form…")
                web.evaluateJavascript("FormPintar.fill($answers)", null)
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    inner class Bridge {
        @JavascriptInterface
        fun onFilled(done: Int, failed: Int) {
            runOnUiThread {
                setStatus("$done terisi" + (if (failed > 0) ", $failed gagal (isi manual)" else "") +
                    ". Periksa lalu tekan Kirim sendiri.")
            }
        }
    }

    // ---------- Claude API ----------

    private fun extractJsonArray(text: String): JSONArray {
        val cleaned = text.replace(Regex("^```(?:json)?\\s*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s*```$"), "").trim()
        val match = Regex("\\[[\\s\\S]*\\]").find(cleaned)
            ?: throw Exception("Jawaban AI tidak berupa JSON yang valid. Coba model lain.")
        return JSONArray(match.value)
    }

    private fun callOpenAi(key: String, model: String, ctx: String, qs: JSONArray): JSONArray {
        val user = (if (ctx.isNotBlank()) "Konteks:\n$ctx\n\n" else "") + "Pertanyaan:\n$qs"
        val body = JSONObject().put("model", model.ifBlank { "gpt-4.1-mini" })
            .put("temperature", 0.2).put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", SYSTEM))
                .put(JSONObject().put("role", "user").put("content", user)))
        val response = httpPost("https://api.openai.com/v1/chat/completions", key, body, "Bearer")
        val content = JSONObject(response).getJSONArray("choices").getJSONObject(0)
            .getJSONObject("message").getString("content")
        return extractJsonArray(content)
    }

    private fun callGemini(key: String, model: String, ctx: String, qs: JSONArray): JSONArray {
        val user = SYSTEM + "\n\n" + (if (ctx.isNotBlank()) "Konteks:\n$ctx\n\n" else "") + "Pertanyaan:\n$qs"
        val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("parts",
            JSONArray().put(JSONObject().put("text", user)))))
            .put("generationConfig", JSONObject().put("temperature", 0.2))
        val url = "https://generativelanguage.googleapis.com/v1beta/models/${model.ifBlank { "gemini-2.5-flash" }}:generateContent?key=${java.net.URLEncoder.encode(key, "UTF-8")}"
        val response = httpPost(url, "", body, "")
        val content = JSONObject(response).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
        return extractJsonArray(content)
    }

    private fun httpPost(endpoint: String, key: String, body: JSONObject, authMode: String): String {
        val c = URL(endpoint).openConnection() as HttpURLConnection
        c.requestMethod = "POST"; c.connectTimeout = 20000; c.readTimeout = 90000; c.doOutput = true
        c.setRequestProperty("content-type", "application/json")
        if (authMode == "Bearer") c.setRequestProperty("Authorization", "Bearer $key")
        if (authMode == "x-api-key") c.setRequestProperty("x-api-key", key)
        c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
        val code = c.responseCode
        val response = (if (code in 200..299) c.inputStream else c.errorStream).bufferedReader().use { it.readText() }
        if (code !in 200..299) throw Exception("API $code: ${response.take(220)}")
        return response
    }

    private fun callClaude(key: String, model: String, ctx: String, qs: JSONArray): JSONArray {
        val user = (if (ctx.isNotBlank()) "Konteks:\n$ctx\n\n" else "") + "Pertanyaan:\n$qs"
        val body = JSONObject()
            .put("model", model.ifBlank { "claude-sonnet-5-5" })
            .put("max_tokens", 4000)
            .put("system", SYSTEM)
            .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", user)))

        val c = URL("https://api.anthropic.com/v1/messages").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.connectTimeout = 20000
        c.readTimeout = 90000
        c.doOutput = true
        c.setRequestProperty("content-type", "application/json")
        c.setRequestProperty("x-api-key", key)
        c.setRequestProperty("anthropic-version", "2023-06-01")
        c.outputStream.use { it.write(body.toString().toByteArray()) }

        val code = c.responseCode
        val text = (if (code in 200..299) c.inputStream else c.errorStream).bufferedReader().use { it.readText() }
        if (code !in 200..299) throw Exception("API $code: ${text.take(160)}")

        val content = JSONObject(text).getJSONArray("content")
        val sb = StringBuilder()
        for (i in 0 until content.length()) {
            val b = content.getJSONObject(i)
            if (b.optString("type") == "text") sb.append(b.getString("text"))
        }
        val m = Regex("\\[[\\s\\S]*\\]").find(sb) ?: throw Exception("Jawaban AI tidak bisa dibaca. Coba lagi.")
        return JSONArray(m.value)
    }

    companion object {
        private const val SYSTEM = """Kamu membantu mengisi formulir. Jawab setiap pertanyaan secara akurat dan ringkas, dalam bahasa yang sama dengan pertanyaannya.
Aturan jawaban:
- type "radio" atau "dropdown": answer = satu string, persis salah satu dari options.
- type "checkbox": answer = array string, masing-masing persis dari options.
- type "text": answer = string singkat dan langsung ke inti.
- Pakai "Konteks" dari pengguna bila ada. Jangan mengarang data pribadi yang tidak diberikan; untuk itu isi answer dengan "" dan jelaskan di reason.
Balas HANYA dengan array JSON tanpa teks lain: [{"id": 0, "answer": ..., "reason": "maks 12 kata"}]"""
    }
}
