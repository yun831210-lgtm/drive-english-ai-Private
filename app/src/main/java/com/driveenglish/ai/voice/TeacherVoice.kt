package com.driveenglish.ai.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import com.driveenglish.ai.ai.OpenAiSpeech
import com.driveenglish.ai.data.Progress
import com.driveenglish.ai.data.Teacher
import com.driveenglish.ai.engine.Lang
import com.driveenglish.ai.engine.Prefetch
import com.driveenglish.ai.engine.Voice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest
import kotlin.coroutines.resume

/**
 * 음성 엔진 선택:
 *  - 기기 음성 (무료, 오프라인 가능): AndroidVoice
 *  - OpenAI 음성 (원어민처럼 자연스러움, 유료): 선생님마다 다른 목소리와 말투. 실패하면 자동으로 기기 음성.
 *  - 휴대폰 AI 음성 (무료·오프라인): 영어는 Kokoro, 한국어는 Supertonic(받았으면) 또는 기기 음성.
 * 한 번 만든 음성은 휴대폰에 저장해 두고 다시 쓴다 (같은 문장은 요금이 다시 나가지 않음).
 */
class TeacherVoice(context: Context, private val device: AndroidVoice, private val p: Progress) : Voice {
    private val cacheDir = File(context.cacheDir, "voice").apply { mkdirs() }
    private var speechKey = ""
    private var speech: OpenAiSpeech? = null
    @Volatile private var player: MediaPlayer? = null
    @Volatile private var stopPlay: (() -> Unit)? = null
    @Volatile private var failures = 0
    /** stop() 할 때마다 +1. 음성을 받아 오는 동안 멈춤/건너뛰기가 눌렸으면 받은 뒤에 재생하지 않는다. */
    private val epoch = java.util.concurrent.atomic.AtomicInteger()
    private val lock = kotlinx.coroutines.sync.Mutex()
    /** 휴대폰 AI 목소리 (voiceEngine == "local"). */
    val local = LocalTts(context)
    private fun names() = listOf(p.nameEn, p.surnameEn)

    /** 앞으로 나올 문장을 뒤에서 미리 만들어 둔다 (휴대폰 AI 목소리일 때). rate 는 say() 에 넘기는 값과 같아야 한다. */
    override fun prefetch(lines: List<Prefetch>) {
        if (p.voiceEngine != "local") return
        local.prefetch(lines.map { l ->
            val ko = l.lang == Lang.KO
            Triple(l.text, ko, l.who to if (ko) KO_SPEED else l.rate / 0.9f)
        }.filter { (_, ko, _) -> if (ko) local.koreanAvailable else local.available }, names())
    }

    /** 수업 시작 전에 미리 모델을 올려 둔다 (첫 문장이 늦지 않게). */
    suspend fun warmUp() { if (p.voiceEngine == "local") withContext(Dispatchers.IO) { local.prepareKorean(); local.prepare(names()) } }

    private fun engine(): OpenAiSpeech? {
        if (p.voiceEngine != "openai" || p.openaiKeyEff().isBlank() || failures >= 3) return null
        if (speechKey != p.openaiKeyEff()) { speechKey = p.openaiKeyEff(); speech = OpenAiSpeech(p.openaiKeyEff().trim()) }
        return speech
    }

    override suspend fun say(text: String, lang: Lang, rate: Float, who: Teacher) {
        if (text.isBlank()) return
        val my = epoch.get()
        lock.lock()   // 한 번에 하나만 말한다 (미리 듣기 두 번 눌러도 겹치지 않게)
        try { sayLocked(text, lang, rate, who, my) } finally { lock.unlock() }
    }

    private suspend fun sayLocked(text: String, lang: Lang, rate: Float, who: Teacher, my: Int) {
        if (epoch.get() != my) return
        if (p.voiceEngine == "local" && lang == Lang.EN && local.available) {
            val done = withContext(Dispatchers.IO) { local.speak(text, who, rate / 0.9f, names()) }
            if (done || epoch.get() != my) return
            // 이 목소리가 못 읽는 문장(처음 보는 단어 등) → 기기 음성으로
        }
        if (p.voiceEngine == "local" && lang == Lang.KO && local.koreanAvailable) {
            val done = withContext(Dispatchers.IO) { local.speakKorean(text, who, KO_SPEED) }
            if (done || epoch.get() != my) return
        }
        val e = engine()
        if (e == null) { device.say(text, lang, rate, who); return }
        val speed = (if (lang == Lang.EN) rate / 0.9f else 1f).toDouble()   // 기본 0.9 를 OpenAI 의 보통 속도(1.0)로
        val file = withContext(Dispatchers.IO) {
            runCatching {
                val name = sha("${who.openAiVoice}|${who.voiceStyle}|$speed|$text") + ".mp3"
                val f = File(cacheDir, name)
                if (!f.exists() || f.length() == 0L) {
                    val style = if (lang == Lang.KO) "${who.voiceStyle} Speak natural Korean." else who.voiceStyle
                    f.writeBytes(e.synthesize(text, who.openAiVoice, style, speed))
                    trim()
                }
                f
            }.onFailure { failures++ }.getOrNull()
        }
        if (epoch.get() != my) return
        if (file == null) { device.say(text, lang, rate, who); return }
        failures = 0
        play(file)
    }

    private suspend fun play(f: File) = suspendCancellableCoroutine<Unit> { cont ->
        val mp = MediaPlayer()
        fun done() { stopPlay = null; runCatching { mp.release() }; if (player === mp) player = null; if (cont.isActive) cont.resume(Unit) }
        stopPlay = { runCatching { mp.stop() }; done() }
        cont.invokeOnCancellation { runCatching { mp.stop(); mp.release() } }
        try {
            mp.setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            mp.setDataSource(f.absolutePath)
            mp.setOnCompletionListener { done() }
            mp.setOnErrorListener { _, _, _ -> done(); true }
            mp.prepare()
            player = mp
            mp.start()
        } catch (_: Exception) { f.delete(); done() }
    }

    /** 저장된 음성이 60MB 를 넘으면 오래된 것부터 지운다. */
    private fun trim() {
        val files = cacheDir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) { if (total < 60L * 1024 * 1024) break; total -= f.length(); f.delete() }
    }

    private fun sha(s: String) = MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private companion object { const val KO_SPEED = 1.15f }

    override suspend fun beep() = device.beep()
    override suspend fun chime(good: Boolean) = device.chime(good)
    override fun stop() { epoch.incrementAndGet(); stopPlay?.invoke(); local.stop(); device.stop() }
    fun shutdown() { stop(); device.shutdown(); local.release() }
}
