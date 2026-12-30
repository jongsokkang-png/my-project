package com.livecaption.ke

import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** OpenAI 음성 인식(/audio/transcriptions)으로 한 문장 분량의 오디오를 정밀하게 다시 인식한다. */
class Transcriber(private val p: Prefs) {

    fun transcribe(pcm: ShortArray, len: Int, sampleRate: Int, lang: String, prompt: String): String {
        val key = p.openaiKey.trim()
        if (key.isEmpty()) throw Exception("OpenAI API 키를 설정하세요")
        val base = p.openaiBase.trim().trimEnd('/').ifEmpty { "https://api.openai.com/v1" }
        val model = p.transcribeModel.ifEmpty { "gpt-4o-mini-transcribe" }
        val boundary = "----lcke" + System.nanoTime()
        val out = ByteArrayOutputStream()
        fun field(name: String, value: String) {
            out.write("--$boundary\r\nContent-Disposition: form-data; name=\"$name\"\r\n\r\n$value\r\n".toByteArray(Charsets.UTF_8))
        }
        field("model", model)
        field("language", lang)
        field("response_format", "json")
        if (prompt.isNotBlank()) field("prompt", prompt)
        out.write("--$boundary\r\nContent-Disposition: form-data; name=\"file\"; filename=\"speech.wav\"\r\nContent-Type: audio/wav\r\n\r\n".toByteArray())
        out.write(wav(pcm, len, sampleRate))
        out.write("\r\n--$boundary--\r\n".toByteArray())
        val body = Translator.request("$base/audio/transcriptions", "POST",
            mapOf("Authorization" to "Bearer $key", "Content-Type" to "multipart/form-data; boundary=$boundary"),
            out.toByteArray(), timeoutMs = 20000)
        Usage.addAudio(p.context, model, len.toDouble() / sampleRate)
        return JSONObject(body).optString("text").trim()
    }

    private fun wav(pcm: ShortArray, len: Int, rate: Int): ByteArray {
        val dataLen = len * 2
        val b = ByteBuffer.allocate(44 + dataLen).order(ByteOrder.LITTLE_ENDIAN)
        b.put("RIFF".toByteArray()); b.putInt(36 + dataLen); b.put("WAVE".toByteArray())
        b.put("fmt ".toByteArray()); b.putInt(16); b.putShort(1); b.putShort(1)
        b.putInt(rate); b.putInt(rate * 2); b.putShort(2); b.putShort(16)
        b.put("data".toByteArray()); b.putInt(dataLen)
        for (i in 0 until len) b.putShort(pcm[i])
        return b.array()
    }
}
