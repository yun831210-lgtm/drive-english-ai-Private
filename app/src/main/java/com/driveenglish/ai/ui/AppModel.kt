package com.driveenglish.ai.ui

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.driveenglish.ai.ai.ClaudeTutor
import com.driveenglish.ai.ai.OpenAiTutor
import com.driveenglish.ai.ai.Tutor
import com.driveenglish.ai.data.KeyValue
import com.driveenglish.ai.data.Progress
import com.driveenglish.ai.engine.Coach
import com.driveenglish.ai.engine.Plan
import com.driveenglish.ai.engine.Status
import com.driveenglish.ai.voice.AndroidEars
import com.driveenglish.ai.voice.AndroidVoice
import com.driveenglish.ai.voice.CarAudio
import com.driveenglish.ai.voice.TeacherVoice
import com.driveenglish.ai.data.Teacher
import com.driveenglish.ai.data.Teachers
import com.driveenglish.ai.engine.Lang
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AppModel(app: Application) : AndroidViewModel(app) {
    private val prefs = app.getSharedPreferences("drive_english", Context.MODE_PRIVATE)
    val progress = Progress(object : KeyValue {
        override fun get(key: String) = prefs.getString(key, null)
        override fun put(key: String, value: String) { prefs.edit().putString(key, value).apply() }
    })

    /** 화면 갱신용 카운터 (설정·기록이 바뀌면 +1). */
    val version = MutableStateFlow(0)
    fun touch() { progress.save(); version.value++ }

    /** 지난번에 앱이 비정상으로 꺼졌으면 그 내용 (화면에 한 번 보여 준다). */
    val crashReport = MutableStateFlow<String?>(null)

    init {
        com.driveenglish.ai.voice.CrashGuard.install(app)
        crashReport.value = runCatching { com.driveenglish.ai.voice.CrashGuard.lastProblem() }.getOrNull()
        progress.embeddedClaude = com.driveenglish.ai.data.ShareCode.unhide(com.driveenglish.ai.BuildConfig.EMBED_CLAUDE)
        progress.embeddedOpenai = com.driveenglish.ai.data.ShareCode.unhide(com.driveenglish.ai.BuildConfig.EMBED_OPENAI)
        com.driveenglish.ai.voice.LocalModels.refresh(app)
        // 앱에 들어 있는 휴대폰 AI 모델(목소리·듣기)을 처음 한 번 꺼내 둔다
        viewModelScope.launch { com.driveenglish.ai.voice.LocalModels.installBundled(app) }
    }

    /** 휴대폰 AI 모델 내려받기 (화면을 옮겨도 계속 받는다). 받기 전에는 자동으로 휴대폰 기본 기능이 대신한다. */
    fun downloadModel(k: com.driveenglish.ai.voice.LocalModels.Kind) {
        viewModelScope.launch { com.driveenglish.ai.voice.LocalModels.download(getApplication(), k) }
    }

    fun deleteModel(k: com.driveenglish.ai.voice.LocalModels.Kind) {
        if (k == com.driveenglish.ai.voice.LocalModels.Kind.KOREAN_VOICE) voice.local.releaseKorean()
        else if (k == com.driveenglish.ai.voice.LocalModels.Kind.VOICE) { voice.local.release(); if (progress.voiceEngine == "local") progress.voiceEngine = "device" }
        else { ears.local.release(); if (progress.sttEngine == "local") progress.sttEngine = "device" }
        com.driveenglish.ai.voice.LocalModels.delete(getApplication(), k)
        touch()
    }

    val voice = TeacherVoice(app, AndroidVoice(app), progress)
    val partial = MutableStateFlow("")
    private val phoneEars = AndroidEars(app, { progress.carMic }) { partial.value = it }
    val ears = com.driveenglish.ai.voice.AiEars(app, progress, phoneEars) { partial.value = it }

    private var cachedKey = ""
    private var cachedTutor: Tutor? = null
    private fun tutor(): Tutor? {
        val p = progress
        val key = if (p.provider == "openai") "o|${p.openaiKeyEff()}|${p.openaiModel}" else "c|${p.claudeKeyEff()}|${p.claudeModel}"
        if (key != cachedKey) {
            cachedKey = key
            cachedTutor = when {
                p.provider == "openai" && p.openaiKeyEff().isNotBlank() -> OpenAiTutor(p.openaiKeyEff().trim(), p.openaiModel.trim().ifBlank { OpenAiTutor.DEFAULT_MODEL })
                p.provider == "claude" && p.claudeKeyEff().isNotBlank() -> ClaudeTutor(p.claudeKeyEff().trim(), p.claudeModel)
                else -> null
            }
        }
        return cachedTutor
    }
    val hasAi get() = tutor() != null

    // ---------- 내장 수업 (assets/lessons/weekNN.json + assets/wordbank.json) ----------
    private val lessonCache = mutableMapOf<Int, com.driveenglish.ai.data.Lesson?>()
    private val wordbank: Map<Int, List<com.driveenglish.ai.data.Word>> by lazy {
        runCatching {
            val o = org.json.JSONObject(getApplication<Application>().assets.open("wordbank.json").bufferedReader().use { it.readText() })
            val weeks = o.getJSONArray("weeks")
            (0 until weeks.length()).associate { i ->
                val w = weeks.getJSONObject(i); val a = w.getJSONArray("words")
                w.getInt("week") to (0 until a.length()).map { j -> a.getJSONObject(j).let {
                    com.driveenglish.ai.data.Word(it.optString("en"), it.optString("ko"), it.optString("ex"), it.optString("exKo"), it.optString("exWhyKo")) } }
                    .filter { it.en.isNotBlank() && it.ex.isNotBlank() }
            }
        }.getOrDefault(emptyMap())
    }
    /** 커리큘럼 수업 번호 → 내장 수업. 주차 수업을 바탕으로 2~4일째는 단어장에서 새 단어 5개씩. */
    private fun offlineLesson(index: Int): com.driveenglish.ai.data.Lesson? {
        val plan = com.driveenglish.ai.data.Curriculum.day(index)
        val base = lessonCache.getOrPut(plan.week.n) {
            runCatching {
                val txt = getApplication<Application>().assets.open("lessons/week%02d.json".format(plan.week.n)).bufferedReader().use { it.readText() }
                com.driveenglish.ai.data.Lesson.fromJson(org.json.JSONObject(txt))
            }.getOrNull()
        } ?: return null
        val bank = wordbank[plan.week.n].orEmpty().filter { b -> base.words.none { it.en.equals(b.en, true) } }
        val d = plan.day
        if (d !in 2..4 || bank.size < 5) return base
        val words = bank.drop((d - 2) * 5).take(5).ifEmpty { return base }
        return base.copy(words = words)
    }

    private val errorNotes: List<Pair<Int, String>> by lazy {
        runCatching {
            val a = org.json.JSONObject(getApplication<Application>().assets.open("korean_errors.json").bufferedReader().use { it.readText() }).getJSONArray("errors")
            (0 until a.length()).map { a.getJSONObject(it) }
                .filter { it.optString("tag") != "pronunciation" }
                .map { it.optInt("level", 1) to "${it.optString("wrong")} -> ${it.optString("right")}" }
        }.getOrDefault(emptyList())
    }
    private fun learnerNotes(level: Int) = errorNotes.filter { it.first == level || it.first == level - 1 }.take(25).joinToString("\n") { it.second }

    val coach = Coach(progress, voice, ears, ::tutor, viewModelScope, ::offlineLesson, ::learnerNotes)

    val car = CarAudio(app,
        onPlay = { coach.resume() },
        onPause = { coach.pause() },
        onNext = { coach.skip() },
        onPrevious = { coach.repeat() },
    )

    private var pausedForCall = false
    /** 앱을 열 때 한 번만 자동 출발 카운트다운. */
    var autoStartHandled = false
    fun micGranted() = androidx.core.content.ContextCompat.checkSelfPermission(getApplication<Application>(), android.Manifest.permission.RECORD_AUDIO) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED

    init {
        // 차 화면 표시 + 전화가 오면 자동 일시정지, 끊으면 자동 재개
        viewModelScope.launch {
            coach.state.collect { s ->
                if (s.running) { car.show(s.en, s.ko); car.setPlaying(s.status != Status.PAUSED) }
            }
        }
        viewModelScope.launch {
            while (true) {
                delay(1000)
                val s = coach.state.value
                if (!s.running || !progress.pauseOnCall) { pausedForCall = false; continue }
                if (car.inCall && !coach.isPaused) { pausedForCall = true; coach.pause() }
                else if (!car.inCall && pausedForCall) { pausedForCall = false; delay(1500); coach.resume() }
            }
        }
    }

    fun start(plan: Plan, minutes: Int? = null) {
        com.driveenglish.ai.voice.LessonService.start(getApplication())
        car.begin()
        // 휴대폰 AI 모델을 미리 올려 둔다 (첫 인사는 한국어라 그동안 준비된다)
        viewModelScope.launch(kotlinx.coroutines.Dispatchers.IO) {
            voice.warmUp()
            if (progress.sttEngine == "local") { ears.local.prepareFast(); ears.local.prepare() }
        }
        coach.start(plan, minutes)
        viewModelScope.launch {
            coach.state.first { it.running }
            coach.state.first { !it.running }
            car.end(); com.driveenglish.ai.voice.LessonService.stop(getApplication()); version.value++
        }
    }

    /** 설정 화면: 선생님 목소리 미리 듣기. */
    fun preview(t: Teacher) {
        if (coach.state.value.running) return
        voice.stop()
        viewModelScope.launch {
            if (t.id == Teachers.HANA.id) voice.say("안녕하세요, 하나예요. 한국어 설명은 제가 맡을게요.", Lang.KO, 1f, t)
            else voice.say("Hi, I'm ${t.name}. Nice to meet you! Let's practice together.", Lang.EN, progress.rate, t)
        }
    }

    fun stop() { coach.stop(); car.end(); com.driveenglish.ai.voice.LessonService.stop(getApplication()); touch() }

    override fun onCleared() {
        coach.stop(); voice.shutdown(); phoneEars.shutdown(); car.release()
    }
}
