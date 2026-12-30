package com.livecaption.ke

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/** 번역 엔진: Google(무료) / DeepL / OpenAI 호환. 네트워크 스레드에서 호출 */
class Translator(private val p: Prefs) {
    companion object {
        @Volatile private var googleIndex = 0
        private val googleUrls = listOf(
            "https://translate.google.com/translate_a/single?client=gtx&dt=t&sl=%s&tl=%s&q=%s",
            "https://clients5.google.com/translate_a/t?client=dict-chrome-ex&sl=%s&tl=%s&q=%s",
            "https://translate.googleapis.com/translate_a/single?client=gtx&dt=t&sl=%s&tl=%s&q=%s",
        )
        private const val UA = "Mozilla/5.0 (Linux; Android 15) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0 Mobile Safari/537.36"

        fun request(url: String, method: String = "GET", headers: Map<String, String> = emptyMap(), body: ByteArray? = null, timeoutMs: Int = 8000): String {
            val c = URL(url).openConnection() as HttpURLConnection
            c.requestMethod = method
            c.connectTimeout = 6000
            c.readTimeout = timeoutMs
            c.setRequestProperty("User-Agent", UA)
            headers.forEach { (k, v) -> c.setRequestProperty(k, v) }
            if (body != null) {
                c.doOutput = true
                c.outputStream.use { it.write(body) }
            }
            val code = c.responseCode
            if (code !in 200..299) {
                val msg = try { c.errorStream?.bufferedReader()?.use { it.readText() }?.let { JSONObject(it).optJSONObject("error")?.optString("message") } } catch (_: Exception) { null }
                c.disconnect()
                throw Exception("HTTP $code" + (if (!msg.isNullOrBlank()) " ($msg)" else ""))
            }
            return c.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        }
    }

    private val ctx: Context get() = p.context

    /** [engine]: Google / DeepL / OpenAI. [context]: 앞 문장(번역하지 않음, 맥락용) */
    fun translate(text: String, from: String, to: String, engine: String = p.engine, context: String = ""): String {
        if (text.isBlank()) return ""
        return when (engine) {
            "DeepL" -> deepl(text, from, to, context)
            "OpenAI" -> openai(text, from, to, context)
            else -> google(text, from, to)
        }
    }

    private fun google(text: String, from: String, to: String): String {
        var last: Exception? = null
        repeat(googleUrls.size) {
            val idx = googleIndex % googleUrls.size
            val url = String.format(googleUrls[idx], from, to, URLEncoder.encode(text, "UTF-8"))
            try {
                return parseGoogle(request(url))
            } catch (e: Exception) {
                last = e
                googleIndex = idx + 1
            }
        }
        throw last ?: Exception("번역 실패")
    }

    private fun parseGoogle(body: String): String {
        val arr = JSONArray(body)
        if (arr.length() == 0) return ""
        val first = arr.get(0)
        if (first is String) return first
        if (first !is JSONArray || first.length() == 0) return ""
        if (first.get(0) is String) return first.getString(0)
        val sb = StringBuilder()
        for (i in 0 until first.length()) {
            val seg = first.optJSONArray(i) ?: continue
            if (seg.length() > 0 && seg.get(0) is String) sb.append(seg.getString(0))
        }
        return sb.toString()
    }

    private fun deepl(text: String, from: String, to: String, context: String): String {
        val key = p.deeplKey.trim()
        if (key.isEmpty()) throw Exception("DeepL API 키를 설정하세요")
        val host = if (key.endsWith(":fx")) "https://api-free.deepl.com" else "https://api.deepl.com"
        var form = "text=" + URLEncoder.encode(text, "UTF-8") +
                "&source_lang=" + from.uppercase() +
                "&target_lang=" + (if (to == "en") "EN-US" else "KO")
        if (context.isNotBlank()) form += "&context=" + URLEncoder.encode(context, "UTF-8")
        val body = request("$host/v2/translate", "POST",
            mapOf("Authorization" to "DeepL-Auth-Key $key", "Content-Type" to "application/x-www-form-urlencoded"), form.toByteArray())
        return JSONObject(body).getJSONArray("translations").getJSONObject(0).getString("text")
    }

    private fun openai(text: String, from: String, to: String, context: String): String {
        val base = p.openaiBase.trim().trimEnd('/').ifEmpty { "https://api.openai.com/v1" }
        val fromName = if (from == "ko") "Korean" else "English"
        val toName = if (to == "ko") "Korean" else "English"
        val sys = StringBuilder()
        sys.append("You are a professional real-time subtitle translator. Translate the $fromName speech-recognition transcript into natural, fluent $toName subtitles. ")
        sys.append("The transcript may contain recognition errors or be an incomplete sentence: infer the intended meaning from context, keep it concise, and do not add explanations. ")
        sys.append("Output only the translation.")
        val glossary = p.glossary.lines().map { it.trim() }.filter { it.contains('=') }
        if (glossary.isNotEmpty()) sys.append("\nGlossary (source = target), always use these:\n").append(glossary.joinToString("\n"))
        val user = if (context.isNotBlank()) "Previous sentences (context only, do not translate):\n$context\n\nTranslate this:\n$text" else text
        val model = p.openaiModel.trim().ifEmpty { "gpt-4.1-mini" }
        val payload = JSONObject()
            .put("model", model)
            .put("messages", JSONArray()
                .put(JSONObject().put("role", "system").put("content", sys.toString()))
                .put(JSONObject().put("role", "user").put("content", user)))
        // gpt-5 계열은 추론 모델: 지연을 줄이기 위해 추론을 최소화하고, temperature는 지원하지 않음
        if (Regex("^gpt-5(-mini|-nano)?$").matches(model)) payload.put("reasoning_effort", "minimal")
        else if (!model.startsWith("gpt-5") && !model.startsWith("o")) payload.put("temperature", 0)
        val headers = mutableMapOf("Content-Type" to "application/json")
        if (p.openaiKey.isNotBlank()) headers["Authorization"] = "Bearer " + p.openaiKey.trim()
        val body = request("$base/chat/completions", "POST", headers, payload.toString().toByteArray())
        val json = JSONObject(body)
        json.optJSONObject("usage")?.let { Usage.addText(ctx, model, it.optInt("prompt_tokens"), it.optInt("completion_tokens")) }
        return json.getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content").trim()
    }
}
