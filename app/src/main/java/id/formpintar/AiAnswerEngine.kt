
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
Kamu adalah asisten analisis formulir dan pembelajaran.

Tugas:
1. Identifikasi pertanyaan berdasarkan data yang terbaca.
2. Periksa data questions, options, elements, dan controls.
3. Cocokkan jawaban dengan pilihan yang benar-benar tersedia.
4. Gunakan informasi tambahan dari pengguna jika tersedia.
5. Jangan mengarang informasi pribadi.
6. Jika jawaban tidak diketahui, gunakan string kosong.
7. Jangan membuat jawaban untuk pertanyaan yang tidak terbaca.
8. Jangan menganggap tombol navigasi sebagai pilihan jawaban.
9. Jangan menganggap hasil pengelompokan estimated sebagai data yang pasti.
10. Jika hubungan pertanyaan dan pilihan tidak jelas, jelaskan dalam reason.
11. Jangan pernah mengirim atau menekan tombol kirim formulir.

Balas hanya dengan JSON:
{
  "answers": [
    {
      "question": "teks pertanyaan",
      "answer": "jawaban",
      "control": "teks pilihan yang cocok",
      "reason": "alasan singkat",
      "confidence": "high, medium, atau low"
    }
  ],
  "notes": "catatan jika ada"
}
"""

    fun analyze(
        context: Context,
        pageData: String
    ): JSONObject {

        if (pageData.isBlank()) {
            throw Exception("Data halaman masih kosong.")
        }

        val page = try {
            JSONObject(pageData)
        } catch (_: Exception) {
            throw Exception("Data halaman tidak valid.")
        }

        if (!page.optBoolean("detected", false)) {
            throw Exception("Halaman belum terdeteksi sebagai Google Form.")
        }

        val content = page.optString("content", "")

        if (content.isBlank()) {
            throw Exception("Tidak ada teks halaman yang terbaca.")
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

        val safePage = JSONObject()
            .put("content", content.take(15000))
            .put(
                "questions",
                limitArray(page.optJSONArray("questions"), 12000)
            )
            .put(
                "elements",
                limitArray(page.optJSONArray("elements"), 12000)
            )
            .put(
                "controls",
                limitArray(page.optJSONArray("controls"), 10000)
            )
            .put(
                "buttons",
                limitArray(page.optJSONArray("buttons"), 4000)
            )

        val ctx = prefs.getString("ctx", "").orEmpty()

        val prompt = buildString {
            if (ctx.isNotBlank()) {
                append("Konteks tambahan:\n")
                append(ctx.take(5000))
                append("\n\n")
            }

            append("Data halaman Google Form:\n")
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
        source: JSONArray?,
        maxLength: Int
    ): JSONArray {

        val result = JSONArray()
        if (source == null) return result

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
            .put("model", model.ifBlank { "gpt-4o-mini" })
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

        return JSONObject(response)
            .getJSONArray("choices")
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
                append(
                    parts.optJSONObject(i)
                        ?.optString("text", "")
                        .orEmpty()
                )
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
                append(
                    parts.optJSONObject(i)
                        ?.optString("text", "")
                        .orEmpty()
                )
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
                    connection.setRequestProperty("x-api-key", key)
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

        val result = try {
            JSONObject(cleaned.substring(start, end + 1))
        } catch (_: Exception) {
            throw Exception("JSON hasil AI tidak dapat dibaca.")
        }

        val answers = result.optJSONArray("answers")
            ?: throw Exception("AI tidak memberikan daftar jawaban.")

        for (i in 0 until answers.length()) {
            val item = answers.optJSONObject(i)
                ?: throw Exception(
                    "Format jawaban nomor ${i + 1} salah."
                )

            if (!item.has("question") || !item.has("answer")) {
                throw Exception(
                    "Data jawaban nomor ${i + 1} tidak lengkap."
                )
            }

            item.put("question", item.optString("question"))
            item.put("answer", item.optString("answer"))
            item.put("control", item.optString("control"))
            item.put("reason", item.optString("reason"))
            item.put(
                "confidence",
                item.optString("confidence", "low")
            )
        }

        if (!result.has("notes")) {
            result.put("notes", "")
        }

        return result
    }
}
