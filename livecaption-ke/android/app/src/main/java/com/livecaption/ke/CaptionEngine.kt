package com.livecaption.ke

import android.os.Handler
import android.os.Looper
import java.util.concurrent.Executors

/**
 * 음성 인식 결과(확정 문장 + 진행 중 문장)를 받아 문장별 번역을 캐시하고 이어 붙인다.
 * 확정된 문장은 번역이 바뀌지 않으므로 번역 자막이 깜빡이지 않는다. 메인 스레드에서만 호출.
 *
 * 하이브리드 번역: 진행 중 문장은 빠른 무료 Google, 확정 문장은 앞 문장 맥락을 넣어 OpenAI로 번역.
 */
class CaptionEngine(
    private val p: Prefs,
    private val onUpdate: (source: String, translation: String) -> Unit,
    private val onError: (String) -> Unit,
) {
    private class Final(val id: Int, var text: String, val log: CaptionLog.Entry)

    private val main = Handler(Looper.getMainLooper())
    private val exec = Executors.newFixedThreadPool(3)
    private val translator = Translator(p)
    private val finals = ArrayDeque<Final>()
    private var nextId = 1
    private var partial = ""
    private val cache = HashMap<String, String>()
    private val prefixMap = HashMap<String, String>()
    private val pending = HashSet<String>()
    private val failedUntil = HashMap<String, Long>()
    private var partialInFlight = false
    private var lastPartialReq = 0L
    private var generation = 0

    fun onPartial(text: String) {
        if (text == partial) return
        partial = text
        process()
    }

    /** 확정 문장 추가. 나중에 [replaceFinal]로 고칠 수 있도록 id를 돌려준다 (빈 문장이면 0). */
    fun onFinal(text: String): Int {
        val t = format(text)
        partial = ""
        if (t.isEmpty()) { process(); return 0 }
        val f = Final(nextId++, t, CaptionLog.add(t))
        finals.addLast(f)
        while (finals.size > 6) finals.removeFirst()
        process()
        return f.id
    }

    /** 클라우드 재인식 결과로 확정 문장을 교체 */
    fun replaceFinal(id: Int, text: String) {
        val t = format(text)
        if (t.isEmpty()) return
        val f = finals.firstOrNull { it.id == id } ?: return
        if (f.text == t) return
        f.text = t
        CaptionLog.setSource(f.log, t)
        process()
    }

    /** 최근 확정 문장 (클라우드 인식 프롬프트용) */
    fun recentText(maxChars: Int = 200): String = finals.joinToString(" ") { it.text }.takeLast(maxChars)

    fun reset() {
        generation++
        finals.clear(); partial = ""
        pending.clear(); partialInFlight = false; lastPartialReq = 0
        process()
    }

    fun refresh() {
        generation++
        pending.clear(); partialInFlight = false; lastPartialReq = 0
        process()
    }

    fun tick() { if (partial.isNotEmpty()) process() }

    fun shutdown() { exec.shutdownNow() }

    /** 확정 문장: 영어는 첫 글자 대문자, 끝에 마침표를 붙여 가독성과 번역 품질을 높인다 */
    private fun format(text: String): String {
        var t = text.trim().replace(Regex("\\s+"), " ")
        if (t.isEmpty()) return t
        if (p.sourceLang == "en") t = t.replaceFirstChar { it.uppercase() }.replace(Regex("\\bi\\b"), "I")
        if (t.last() !in ".?!") t += "."
        return t
    }

    private fun prefixKey(seg: String): String {
        val n = seg.lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")
        return p.sourceLang + ":" + n.take(10)
    }

    private fun engineFor(partial: Boolean): String =
        if (p.engine == "Hybrid") (if (partial) "Google" else "OpenAI") else p.engine

    private fun process() {
        val from = p.sourceLang
        val to = p.targetLang
        val parts = ArrayList<String>()
        val sources = ArrayList<String>()
        val list = finals.toList()
        val hasPartial = partial.isNotBlank()
        val count = list.size + if (hasPartial) 1 else 0
        for (i in 0 until count) {
            val isPartial = hasPartial && i == count - 1
            val seg = if (isPartial) partial else list[i].text
            sources.add(seg)
            val engine = engineFor(isPartial)
            val key = "$from>$to:$engine:${p.openaiModel}:$seg"
            val cached = cache[key]
            if (cached != null) {
                parts.add(cached)
                if (!isPartial) CaptionLog.setTranslation(list[i].log, cached)
            } else {
                if (p.displayMode != 2) {
                    // 맥락: 이 문장 앞의 확정 문장 최대 3개
                    val ctx = list.subList(maxOf(0, minOf(i, list.size) - 3), minOf(i, list.size)).joinToString(" ") { it.text }
                    if (isPartial) requestPartial(seg, key, from, to, engine, ctx)
                    else requestFull(seg, key, from, to, engine, ctx, list[i].log)
                }
                prefixMap[prefixKey(seg)]?.let { parts.add(it) }
            }
        }
        onUpdate(sources.joinToString(" "), parts.joinToString(" "))
    }

    private fun requestFull(seg: String, key: String, from: String, to: String, engine: String, ctx: String, log: CaptionLog.Entry) {
        if (key in pending) return
        if ((failedUntil[key] ?: 0L) > System.currentTimeMillis()) return
        pending.add(key)
        run(seg, key, from, to, engine, ctx, false, log)
    }

    private fun requestPartial(seg: String, key: String, from: String, to: String, engine: String, ctx: String) {
        if (partialInFlight || key in pending) return
        if (System.currentTimeMillis() - lastPartialReq < p.intervalMs) return
        partialInFlight = true
        lastPartialReq = System.currentTimeMillis()
        pending.add(key)
        run(seg, key, from, to, engine, ctx, true, null)
    }

    private fun run(seg: String, key: String, from: String, to: String, engine: String, ctx: String, partialReq: Boolean, log: CaptionLog.Entry?) {
        val gen = generation
        exec.execute {
            var res: String? = null
            var err: String? = null
            try { res = translator.translate(seg, from, to, engine, ctx) } catch (e: Exception) { err = e.message ?: e.toString() }
            val result = res
            main.post {
                if (gen != generation) return@post
                pending.remove(key)
                if (partialReq) partialInFlight = false
                if (result != null) {
                    if (cache.size > 3000) cache.clear()
                    if (prefixMap.size > 3000) prefixMap.clear()
                    cache[key] = result
                    prefixMap[prefixKey(seg)] = result
                    if (log != null) CaptionLog.setTranslation(log, result)
                    onError("")
                } else {
                    failedUntil[key] = System.currentTimeMillis() + 3000
                    if (partialReq) lastPartialReq = System.currentTimeMillis() + 2000
                    onError("번역 오류: $err")
                }
                process()
            }
        }
    }
}
