package com.driveenglish.ai.voice

import android.content.Context
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig

/**
 * 휴대폰 AI 듣기 (Whisper small, 무료·오프라인). 녹음한 말 한 덩어리를 글자로 바꾼다.
 *  - 시험 결과(차 소음·거리·한국식 발음): Whisper small 이 가장 정확했다 (base·SenseVoice 보다 오류가 절반 이하).
 *  - 언어 자동 구분은 한국식 발음의 영어를 한국어로 잘못 적는다. 그래서 늘 영어 모드로 듣는다.
 *    영어 모드여도 한국어로 말하면 한국어로 적는다 (시험에서 확인).
 */
class LocalStt(private val ctx: Context) {
    private var rec: OfflineRecognizer? = null
    private val lock = Any()

    val available get() = LocalModels.isReady(ctx, LocalModels.Kind.EARS) && !CrashGuard.isOff(CrashGuard.Part.EARS)
    val vadAvailable get() = LocalModels.isReady(ctx, LocalModels.Kind.VAD) && !CrashGuard.isOff(CrashGuard.Part.VAD)

    /** 말 시작·끝 감지기 (Silero). 녹음할 때마다 새로 만든다 (아주 작다). 실패하면 null. */
    fun newVad(): Vad? {
        if (!vadAvailable) return null
        return runCatching {
            CrashGuard.watch(CrashGuard.Part.VAD) { Vad(null, VadModelConfig(
                sileroVadModelConfig = SileroVadModelConfig(model = LocalModels.file(ctx, LocalModels.Kind.VAD, "silero_vad.onnx").absolutePath,
                    threshold = 0.5f, minSilenceDuration = 0.25f, minSpeechDuration = 0.1f, windowSize = 512, maxSpeechDuration = 30f),
                sampleRate = 16_000, numThreads = 1,
            )) }
        }.getOrNull()
    }

    fun prepare(): Boolean = synchronized(lock) {
        if (rec != null) return true
        if (!available) return false
        val k = LocalModels.Kind.EARS
        rec = runCatching {
            CrashGuard.watch(CrashGuard.Part.EARS) { OfflineRecognizer(config = OfflineRecognizerConfig(
                modelConfig = OfflineModelConfig(
                    whisper = OfflineWhisperModelConfig(
                        encoder = LocalModels.file(ctx, k, "encoder.int8.onnx").absolutePath,
                        decoder = LocalModels.file(ctx, k, "decoder.int8.onnx").absolutePath,
                        language = "en",
                        tailPaddings = 1000,
                    ),
                    tokens = LocalModels.file(ctx, k, "tokens.txt").absolutePath,
                    modelType = "whisper",
                    numThreads = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, 6),
                ),
            )) }
        }.getOrNull()
        rec != null
    }

    /** 16kHz 모노 소리 → 글자. 실패하면 null. 블로킹 → IO 스레드에서. */
    fun transcribe(pcm: ShortArray): String? {
        if (!prepare()) return null
        val r = rec ?: return null
        return runCatching {
            synchronized(lock) { CrashGuard.watch(CrashGuard.Part.EARS) {
                val stream = r.createStream()
                try {
                    stream.acceptWaveform(FloatArray(pcm.size) { pcm[it] / 32768f }, 16_000)
                    r.decode(stream)
                    clean(r.getResult(stream).text)
                } finally { stream.release() }
            } }
        }.getOrNull()
    }

    fun release() = synchronized(lock) { rec?.release(); rec = null }

    companion object {
        // Whisper 가 조용한 소리에 지어내는 흔한 문장들
        private val HALLUCINATIONS = listOf("thanks for watching", "thank you for watching", "please subscribe", "subscribe to", "like and subscribe",
            "시청해 주셔서 감사합니다", "시청해주셔서 감사합니다", "구독과 좋아요", "mbc 뉴스", "자막 제공")

        fun clean(raw: String): String {
            var t = raw.replace(Regex("\\[[^\\]]*\\]|\\([^)]*\\)"), " ").replace(Regex("\\s+"), " ").trim()
            // 같은 문장을 두 번 적는 실수 ("오늘은 갔어요. 오늘은 갔어요.") → 한 번만
            val parts = t.split(Regex("(?<=[.!?。])\\s+")).filter { it.isNotBlank() }
            if (parts.size >= 2) t = parts.filterIndexed { i, x -> i == 0 || x.trim().lowercase() != parts[i - 1].trim().lowercase() }.joinToString(" ")
            val low = t.lowercase()
            if (HALLUCINATIONS.any { it in low }) return ""
            return t
        }

        /** 내 이름이 비슷하게 들리면 (Song Jun, Sung June…) 내 이름으로 고친다. */
        fun fixName(text: String, name: String): String {
            val n = name.lowercase().filter { it.isLetter() }
            if (n.length < 3 || text.isBlank()) return text
            val words = text.split(" ")
            for (len in 2 downTo 1) for (i in 0..words.size - len) {
                val raw = words.subList(i, i + len).joinToString(" ")
                val core = raw.lowercase().filter { it.isLetter() }
                if (core == n || core.length < 3) continue
                if (edit(core, n) <= maxOf(1, n.length / 4)) {
                    val tail = raw.takeLastWhile { !it.isLetter() }
                    return (words.subList(0, i) + listOf(name + tail) + words.subList(i + len, words.size)).joinToString(" ")
                }
            }
            return text
        }

        private fun edit(a: String, b: String): Int {
            val d = IntArray(b.length + 1) { it }
            for (i in 1..a.length) { var p = d[0]; d[0] = i; for (j in 1..b.length) { val t = d[j]; d[j] = minOf(d[j] + 1, d[j - 1] + 1, p + if (a[i - 1] == b[j - 1]) 0 else 1); p = t } }
            return d[b.length]
        }
    }
}
