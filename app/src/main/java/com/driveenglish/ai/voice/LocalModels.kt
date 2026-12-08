package com.driveenglish.ai.voice

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.apache.commons.compress.archivers.tar.TarArchiveInputStream
import org.apache.commons.compress.compressors.bzip2.BZip2CompressorInputStream
import java.io.BufferedInputStream
import java.io.File
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL

/**
 * 휴대폰 AI 모델 (무료, 인터넷 없이 동작) 내려받기·관리.
 *  - 목소리: Kokoro v1.0 (int8) — 자연스러운 영어 원어민 목소리 여러 개
 *  - 듣기: Whisper base (int8) — 영어·한국어 음성 인식
 *  - 한국어 목소리: Supertonic 3 (int8) — 자연스러운 한국어 (선택)
 * 모델 파일은 공개 모델 저장소(Hugging Face, 안 되면 GitHub)에서 한 번만 받아 앱 안에 저장한다.
 * 키도 요금도 필요 없다.
 */
object LocalModels {
    enum class Kind(val title: String, val dir: String, val approxMb: Int) {
        VOICE("휴대폰 AI 목소리", "kokoro-int8-multi-lang-v1_0", 130),
        EARS("휴대폰 AI 정밀 듣기", "whisper-base", 160),
        KOREAN_VOICE("휴대폰 AI 한국어 목소리", "supertonic-3-int8", 100),
        FAST_EARS("휴대폰 AI 빠른 듣기", "sense-voice-int8", 230),
        VAD("말 시작·끝 감지", "silero-vad", 2),
    }

    sealed class State {
        data object Missing : State()
        data class Downloading(val percent: Int, val note: String) : State()
        data object Ready : State()
        data class Failed(val why: String) : State()
    }

    /** direct: 파일 하나를 바로 받는 주소 (압축 묶음이 없는 작은 모델). */
    private class Source(val hfRepo: String, val files: List<Pair<String, String>>, val tarUrl: String, val tarDir: String, val direct: String = "")

    // (저장할 이름, 저장소 안 경로)
    private val SOURCES = mapOf(
        Kind.VOICE to Source(
            "csukuangfj/kokoro-int8-multi-lang-v1_0",
            listOf("model.int8.onnx" to "model.int8.onnx", "voices.bin" to "voices.bin", "tokens.txt" to "tokens.txt", "lexicon-us-en.txt" to "lexicon-us-en.txt"),
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/kokoro-int8-multi-lang-v1_0.tar.bz2",
            "kokoro-int8-multi-lang-v1_0",
        ),
        Kind.KOREAN_VOICE to Source(
            "csukuangfj/sherpa-onnx-supertonic-3-tts-int8-2026-05-11",
            listOf("duration_predictor.int8.onnx", "text_encoder.int8.onnx", "vector_estimator.int8.onnx", "vocoder.int8.onnx",
                "tts.json", "unicode_indexer.bin", "voice.bin").map { it to it },
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2",
            "sherpa-onnx-supertonic-3-tts-int8-2026-05-11",
        ),
        Kind.EARS to Source(
            "csukuangfj/sherpa-onnx-whisper-base",
            listOf("encoder.int8.onnx" to "base-encoder.int8.onnx", "decoder.int8.onnx" to "base-decoder.int8.onnx", "tokens.txt" to "base-tokens.txt"),
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-whisper-base.tar.bz2",
            "sherpa-onnx-whisper-base",
        ),
        Kind.FAST_EARS to Source(
            "csukuangfj/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09",
            listOf("model.int8.onnx" to "model.int8.onnx", "tokens.txt" to "tokens.txt"),
            "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09.tar.bz2",
            "sherpa-onnx-sense-voice-zh-en-ja-ko-yue-int8-2025-09-09",
        ),
        Kind.VAD to Source("", listOf("silero_vad.onnx" to "silero_vad.onnx"), "", "",
            direct = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx"),
    )

    private val states = Kind.entries.associateWith { MutableStateFlow<State>(State.Missing) }
    fun state(k: Kind): StateFlow<State> = states.getValue(k)

    fun dir(ctx: Context, k: Kind) = File(File(ctx.filesDir, "models"), k.dir)
    fun file(ctx: Context, k: Kind, name: String) = File(dir(ctx, k), name)

    fun isReady(ctx: Context, k: Kind): Boolean = File(dir(ctx, k), ".done").exists()

    /** 앱 시작 때 한 번: 이미 받은 모델이 있는지 상태를 맞춘다. */
    fun refresh(ctx: Context) {
        Kind.entries.forEach { k ->
            val s = states.getValue(k)
            if (s.value !is State.Downloading) s.value = if (isReady(ctx, k)) State.Ready else State.Missing
        }
    }

    /** 앱 안(assets/models)에 모델이 들어 있는지. 들어 있으면 내려받지 않고 꺼내 쓰기만 한다. */
    fun isBundled(ctx: Context, k: Kind): Boolean =
        runCatching { ctx.assets.list("models/${k.dir}")?.toSet().orEmpty().containsAll(SOURCES.getValue(k).files.map { it.first }) }.getOrDefault(false)

    /** 앱 시작 때: 앱에 들어 있는 모델을 휴대폰 저장소로 꺼내 둔다 (처음 한 번, 몇 초). */
    suspend fun installBundled(ctx: Context) {
        Kind.entries.filter { !isReady(ctx, it) && isBundled(ctx, it) }.forEach { download(ctx, it) }
    }

    fun sizeMb(ctx: Context, k: Kind): Int = ((dir(ctx, k).walkTopDown().filter { it.isFile }.sumOf { it.length() }) / (1024 * 1024)).toInt()

    fun delete(ctx: Context, k: Kind) {
        if (states.getValue(k).value is State.Downloading) return
        dir(ctx, k).deleteRecursively()
        states.getValue(k).value = State.Missing
    }

    /** 내려받기. 이미 받는 중이면 아무것도 안 한다. 끝나면 Ready, 실패하면 Failed. */
    suspend fun download(ctx: Context, k: Kind) = withContext(Dispatchers.IO) {
        val st = states.getValue(k)
        synchronized(st) {
            if (st.value is State.Downloading || isReady(ctx, k)) { if (isReady(ctx, k)) st.value = State.Ready; return@withContext }
            st.value = State.Downloading(0, "준비 중")
        }
        val src = SOURCES.getValue(k)
        val target = dir(ctx, k)
        val tmp = File(target.parentFile, target.name + ".part")
        try {
            tmp.deleteRecursively(); tmp.mkdirs()
            val ok = runCatching { fromAssets(ctx, k, src, tmp, st) }.getOrDefault(false) ||
                src.direct.isNotBlank() && runCatching { fromDirect(src, tmp, st) }.getOrDefault(false) ||
                src.hfRepo.isNotBlank() && runCatching { fromHuggingFace(src, tmp, st) }.getOrDefault(false) ||
                src.tarUrl.isNotBlank() && runCatching { fromGitHubTar(src, tmp, st) }.getOrElse { throw it }
            if (!ok) throw IllegalStateException("모델 파일을 찾지 못했어요")
            target.deleteRecursively()
            if (!tmp.renameTo(target)) throw IllegalStateException("저장하지 못했어요")
            File(target, ".done").writeText("ok")
            st.value = State.Ready
        } catch (e: Exception) {
            tmp.deleteRecursively()
            st.value = State.Failed(when {
                e is java.net.UnknownHostException || e is java.net.SocketTimeoutException || e is java.io.IOException && (e.message ?: "").contains("connect", true) -> "인터넷 연결을 확인해 주세요"
                e.message?.contains("No space", true) == true -> "휴대폰 저장 공간이 부족해요"
                else -> e.message ?: "내려받지 못했어요"
            })
        }
    }

    private fun open(url: String): HttpURLConnection {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 20_000; c.readTimeout = 60_000; c.instanceFollowRedirects = true
        c.setRequestProperty("User-Agent", "DriveEnglishAI")
        c.connect()
        if (c.responseCode !in 200..299) { c.disconnect(); throw java.io.FileNotFoundException("HTTP ${c.responseCode}") }
        return c
    }

    /** 앱 안에 들어 있는 모델 꺼내기 (인터넷 필요 없음). */
    private fun fromAssets(ctx: Context, k: Kind, src: Source, out: File, st: MutableStateFlow<State>): Boolean {
        if (!isBundled(ctx, k)) return false
        val total = src.files.sumOf { (name, _) -> runCatching { ctx.assets.openFd("models/${k.dir}/$name").use { it.length } }.getOrDefault(0L) }.coerceAtLeast(1)
        var got = 0L
        for ((name, _) in src.files) {
            ctx.assets.open("models/${k.dir}/$name").use { input ->
                File(out, name).outputStream().use { o -> copy(input, o) { n -> got += n; st.value = State.Downloading((got * 100 / total).toInt().coerceIn(0, 99), "앱에 들어 있는 모델 준비 중") } }
            }
        }
        return src.files.all { File(out, it.first).length() > 0 }
    }

    /** 파일 하나를 바로 받는다. */
    private fun fromDirect(src: Source, out: File, st: MutableStateFlow<State>): Boolean {
        val c = open(src.direct)
        c.inputStream.use { input -> File(out, src.files.first().first).outputStream().use { o -> copy(input, o) { st.value = State.Downloading(50, "받는 중") } } }
        c.disconnect()
        return File(out, src.files.first().first).length() > 0
    }

    /** 필요한 파일만 하나씩 받는다 (가장 작고 빠름). */
    private fun fromHuggingFace(src: Source, out: File, st: MutableStateFlow<State>): Boolean {
        val conns = src.files.map { (_, path) -> open("https://huggingface.co/${src.hfRepo}/resolve/main/$path") }
        val total = conns.sumOf { it.contentLengthLong.coerceAtLeast(0) }.coerceAtLeast(1)
        var got = 0L
        conns.forEachIndexed { i, c ->
            c.inputStream.use { input ->
                File(out, src.files[i].first).outputStream().use { o ->
                    copy(input, o) { n -> got += n; st.value = State.Downloading((got * 100 / total).toInt().coerceIn(0, 99), "${got / 1048576}MB / ${total / 1048576}MB") }
                }
            }
            c.disconnect()
        }
        return src.files.all { File(out, it.first).length() > 0 }
    }

    /** 예비 경로: GitHub 의 압축 묶음을 받으면서 필요한 파일만 꺼낸다. */
    private fun fromGitHubTar(src: Source, out: File, st: MutableStateFlow<State>): Boolean {
        val c = open(src.tarUrl)
        val total = c.contentLengthLong.coerceAtLeast(1)
        var got = 0L
        val counting = object : java.io.FilterInputStream(BufferedInputStream(c.inputStream, 1 shl 16)) {
            override fun read(b: ByteArray, off: Int, len: Int): Int = super.read(b, off, len).also { n ->
                if (n > 0) { got += n; st.value = State.Downloading((got * 100 / total).toInt().coerceIn(0, 99), "${got / 1048576}MB / ${total / 1048576}MB (압축 풀면서 받는 중)") }
            }
        }
        val wanted = src.files.associate { (save, path) -> "${src.tarDir}/$path" to save }
        TarArchiveInputStream(BZip2CompressorInputStream(counting)).use { tar ->
            while (true) {
                val e = tar.nextEntry ?: break
                val save = wanted[e.name.removePrefix("./")] ?: continue
                File(out, save).outputStream().use { o -> copy(tar, o) {} }
            }
        }
        c.disconnect()
        return src.files.all { File(out, it.first).length() > 0 }
    }

    private fun copy(input: InputStream, o: java.io.OutputStream, onBytes: (Int) -> Unit) {
        val buf = ByteArray(1 shl 16)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            o.write(buf, 0, n); onBytes(n)
        }
    }
}
