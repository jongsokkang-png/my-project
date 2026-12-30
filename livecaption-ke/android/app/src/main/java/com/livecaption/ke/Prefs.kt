package com.livecaption.ke

import android.content.Context

/** 앱 설정 (SharedPreferences) */
class Prefs(ctx: Context) {
    val context: Context = ctx.applicationContext
    private val sp = ctx.getSharedPreferences("settings", Context.MODE_PRIVATE)

    private fun str(k: String, d: String) = sp.getString(k, d) ?: d
    private fun put(k: String, v: Any) {
        val e = sp.edit()
        when (v) {
            is String -> e.putString(k, v)
            is Int -> e.putInt(k, v)
            is Float -> e.putFloat(k, v)
            is Boolean -> e.putBoolean(k, v)
        }
        e.apply()
    }

    var sourceLang: String get() = str("sourceLang", "en"); set(v) = put("sourceLang", v)
    val targetLang: String get() = if (sourceLang == "ko") "en" else "ko"
    var lines: Int get() = sp.getInt("lines", 2); set(v) = put("lines", v)
    var fontSp: Float get() = sp.getFloat("fontSp", 18f); set(v) = put("fontSp", v)
    var bgOpacity: Float get() = sp.getFloat("bgOpacity", 0.6f); set(v) = put("bgOpacity", v)
    var displayMode: Int get() = sp.getInt("displayMode", 0); set(v) = put("displayMode", v) // 0 원문+번역, 1 번역만, 2 원문만
    var useSystemAudio: Boolean get() = sp.getBoolean("useSystemAudio", true); set(v) = put("useSystemAudio", v)
    var useMic: Boolean get() = sp.getBoolean("useMic", false); set(v) = put("useMic", v)
    var engine: String get() = str("engine", "Google"); set(v) = put("engine", v)
    var deeplKey: String get() = str("deeplKey", ""); set(v) = put("deeplKey", v)
    var openaiBase: String get() = str("openaiBase", "https://api.openai.com/v1"); set(v) = put("openaiBase", v)
    var openaiKey: String get() = str("openaiKey", ""); set(v) = put("openaiKey", v)
    var openaiModel: String get() = str("openaiModel", "gpt-4.1-mini"); set(v) = put("openaiModel", v)
    var glossary: String get() = str("glossary", ""); set(v) = put("glossary", v)              // 줄마다 "원문=번역"
    var asrMode: String get() = str("asrMode", "local"); set(v) = put("asrMode", v)           // local / openai(확정 문장 재인식)
    var transcribeModel: String get() = str("transcribeModel", "gpt-4o-mini-transcribe"); set(v) = put("transcribeModel", v)
    var intervalMs: Int get() = sp.getInt("intervalMs", 600); set(v) = put("intervalMs", v)
    var srcColor: String get() = str("srcColor", "#FFFFFF"); set(v) = put("srcColor", v)
    var trColor: String get() = str("trColor", "#FFE873"); set(v) = put("trColor", v)
    var posX: Int get() = sp.getInt("posX", -1); set(v) = put("posX", v)
    var posY: Int get() = sp.getInt("posY", -1); set(v) = put("posY", v)
    var widthPx: Int get() = sp.getInt("widthPx", -1); set(v) = put("widthPx", v)

    // 자막 저장
    var autoSave: Boolean get() = sp.getBoolean("autoSave", true); set(v) = put("autoSave", v)
    var saveTreeUri: String get() = str("saveTreeUri", ""); set(v) = put("saveTreeUri", v)   // 비어 있으면 휴대폰 문서/LiveCaptionKE
    var saveTreeName: String get() = str("saveTreeName", ""); set(v) = put("saveTreeName", v)
    var lastSaveAsUri: String get() = str("lastSaveAsUri", ""); set(v) = put("lastSaveAsUri", v)
}
