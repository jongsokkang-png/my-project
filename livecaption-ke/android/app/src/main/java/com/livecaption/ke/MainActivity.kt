package com.livecaption.ke

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.media.projection.MediaProjectionConfig
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import kotlin.math.roundToInt

/** 설정 및 시작 화면 */
class MainActivity : Activity() {

    companion object {
        const val EXTRA_AUTOSTART = "autostart"
        private const val REQ_PROJECTION = 10
        private const val REQ_PERMS = 11
        private const val REQ_TREE = 12
    }

    private lateinit var p: Prefs
    private lateinit var rgLang: RadioGroup
    private lateinit var cbSys: CheckBox
    private lateinit var cbMic: CheckBox
    private lateinit var rgLines: RadioGroup
    private lateinit var rgMode: RadioGroup
    private lateinit var sbFont: SeekBar
    private lateinit var sbOpacity: SeekBar
    private lateinit var rgEngine: RadioGroup
    private lateinit var etDeepl: EditText
    private lateinit var etOaBase: EditText
    private lateinit var etOaKey: EditText
    private lateinit var etOaModel: EditText
    private lateinit var etGlossary: EditText
    private lateinit var rgAsr: RadioGroup
    private lateinit var rgTranscribe: RadioGroup
    private lateinit var tvUsage: TextView
    private lateinit var cbAutoSave: CheckBox
    private lateinit var tvSaveLoc: TextView
    private lateinit var btnStart: Button
    private lateinit var btnStop: Button
    private var pendingStart = false

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Prefs(this)
        buildUi()
        if (intent?.getBooleanExtra(EXTRA_AUTOSTART, false) == true) startFlow()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        loadUi()
        if (intent.getBooleanExtra(EXTRA_AUTOSTART, false)) startFlow()
    }

    override fun onResume() {
        super.onResume()
        updateButtons()
        if (::tvUsage.isInitialized) tvUsage.text = Usage.summary(this)
        if (pendingStart && Settings.canDrawOverlays(this)) { pendingStart = false; startFlow() }
    }

    // ---------------- UI ----------------
    private fun section(parent: LinearLayout, title: String) {
        val t = TextView(this)
        t.text = title
        t.textSize = 16f
        t.setTypeface(null, Typeface.BOLD)
        t.setPadding(0, dp(18), 0, dp(4))
        parent.addView(t)
    }

    private fun radioGroup(parent: LinearLayout, vararg labels: String, horizontal: Boolean = true): RadioGroup {
        val g = RadioGroup(this)
        g.orientation = if (horizontal) RadioGroup.HORIZONTAL else RadioGroup.VERTICAL
        labels.forEachIndexed { i, l ->
            val rb = RadioButton(this)
            rb.text = l
            rb.id = View.generateViewId()
            rb.tag = i
            rb.setPadding(0, 0, dp(12), 0)
            g.addView(rb)
        }
        parent.addView(g)
        return g
    }

    private fun RadioGroup.selectedIndex(): Int = (findViewById<RadioButton>(checkedRadioButtonId)?.tag as? Int) ?: 0
    private fun RadioGroup.select(i: Int) = check(getChildAt(i).id)

    private fun edit(parent: LinearLayout, hint: String, password: Boolean = false): EditText {
        val e = EditText(this)
        e.hint = hint
        e.isSingleLine = true
        if (password) e.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        parent.addView(e)
        return e
    }

    private fun seek(parent: LinearLayout, label: String, max: Int, fmt: (Int) -> String): SeekBar {
        val t = TextView(this)
        parent.addView(t)
        val s = SeekBar(this)
        s.max = max
        s.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar?, v: Int, fromUser: Boolean) { t.text = "$label: ${fmt(v)}" }
            override fun onStartTrackingTouch(sb: SeekBar?) {}
            override fun onStopTrackingTouch(sb: SeekBar?) {}
        })
        parent.addView(s)
        return s
    }

    private fun buildUi() {
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(22), dp(28), dp(22), dp(28))

        val title = TextView(this)
        title.text = "LiveCaption KE"
        title.textSize = 26f
        title.setTypeface(null, Typeface.BOLD)
        root.addView(title)
        val sub = TextView(this)
        sub.text = "영어 ↔ 한국어 실시간 자막 번역"
        sub.alpha = 0.7f
        root.addView(sub)

        section(root, "입력 → 출력 언어")
        rgLang = radioGroup(root, "영어 → 한국어", "한국어 → 영어")

        section(root, "오디오 입력")
        cbSys = CheckBox(this).apply { text = "시스템 오디오 (영상·앱에서 나오는 소리)" }
        cbMic = CheckBox(this).apply { text = "마이크 (주변 대화·회의)" }
        root.addView(cbSys); root.addView(cbMic)

        section(root, "자막 박스")
        rgLines = radioGroup(root, "2줄 고정", "3줄 고정")
        rgMode = radioGroup(root, "원문+번역", "번역만", "원문만")
        sbFont = seek(root, "글자 크기", 38) { "${it + 10}sp" }
        sbOpacity = seek(root, "배경 불투명도", 100) { "$it%" }

        section(root, "음성 인식 정확도")
        rgAsr = radioGroup(root,
            "오프라인 인식 (무료) — 한국어: Zipformer 고정밀 모델, 영어: Vosk",
            "오프라인 + OpenAI 정밀 재인식 (유료, 최고 정확도) — 문장이 끝나면 OpenAI가 다시 받아써서 교체",
            horizontal = false)
        rgTranscribe = radioGroup(root, "gpt-4o-mini-transcribe (\$0.18/시간)", "gpt-4o-transcribe (\$0.36/시간)", horizontal = false)

        section(root, "번역 엔진")
        rgEngine = radioGroup(root,
            "Google (무료)",
            "DeepL API (무료 키: 월 50만 자)",
            "OpenAI (모든 문장, 비용 큼)",
            "하이브리드 ★추천 — 진행 중 문장은 Google, 확정 문장은 OpenAI + 앞 문장 맥락",
            horizontal = false)
        etDeepl = edit(root, "DeepL API 키 (DeepL 선택 시)", true)
        etOaBase = edit(root, "OpenAI API 주소 (기본: https://api.openai.com/v1)")
        etOaKey = edit(root, "OpenAI API 키 (sk-...)", true)
        etOaModel = edit(root, "번역 모델 (추천 gpt-4.1-mini · 최저가 gpt-4o-mini)")
        etGlossary = EditText(this).apply {
            hint = "용어집 (선택): 한 줄에 하나씩  원문=번역\n예) 갤럭시=Galaxy\n예) KPI=핵심성과지표"
            minLines = 3
            isSingleLine = false
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        root.addView(etGlossary)
        tvUsage = TextView(this).apply { alpha = 0.85f; setPadding(0, dp(6), 0, dp(2)) }
        root.addView(tvUsage)
        root.addView(Button(this).apply {
            text = "사용량 기록 초기화"; isAllCaps = false
            setOnClickListener { Usage.reset(this@MainActivity); tvUsage.text = Usage.summary(this@MainActivity) }
        })

        section(root, "자막 저장")
        cbAutoSave = CheckBox(this).apply { text = "인식된 자막과 번역을 파일로 자동 저장 (10초마다)" }
        root.addView(cbAutoSave)
        tvSaveLoc = TextView(this).apply { alpha = 0.8f; setPadding(0, dp(4), 0, dp(4)) }
        root.addView(tvSaveLoc)
        val saveRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        saveRow.addView(Button(this).apply {
            text = "저장 폴더 선택"; isAllCaps = false
            setOnClickListener {
                @Suppress("DEPRECATION")
                startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).addFlags(
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION), REQ_TREE)
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        saveRow.addView(Button(this).apply {
            text = "기본 위치로"; isAllCaps = false
            setOnClickListener {
                if (p.saveTreeUri.isNotEmpty()) try {
                    contentResolver.releasePersistableUriPermission(Uri.parse(p.saveTreeUri), Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                } catch (_: Exception) {}
                p.saveTreeUri = ""; p.saveTreeName = ""; updateSaveLoc()
            }
        }, LinearLayout.LayoutParams(0, -2, 1f))
        root.addView(saveRow)
        root.addView(Button(this).apply {
            text = "자막 기록 보기 · 공유 (Google Drive / OneDrive)"; isAllCaps = false
            setOnClickListener { startActivity(Intent(this@MainActivity, HistoryActivity::class.java)) }
        })

        btnStart = Button(this)
        btnStart.textSize = 17f
        btnStart.setOnClickListener { startFlow() }
        root.addView(btnStart, LinearLayout.LayoutParams(-1, dp(56)).apply { topMargin = dp(24) })
        btnStop = Button(this)
        btnStop.text = "자막 중지"
        btnStop.setOnClickListener {
            startService(Intent(this, CaptionService::class.java).setAction(CaptionService.ACTION_STOP))
            btnStop.postDelayed({ updateButtons() }, 300)
        }
        root.addView(btnStop, LinearLayout.LayoutParams(-1, dp(52)).apply { topMargin = dp(6) })

        val help = TextView(this)
        help.alpha = 0.75f
        help.textSize = 13f
        help.setPadding(0, dp(20), 0, 0)
        help.text = "사용법\n" +
            "• '자막 시작'을 누르면 화면 위에 반투명 자막 창이 뜹니다.\n" +
            "• 시스템 오디오를 쓰려면 화면 공유(녹화) 허용 창에서 '시작'을 눌러 주세요. 오디오만 사용하며 화면은 저장하지 않습니다.\n" +
            "• 자막 창을 탭하면 도구 모음(언어 전환, 🔊 시스템 오디오, 🎤 마이크, 일시정지, 2줄/3줄, 표시 모드, 글자 크기, 투명도)이 나타납니다.\n" +
            "• 자막 창을 끌어서 이동하고, 오른쪽 아래 손잡이를 끌어 크기를 조절합니다 (세로로 끌면 글자 크기 변경).\n" +
            "• 자막은 자동으로 파일에 저장됩니다. 자막 창 도구 모음의 💾로 즉시 저장, 📋로 기록 보기.\n" +
            "• Google Drive·OneDrive에 넣으려면 '자막 기록 보기'에서 '공유'(Drive에 저장 / OneDrive 업로드) 또는 '다른 이름으로 저장'으로 원하는 폴더를 고르세요.\n" +
            "• 음성 인식은 휴대폰 안에서 오프라인으로 처리되고, 번역에만 인터넷을 사용합니다.\n" +
            "• 일부 앱(넷플릭스 등)은 소리 캡처를 막아 두어 시스템 오디오로 인식되지 않을 수 있습니다."
        root.addView(help)

        val scroll = ScrollView(this)
        scroll.addView(root)
        setContentView(scroll)
        loadUi()
    }

    private fun loadUi() {
        rgLang.select(if (p.sourceLang == "ko") 1 else 0)
        cbSys.isChecked = p.useSystemAudio
        cbMic.isChecked = p.useMic
        rgLines.select(if (p.lines == 3) 1 else 0)
        rgMode.select(p.displayMode)
        sbFont.progress = 0; sbFont.progress = (p.fontSp - 10f).roundToInt().coerceIn(0, 38)
        sbOpacity.progress = 1; sbOpacity.progress = (p.bgOpacity * 100).roundToInt()
        rgEngine.select(when (p.engine) { "DeepL" -> 1; "OpenAI" -> 2; "Hybrid" -> 3; else -> 0 })
        rgAsr.select(if (p.asrMode == "openai") 1 else 0)
        rgTranscribe.select(if (p.transcribeModel == "gpt-4o-transcribe") 1 else 0)
        etGlossary.setText(p.glossary)
        tvUsage.text = Usage.summary(this)
        etDeepl.setText(p.deeplKey)
        etOaBase.setText(p.openaiBase)
        etOaKey.setText(p.openaiKey)
        etOaModel.setText(p.openaiModel)
        cbAutoSave.isChecked = p.autoSave
        updateSaveLoc()
        updateButtons()
    }

    private fun updateSaveLoc() {
        tvSaveLoc.text = "저장 위치: " + if (p.saveTreeUri.isEmpty()) "휴대폰 내장 저장공간 › 문서(Documents) › LiveCaptionKE"
                                       else p.saveTreeName.ifEmpty { "선택한 폴더" }
    }

    private fun saveUi() {
        p.sourceLang = if (rgLang.selectedIndex() == 1) "ko" else "en"
        p.useSystemAudio = cbSys.isChecked
        p.useMic = cbMic.isChecked
        p.lines = if (rgLines.selectedIndex() == 1) 3 else 2
        p.displayMode = rgMode.selectedIndex()
        p.fontSp = (sbFont.progress + 10).toFloat()
        p.bgOpacity = sbOpacity.progress / 100f
        p.engine = when (rgEngine.selectedIndex()) { 1 -> "DeepL"; 2 -> "OpenAI"; 3 -> "Hybrid"; else -> "Google" }
        p.asrMode = if (rgAsr.selectedIndex() == 1) "openai" else "local"
        p.transcribeModel = if (rgTranscribe.selectedIndex() == 1) "gpt-4o-transcribe" else "gpt-4o-mini-transcribe"
        p.glossary = etGlossary.text.toString()
        p.deeplKey = etDeepl.text.toString().trim()
        p.openaiBase = etOaBase.text.toString().trim()
        p.openaiKey = etOaKey.text.toString().trim()
        p.openaiModel = etOaModel.text.toString().trim()
        p.autoSave = cbAutoSave.isChecked
    }

    private fun updateButtons() {
        if (!::btnStart.isInitialized) return
        btnStart.text = if (CaptionService.running) "설정 적용" else "자막 시작"
        btnStop.isEnabled = CaptionService.running
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    // ---------------- 시작 절차: 오버레이 권한 → 녹음/알림 권한 → 화면(오디오) 캡처 동의 → 서비스 ----------------
    private fun startFlow() {
        saveUi()
        if (!p.useSystemAudio && !p.useMic) { toast("시스템 오디오 또는 마이크 중 하나 이상을 선택하세요"); return }
        if ((p.engine == "OpenAI" || p.engine == "Hybrid" || p.asrMode == "openai") && p.openaiKey.isBlank()) {
            toast("OpenAI를 쓰려면 API 키를 입력하세요 (platform.openai.com › API keys)"); return
        }
        if (!ModelManager.allReady(this)) { askDownloadModels(); return }
        if (!Settings.canDrawOverlays(this)) {
            toast("'다른 앱 위에 표시' 권한을 허용한 뒤 돌아와 주세요")
            pendingStart = true
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        val need = ArrayList<String>()
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) need.add(Manifest.permission.RECORD_AUDIO)
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            need.add(Manifest.permission.POST_NOTIFICATIONS)
        if (need.isNotEmpty()) { requestPermissions(need.toTypedArray(), REQ_PERMS); return }

        if (p.useSystemAudio && !CaptionService.hasProjection) {
            val mpm = getSystemService(MediaProjectionManager::class.java)
            val i = if (Build.VERSION.SDK_INT >= 34) mpm.createScreenCaptureIntent(MediaProjectionConfig.createConfigForDefaultDisplay())
                    else mpm.createScreenCaptureIntent()
            @Suppress("DEPRECATION")
            startActivityForResult(i, REQ_PROJECTION)
            return
        }
        startCaptionService(null, 0)
    }

    // ---------------- 음성 모델 최초 다운로드 ----------------
    private var downloading = false

    private fun askDownloadModels() {
        if (downloading) return
        android.app.AlertDialog.Builder(this)
            .setTitle("음성 인식 모델 다운로드")
            .setMessage("처음 한 번만 음성 인식 모델(한국어 고정밀 + 영어, 약 ${ModelManager.missingMB(this)}MB)을 내려받습니다.\n" +
                    "Wi-Fi 연결을 권장합니다. 받은 뒤에는 인터넷 없이도 음성 인식이 됩니다.")
            .setPositiveButton("다운로드") { _, _ -> downloadModels() }
            .setNegativeButton("나중에", null)
            .show()
    }

    private fun downloadModels() {
        downloading = true
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(dp(24), dp(16), dp(24), dp(8)) }
        val label = TextView(this).apply { text = "준비 중..." }
        val bar = android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply { max = 1000 }
        box.addView(label); box.addView(bar)
        var cancelled = false
        val dlg = android.app.AlertDialog.Builder(this)
            .setTitle("음성 모델 다운로드 중")
            .setView(box)
            .setCancelable(false)
            .setNegativeButton("취소") { _, _ -> cancelled = true }
            .show()
        Thread {
            var error: String? = null
            try {
                ModelManager.downloadAll(this, { what, done, total ->
                    runOnUiThread {
                        bar.progress = if (total > 0) (done * 1000 / total).toInt() else 0
                        label.text = String.format("%s  %.0f / %.0f MB", what, done / 1e6, total / 1e6)
                    }
                }, { cancelled })
            } catch (e: Exception) { error = e.message ?: e.toString() }
            runOnUiThread {
                downloading = false
                try { dlg.dismiss() } catch (_: Exception) {}
                when {
                    error != null -> toast("다운로드 실패: $error\n다시 누르면 이어서 받습니다.")
                    ModelManager.allReady(this) -> { toast("음성 모델 준비 완료"); startFlow() }
                    else -> toast("다운로드를 취소했습니다. 다시 누르면 이어서 받습니다.")
                }
            }
        }.start()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQ_PERMS) return
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) startFlow()
        else toast("오디오 녹음 권한이 있어야 음성을 인식할 수 있습니다")
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_TREE) {
            val tree = data?.data
            if (resultCode == RESULT_OK && tree != null) {
                try {
                    contentResolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    p.saveTreeUri = tree.toString()
                    p.saveTreeName = CaptionLog.treeName(this, tree)
                    updateSaveLoc()
                    toast("저장 폴더: ${p.saveTreeName}")
                } catch (e: Exception) { toast("이 폴더에는 저장할 수 없습니다: ${e.message}") }
            }
            return
        }
        if (requestCode != REQ_PROJECTION) return
        if (resultCode == RESULT_OK && data != null) startCaptionService(data, resultCode)
        else {
            toast("시스템 오디오 캡처가 허용되지 않았습니다")
            if (p.useMic) { p.useSystemAudio = false; cbSys.isChecked = false; startCaptionService(null, 0) }
        }
    }

    private fun startCaptionService(data: Intent?, code: Int) {
        if (CaptionService.running && data == null) {
            startService(Intent(this, CaptionService::class.java).setAction(CaptionService.ACTION_APPLY))
        } else {
            val i = Intent(this, CaptionService::class.java)
            if (data != null) { i.putExtra(CaptionService.EXTRA_DATA, data); i.putExtra(CaptionService.EXTRA_CODE, code) }
            startForegroundService(i)
        }
        updateButtons()
        moveTaskToBack(true)
    }
}
