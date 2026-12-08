package com.driveenglish.ai.voice

import android.content.Context
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.SileroVadModelConfig
import com.k2fsa.sherpa.onnx.Vad
import com.k2fsa.sherpa.onnx.VadModelConfig

/**
 * 휴대폰 AI 듣기 (Whisper, 무료·오프라인). 녹음한 말 한 덩어리를 글자로 바꾼다.
 *  - 따라 말하기처럼 영어를 기대할 때는 영어로만 알아듣고, 그 밖에는 영어·한국어를 스스로 구분한다.
 */
class LocalStt(private val ctx: Context) {
    private var rec: OfflineRecognizer? = null
    private var fast: OfflineRecognizer? = null
    private val lock = Any()

    private val whisperOk get() = LocalModels.isReady(ctx, LocalModels.Kind.EARS) && !CrashGuard.isOff(CrashGuard.Part.EARS)
    private val fastOk get() = LocalModels.isReady(ctx, LocalModels.Kind.FAST_EARS) && !CrashGuard.isOff(CrashGuard.Part.FAST_EARS)
    val available get() = whisperOk || fastOk
    val vadAvailable get() = LocalModels.isReady(ctx, LocalModels.Kind.VAD) && !CrashGuard.isOff(CrashGuard.Part.VAD)

    /** 빠른 듣기 (SenseVoice): 30초 창이 없는 방식이라 Whisper 보다 훨씬 빠르다. 영어·한국어 자동 구분. */
    fun prepareFast(): Boolean = synchronized(lock) {
        if (fast != null) return true
        if (!fastOk) return false
        val k = LocalModels.Kind.FAST_EARS
        fast = runCatching {
            CrashGuard.watch(CrashGuard.Part.FAST_EARS) { OfflineRecognizer(config = OfflineRecognizerConfig(
                modelConfig = OfflineModelConfig(
                    senseVoice = OfflineSenseVoiceModelConfig(model = LocalModels.file(ctx, k, "model.int8.onnx").absolutePath, language = "", useInverseTextNormalization = true),
                    tokens = LocalModels.file(ctx, k, "tokens.txt").absolutePath,
                    numThreads = 4,
                ),
            )) }
        }.getOrNull()
        fast != null
    }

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
        if (!whisperOk) return false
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

    /**
     * 16kHz 모노 소리 → 글자. 실패하면 null. 블로킹 → IO 스레드에서.
     *  - 말 끝 확인·중간 자막(quick)과 자유 대답은 빠른 듣기(SenseVoice)로.
     *  - 따라 말하기 채점(영어 기대, quick 아님)은 정밀 듣기(Whisper, 영어로만)로: 짧은 말이라 1초 안팎.
     */
    fun transcribe(pcm: ShortArray, englishOnly: Boolean, quick: Boolean = false): String? {
        val f = FloatArray(pcm.size) { pcm[it] / 32768f }
        if (englishOnly && !quick && prepare()) run(rec!!, f, CrashGuard.Part.EARS, "en")?.let { return it }
        if (prepareFast()) {
            val t = run(fast!!, f, CrashGuard.Part.FAST_EARS, null)
            if (t != null) {
                val hangul = t.any { it in '가'..'힣' }
                if (!(englishOnly && hangul) || quick || !whisperOk) return t
            }
        }
        if (!prepare()) return null
        return run(rec!!, f, CrashGuard.Part.EARS, if (englishOnly) "en" else "")
    }

    private fun run(r: OfflineRecognizer, f: FloatArray, part: CrashGuard.Part, lang: String?): String? = runCatching {
        synchronized(lock) { CrashGuard.watch(part) {
            val stream = r.createStream()
            try {
                if (lang != null) stream.setOption("language", lang)
                stream.acceptWaveform(f, 16_000)
                r.decode(stream)
                clean(r.getResult(stream).text)
            } finally { stream.release() }
        } }
    }.getOrNull()

    fun release() = synchronized(lock) { rec?.release(); rec = null; fast?.release(); fast = null }

    companion object {
        // Whisper 가 조용한 소리에 지어내는 흔한 문장들
        private val HALLUCINATIONS = listOf("thanks for watching", "thank you for watching", "please subscribe", "subscribe to", "like and subscribe",
            "시청해 주셔서 감사합니다", "시청해주셔서 감사합니다", "구독과 좋아요", "mbc 뉴스", "자막 제공")

        fun clean(raw: String): String {
            var t = raw.replace(Regex("<\\|[^|]*\\|>"), " ").replace(Regex("[\\u3040-\\u30ff\\u4e00-\\u9fff]"), " ").replace(Regex("\\[[^\\]]*\\]|\\([^)]*\\)"), " ").replace(Regex("\\s+"), " ").trim()
            // 빠른 듣기는 영어를 모두 대문자로 준다 → 보통 문장 모양으로
            if (t.any { it in 'A'..'Z' } && t.none { it in 'a'..'z' }) {
                t = t.lowercase().replace(Regex("\\bi\\b"), "I").replace(Regex("\\bi'"), "I'").replaceFirstChar { it.uppercase() }
            }
            val low = t.lowercase()
            if (HALLUCINATIONS.any { it in low }) return ""
            return t
        }
    }
}
