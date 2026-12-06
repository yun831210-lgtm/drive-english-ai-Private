package com.driveenglish.ai.voice

import android.content.Context
import android.content.Intent
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.driveenglish.ai.engine.Ears
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * 안드로이드 SpeechRecognizer 로 사용자의 대답을 듣는다.
 *  - 기다리는 시간(maxWaitMs) 안에는 끝까지 기다린다: 인식기가 "말이 없다"며 일찍 끝내도 다시 듣기 시작한다.
 *  - 말하다가 잠깐 멈춰도 끊지 않도록 침묵 허용 시간을 길게 준다.
 *  - 인식 후보를 여러 개 받아서, 따라 말하기처럼 기대하는 문장이 있으면 그 문장에 가장 가까운 후보를 고른다
 *    (한국식 발음이라 1순위가 엉뚱하게 나와도 맞게 들은 후보가 뒤에 있는 경우가 많다).
 *  - carMic 이 켜져 있으면 듣는 동안만 차량(블루투스) 마이크로 바꾼다. 운전석 가까이 있어 멀리 있는 휴대폰보다 잘 들린다.
 * 돌려주는 값: 들은 문장, 말이 없으면 "", 마이크를 쓸 수 없으면 null.
 */
class AndroidEars(
    private val context: Context,
    private val carMic: () -> Boolean = { false },
    private val onPartial: (String) -> Unit,
) : Ears {
    private var recognizer: SpeechRecognizer? = null
    private val main = MainScope()
    private var cancelFn: (() -> Unit)? = null
    @Volatile private var cancelled = false
    private val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    val available: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 2500L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2500L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
        if (Build.VERSION.SDK_INT >= 34) {
            // Android 14+: 영어/한국어 자동 감지
            putExtra("android.speech.extra.ENABLE_LANGUAGE_DETECTION", true)
            putStringArrayListExtra("android.speech.extra.LANGUAGE_DETECTION_ALLOWED_LANGUAGES", arrayListOf("en-US", "ko-KR"))
            putExtra("android.speech.extra.ENABLE_LANGUAGE_SWITCH", "balanced")
            putStringArrayListExtra("android.speech.extra.LANGUAGE_SWITCH_ALLOWED_LANGUAGES", arrayListOf("en-US", "ko-KR"))
        }
    }

    override suspend fun listen(maxWaitMs: Long): String? = listen(maxWaitMs, "")

    override suspend fun listen(maxWaitMs: Long, expect: String): String? = withContext(Dispatchers.Main) {
        if (!available) return@withContext null
        cancelled = false
        val routed = useCarMic()
        try { loop(maxWaitMs, expect) } finally { if (routed) releaseCarMic() }
    }

    private suspend fun loop(maxWaitMs: Long, expect: String): String? {
        val deadline = System.currentTimeMillis() + maxWaitMs
        var busy = 0
        while (true) {
            val left = deadline - System.currentTimeMillis()
            if (left < 1200) return ""
            // 인식기가 아무 응답도 안 주고 멈추는 경우를 대비한 전체 시간 제한
            val r = withTimeoutOrNull(left + 30_000L) { once(left) } ?: run { recognizer?.cancel(); Heard.Silence }
            when (r) {
                is Heard.Text -> return pick(r.options, expect)
                Heard.NoMic -> return null
                Heard.Silence -> if (cancelled) return ""   // 시간이 남았으면 다시 듣기
                Heard.Busy -> { if (++busy > 2) return ""; recognizer?.destroy(); recognizer = null; delay(400) }
            }
            delay(150)
        }
    }

    /** 후보 중 기대 문장과 단어가 가장 많이 겹치는 것. 기대 문장이 없으면 1순위. */
    private fun pick(options: List<String>, expect: String): String {
        if (options.isEmpty()) return ""
        if (expect.isBlank()) return options.first()
        fun toks(s: String) = s.lowercase().replace('’', '\'').replace(Regex("[^a-z0-9' ]"), " ").split(Regex("\\s+")).filter { it.isNotBlank() }
        val want = toks(expect)
        if (want.isEmpty()) return options.first()
        return options.maxByOrNull { o -> val have = toks(o).toMutableList(); want.count { have.remove(it) } } ?: options.first()
    }

    private sealed class Heard {
        class Text(val options: List<String>) : Heard()
        data object Silence : Heard()
        data object NoMic : Heard()
        data object Busy : Heard()
    }

    private suspend fun once(maxWaitMs: Long): Heard = suspendCancellableCoroutine { cont ->
        val rec = recognizer ?: create().also { recognizer = it }
        var spoke = false
        var partial = ""
        var timer: Job? = null
        fun done(v: Heard) { timer?.cancel(); cancelFn = null; if (cont.isActive) cont.resume(v) }
        fun fromPartial() = if (partial.isNotBlank()) Heard.Text(listOf(partial)) else Heard.Silence
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() { spoke = true; timer?.cancel(); timer = main.launch { delay(30_000); rec.stopListening() } }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> done(Heard.NoMic)
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> done(Heard.Busy)
                    else -> done(fromPartial())   // NO_MATCH, SPEECH_TIMEOUT, CLIENT(취소) 등: 들은 만큼만, 없으면 다시 듣기
                }
            }
            override fun onResults(results: Bundle?) {
                val all = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty().filter { it.isNotBlank() }
                done(if (all.isNotEmpty()) Heard.Text(all) else fromPartial())
            }
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let {
                    if (it.isNotBlank()) { partial = it; onPartial(it) }
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        cancelFn = { cancelled = true; rec.cancel(); done(fromPartial()) }
        cont.invokeOnCancellation { main.launch { rec.cancel() } }
        timer = main.launch { delay(maxWaitMs); if (!spoke) { rec.cancel(); done(Heard.Silence) } }
        rec.startListening(intent())
    }

    /**
     * 삼성 기기는 기본 음성 인식이 빅스비일 수 있어서, Google 음성 인식이 있으면 그것을 직접 고른다
     * (영어 인식이 더 정확하고 침묵 시간 설정을 따른다).
     */
    private fun create(): SpeechRecognizer {
        val google = runCatching {
            context.packageManager.queryIntentServices(Intent(android.speech.RecognitionService.SERVICE_INTERFACE), 0)
                .map { it.serviceInfo }
                .sortedBy { if (it.packageName == "com.google.android.googlequicksearchbox") 0 else if (it.packageName.contains("google")) 1 else 2 }
                .firstOrNull { it.packageName.contains("google") }
        }.getOrNull()
        return if (google != null) SpeechRecognizer.createSpeechRecognizer(context, android.content.ComponentName(google.packageName, google.name))
        else SpeechRecognizer.createSpeechRecognizer(context)
    }

    // ---------------- 차량(블루투스) 마이크 ----------------
    /** 블루투스 통화용 장치(차량 핸즈프리)가 있으면 듣는 동안만 그 마이크를 쓴다. 바꿨으면 true. */
    private suspend fun useCarMic(): Boolean {
        if (!carMic() || Build.VERSION.SDK_INT < 31) return false
        val dev = runCatching { am.availableCommunicationDevices }.getOrNull().orEmpty()
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO } ?: return false
        val ok = runCatching { am.setCommunicationDevice(dev) }.getOrDefault(false)
        if (ok) delay(700)   // 블루투스 마이크가 연결될 시간
        return ok
    }

    private fun releaseCarMic() { runCatching { am.clearCommunicationDevice() } }

    override fun cancel() { cancelled = true; main.launch { cancelFn?.invoke() } }

    fun shutdown() { recognizer?.destroy(); recognizer = null; releaseCarMic() }
}
