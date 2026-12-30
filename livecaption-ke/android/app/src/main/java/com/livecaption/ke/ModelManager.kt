package com.livecaption.ke

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

/**
 * 음성 인식 모델을 처음 한 번 내려받아 앱 내부 저장소에 보관한다 (APK 크기를 줄이기 위해).
 *  - 한국어: sherpa-onnx 스트리밍 Zipformer (Hugging Face k2-fsa 공식 저장소) 약 135MB
 *  - 영어  : Vosk small en-us 0.15 (alphacephei.com) 약 40MB
 */
object ModelManager {
    class Part(val url: String, val name: String, val size: Long)

    private const val HF = "https://huggingface.co/k2-fsa/sherpa-onnx-streaming-zipformer-korean-2024-06-16/resolve/main/"
    private val koParts = listOf(
        Part(HF + "encoder-epoch-99-avg-1.int8.onnx", "encoder.int8.onnx", 126968852),
        Part(HF + "decoder-epoch-99-avg-1.onnx", "decoder.onnx", 11309084),
        Part(HF + "joiner-epoch-99-avg-1.int8.onnx", "joiner.int8.onnx", 2581421),
        Part(HF + "tokens.txt", "tokens.txt", 60246),
    )
    private val enPart = Part("https://alphacephei.com/vosk/models/vosk-model-small-en-us-0.15.zip", "en.zip", 41205931)

    fun koDir(ctx: Context) = File(ctx.filesDir, "models/ko")
    private fun enRoot(ctx: Context) = File(ctx.filesDir, "model-en")

    fun koReady(ctx: Context) = koParts.all { File(koDir(ctx), it.name).length() == it.size }
    fun enReady(ctx: Context) = File(enRoot(ctx), ".ok").exists()
    fun allReady(ctx: Context) = koReady(ctx) && enReady(ctx)

    /** Vosk 영어 모델 폴더 */
    fun enModelDir(ctx: Context): File = enRoot(ctx).listFiles()!!.first { it.isDirectory }

    fun missingMB(ctx: Context): Int {
        var b = 0L
        if (!koReady(ctx)) b += koParts.sumOf { it.size }
        if (!enReady(ctx)) b += enPart.size
        return (b / 1_000_000).toInt()
    }

    /** 필요한 모델을 모두 내려받는다. 중간에 끊겨도 이어받기를 지원. 작업 스레드에서 호출. */
    fun downloadAll(ctx: Context, progress: (label: String, done: Long, total: Long) -> Unit, cancelled: () -> Boolean) {
        if (!koReady(ctx)) {
            val dir = koDir(ctx).apply { mkdirs() }
            val total = koParts.sumOf { it.size }
            var base = 0L
            for (p in koParts) {
                val f = File(dir, p.name)
                if (f.length() != p.size) fetch(p, f, cancelled) { d -> progress("한국어 음성 모델", base + d, total) }
                if (cancelled()) return
                base += p.size
            }
        }
        if (!enReady(ctx)) {
            val zip = File(ctx.cacheDir, enPart.name)
            if (zip.length() != enPart.size) fetch(enPart, zip, cancelled) { d -> progress("영어 음성 모델", d, enPart.size) }
            if (cancelled()) return
            progress("영어 음성 모델 압축 해제", enPart.size, enPart.size)
            unzip(zip, enRoot(ctx))
            zip.delete()
        }
    }

    private fun fetch(p: Part, dest: File, cancelled: () -> Boolean, onProgress: (Long) -> Unit) {
        val part = File(dest.path + ".part")
        var have = if (part.exists()) part.length() else 0L
        if (have > p.size) { part.delete(); have = 0 }
        val c = URL(p.url).openConnection() as HttpURLConnection
        c.connectTimeout = 15000
        c.readTimeout = 30000
        c.instanceFollowRedirects = true
        if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
        val code = c.responseCode
        if (code != 200 && code != 206) throw Exception("모델 다운로드 실패 (HTTP $code)")
        val append = code == 206 && have > 0
        if (!append) have = 0
        c.inputStream.use { input ->
            FileOutputStream(part, append).use { out ->
                val buf = ByteArray(256 * 1024)
                var done = have
                var lastReport = 0L
                while (true) {
                    if (cancelled()) return   // .part 파일은 남겨 두어 다음에 이어받기
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    if (done - lastReport > 1_000_000) { onProgress(done); lastReport = done }
                }
            }
        }
        if (part.length() != p.size) throw Exception("다운로드가 완전하지 않습니다 (${part.length()}/${p.size}). 다시 시도하세요.")
        dest.delete()
        if (!part.renameTo(dest)) throw Exception("파일 저장 실패")
        onProgress(p.size)
    }

    private fun unzip(zip: File, root: File) {
        root.deleteRecursively()
        root.mkdirs()
        val base = root.canonicalPath
        ZipInputStream(zip.inputStream().buffered()).use { zis ->
            var e = zis.nextEntry
            while (e != null) {
                val f = File(root, e.name)
                if (!f.canonicalPath.startsWith(base)) throw SecurityException("bad zip entry")
                if (e.isDirectory) f.mkdirs() else {
                    f.parentFile?.mkdirs()
                    f.outputStream().use { zis.copyTo(it) }
                }
                e = zis.nextEntry
            }
        }
        File(root, ".ok").createNewFile()
    }
}
