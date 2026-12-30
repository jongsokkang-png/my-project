package com.cellcalc.app.data

import android.content.Context
import com.cellcalc.app.core.Currencies
import com.cellcalc.app.core.PercentMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.math.BigDecimal
import java.net.HttpURLConnection
import java.net.URL

data class HistoryEntry(
    val id: Int,
    val expression: String,
    /** 정확한 결과값 (BigDecimal 문자열) */
    val result: String,
    val timestamp: Long,
    val memo: String = "",
)

/** 계산 기록. SharedPreferences 에 JSON 으로 저장한다. */
class HistoryRepository(context: Context) {
    private val prefs = context.getSharedPreferences("history", Context.MODE_PRIVATE)

    fun load(): List<HistoryEntry> {
        val json = prefs.getString(KEY, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(json)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                HistoryEntry(o.getInt("id"), o.getString("e"), o.getString("r"), o.getLong("t"), o.optString("m", ""))
            }
        }.getOrDefault(emptyList())
    }

    fun save(list: List<HistoryEntry>) {
        val arr = JSONArray()
        list.take(MAX).forEach {
            arr.put(JSONObject().put("id", it.id).put("e", it.expression).put("r", it.result).put("t", it.timestamp).put("m", it.memo))
        }
        prefs.edit().putString(KEY, arr.toString()).apply()
    }

    fun nextId(): Int {
        val id = prefs.getInt(KEY_NEXT, 1)
        prefs.edit().putInt(KEY_NEXT, id + 1).apply()
        return id
    }

    companion object {
        private const val KEY = "entries"
        private const val KEY_NEXT = "next_id"
        const val MAX = 1000
    }
}

data class Settings(
    /** null = 자동 */
    val decimals: Int? = null,
    val percentMode: PercentMode = PercentMode.EXCEL,
    val grouping: Boolean = true,
    val haptics: Boolean = true,
)

class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    fun load() = Settings(
        decimals = prefs.getInt("decimals", -1).takeIf { it >= 0 },
        percentMode = runCatching { PercentMode.valueOf(prefs.getString("percent", null)!!) }.getOrDefault(PercentMode.EXCEL),
        grouping = prefs.getBoolean("grouping", true),
        haptics = prefs.getBoolean("haptics", true),
    )

    fun save(s: Settings) {
        prefs.edit()
            .putInt("decimals", s.decimals ?: -1)
            .putString("percent", s.percentMode.name)
            .putBoolean("grouping", s.grouping)
            .putBoolean("haptics", s.haptics)
            .apply()
    }
}

/** 1 USD 기준 환율표. */
data class RateTable(
    val rates: Map<String, BigDecimal>,
    val updatedAt: Long,
    val offline: Boolean,
)

/**
 * 환율 정보. 무료 공개 API(open.er-api.com, 하루 1회 갱신)를 사용하고,
 * 마지막으로 받은 값을 저장해 두었다가 오프라인일 때 사용한다.
 */
class ExchangeRepository(context: Context) {
    private val prefs = context.getSharedPreferences("exchange", Context.MODE_PRIVATE)

    fun cached(): RateTable {
        val json = prefs.getString("rates", null)
        if (json != null) {
            runCatching { return RateTable(parseRates(JSONObject(json)), prefs.getLong("updated", 0), offline = false) }
        }
        return RateTable(Currencies.fallbackRates(), 0, offline = true)
    }

    suspend fun fetch(): RateTable = withContext(Dispatchers.IO) {
        val conn = URL(API_URL).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(body)
            if (root.optString("result") != "success") error("환율 서버 응답 오류")
            val ratesJson = root.getJSONObject("rates")
            val updated = root.optLong("time_last_update_unix", System.currentTimeMillis() / 1000) * 1000
            prefs.edit().putString("rates", ratesJson.toString()).putLong("updated", updated)
                .putLong("fetched", System.currentTimeMillis()).apply()
            RateTable(parseRates(ratesJson), updated, offline = false)
        } finally {
            conn.disconnect()
        }
    }

    /** 마지막으로 내려받은 지 오래되었으면 true */
    fun isStale(): Boolean = System.currentTimeMillis() - prefs.getLong("fetched", 0) > 3 * 60 * 60 * 1000L

    var baseCode: String
        get() = prefs.getString("base", "USD") ?: "USD"
        set(v) = prefs.edit().putString("base", v).apply()

    var favorites: Set<String>
        get() = prefs.getStringSet("favorites", null) ?: setOf("KRW", "USD", "JPY", "EUR", "CNY")
        set(v) = prefs.edit().putStringSet("favorites", v).apply()

    private fun parseRates(o: JSONObject): Map<String, BigDecimal> {
        val map = HashMap<String, BigDecimal>()
        for (key in o.keys()) map[key] = BigDecimal(o.get(key).toString())
        return map
    }

    companion object {
        private const val API_URL = "https://open.er-api.com/v6/latest/USD"
    }
}
