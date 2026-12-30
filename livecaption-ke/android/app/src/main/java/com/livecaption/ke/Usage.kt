package com.livecaption.ke

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * OpenAI API 사용량과 예상 요금(USD)을 월별로 누적한다.
 * 가격은 OpenAI 공식 가격표(2026-10 기준, 1M 토큰당 / 분당) 값이며 실제 청구액과 다를 수 있다.
 */
object Usage {
    // 모델: (입력 $/1M, 출력 $/1M)
    private val textPrices = mapOf(
        "gpt-4o-mini" to (0.15 to 0.60),
        "gpt-4.1-nano" to (0.10 to 0.40),
        "gpt-4.1-mini" to (0.40 to 1.60),
        "gpt-4.1" to (2.00 to 8.00),
        "gpt-5-nano" to (0.05 to 0.40),
        "gpt-5-mini" to (0.25 to 2.00),
        "gpt-5" to (1.25 to 10.00),
        "gpt-5.4-nano" to (0.20 to 1.25),
        "gpt-5.4-mini" to (0.75 to 4.50),
        "gpt-5.6-luna" to (0.20 to 1.20),
    )
    // 음성 인식: $/분
    private val audioPrices = mapOf(
        "gpt-4o-mini-transcribe" to 0.003,
        "gpt-4o-transcribe" to 0.006,
        "whisper-1" to 0.006,
    )

    private fun month() = SimpleDateFormat("yyyyMM", Locale.US).format(Date())
    private fun sp(ctx: Context) = ctx.getSharedPreferences("usage", Context.MODE_PRIVATE)

    @Synchronized fun addText(ctx: Context, model: String, inTok: Int, outTok: Int) {
        val price = textPrices[model] ?: textPrices.entries.firstOrNull { model.startsWith(it.key) }?.value
        val cost = if (price != null) (inTok * price.first + outTok * price.second) / 1_000_000.0 else 0.0
        add(ctx, cost, inTok.toLong(), outTok.toLong(), 0.0, price == null)
    }

    @Synchronized fun addAudio(ctx: Context, model: String, seconds: Double) {
        val perMin = audioPrices[model] ?: 0.006
        add(ctx, seconds / 60.0 * perMin, 0, 0, seconds, false)
    }

    private fun add(ctx: Context, cost: Double, inTok: Long, outTok: Long, sec: Double, unknown: Boolean) {
        val s = sp(ctx)
        val m = month()
        val e = s.edit()
        if (s.getString("month", "") != m) { e.clear(); e.putString("month", m) }
        val base = if (s.getString("month", "") == m) s else null
        e.putFloat("cost", ((base?.getFloat("cost", 0f) ?: 0f) + cost.toFloat()))
        e.putLong("in", (base?.getLong("in", 0) ?: 0) + inTok)
        e.putLong("out", (base?.getLong("out", 0) ?: 0) + outTok)
        e.putFloat("sec", ((base?.getFloat("sec", 0f) ?: 0f) + sec.toFloat()))
        e.putLong("calls", (base?.getLong("calls", 0) ?: 0) + 1)
        if (unknown) e.putBoolean("unknown", true)
        e.apply()
    }

    fun summary(ctx: Context): String {
        val s = sp(ctx)
        if (s.getString("month", "") != month()) return "이번 달 OpenAI 사용량: 없음"
        val cost = s.getFloat("cost", 0f)
        val calls = s.getLong("calls", 0)
        val inTok = s.getLong("in", 0); val outTok = s.getLong("out", 0)
        val min = s.getFloat("sec", 0f) / 60f
        val unk = if (s.getBoolean("unknown", false)) " (가격표에 없는 모델 사용분 제외)" else ""
        return String.format(Locale.US, "이번 달 OpenAI 예상 요금: \$%.3f%s\n호출 %d회 · 번역 토큰 입력 %,d / 출력 %,d · 음성 인식 %.1f분", cost, unk, calls, inTok, outTok, min)
    }

    fun reset(ctx: Context) { sp(ctx).edit().clear().apply() }
}
