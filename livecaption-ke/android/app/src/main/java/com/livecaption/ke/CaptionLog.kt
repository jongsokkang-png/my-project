package com.livecaption.ke

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 자막 기록 저장소. 세션마다 하나의 텍스트 파일로 저장한다.
 *  - 앱 내부(기록 화면용) : filesDir/logs
 *  - 외부 저장 위치      : 기본은 휴대폰 '문서/LiveCaptionKE', 또는 사용자가 고른 폴더(SAF)
 * 항목 추가/수정은 메인 스레드에서, 파일 쓰기는 [save]로 백그라운드에서 한다.
 */
object CaptionLog {
    class Entry(val time: Long, var src: String, var tr: String)

    private val entries = ArrayList<Entry>()
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.KOREA)
    private var startedAt = System.currentTimeMillis()
    var sessionName = newName(); private set
    @Volatile var version = 0; private set
    @Volatile var savedVersion = -1; private set
    private var docUri: Uri? = null
    private var docTarget = ""

    private fun newName() = "자막기록_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.KOREA).format(Date()) + ".txt"

    fun logsDir(ctx: Context) = File(ctx.filesDir, "logs").apply { mkdirs() }

    @Synchronized fun newSession() {
        entries.clear()
        startedAt = System.currentTimeMillis()
        sessionName = newName()
        docUri = null
        version++
    }

    @Synchronized fun isEmpty() = entries.isEmpty()

    @Synchronized fun add(src: String): Entry {
        val e = Entry(System.currentTimeMillis(), src, "")
        entries.add(e)
        if (entries.size > 20000) entries.removeAt(0)
        version++
        return e
    }

    @Synchronized fun setTranslation(e: Entry, tr: String) {
        if (e.tr != tr) { e.tr = tr; version++ }
    }

    @Synchronized fun setSource(e: Entry, src: String) {
        if (e.src != src) { e.src = src; e.tr = ""; version++ }
    }

    @Synchronized fun note(text: String) {
        entries.add(Entry(System.currentTimeMillis(), "── $text ──", ""))
        version++
    }

    @Synchronized fun text(): String {
        val sb = StringBuilder()
        sb.append("LiveCaption KE 자막 기록\n")
        sb.append("시작: ").append(SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.KOREA).format(Date(startedAt))).append("\n\n")
        for (e in entries) {
            sb.append('[').append(timeFmt.format(Date(e.time))).append("] ").append(e.src).append('\n')
            if (e.tr.isNotEmpty()) sb.append("→ ").append(e.tr).append('\n')
            sb.append('\n')
        }
        return sb.toString()
    }

    /** 내부 + 외부 위치에 현재 세션을 저장하고, 외부 저장 위치 설명을 돌려준다. 백그라운드 스레드에서 호출. */
    fun save(ctx: Context, p: Prefs): String {
        val (txt, ver, name) = synchronized(this) { Triple(text(), version, sessionName) }
        File(logsDir(ctx), name).writeText(txt, Charsets.UTF_8)
        var where = "앱 내부"
        if (p.autoSave) {
            where = try { writeExternal(ctx, p, name, txt) } catch (e: Exception) {
                synchronized(this) { docUri = null }
                try { writeExternal(ctx, p, name, txt) } catch (e2: Exception) { throw Exception("외부 저장 실패: ${e2.message}") }
            }
        }
        savedVersion = ver
        return where
    }

    private fun writeExternal(ctx: Context, p: Prefs, name: String, txt: String): String {
        val target = p.saveTreeUri
        val cr = ctx.contentResolver
        val uri = synchronized(this) {
            if (docTarget != target) { docUri = null; docTarget = target }
            docUri ?: run {
                val created = if (target.isNotEmpty()) {
                    val tree = Uri.parse(target)
                    val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                    DocumentsContract.createDocument(cr, parent, "text/plain", name)
                } else {
                    val v = ContentValues().apply {
                        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                        put(MediaStore.MediaColumns.MIME_TYPE, "text/plain")
                        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOCUMENTS + "/LiveCaptionKE")
                    }
                    cr.insert(MediaStore.Files.getContentUri("external"), v)
                } ?: throw Exception("파일을 만들 수 없습니다")
                docUri = created
                created
            }
        }
        cr.openOutputStream(uri, "wt")!!.use { it.write(txt.toByteArray(Charsets.UTF_8)) }
        return if (target.isNotEmpty()) p.saveTreeName.ifEmpty { "선택한 폴더" } else "문서/LiveCaptionKE"
    }

    /** SAF 폴더 Uri의 표시 이름 */
    fun treeName(ctx: Context, tree: Uri): String {
        return try {
            val doc = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
            ctx.contentResolver.query(doc, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            } ?: DocumentsContract.getTreeDocumentId(tree)
        } catch (e: Exception) { DocumentsContract.getTreeDocumentId(tree) }
    }
}
