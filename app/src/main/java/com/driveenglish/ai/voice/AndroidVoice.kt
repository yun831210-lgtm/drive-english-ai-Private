package com.driveenglish.ai.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice as TtsVoice
import com.driveenglish.ai.data.Teacher
import com.driveenglish.ai.engine.Lang
import com.driveenglish.ai.engine.Voice
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/**
 * 안드로이드 TextToSpeech 로 영어/한국어를 말한다. 차량 블루투스에서 음악처럼 나오도록 USAGE_MEDIA 로 재생.
 * 삼성 기본 음성 엔진은 영어가 기계음처럼 들려서, Google 음성 엔진이 설치돼 있으면 그것을 쓴다 (없으면 기본 엔진).
 * 높낮이를 인위로 바꾸면 로봇처럼 들리므로 높낮이는 그대로 두고, 선생님마다 다른 음성을 배정해서 구분한다.
 */
class AndroidVoice(context: Context) : Voice {
    private val ready = CompletableDeferred<Boolean>()
    private val waiting = ConcurrentHashMap<String, CancellableContinuation<Unit>>()
    private val ids = AtomicInteger()
    private var picked = false
    private val enVoices = mutableMapOf<String, List<TtsVoice>>()   // "US", "GB", "AU" → 설치된 음성들 (좋은 순)
    private var koVoice: TtsVoice? = null
    private val tone = runCatching { ToneGenerator(AudioManager.STREAM_MUSIC, 70) }.getOrNull()

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext, { status ->
        ready.complete(status == TextToSpeech.SUCCESS)
    }, if (installed(context, GOOGLE_TTS)) GOOGLE_TTS else null)

    init {
        tts.setAudioAttributes(
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build()
        )
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) = finish(utteranceId)
            @Deprecated("Deprecated in Java") override fun onError(utteranceId: String?) = finish(utteranceId)
            override fun onError(utteranceId: String?, errorCode: Int) = finish(utteranceId)
            override fun onStop(utteranceId: String?, interrupted: Boolean) = finish(utteranceId)
        })
    }

    private fun finish(id: String?) { id?.let { waiting.remove(it)?.let { c -> if (c.isActive) c.resume(Unit) } } }

    private fun pickVoices() {
        if (picked) return
        val all = runCatching { tts.voices?.toList() }.getOrNull().orEmpty()
            .filter { !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
        if (all.isEmpty()) return
        picked = true
        fun list(lang: String, country: String) = all
            .filter { it.locale.language == lang && (country.isEmpty() || it.locale.country == country) }
            .filter { !it.name.contains("legacy", true) }
            .sortedWith(compareByDescending<TtsVoice> { it.quality }.thenBy { it.isNetworkConnectionRequired }.thenBy { it.latency }.thenBy { it.name })
        val us = list("en", "US").ifEmpty { list("en", "") }
        enVoices["US"] = us
        enVoices["GB"] = list("en", "GB").ifEmpty { us }
        enVoices["AU"] = list("en", "AU").ifEmpty { enVoices["GB"]!! }
        koVoice = list("ko", "").firstOrNull()
    }

    /** 선생님마다 억양(나라)이 맞는 음성 중 하나를 고정으로 배정해서 목소리가 서로 다르게 들리게 한다. */
    private fun voiceFor(who: Teacher): TtsVoice? {
        val l = enVoices[who.accent] ?: enVoices["US"] ?: return null
        if (l.isEmpty()) return null
        val good = l.filter { it.quality >= l.first().quality - 100 }.ifEmpty { l }
        return good[Math.floorMod(who.id.hashCode(), good.size)]
    }

    override suspend fun say(text: String, lang: Lang, rate: Float, who: Teacher) {
        if (text.isBlank()) return
        if (withTimeoutOrNull(8000) { ready.await() } != true) return
        pickVoices()
        val id = "u" + ids.incrementAndGet()
        suspendCancellableCoroutine<Unit> { cont ->
            waiting[id] = cont
            cont.invokeOnCancellation { waiting.remove(id); tts.stop() }
            val v = if (lang == Lang.EN) voiceFor(who) else koVoice
            if (v != null) tts.setVoice(v)
            else tts.setLanguage(if (lang == Lang.KO) Locale.KOREA else when (who.accent) { "GB" -> Locale.UK; "AU" -> Locale("en", "AU"); else -> Locale.US })
            // 높낮이는 아주 조금만 (많이 바꾸면 기계음처럼 들림)
            tts.setPitch(1f + (who.pitch - 1f) * 0.25f)
            tts.setSpeechRate(rate.coerceIn(0.5f, 1.5f))
            if (tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id) != TextToSpeech.SUCCESS) finish(id)
        }
    }

    override suspend fun beep() {
        tone?.startTone(ToneGenerator.TONE_PROP_BEEP, 120)
        delay(220)
    }

    override suspend fun chime(good: Boolean) {
        if (good) { tone?.startTone(ToneGenerator.TONE_PROP_ACK, 160); delay(320) }
        else { tone?.startTone(ToneGenerator.TONE_PROP_NACK, 160); delay(320) }
    }

    override fun stop() {
        tts.stop()
        waiting.keys.toList().forEach { finish(it) }
    }

    fun shutdown() { stop(); tts.shutdown(); tone?.release() }

    companion object {
        const val GOOGLE_TTS = "com.google.android.tts"
        fun installed(c: Context, pkg: String) = runCatching { c.packageManager.getPackageInfo(pkg, 0); true }.getOrDefault(false)
    }
}
