package com.driveenglish.ai.voice

import android.content.Context
import android.content.Intent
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
 * 기본은 영어(en-US). Android 14 이상에서는 한국어로 말해도 알아듣도록 언어 감지를 함께 켠다.
 * 돌려주는 값: 들은 문장, 말이 없으면 "", 마이크를 쓸 수 없으면 null.
 */
class AndroidEars(private val context: Context, private val onPartial: (String) -> Unit) : Ears {
    private var recognizer: SpeechRecognizer? = null
    private val main = MainScope()
    private var cancelFn: (() -> Unit)? = null

    val available: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
        putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1500L)
        if (Build.VERSION.SDK_INT >= 34) {
            // Android 14+: 영어/한국어 자동 감지 (RecognizerIntent.EXTRA_ENABLE_LANGUAGE_DETECTION 등)
            putExtra("android.speech.extra.ENABLE_LANGUAGE_DETECTION", true)
            putStringArrayListExtra("android.speech.extra.LANGUAGE_DETECTION_ALLOWED_LANGUAGES", arrayListOf("en-US", "ko-KR"))
            putExtra("android.speech.extra.ENABLE_LANGUAGE_SWITCH", "balanced")
            putStringArrayListExtra("android.speech.extra.LANGUAGE_SWITCH_ALLOWED_LANGUAGES", arrayListOf("en-US", "ko-KR"))
        }
    }

    override suspend fun listen(maxWaitMs: Long): String? = withContext(Dispatchers.Main) {
        if (!available) return@withContext null
        // 인식기가 아무 응답도 안 주고 멈추는 경우를 대비한 전체 시간 제한
        suspend fun guarded(): String? = withTimeoutOrNull(maxWaitMs + 30_000L) { once(maxWaitMs) } ?: run { recognizer?.cancel(); "" }
        var r = guarded()
        var tries = 0
        while (r == BUSY && tries < 2) { tries++; recognizer?.destroy(); recognizer = null; delay(400); r = guarded() }
        if (r == BUSY) "" else r
    }

    private suspend fun once(maxWaitMs: Long): String? = suspendCancellableCoroutine { cont ->
        val rec = recognizer ?: SpeechRecognizer.createSpeechRecognizer(context).also { recognizer = it }
        var spoke = false
        var partial = ""
        var timer: Job? = null
        fun done(v: String?) { timer?.cancel(); cancelFn = null; if (cont.isActive) cont.resume(v) }
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() { spoke = true; timer?.cancel(); timer = main.launch { delay(25_000); rec.stopListening() } }
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> done(null)
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> done(BUSY)
                    else -> done(partial)   // NO_MATCH, SPEECH_TIMEOUT, CLIENT(취소) 등: 들은 만큼만
                }
            }
            override fun onResults(results: Bundle?) {
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                done(t.ifBlank { partial })
            }
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let {
                    if (it.isNotBlank()) { partial = it; onPartial(it) }
                }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        cancelFn = { rec.cancel(); done(partial) }
        cont.invokeOnCancellation { main.launch { rec.cancel() } }
        timer = main.launch { delay(maxWaitMs); if (!spoke) { rec.cancel(); done("") } }
        rec.startListening(intent())
    }

    override fun cancel() { main.launch { cancelFn?.invoke() } }

    fun shutdown() { recognizer?.destroy(); recognizer = null }

    companion object { private const val BUSY = "\u0000busy" }
}
