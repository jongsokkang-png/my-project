package com.livecaption.ke

import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.DocumentsContract
import android.view.Gravity
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import android.widget.AdapterView
import android.view.View
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/** 자막 기록 보기: 세션 선택, 복사, 공유(Google Drive·OneDrive), 다른 이름으로 저장, 삭제 */
class HistoryActivity : Activity() {
    companion object { private const val REQ_SAVE_AS = 20 }

    private lateinit var p: Prefs
    private lateinit var spinner: Spinner
    private lateinit var body: TextView
    private lateinit var scroll: ScrollView
    private var files: List<File> = emptyList()
    private var currentText = ""
    private var currentName = ""
    private val io = Executors.newSingleThreadExecutor()

    private fun dp(v: Int) = (v * resources.displayMetrics.density).roundToInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        p = Prefs(this)
        title = "자막 기록"

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(16), dp(16), dp(16), dp(8))

        spinner = Spinner(this)
        root.addView(spinner)

        val bar = LinearLayout(this)
        bar.orientation = LinearLayout.HORIZONTAL
        fun btn(t: String, a: () -> Unit) = Button(this).apply { text = t; isAllCaps = false; setOnClickListener { a() }; bar.addView(this) }
        btn("공유 (Drive·OneDrive)") { share() }
        btn("다른 이름으로 저장") { saveAs() }
        btn("복사") { copy() }
        btn("삭제") { delete() }
        val hs = HorizontalScrollView(this)
        hs.addView(bar)
        root.addView(hs)

        scroll = ScrollView(this)
        body = TextView(this)
        body.setTextIsSelectable(true)
        body.textSize = 15f
        body.setPadding(0, dp(8), 0, dp(24))
        scroll.addView(body)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val hint = TextView(this)
        hint.textSize = 12f
        hint.alpha = 0.7f
        hint.gravity = Gravity.CENTER_HORIZONTAL
        hint.text = "공유 → Google Drive 'Drive에 저장' 또는 OneDrive '업로드'에서 원하는 폴더를 고르세요."
        root.addView(hint)
        setContentView(root)

        spinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, pos: Int, id: Long) = load(pos)
            override fun onNothingSelected(parent: AdapterView<*>?) {}
        }
    }

    override fun onResume() {
        super.onResume()
        reloadList()
    }

    private fun reloadList() {
        val dir = CaptionLog.logsDir(this)
        val running = CaptionService.running
        files = (dir.listFiles()?.filter { it.name.endsWith(".txt") && !(running && it.name == CaptionLog.sessionName) } ?: emptyList()).sortedByDescending { it.name }
        val labels = ArrayList<String>()
        if (running) labels.add("● 현재 세션 (진행 중)")
        files.forEach { labels.add(it.name.removePrefix("자막기록_").removeSuffix(".txt").let { n -> fmtName(n) }) }
        if (labels.isEmpty()) labels.add("저장된 기록이 없습니다")
        spinner.adapter = ArrayAdapter(this, android.R.layout.simple_spinner_dropdown_item, labels)
        load(0)
    }

    private fun fmtName(n: String): String =
        if (n.length >= 15) "${n.substring(0, 4)}-${n.substring(4, 6)}-${n.substring(6, 8)} ${n.substring(9, 11)}:${n.substring(11, 13)}:${n.substring(13, 15)}" else n

    private fun load(pos: Int) {
        val running = CaptionService.running
        if (running && pos == 0) {
            currentText = CaptionLog.text(); currentName = CaptionLog.sessionName
        } else {
            val f = files.getOrNull(if (running) pos - 1 else pos)
            currentText = f?.readText() ?: ""; currentName = f?.name ?: ""
        }
        body.text = currentText.ifEmpty { "기록이 없습니다.\n자막을 시작하면 인식된 문장과 번역이 자동으로 기록됩니다." }
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun share() {
        if (currentText.isEmpty()) { toast("공유할 기록이 없습니다"); return }
        val dir = File(cacheDir, "share").apply { mkdirs() }
        File(dir, currentName).writeText(currentText, Charsets.UTF_8)
        val uri = ShareProvider.uriFor(currentName)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, currentName.removeSuffix(".txt"))
            clipData = ClipData.newRawUri(currentName, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(send, "자막 기록 저장/공유"))
    }

    private fun saveAs() {
        if (currentText.isEmpty()) { toast("저장할 기록이 없습니다"); return }
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "text/plain"
            putExtra(Intent.EXTRA_TITLE, currentName)
            if (p.lastSaveAsUri.isNotEmpty()) putExtra(DocumentsContract.EXTRA_INITIAL_URI, Uri.parse(p.lastSaveAsUri))
        }
        @Suppress("DEPRECATION")
        startActivityForResult(i, REQ_SAVE_AS)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_SAVE_AS || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val txt = currentText
        io.execute {
            val msg = try {
                contentResolver.openOutputStream(uri, "wt")!!.use { it.write(txt.toByteArray(Charsets.UTF_8)) }
                p.lastSaveAsUri = uri.toString()
                "저장했습니다"
            } catch (e: Exception) { "저장 실패: ${e.message}" }
            runOnUiThread { toast(msg) }
        }
    }

    private fun copy() {
        val cm = getSystemService(ClipboardManager::class.java)
        cm.setPrimaryClip(ClipData.newPlainText("자막 기록", currentText))
        toast("클립보드에 복사했습니다")
    }

    private fun delete() {
        val running = CaptionService.running
        val pos = spinner.selectedItemPosition
        if (running && pos == 0) { toast("진행 중인 세션은 삭제할 수 없습니다"); return }
        val f = files.getOrNull(if (running) pos - 1 else pos) ?: return
        AlertDialog.Builder(this)
            .setMessage("이 기록을 앱에서 삭제할까요?\n(휴대폰 문서 폴더나 클라우드에 이미 저장된 사본은 그대로 남습니다)")
            .setPositiveButton("삭제") { _, _ -> f.delete(); reloadList() }
            .setNegativeButton("취소", null)
            .show()
    }

    override fun onDestroy() {
        io.shutdown()
        super.onDestroy()
    }
}
