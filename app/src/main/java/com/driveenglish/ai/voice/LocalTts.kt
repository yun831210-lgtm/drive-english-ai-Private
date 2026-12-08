package com.driveenglish.ai.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import com.driveenglish.ai.data.Teacher
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import java.io.File

/**
 * 휴대폰 AI 목소리 (무료·오프라인).
 *  - 영어: Kokoro (선생님마다 다른 원어민 목소리)
 *  - 한국어: Supertonic 3 (선택해서 받으면). 없으면 한국어는 휴대폰 기본 음성이 읽는다.
 *  - 사전에 없는 단어(처음 보는 이름 등)가 있으면 false 를 돌려주고, 그 문장은 기본 음성이 대신 읽는다.
 *  - 학습자 이름은 따로 발음 사전을 만들어 넣는다 (예: Yunho → jˈunhO).
 */
class LocalTts(private val ctx: Context) {
    private var tts: OfflineTts? = null
    private var ko: OfflineTts? = null
    private var words: Set<String> = emptySet()
    private var userNames = ""
    private val lock = Any()
    @Volatile private var stopFlag = false
    @Volatile private var track: AudioTrack? = null

    val available get() = LocalModels.isReady(ctx, LocalModels.Kind.VOICE) && !CrashGuard.isOff(CrashGuard.Part.VOICE)
    val koreanAvailable get() = LocalModels.isReady(ctx, LocalModels.Kind.KOREAN_VOICE) && !CrashGuard.isOff(CrashGuard.Part.KOREAN)

    /** 한국어 모델을 메모리에 올린다. 블로킹 → IO 스레드에서. */
    fun prepareKorean(): Boolean = synchronized(lock) {
        if (ko != null) return true
        if (!koreanAvailable) return false
        val k = LocalModels.Kind.KOREAN_VOICE
        fun f(n: String) = LocalModels.file(ctx, k, n).absolutePath
        ko = runCatching {
            CrashGuard.watch(CrashGuard.Part.KOREAN) { OfflineTts(config = OfflineTtsConfig(model = OfflineTtsModelConfig(
                supertonic = OfflineTtsSupertonicModelConfig(
                    durationPredictor = f("duration_predictor.int8.onnx"), textEncoder = f("text_encoder.int8.onnx"),
                    vectorEstimator = f("vector_estimator.int8.onnx"), vocoder = f("vocoder.int8.onnx"),
                    ttsJson = f("tts.json"), unicodeIndexer = f("unicode_indexer.bin"), voiceStyle = f("voice.bin"),
                ),
                numThreads = 4,
            ))) }
        }.getOrNull()
        ko != null
    }

    /** 한국어 읽기. 끝까지 읽었으면 true, 못 읽으면 false → 기본 음성으로. 블로킹 → IO 스레드에서. */
    fun speakKorean(text: String, who: Teacher, speed: Float): Boolean {
        val job = koJob(text, who, speed) ?: return false
        if (job.text.isBlank()) return true
        return CrashGuard.watch(CrashGuard.Part.KOREAN) { play(job) }
    }

    /** 모델을 메모리에 올린다 (처음 1~2초). 이름이 바뀌면 다시 만든다. 블로킹 → IO 스레드에서. */
    fun prepare(names: List<String>): Boolean = synchronized(lock) {
        if (!available) return false
        val key = names.filter { it.isNotBlank() }.joinToString(",")
        if (tts != null && key == userNames) return true
        runCatching {
            val k = LocalModels.Kind.VOICE
            if (words.isEmpty()) words = LocalModels.file(ctx, k, "lexicon-us-en.txt").useLines { seq -> seq.mapNotNull { l -> l.substringBefore(' ').takeIf { it.isNotBlank() } }.toHashSet() }
            val extra = File(LocalModels.dir(ctx, k), "user-lexicon.txt")
            extra.writeText(names.filter { it.isNotBlank() && it.lowercase() !in words }.flatMap { it.split(Regex("[\\s-]+")) }
                .filter { it.isNotBlank() && it.lowercase() !in words }.distinct()
                .joinToString("") { "${it.lowercase()} ${Romaja.toPhones(it).toList().joinToString(" ")}\n" })
            tts?.release()
            tts = CrashGuard.watch(CrashGuard.Part.VOICE) { OfflineTts(config = OfflineTtsConfig(
                model = OfflineTtsModelConfig(
                    kokoro = OfflineTtsKokoroModelConfig(
                        model = LocalModels.file(ctx, k, "model.onnx").absolutePath,
                        voices = LocalModels.file(ctx, k, "voices.bin").absolutePath,
                        tokens = LocalModels.file(ctx, k, "tokens.txt").absolutePath,
                        lexicon = extra.absolutePath + "," + LocalModels.file(ctx, k, "lexicon-us-en.txt").absolutePath,
                        lang = "en-us",
                    ),
                    numThreads = (Runtime.getRuntime().availableProcessors() - 2).coerceIn(2, 6),
                ),
            )) }
            userNames = key
            words = words + names.flatMap { it.lowercase().split(Regex("[\\s-]+")) }.filter { it.isNotBlank() }
            true
        }.getOrElse { tts?.release(); tts = null; false }
    }

    /**
     * 읽기. 끝까지 읽었으면 true. 이 목소리로 못 읽는 문장(사전에 없는 단어)이거나 실패하면 false → 호출한 쪽이 기본 음성으로.
     * 블로킹 → IO 스레드에서.
     */
    fun speak(text: String, who: Teacher, speed: Float, names: List<String>): Boolean {
        val job = enJob(text, who, speed, names) ?: return false
        if (job.text.isBlank()) return true
        return CrashGuard.watch(CrashGuard.Part.VOICE) { play(job) }
    }

    // ---------------- 만들어 둔 소리 저장 + 미리 만들기 ----------------
    // 같은 문장은 한 번만 만든다. 수업이 시작되면 앞으로 나올 문장을 뒤에서 미리 만들어 두어서 기다림 없이 바로 읽는다.
    private class Job(val korean: Boolean, val text: String, val cfg: GenerationConfig, val key: String)

    private val cacheDir = File(ctx.cacheDir, "ai-voice").apply { mkdirs() }
    private fun cacheFile(key: String) = File(cacheDir, key + ".pcm")
    private fun sha(s: String) = java.security.MessageDigest.getInstance("SHA-1").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun enJob(text: String, who: Teacher, speed: Float, names: List<String>): Job? {
        if (!prepare(names)) return null
        val clean = Spoken.normalize(text)
        if (clean.isBlank()) return Job(false, "", GenerationConfig(), "")
        if (!Spoken.allKnown(clean, words)) return null
        val sp = (Math.round(speed.coerceIn(0.6f, 1.4f) * 100) / 100f)
        val sid = voiceOf(who)
        return Job(false, clean, GenerationConfig(sid = sid, speed = sp, silenceScale = 0.2f), sha("kokoro32|$sid|$sp|$clean"))
    }

    private fun koJob(text: String, who: Teacher, speed: Float): Job? {
        if (!prepareKorean()) return null
        val clean = text.replace(Regex("\\s+"), " ").trim()
        if (clean.isBlank()) return Job(true, "", GenerationConfig(), "")
        // voice.bin 순서: F1~F5 (0~4), M1~M5 (5~9)
        val sid = if (who.female) 0 else 5
        val sp = (Math.round(speed.coerceIn(0.8f, 1.4f) * 100) / 100f)
        return Job(true, clean, GenerationConfig(sid = sid, speed = sp, numSteps = 5, extra = mapOf("lang" to "ko")), sha("supertonic|$sid|$sp|$clean"))
    }

    @Volatile private var liveWaiting = false
    private val queue = java.util.concurrent.LinkedBlockingDeque<() -> Job?>()
    private val worker = Thread({
        android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND)
        while (true) {
            val make = runCatching { queue.take() }.getOrNull() ?: continue
            runCatching {
                val job = make() ?: return@runCatching
                if (job.text.isBlank() || cacheFile(job.key).exists()) return@runCatching
                while (liveWaiting || listening) Thread.sleep(50)   // 지금 읽는 문장이 먼저, 내가 말하는 동안은 쉰다 (알아듣기에 휴대폰 힘을 몰아준다)
                CrashGuard.watch(if (job.korean) CrashGuard.Part.KOREAN else CrashGuard.Part.VOICE) {
                    synchronized(lock) {
                        val engine = (if (job.korean) ko else tts) ?: return@synchronized
                        val feed = Feed(null, background = true)
                        engine.generateWithConfigAndCallback(job.text, job.cfg, feed)
                        if (!feed.aborted) save(job.key, engine.sampleRate(), feed.collected())
                    }
                }
            }
        }
    }, "voice-prefetch").apply { isDaemon = true; start() }

    /** 앞으로 나올 문장들을 미리 만들어 둔다 (순서대로). 새 수업이면 이전 목록은 버린다. */
    fun prefetch(items: List<Triple<String, Boolean, Pair<Teacher, Float>>>, names: List<String>) {
        queue.clear()
        for ((text, korean, wp) in items) {
            if (text.isBlank()) continue
            queue.add { if (korean) koJob(text, wp.first, wp.second) else enJob(text, wp.first, wp.second, names) }
        }
    }

    private fun save(key: String, rate: Int, samples: FloatArray) {
        if (samples.isEmpty()) return
        runCatching {
            val bb = java.nio.ByteBuffer.allocate(4 + samples.size * 2).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            bb.putInt(rate)
            for (v in samples) bb.putShort((v.coerceIn(-1f, 1f) * 32767).toInt().toShort())
            val tmp = File(cacheDir, "$key.tmp"); tmp.writeBytes(bb.array()); tmp.renameTo(cacheFile(key))
            trim()
        }
    }

    /** 저장한 소리가 200MB 를 넘으면 오래된 것부터 지운다. */
    private fun trim() {
        val files = cacheDir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) { if (total < 200L * 1024 * 1024) break; total -= f.length(); f.delete() }
    }

    private fun newTrack(rate: Int): AudioTrack {
        val minBuf = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        return AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_FLOAT).setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(maxOf(minBuf, rate))   // 약 0.25초
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
    }

    /** 저장해 둔 소리가 있으면 바로, 없으면 만들어지는 대로 재생(하면서 저장). 끝까지 읽었으면 true. */
    private fun play(job: Job): Boolean {
        stopFlag = false
        val cached = cacheFile(job.key)
        if (cached.exists()) {
            val ok = runCatching { playCached(cached) }.getOrDefault(false)
            if (ok) return true
            cached.delete()
        }
        liveWaiting = true
        var written = 0
        var t: AudioTrack? = null
        return try {
            synchronized(lock) {
                liveWaiting = false
                val engine = (if (job.korean) ko else tts) ?: return false
                val tr = newTrack(engine.sampleRate())
                t = tr; track = tr
                tr.play()
                val feed = Feed(tr, background = false)
                engine.generateWithConfigAndCallback(job.text, job.cfg, feed)
                written = feed.written
                if (!stopFlag && written > 0) save(job.key, engine.sampleRate(), feed.collected())
            }
            t?.let { written += padTail(it, it.sampleRate); waitDone(it, written) }
            written > 0 || stopFlag
        } catch (_: Throwable) {
            written > 0   // 읽다가 실패: 이미 소리가 났으면 다시 읽지 않는다
        } finally {
            liveWaiting = false
            t?.let { runCatching { it.stop() }; it.release(); if (track === it) track = null }
        }
    }

    private fun playCached(f: File): Boolean {
        val bytes = f.readBytes()
        val bb = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        val rate = bb.int
        val n = (bytes.size - 4) / 2
        val samples = FloatArray(n) { bb.short / 32768f }
        val t = newTrack(rate); track = t
        try {
            t.play()
            var i = 0
            while (i < n && !stopFlag) { val c = minOf(4800, n - i); t.write(samples, i, c, AudioTrack.WRITE_BLOCKING); i += c }
            waitDone(t, n + padTail(t, rate))
        } finally { runCatching { t.stop() }; t.release(); if (track === t) track = null }
        f.setLastModified(System.currentTimeMillis())
        return true
    }

    /**
     * 끝에 0.3초 조용한 소리를 덧붙인다. 블루투스·차 스피커는 소리가 늦게 나와서,
     * 마지막 소리까지 다 나오기 전에 멈추면 말끝이 잘린다. 덧붙인 조용한 소리까지 기다리면 말끝이 다 나온다.
     */
    private fun padTail(t: AudioTrack, rate: Int): Int {
        if (stopFlag) return 0
        val n = rate * 3 / 10
        runCatching { t.write(FloatArray(n), 0, n, AudioTrack.WRITE_BLOCKING) }.onFailure { return 0 }
        return n
    }

    /** 남은 소리가 다 나올 때까지 기다린다. */
    private fun waitDone(t: AudioTrack, written: Int) {
        val end = System.currentTimeMillis() + 4000
        while (!stopFlag && t.playbackHeadPosition < written && System.currentTimeMillis() < end) Thread.sleep(20)
    }

    /**
     * 엔진이 소리 조각을 만들 때마다 부르는 함수.
     * 엔진(JNI)은 invoke(float[]) → Integer 모양의 함수를 찾는다. Kotlin 람다는 이 모양이 아닐 수 있어서
     * (그러면 앱이 꺼진다) 정확한 모양의 클래스로 만든다.
     * 미리 만들기(background)는 지금 읽어야 할 문장이 생기면 멈춘다.
     */
    private inner class Feed(private val t: AudioTrack?, private val background: Boolean) : (FloatArray) -> Int {
        var written = 0
        var aborted = false
        private val parts = ArrayList<FloatArray>()
        fun collected(): FloatArray { val out = FloatArray(parts.sumOf { it.size }); var i = 0; parts.forEach { it.copyInto(out, i); i += it.size }; return out }
        override fun invoke(samples: FloatArray): Int {
            if (background) { if (liveWaiting || listening) { aborted = true; return 0 }; parts.add(samples.copyOf()); return 1 }
            if (stopFlag) return 0
            parts.add(samples.copyOf())
            t?.write(samples, 0, samples.size, AudioTrack.WRITE_BLOCKING); written += samples.size
            return 1
        }
    }

    fun stop() { stopFlag = true; runCatching { track?.pause(); track?.flush() } }

    fun release() = synchronized(lock) { tts?.release(); tts = null; userNames = ""; releaseKorean() }
    fun releaseKorean() = synchronized(lock) { ko?.release(); ko = null }

    companion object {
        /** 내가 말하고 알아듣는 동안 true: 다음 문장 미리 만들기를 멈춘다. */
        @Volatile @JvmStatic var listening = false
        /** 선생님마다 다른 Kokoro 목소리 번호 (voices.bin 순서). */
        fun voiceOf(t: Teacher): Int = when (t.id) {
            "hana" -> 9      // af_sarah
            "emma" -> 3      // af_heart
            "jake" -> 18     // am_puck
            "grace" -> 1     // af_aoede
            "brown" -> 17    // am_onyx
            "mia" -> 2       // af_bella
            "daniel" -> 16   // am_michael
            else -> if (t.female) 3 else 16
        }
    }
}

/** 영어 문장을 소리 내 읽기 좋게 바꾼다: 숫자·시간·기호를 단어로. 사전에 없는 단어 검사. */
object Spoken {
    private val ONES = arrayOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine", "ten", "eleven", "twelve",
        "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")
    private val TENS = arrayOf("", "", "twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
    private val ORD = mapOf("one" to "first", "two" to "second", "three" to "third", "five" to "fifth", "eight" to "eighth", "nine" to "ninth", "twelve" to "twelfth")

    fun number(n: Long): String = when {
        n < 0 -> "minus " + number(-n)
        n < 20 -> ONES[n.toInt()]
        n < 100 -> TENS[(n / 10).toInt()] + if (n % 10 != 0L) " " + ONES[(n % 10).toInt()] else ""
        n < 1000 -> ONES[(n / 100).toInt()] + " hundred" + if (n % 100 != 0L) " " + number(n % 100) else ""
        n < 1_000_000 -> number(n / 1000) + " thousand" + if (n % 1000 != 0L) " " + number(n % 1000) else ""
        n < 1_000_000_000 -> number(n / 1_000_000) + " million" + if (n % 1_000_000 != 0L) " " + number(n % 1_000_000) else ""
        else -> n.toString().map { ONES[it - '0'] }.joinToString(" ")
    }

    private fun ordinal(n: Long): String {
        val w = number(n)
        val last = w.substringAfterLast(' ')
        val head = w.removeSuffix(last)
        val o = ORD[last] ?: if (last.endsWith("y")) last.dropLast(1) + "ieth" else last + "th"
        return head + o
    }

    /** 연도처럼 읽기: 1990 → nineteen ninety, 2026 → twenty twenty-six */
    private fun year(n: Long): String = when {
        n in 2000..2009 -> number(n)
        n in 1100..2099 && n % 100 == 0L -> number(n / 100) + " hundred"
        n in 1100..2099 -> number(n / 100) + " " + (if (n % 100 < 10) "oh " else "") + number(n % 100)
        else -> number(n)
    }

    fun normalize(raw: String): String {
        var s = raw.replace('’', '\'').replace('‘', '\'').replace('“', '"').replace('”', '"').replace("—", ", ").replace("–", " to ")
        s = s.replace(Regex("\\b(Mr|MR)\\.?(?=\\s)"), "Mister").replace(Regex("\\bMrs\\.?(?=\\s)"), "Missus").replace(Regex("\\bMs\\.?(?=\\s)"), "Miz")
            .replace(Regex("\\bDr\\.?(?=\\s)"), "Doctor").replace(Regex("\\bSt\\.(?=\\s)"), "Street").replace("&", " and ")
            .replace(Regex("\\be\\.g\\.", RegexOption.IGNORE_CASE), "for example").replace(Regex("\\bi\\.e\\.", RegexOption.IGNORE_CASE), "that is")
            .replace(Regex("\\b(a\\.m\\.|am)\\b(?=[\\s.,!?]|$)"), "A M").replace(Regex("\\b(p\\.m\\.|pm)\\b(?=[\\s.,!?]|$)"), "P M")
            .replace(Regex("\\b([AaPp])\\.?[Mm]\\.(?=\\s|$)"), "$1 M")
        // 시간 7:30 → seven thirty, 7:05 → seven oh five, 7:00 → seven o'clock
        s = Regex("\\b(\\d{1,2}):(\\d{2})\\b").replace(s) { m ->
            val h = m.groupValues[1].toLong(); val mm = m.groupValues[2].toLong()
            number(h) + when { mm == 0L -> " o'clock"; mm < 10 -> " oh " + number(mm); else -> " " + number(mm) }
        }
        // 돈 $12.50 → twelve dollars fifty, ₩5000 → five thousand won
        s = Regex("\\$(\\d[\\d,]*)(?:\\.(\\d{2}))?").replace(s) { m ->
            val d = m.groupValues[1].replace(",", "").toLong(); val c = m.groupValues[2]
            number(d) + (if (d == 1L) " dollar" else " dollars") + if (c.isNotEmpty() && c != "00") " " + number(c.toLong()) else ""
        }
        s = Regex("[₩](\\d[\\d,]*)").replace(s) { m -> number(m.groupValues[1].replace(",", "").toLong()) + " won" }
        s = Regex("(\\d+(?:\\.\\d+)?)%").replace(s) { m -> m.groupValues[1] + " percent" }
        // 서수 1st 2nd 3rd 4th
        s = Regex("\\b(\\d+)(st|nd|rd|th)\\b", RegexOption.IGNORE_CASE).replace(s) { m -> ordinal(m.groupValues[1].toLong()) }
        // 소수 3.5 → three point five
        s = Regex("\\b(\\d+)\\.(\\d+)\\b").replace(s) { m -> number(m.groupValues[1].toLong()) + " point " + m.groupValues[2].map { ONES[it - '0'] }.joinToString(" ") }
        // 연도 / 일반 숫자
        s = Regex("\\b(\\d[\\d,]*)\\b").replace(s) { m ->
            val t = m.groupValues[1]
            val n = t.replace(",", "").toLongOrNull() ?: return@replace t
            if (!t.contains(',') && t.length == 4 && n in 1100..2099) year(n) else number(n)
        }
        return s.replace(Regex("\\s+"), " ").trim()
    }

    private val WORD = Regex("[A-Za-z][A-Za-z']*")

    /** 모든 영어 단어가 사전에 있으면 true. 한글이 섞여 있으면 false (한글은 이 목소리가 못 읽음). */
    fun allKnown(text: String, lexicon: Set<String>): Boolean {
        if (text.any { it in '가'..'힣' || it in 'ㄱ'..'ㆎ' }) return false
        for (m in WORD.findAll(text)) {
            val w = m.value.lowercase().trim('\'')
            if (w.isEmpty() || w in lexicon) continue
            // 's, n't, 'll 같은 꼬리는 떼고 다시
            val base = w.removeSuffix("'s").removeSuffix("s'")
            if (base in lexicon) continue
            return false
        }
        return true
    }
}

/** 로마자 이름 → Kokoro 발음 기호 (예: Yunho → jˈunhO, Kim → kˈim). 처음 보는 이름을 읽게 하는 용도. */
object Romaja {
    private val UNITS = listOf(
        "yeo" to "jʌ", "yae" to "jɛ", "wae" to "wɛ", "eo" to "ʌ", "eu" to "ʊ", "ae" to "ɛ", "oe" to "wɛ", "ui" to "ɪ",
        "ya" to "jɑ", "yo" to "jO", "yu" to "ju", "ye" to "jɛ", "wa" to "wɑ", "wo" to "wʌ", "we" to "wɛ", "wi" to "wi",
        "oo" to "u", "ee" to "i", "ou" to "u",
        "a" to "ɑ", "e" to "ɛ", "o" to "O", "u" to "u", "i" to "i", "y" to "i",
    )
    private val CONS = listOf(
        "ng" to "ŋ", "ch" to "ʧ", "sh" to "ʃ", "th" to "θ", "ph" to "f", "kk" to "k", "tt" to "t", "pp" to "p", "ss" to "s", "jj" to "ʤ",
        "j" to "ʤ", "g" to "ɡ", "k" to "k", "n" to "n", "d" to "d", "r" to "ɹ", "l" to "l", "m" to "m", "b" to "b", "s" to "s",
        "h" to "h", "t" to "t", "p" to "p", "w" to "w", "f" to "f", "v" to "v", "z" to "z", "x" to "ks", "c" to "k", "q" to "k",
    )

    fun toPhones(name: String): String {
        val s = name.lowercase().filter { it in 'a'..'z' }
        val out = StringBuilder()
        var stressed = false
        var i = 0
        while (i < s.length) {
            // 모음 앞의 y 는 자음 j
            val vowel = UNITS.firstOrNull { (k, _) -> s.startsWith(k, i) && !(k == "y" && i + 1 < s.length && s[i + 1] in "aeiou") }
            if (vowel != null && (vowel.first != "y" || i > 0)) {
                if (!stressed) { out.append('ˈ'); stressed = true }
                out.append(vowel.second); i += vowel.first.length; continue
            }
            if (s[i] == 'y') { out.append('j'); i++; continue }
            val c = CONS.firstOrNull { (k, _) -> s.startsWith(k, i) }
            if (c != null) { out.append(c.second); i += c.first.length } else i++
        }
        return out.toString().ifBlank { "ə" }
    }
}
