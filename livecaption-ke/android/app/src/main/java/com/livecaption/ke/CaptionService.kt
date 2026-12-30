package com.livecaption.ke

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import com.k2fsa.sherpa.onnx.EndpointConfig
import com.k2fsa.sherpa.onnx.EndpointRule
import com.k2fsa.sherpa.onnx.FeatureConfig
import com.k2fsa.sherpa.onnx.OnlineModelConfig
import com.k2fsa.sherpa.onnx.OnlineRecognizer
import com.k2fsa.sherpa.onnx.OnlineRecognizerConfig
import com.k2fsa.sherpa.onnx.OnlineTransducerModelConfig
import java.io.File
import java.util.zip.ZipInputStream
import kotlin.concurrent.thread

/**
 * 포그라운드 서비스: 시스템 오디오(AudioPlaybackCapture) + 마이크를 16kHz로 받아 Vosk(오프라인)로 인식하고
 * 오버레이 자막 창에 원문/번역을 표시한다.
 */
class CaptionService : Service(), OverlayController.Callbacks {

    companion object {
        const val ACTION_STOP = "com.livecaption.ke.STOP"
        const val ACTION_APPLY = "com.livecaption.ke.APPLY"
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        private const val CHANNEL = "captions"
        private const val SAMPLE_RATE = 16000

        @Volatile var running = false
        @Volatile var hasProjection = false
        private val models = HashMap<String, Model>()
        private var koRecognizer: OnlineRecognizer? = null
    }

    private lateinit var p: Prefs
    private val main = Handler(Looper.getMainLooper())
    private var overlay: OverlayController? = null
    private var engine: CaptionEngine? = null
    private var projection: MediaProjection? = null
    @Volatile private var audioGen = 0
    @Volatile private var paused = false
    private var audioStatus = ""
    private var trStatus = ""
    private var appliedKey = ""

    private val io = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val cloudExec = java.util.concurrent.Executors.newFixedThreadPool(2)
    private val transcriber by lazy { Transcriber(p) }
    private var tickCount = 0

    private val ticker = object : Runnable {
        override fun run() {
            engine?.tick()
            if (++tickCount % 40 == 0) saveLog(false)   // 10초마다 변경분 자동 저장
            main.postDelayed(this, 250)
        }
    }

    private fun saveLog(manual: Boolean) {
        if (!manual && (CaptionLog.isEmpty() || CaptionLog.version == CaptionLog.savedVersion)) return
        io.execute {
            val msg = try { "저장됨 · " + CaptionLog.save(this, p) } catch (e: Exception) { "자막 저장 실패: ${e.message}" }
            if (manual || msg.startsWith("자막 저장 실패")) main.post {
                audioStatus = msg; refreshStatus()
                main.postDelayed({ if (audioStatus == msg) { audioStatus = ""; refreshStatus() } }, 3500)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        p = Prefs(this)
        LibVosk.setLogLevel(LogLevel.WARNINGS)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "실시간 자막", NotificationManager.IMPORTANCE_LOW))
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
            ACTION_APPLY -> { if (running) applySettings(); return START_NOT_STICKY }
        }
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33)
            intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        else @Suppress("DEPRECATION") intent?.getParcelableExtra(EXTRA_DATA)
        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0

        startForegroundCompat(data != null || projection != null)

        if (data != null) {
            try { projection?.stop() } catch (_: Exception) {}
            val mpm = getSystemService(MediaProjectionManager::class.java)
            projection = mpm.getMediaProjection(code, data)
            projection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() {
                    main.post {
                        projection = null
                        hasProjection = false
                        if (running && p.useSystemAudio) { setAudioStatus("시스템 오디오 캡처가 중지되었습니다. ⚙에서 다시 시작하세요."); restartAudio() }
                    }
                }
            }, main)
            hasProjection = projection != null
        }

        running = true
        if (overlay == null) {
            CaptionLog.newSession()
            val ov = OverlayController(this, p, this)
            overlay = ov
            engine = CaptionEngine(p, { s, t -> overlay?.setCaptions(s, t) }, { e -> trStatus = e; refreshStatus() })
            ov.show()
            main.post(ticker)
        }
        restartAudio()
        return START_NOT_STICKY
    }

    private fun startForegroundCompat(withProjection: Boolean) {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, CaptionService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("LiveCaption KE 실시간 자막 실행 중")
            .setContentText("탭하면 설정을 엽니다")
            .setOngoing(true)
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, "자막 기록",
                PendingIntent.getActivity(this, 2, Intent(this, HistoryActivity::class.java), PendingIntent.FLAG_IMMUTABLE)).build())
            .addAction(Notification.Action.Builder(null as android.graphics.drawable.Icon?, "중지", stop).build())
            .build()
        var type = 0
        if (withProjection) type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
            type = type or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        startForeground(1, n, type)
    }

    // ---------------- 오디오 / 음성 인식 ----------------
    private fun restartAudio() {
        appliedKey = "${p.sourceLang}|${p.useSystemAudio}|${p.useMic}"
        audioGen++
        val gen = audioGen
        thread(name = "audio-$gen") { audioLoop(gen) }
    }

    private fun setAudioStatus(s: String) {
        main.post { audioStatus = s; refreshStatus() }
    }

    private fun refreshStatus() {
        overlay?.setStatus(if (paused) "일시정지됨" else audioStatus.ifEmpty { trStatus })
    }

    private fun getModel(lang: String): Model = synchronized(models) {
        models[lang] ?: Model(ModelManager.enModelDir(this).absolutePath).also { models[lang] = it }
    }

    /** 한국어: sherpa-onnx 스트리밍 Zipformer (KsponSpeech 학습, 내려받은 모델 파일에서 로드) */
    private fun getKoreanRecognizer(): OnlineRecognizer = synchronized(models) {
        koRecognizer ?: OnlineRecognizer(
            null,
            OnlineRecognizerConfig(
                featConfig = FeatureConfig(sampleRate = SAMPLE_RATE, featureDim = 80),
                modelConfig = OnlineModelConfig(
                    transducer = OnlineTransducerModelConfig(
                        encoder = "${ModelManager.koDir(this).absolutePath}/encoder.int8.onnx",
                        decoder = "${ModelManager.koDir(this).absolutePath}/decoder.onnx",
                        joiner = "${ModelManager.koDir(this).absolutePath}/joiner.int8.onnx",
                    ),
                    tokens = "${ModelManager.koDir(this).absolutePath}/tokens.txt",
                    numThreads = 2,
                ),
                endpointConfig = EndpointConfig(
                    rule1 = EndpointRule(false, 2.0f, 0.0f),
                    rule2 = EndpointRule(true, 0.8f, 0.0f),    // 말이 끝나고 0.8초 쉬면 문장 확정
                    rule3 = EndpointRule(false, 0.0f, 15.0f),  // 한 문장 최대 15초
                ),
                enableEndpoint = true,
                decodingMethod = "greedy_search",
            )
        ).also { koRecognizer = it }
    }

    /** 음성 인식기 공통 인터페이스: 오디오를 넣으면 (진행 중 문장, 확정 문장) 을 돌려준다 */
    private interface Asr {
        fun feed(buf: ShortArray, len: Int): Pair<String?, String?>
        fun close()
    }

    private class VoskAsr(model: Model) : Asr {
        private val rec = Recognizer(model, SAMPLE_RATE.toFloat())
        override fun feed(buf: ShortArray, len: Int): Pair<String?, String?> =
            if (rec.acceptWaveForm(buf, len)) null to JSONObject(rec.result).optString("text")
            else JSONObject(rec.partialResult).optString("partial") to null
        override fun close() = rec.close()
    }

    private class SherpaAsr(private val rec: OnlineRecognizer) : Asr {
        private val stream = rec.createStream("")
        private fun text(): String {
            val r = rec.getResult(stream)
            // 토큰에 띄어쓰기 정보(앞 공백)가 들어 있으므로 토큰을 이어 붙여 띄어쓰기를 복원
            val t = if (r.tokens.isNotEmpty()) r.tokens.joinToString("") else r.text
            return t.replace(Regex("\\s+"), " ").replace(Regex(" ([.,?!%])"), "$1").trim()
        }
        override fun feed(buf: ShortArray, len: Int): Pair<String?, String?> {
            val f = FloatArray(len) { buf[it] / 32768f }
            stream.acceptWaveform(f, SAMPLE_RATE)
            while (rec.isReady(stream)) rec.decode(stream)
            val t = text()
            if (rec.isEndpoint(stream)) {
                rec.reset(stream)
                return null to t
            }
            return t to null
        }
        override fun close() = stream.release()
    }

    private fun audioLoop(gen: Int) {
        var sys: AudioRecord? = null
        var mic: AudioRecord? = null
        var asr: Asr? = null
        try {
            val lang = p.sourceLang
            if (!(if (lang == "ko") ModelManager.koReady(this) else ModelManager.enReady(this))) {
                setAudioStatus("음성 모델이 아직 없습니다. 앱을 열어 '자막 시작'을 누르면 모델을 내려받습니다.")
                return
            }
            setAudioStatus(if (lang == "ko") "한국어 음성 모델 준비 중..." else "영어 음성 모델 준비 중...")
            asr = if (lang == "ko") SherpaAsr(getKoreanRecognizer()) else VoskAsr(getModel(lang))
            if (gen != audioGen) return

            val proj = projection
            val useSys = p.useSystemAudio && proj != null
            val useMic = p.useMic && checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
            if (!useSys && !useMic) {
                setAudioStatus(if (p.useSystemAudio) "시스템 오디오 권한이 없습니다. ⚙ 설정에서 '자막 시작'을 다시 누르세요." else "오디오 입력이 꺼져 있습니다 (🔊 또는 🎤를 켜세요)")
                return
            }
            val fmt = AudioFormat.Builder()
                .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(SAMPLE_RATE)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()
            val minBuf = AudioRecord.getMinBufferSize(SAMPLE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val bufBytes = maxOf(minBuf * 4, SAMPLE_RATE * 2)
            if (useSys) {
                val cfg = AudioPlaybackCaptureConfiguration.Builder(proj!!)
                    .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                    .addMatchingUsage(AudioAttributes.USAGE_GAME)
                    .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
                    .build()
                sys = AudioRecord.Builder().setAudioFormat(fmt).setBufferSizeInBytes(bufBytes).setAudioPlaybackCaptureConfig(cfg).build()
                sys.startRecording()
            }
            if (useMic) {
                mic = AudioRecord.Builder().setAudioSource(MediaRecorder.AudioSource.VOICE_RECOGNITION)
                    .setAudioFormat(fmt).setBufferSizeInBytes(bufBytes).build()
                mic.startRecording()
            }
            setAudioStatus("")

            val n = SAMPLE_RATE / 10
            val a = ShortArray(n)
            val b = ShortArray(n)
            // OpenAI 재인식용: 현재 문장의 오디오 (최대 30초)
            val utt = ShortArray(SAMPLE_RATE * 30)
            var uttLen = 0
            var lastPartial = ""
            var idleMs = 0
            while (gen == audioGen) {
                var len: Int
                if (mic != null) {
                    len = mic.read(a, 0, n)
                    if (len <= 0) { Thread.sleep(10); continue }
                    if (sys != null) {
                        val m = sys.read(b, 0, len, AudioRecord.READ_NON_BLOCKING)
                        for (i in 0 until maxOf(0, m)) a[i] = (a[i] + b[i]).coerceIn(-32768, 32767).toShort()
                    }
                } else {
                    len = sys!!.read(a, 0, n, AudioRecord.READ_NON_BLOCKING)
                    if (len <= 0) {
                        // 재생이 멈추면 데이터가 오지 않으므로, 문장 끝을 인식할 수 있게 실시간 속도로 무음을 넣어준다
                        Thread.sleep(20)
                        idleMs += 20
                        if (idleMs < 200) continue
                        len = SAMPLE_RATE / 50
                        a.fill(0.toShort(), 0, len)
                    } else idleMs = 0
                }
                if (paused) continue
                val copyLen = minOf(len, utt.size - uttLen)
                if (copyLen > 0) { System.arraycopy(a, 0, utt, uttLen, copyLen); uttLen += copyLen }

                val (partialText, finalText) = asr.feed(a, len)
                if (finalText != null) {
                    lastPartial = ""
                    if (finalText.isNotBlank()) {
                        val audio = if (p.asrMode == "openai" && p.openaiKey.isNotBlank() && uttLen > SAMPLE_RATE / 2) utt.copyOf(uttLen) else null
                        main.post {
                            if (gen != audioGen) return@post
                            val prompt = engine?.recentText() ?: ""   // 앞 문장들을 힌트로 제공
                            val id = engine?.onFinal(finalText) ?: 0
                            if (audio != null && id != 0) refineWithOpenAI(gen, id, audio, lang, prompt)
                        }
                    } else main.post { if (gen == audioGen) engine?.onPartial("") }
                    uttLen = 0
                } else if (partialText != null && partialText != lastPartial) {
                    lastPartial = partialText
                    main.post { if (gen == audioGen) engine?.onPartial(partialText) }
                }
                // 말이 없는 구간이 길어지면 버퍼를 비워 다음 문장만 보내도록 함
                if (lastPartial.isEmpty() && uttLen > SAMPLE_RATE * 3) uttLen = 0
            }
        } catch (e: Exception) {
            setAudioStatus("오디오/음성 인식 오류: ${e.message}")
        } finally {
            try { sys?.stop() } catch (_: Exception) {}
            try { mic?.stop() } catch (_: Exception) {}
            sys?.release(); mic?.release(); asr?.close()
        }
    }

    /** 확정 문장을 OpenAI 음성 인식으로 다시 인식해 더 정확한 문장으로 교체 */
    private fun refineWithOpenAI(gen: Int, id: Int, audio: ShortArray, lang: String, prompt: String) {
        cloudExec.execute {
            try {
                val t = transcriber.transcribe(audio, audio.size, SAMPLE_RATE, lang, prompt)
                if (t.isNotBlank()) main.post { if (gen == audioGen) engine?.replaceFinal(id, t) }
            } catch (e: Exception) {
                main.post { trStatus = "OpenAI 음성 인식 오류: ${e.message}"; refreshStatus() }
            }
        }
    }

    // ---------------- 오버레이 콜백 ----------------
    override fun toggleLanguage() {
        p.sourceLang = if (p.sourceLang == "ko") "en" else "ko"
        CaptionLog.note(if (p.sourceLang == "ko") "언어 전환: 한국어 → 영어" else "언어 전환: 영어 → 한국어")
        engine?.reset()
        overlay?.updateButtons()
        restartAudio()
    }

    override fun toggleMic() {
        if (!p.useMic && checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            openSettings(); return
        }
        p.useMic = !p.useMic
        overlay?.updateButtons()
        restartAudio()
    }

    override fun toggleSystemAudio() {
        if (!p.useSystemAudio && projection == null) {
            p.useSystemAudio = true
            overlay?.updateButtons()
            startActivity(Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(MainActivity.EXTRA_AUTOSTART, true))
            return
        }
        p.useSystemAudio = !p.useSystemAudio
        overlay?.updateButtons()
        restartAudio()
    }

    override fun togglePause() {
        paused = !paused
        overlay?.paused = paused
        overlay?.updateButtons()
        refreshStatus()
    }

    override fun openSettings() {
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override fun stop() { stopSelf() }

    override fun saveNow() { saveLog(true) }

    override fun openHistory() {
        startActivity(Intent(this, HistoryActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun applySettings() {
        overlay?.applyPrefs()
        engine?.refresh()
        if (appliedKey != "${p.sourceLang}|${p.useSystemAudio}|${p.useMic}") {
            engine?.reset()
            restartAudio()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlay?.onScreenChanged()
    }

    override fun onDestroy() {
        running = false
        hasProjection = false
        audioGen++
        main.removeCallbacks(ticker)
        overlay?.remove(); overlay = null
        engine?.shutdown(); engine = null
        // 종료 직전 마지막 내용 저장
        if (!CaptionLog.isEmpty() && CaptionLog.version != CaptionLog.savedVersion)
            io.execute { try { CaptionLog.save(this, p) } catch (_: Exception) {} }
        io.shutdown()
        try { io.awaitTermination(3, java.util.concurrent.TimeUnit.SECONDS) } catch (_: Exception) {}
        try { projection?.stop() } catch (_: Exception) {}
        projection = null
        super.onDestroy()
    }
}
