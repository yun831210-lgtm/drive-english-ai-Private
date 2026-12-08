package com.driveenglish.ai.voice

import android.content.Context
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig

/**
 * 휴대폰 AI 듣기 (Whisper, 무료·오프라인). 녹음한 말 한 덩어리를 글자로 바꾼다.
 *  - 따라 말하기처럼 영어를 기대할 때는 영어로만 알아듣고, 그 밖에는 영어·한국어를 스스로 구분한다.
 */
class LocalStt(private val ctx: Context) {
    private var rec: OfflineRecognizer? = null
    private val lock = Any()

    val available get() = LocalModels.isReady(ctx, LocalModels.Kind.EARS) && !CrashGuard.isOff(CrashGuard.Part.EARS)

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
                    numThreads = 4,
                ),
            )) }
        }.getOrNull()
        rec != null
    }

    /** 16kHz 모노 소리 → 글자. englishOnly=false 면 영어/한국어 자동 구분. 실패하면 null. 블로킹 → IO 스레드에서. */
    fun transcribe(pcm: ShortArray, englishOnly: Boolean): String? {
        if (!prepare()) return null
        val r = rec ?: return null
        return runCatching {
            synchronized(lock) { CrashGuard.watch(CrashGuard.Part.EARS) {
                val stream = r.createStream()
                try {
                    stream.setOption("language", if (englishOnly) "en" else "")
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
            val t = raw.replace(Regex("\\[[^\\]]*\\]|\\([^)]*\\)"), " ").replace(Regex("\\s+"), " ").trim()
            val low = t.lowercase()
            if (HALLUCINATIONS.any { it in low }) return ""
            return t
        }
    }
}
