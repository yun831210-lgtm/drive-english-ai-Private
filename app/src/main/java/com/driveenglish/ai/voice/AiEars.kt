package com.driveenglish.ai.voice

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import com.driveenglish.ai.data.Progress
import com.driveenglish.ai.engine.Ears
import com.openai.client.OpenAIClient
import com.openai.client.okhttp.OpenAIOkHttpClient
import com.openai.models.audio.AudioModel
import com.openai.models.audio.transcriptions.TranscriptionCreateParams
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * 원거리 음성 인식 (AI 음성 인식). OpenAI(유료) 또는 휴대폰 AI(Whisper, 무료·오프라인).
 *  - 마이크 소리를 직접 녹음하면서 자동 음량 조절·잡음 제거를 켜고, 작게 들어온 목소리는 소프트웨어로 키운다.
 *  - 주변 소음 크기를 계속 재서 그보다 확실히 큰 소리가 나면 "말 시작", 2초 조용하면 "말 끝"으로 본다.
 *  - 녹음한 문장을 OpenAI 음성 인식(gpt-transcribe)으로 글자로 바꾼다. 한국식 발음·먼 거리에 강하다.
 *  - 키가 없거나, 꺼져 있거나, 실패하면 휴대폰 기본 음성 인식(fallback)을 그대로 쓴다.
 */
class AiEars(private val context: Context, private val p: Progress, private val fallback: Ears, private val onPartial: (String) -> Unit) : Ears {
    /** 휴대폰 AI 듣기 (무료·오프라인 Whisper). sttEngine == "local" 일 때. */
    val local = LocalStt(context)
    @Volatile private var stop = false
    private var clientKey = ""
    private var client: OpenAIClient? = null
    @Volatile private var failures = 0

    private fun cloud() = p.sttEngine == "openai" && p.openaiKeyEff().isNotBlank() && failures < 3
    private fun onDevice() = p.sttEngine == "local" && local.available
    private fun enabled() = cloud() || onDevice()

    private fun client(): OpenAIClient {
        if (clientKey != p.openaiKeyEff() || client == null) {
            clientKey = p.openaiKeyEff()
            client = OpenAIOkHttpClient.builder().apiKey(p.openaiKeyEff().trim()).maxRetries(1).timeout(java.time.Duration.ofSeconds(20)).build()
        }
        return client!!
    }

    override suspend fun listen(maxWaitMs: Long): String? = listen(maxWaitMs, "")

    override suspend fun listen(maxWaitMs: Long, expect: String): String? {
        if (!enabled()) return fallback.listen(maxWaitMs, expect)
        LocalTts.listening = true
        try { return listenAi(maxWaitMs, expect) } finally { LocalTts.listening = false }
    }

    private suspend fun listenAi(maxWaitMs: Long, expect: String): String? {
        stop = false
        val device = onDevice()
        var early: String? = null
        var checkedText: String? = null          // 마지막으로 확인할 때 알아들은 말 (그 뒤로 말을 더 안 했으면 그대로 쓴다)
        val pcm = withContext(Dispatchers.IO) {
            record(maxWaitMs, device) { soFar ->
                // 잠깐 멈췄을 때: 휴대폰 AI 로 지금까지 말을 알아듣고, 문장이 끝났으면 바로 끝낸다
                if (!device) return@record true
                val t = local.transcribe(boost(soFar))?.let { fix(it) } ?: return@record true
                checkedText = t
                if (t.isNotBlank()) onPartial(t)
                if (Endpoint.complete(t, expect)) { early = t; true } else { early = null; false }
            }
        } ?: return null   // 마이크 권한 없음
        if (pcm.isEmpty() || stop) return ""
        // 확인한 뒤로 말을 더 하지 않았을 때만 확인 결과를 그대로 쓴다 (더 말했으면 처음부터 다시 알아듣는다)
        if (!voiceAfterCheck) early?.let { return it }
        if (device) {
            if (!voiceAfterCheck) checkedText?.let { return it }
            onPartial("…")
            val heard = withContext(Dispatchers.IO) { local.transcribe(boost(pcm))?.let { fix(it) } }
                ?: return fallback.listen(maxWaitMs, expect)
            if (heard.isNotBlank()) onPartial(heard)
            return heard
        }
        onPartial("…")
        val text = withContext(Dispatchers.IO) {
            runCatching {
                val f = File(context.cacheDir, "utterance.wav")
                f.writeBytes(wav(boost(pcm)))
                val params = TranscriptionCreateParams.builder()
                    .file(f.toPath())
                    .model(AudioModel.GPT_TRANSCRIBE)
                    .prompt("A Korean adult practicing English while driving. Usually English with a Korean accent, sometimes Korean.")
                    .build()
                client().audio().transcriptions().create(params).transcription().map { it.text() }.orElse("").trim()
            }.onFailure { failures++ }.getOrNull()
        }
        if (text == null) return fallback.listen(maxWaitMs, expect)   // 인터넷 문제 등: 이번엔 휴대폰 음성 인식으로
        failures = 0
        if (text.isNotBlank()) onPartial(text)
        return text
    }

    override fun cancel() { stop = true; fallback.cancel() }

    /** 내 영어 이름이 비슷하게 들리면 내 이름으로 고친다. */
    private fun fix(t: String) = if (p.nameEn.isNotBlank()) LocalStt.fixName(t, p.nameEn.trim()) else t

    // ---------------- 녹음 + 말 시작/끝 감지 ----------------
    /**
     * 말한 부분만 잘라서 16kHz 모노 PCM 으로 돌려준다. 말이 없으면 빈 배열, 마이크를 못 쓰면 null.
     *  - 말 시작·끝은 휴대폰 AI 감지기(Silero)로 판단한다: 차 소음·음악과 사람 목소리를 구분한다. 없으면 소리 크기로 판단.
     *  - 0.55초 멈추면 문장이 끝났는지 확인 → 끝났으면 바로 끝. 끝나지 않았으면(and, the… 로 끝남) 2.5초까지 기다린다.
     */
    @SuppressLint("MissingPermission")
    @Volatile private var voiceAfterCheck = true

    /**
     * 마이크는 쉬지 않고 계속 읽는다. 문장이 끝났는지 확인(알아듣기, 휴대폰에서 1~3초)은 다른 스레드에서 하고,
     * 그동안 들어온 말도 놓치지 않는다. 확인하는 사이에 다시 말하기 시작했으면 그 확인 결과는 버린다.
     * (예전에는 확인하는 동안 마이크를 못 읽어서 "I'm … Sungjun" 의 뒷말이 사라졌다)
     */
    private suspend fun record(maxWaitMs: Long, device: Boolean, finished: (ShortArray) -> Boolean): ShortArray? {
        val rate = 16_000
        val frame = 512   // 32ms (감지기 한 번 분량)
        val frameMs = 32
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = runCatching {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, max(minBuf, rate * 2 * 8))
        }.getOrNull() ?: return null
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return null }
        val agc = if (AutomaticGainControl.isAvailable()) runCatching { AutomaticGainControl.create(rec.audioSessionId)?.apply { enabled = true } }.getOrNull() else null
        val ns = if (NoiseSuppressor.isAvailable()) runCatching { NoiseSuppressor.create(rec.audioSessionId)?.apply { enabled = true } }.getOrNull() else null
        val vad = local.newVad()   // 유료 듣기에서도 말 시작·끝 감지에 쓴다
        val checkMs = if (device) 550 else 800        // 이만큼 멈추면 문장이 끝났는지 확인
        val endMs = if (vad != null) 1500 else 2000   // 확인 못 했을 때 이만큼 조용하면 끝
        val waitMoreMs = 2500                          // 문장이 덜 끝났으면 이만큼 기다린다
        val out = ShortArrayBuilder()
        val pre = ArrayDeque<ShortArray>()             // 말 시작 직전 0.5초도 함께 (첫 소리가 잘리지 않게)
        val exec = java.util.concurrent.Executors.newSingleThreadExecutor()
        var check: java.util.concurrent.Future<Boolean>? = null
        try {
            rec.startRecording()
            val t0 = System.currentTimeMillis()
            var floor = -1.0                           // 주변 소음 크기 (감지기가 없을 때)
            var speechFrames = 0; var talking = false; var quietMs = 0; var spokenMs = 0
            var checked = false; var incomplete = false; voiceAfterCheck = true
            while (coroutineContext.isActive && !stop) {
                val chunk = readFull(rec, frame) ?: continue
                val now = System.currentTimeMillis() - t0
                val voice: Boolean; val silent: Boolean
                if (vad != null) {
                    val prob = if (chunk.size != frame) 0f else runCatching { vad.compute(FloatArray(chunk.size) { chunk[it] / 32768f }) }.getOrDefault(0f)
                    voice = prob > 0.5f; silent = prob < 0.35f
                } else {
                    val r = rms(chunk)
                    if (floor < 0) floor = r
                    if (!talking || r < floor * 2) floor = if (r < floor) floor * 0.9 + r * 0.1 else floor * 0.995 + r * 0.005
                    voice = r > max(floor * 2.6, 120.0); silent = !voice
                }
                if (!talking) {
                    pre.addLast(chunk); if (pre.size > 16) pre.removeFirst()
                    speechFrames = if (voice) speechFrames + 1 else max(0, speechFrames - 1)
                    if (speechFrames >= (if (vad != null) 3 else 4)) { talking = true; pre.forEach { out.add(it) }; pre.clear(); quietMs = 0 }   // 0.1초 이상 목소리 → 말 시작
                    else if (now > maxWaitMs) break
                    continue
                }
                out.add(chunk); spokenMs += frameMs
                if (voice) { quietMs = 0; checked = false; incomplete = false; voiceAfterCheck = true } else if (silent) quietMs += frameMs
                // 잠깐 멈췄다: 다른 스레드에서 확인 시작 (마이크는 계속 읽는다)
                if (quietMs >= checkMs && !checked && check == null && spokenMs >= 400) {
                    checked = true; voiceAfterCheck = false
                    val snap = out.build()
                    check = exec.submit<Boolean> { runCatching { finished(snap) }.getOrDefault(false) }
                }
                // 확인이 끝났다: 그 사이 다시 말하지 않았으면 결과대로
                check?.let { c ->
                    if (c.isDone) {
                        check = null
                        val done = runCatching { c.get() }.getOrDefault(false)
                        if (!voiceAfterCheck) { if (done) return out.build() else incomplete = true }
                    }
                }
                if (check == null && quietMs >= (if (incomplete) waitMoreMs else endMs)) break
                if (spokenMs > 30_000) break
            }
            if (!talking || spokenMs < 250) return ShortArray(0)
            if (check != null) voiceAfterCheck = true   // 확인이 아직 안 끝났으면 처음부터 다시 알아듣는다
            return out.build()
        } finally {
            exec.shutdown()
            runCatching { rec.stop() }; rec.release(); agc?.release(); ns?.release(); runCatching { vad?.release() }
        }
    }

    /** 정확히 n 개를 읽는다 (마이크가 덜 주면 이어서 읽음). 실패하면 null. */
    private fun readFull(rec: AudioRecord, n: Int): ShortArray? {
        val buf = ShortArray(n); var got = 0
        while (got < n) { val r = rec.read(buf, got, n - got); if (r <= 0) return if (got == 0) null else buf.copyOf(got); got += r }
        return buf
    }

    private fun rms(a: ShortArray): Double { var s = 0.0; for (v in a) s += v.toDouble() * v; return sqrt(s / max(1, a.size)) }

    /** 멀리서 말해 작게 녹음된 소리를 키운다 (최대 12배, 가장 큰 소리가 꽉 차지 않게). */
    private fun boost(a: ShortArray): ShortArray {
        var peak = 1
        for (v in a) peak = max(peak, abs(v.toInt()))
        val g = min(12.0, 26000.0 / peak)
        if (g <= 1.05) return a
        return ShortArray(a.size) { (a[it] * g).toInt().coerceIn(-32768, 32767).toShort() }
    }

    private fun wav(pcm: ShortArray, rate: Int = 16_000): ByteArray {
        val data = ByteBuffer.allocate(pcm.size * 2).order(ByteOrder.LITTLE_ENDIAN).apply { pcm.forEach { putShort(it) } }.array()
        val h = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        h.put("RIFF".toByteArray()).putInt(36 + data.size).put("WAVE".toByteArray())
        h.put("fmt ".toByteArray()).putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        h.put("data".toByteArray()).putInt(data.size)
        return ByteArrayOutputStream().apply { write(h.array()); write(data) }.toByteArray()
    }

    private class ShortArrayBuilder {
        private var a = ShortArray(16_000 * 4); private var n = 0
        fun add(c: ShortArray) { if (n + c.size > a.size) a = a.copyOf(max(a.size * 2, n + c.size)); c.copyInto(a, n); n += c.size }
        fun build() = a.copyOf(n)
    }
}


/** 말이 끝났는지 판단: 따라 말하기는 기대 문장을 거의 다 말했는지, 그 밖에는 문장이 이어질 말로 끝나지 않았는지. */
object Endpoint {
    private val DANGLING = setOf("and", "but", "or", "so", "because", "the", "a", "an", "to", "of", "in", "on", "at", "for", "with", "from",
        "my", "your", "his", "her", "our", "their", "i", "i'm", "is", "are", "was", "were", "am", "be", "um", "uh", "like", "if", "when",
        "that", "than", "very", "really", "can", "could", "would", "will", "should", "do", "does", "did", "have", "has", "want", "going", "gonna", "it's", "there")
    private val KO_DANGLING = listOf("그리고", "그래서", "근데", "음", "어", "저기", "그", "는데", "고", "서", "면", "랑", "하고")

    private fun toks(s: String) = s.lowercase().replace('’', '\'').replace(Regex("[^a-z0-9'가-힣 ]"), " ").split(Regex("\\s+")).filter { it.isNotBlank() }

    fun complete(heard: String, expect: String): Boolean {
        val t = heard.trim()
        if (t.isEmpty() || t.endsWith("...") || t.endsWith("…") || t.endsWith(",")) return false
        val have = toks(t)
        if (have.isEmpty()) return false
        if (expect.isNotBlank()) {
            val want = toks(expect)
            if (want.isEmpty()) return true
            val left = have.toMutableList()
            val hit = want.count { left.remove(it) }
            // 거의 다 말했거나, 마지막 단어까지 말했으면 끝
            return hit >= Math.ceil(want.size * 0.85).toInt().coerceAtLeast(1) || have.last() == want.last() || have.size >= want.size
        }
        val last = have.last()
        if (last in DANGLING) return false
        if (KO_DANGLING.any { last == it || (last.length > 1 && it.length == 1 && last.endsWith(it) && last.first() in '가'..'힣') }) return false
        return true
    }
}
