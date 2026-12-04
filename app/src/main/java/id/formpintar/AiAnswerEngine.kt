
package id.formpintar

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object AiAnswerEngine {

    private const val PREFS = "formpintar"

    private const val SYSTEM = """
Kamu adalah asisten untuk menganalisis formulir.

Tugas:
1. Identifikasi pertanyaan dan pilihan jawaban dari data halaman.
2. Cocokkan jawaban dengan pilihan yang tersedia.
3. Jangan mengarang informasi pribadi pengguna.
4. Jika informasi tidak tersedia, berikan jawaban kosong.
5. Jangan membuat jawaban untuk pertanyaan yang tidak terbaca.
6. Jangan pernah meminta atau melakukan pengiriman formulir.

Balas hanya dengan JSON:
{
  "answers": [
    {
      "question": "teks pertanyaan",
      "answer": "jawaban",
      "control": "teks pilihan yang cocok",
      "reason": "alasan singkat"
    }
  ],
  "notes": "catatan jika ada"
}
"""

    /**
     * Analisis harus dipanggil dari background thread.
     */
    fun analyze(
        context: Context,
        pageData: String
    ): JSONObject {

        if (pageData.isBlank()) {
            throw Exception("Data halaman masih kosong.")
        }

        val prefs = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)

        val provider = prefs.getString("provider", "openai")
            ?: "openai"

        val keyName = when (provider) {
            "gemini" -> "gemini_key"
            "claude" -> "claude_key"
            else -> "openai_key"
        }

        val key = prefs.getString(keyName, "").orEmpty()

        if (key.isBlank()) {
            throw Exception("API Key $provider belum diatur.")
        }

        val page = try {
            JSONObject(pageData)
        } catch (_: Exception) {
            throw Exception("Data halaman tidak valid.")
        }

        val content = page.optString("content", "")

        if (content.isBlank()) {
            throw Exception("Tidak ada teks halaman yang terbaca.")
        }

        val controls = page.optJSONArray("controls")
            ?: JSONArray()

        val safePage = JSONObject()
            .put("detected", page.optBoolean("detected"))
            .put("content", content.take(15000))
            .put("controls", limitArray(controls, 8000))

        val ctx = prefs.getString("ctx", "").orEmpty()

        val prompt = buildString {
            if (ctx.isNotBlank()) {
                append("Konteks tambahan:\n")
                append(ctx.take(5000))
                append("\n\n")
            }

            append("Data halaman formulir:\n")
            append(safePage.toString())
        }

        val model = prefs.getString("model", "").orEmpty()

        val response = when (provider) {
            "gemini" -> callGemini(key, model, prompt)
            "claude" -> callClaude(key, model, prompt)
            "openai" -> callOpenAI(key, model, prompt)
            else -> throw Exception("Penyedia AI tidak dikenal.")
        }

        return parseResult(response)
    }

    private fun limitArray(
        source: JSONArray,
        maxLength: Int
    ): JSONArray {
        val result = JSONArray()
        var used = 0

        for (i in 0 until source.length()) {
            val item = source.optJSONObject(i) ?: continue
            val value = item.toString()

            if (used + value.length > maxLength) break

            result.put(item)
            used += value.length
        }

        return result
    }

    private fun callOpenAI(
        key: String,
        model: String,
        prompt: String
    ): String {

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
                            .put("content", prompt)
                    )
            )

        val response = request(
            "https://api.openai.com/v1/chat/completions",
            key,
            body,
            "Bearer"
        )

        val json = JSONObject(response)

        return json.getJSONArray("choices")
            .getJSONObject(0)
            .getJSONObject("message")
            .optString("content", "")
    }

    private fun callGemini(
        key: String,
        model: String,
        prompt: String
    ): String {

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
                                JSONObject().put("text", prompt)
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

        val parts = JSONObject(response)
            .getJSONArray("candidates")
            .getJSONObject(0)
            .getJSONObject("content")
            .getJSONArray("parts")

        return buildString {
            for (i in 0 until parts.length()) {
                append(parts.optJSONObject(i)?.optString("text", "").orEmpty())
            }
        }
    }

    private fun callClaude(
        key: String,
        model: String,
        prompt: String
    ): String {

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
                        .put("content", prompt)
                )
            )

        val response = request(
            "https://api.anthropic.com/v1/messages",
            key,
            body,
            "Claude"
        )

        val parts = JSONObject(response)
            .getJSONArray("content")

        return buildString {
            for (i in 0 until parts.length()) {
                append(parts.optJSONObject(i)?.optString("text", "").orEmpty())
            }
        }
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

    private fun parseResult(raw: String): JSONObject {

        val cleaned = raw
            .replace("```json", "")
            .replace("```", "")
            .trim()

        val start = cleaned.indexOf('{')
        val end = cleaned.lastIndexOf('}')

        if (start < 0 || end <= start) {
            throw Exception("Format jawaban AI tidak valid.")
        }

        val result = JSONObject(
            cleaned.substring(start, end + 1)
        )

        val answers = result.optJSONArray("answers")
            ?: throw Exception("AI tidak memberikan daftar jawaban.")

        for (i in 0 until answers.length()) {
            val item = answers.optJSONObject(i)
                ?: throw Exception("Format jawaban nomor ${i + 1} salah.")

            if (!item.has("question") || !item.has("answer")) {
                throw Exception("Data jawaban nomor ${i + 1} tidak lengkap.")
            }
        }

        return result
    }
}
