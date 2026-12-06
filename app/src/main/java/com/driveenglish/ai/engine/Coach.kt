package com.driveenglish.ai.engine

import com.driveenglish.ai.ai.Depth
import com.driveenglish.ai.ai.Turn
import com.driveenglish.ai.ai.Tutor
import com.driveenglish.ai.data.Content
import com.driveenglish.ai.data.Curriculum
import com.driveenglish.ai.data.Teacher
import com.driveenglish.ai.data.Teachers
import com.driveenglish.ai.data.KoreanHelp
import com.driveenglish.ai.data.Lesson
import com.driveenglish.ai.data.Progress
import com.driveenglish.ai.data.extractJson
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

enum class Lang { EN, KO }

/** 소리 내기 (기기 TTS 또는 OpenAI 음성). who = 말하는 선생님 (억양·목소리). stop() 하면 진행 중인 say 가 바로 끝나야 한다. */
interface Voice {
    suspend fun say(text: String, lang: Lang, rate: Float, who: Teacher)
    suspend fun beep()
    fun stop()
}

/** 듣기 (안드로이드 SpeechRecognizer 가 구현). 말이 없으면 "", 마이크를 못 쓰면 null. */
interface Ears {
    suspend fun listen(maxWaitMs: Long): String?
    /** 따라 말하기처럼 기대하는 문장이 있을 때: 인식 후보 여러 개 중 그 문장에 가장 가까운 것을 고른다. */
    suspend fun listen(maxWaitMs: Long, expect: String): String? = listen(maxWaitMs)
    fun cancel()
}

enum class Status(val label: String) { IDLE("대기"), PREPARING("수업 준비 중"), SPEAKING("말하는 중"), LISTENING("듣는 중… 말씀하세요"), THINKING("생각 중"), PAUSED("일시정지") }
enum class Cmd { PAUSE, REPEAT, SKIP, HINT, SLOWER, KOREAN, SAVE, STOP }

data class CoachState(
    val running: Boolean = false,
    val status: Status = Status.IDLE,
    val segIndex: Int = -1,
    val segName: String = "",
    val en: String = "",
    val ko: String = "",
    val heard: String = "",
    val fix: String = "",
    val elapsedSec: Int = 0,
    val notice: String = "",
    val coaching: List<com.driveenglish.ai.data.CoachItem> = emptyList(),
    val teacherId: String = "hana",
    val lessonTitle: String = "",
)

sealed class Plan(val kind: String) {
    data object Today : Plan("today")
    /** 커리큘럼 지도에서 고른 수업 (진도는 넘어가지 않음). */
    data class Lesson(val index: Int) : Plan("lesson")
    data class Course(val topic: String) : Plan("course")
    data class Free(val topic: String) : Plan("free")
    data object Words : Plan("words")
    data object GrammarOnly : Plan("grammar")
}

/**
 * 하루 20분 수업을 처음부터 끝까지 말로 진행하는 코치.
 * 화면을 보지 않아도 되도록: 말하기 → 삐 소리 → 듣기 → AI 판정 → 교정 → 다시 말하기 → 자동으로 다음.
 */
private val COMMANDS: Map<String, Cmd> = buildMap {
    fun add(c: Cmd, vararg w: String) = w.forEach { put(it, c) }
    add(Cmd.PAUSE, "pause", "멈춰", "멈춰요", "일시정지", "잠깐 멈춰", "잠깐만")
    add(Cmd.REPEAT, "repeat", "again", "say again", "say it again", "one more time", "다시", "다시요", "다시 말해", "한 번 더", "한번 더")
    add(Cmd.SKIP, "skip", "next", "next one", "pass", "다음", "다음요", "넘어가", "넘어가자", "패스")
    add(Cmd.HINT, "hint", "힌트", "모르겠어", "모르겠어요", "잘 모르겠어요", "i don t know", "i dont know")
    add(Cmd.SLOWER, "slower", "slow down", "천천히", "더 천천히", "천천히요")
    add(Cmd.KOREAN, "korean", "in korean", "한국어", "한국어로", "무슨 뜻이야", "무슨 뜻이에요", "뭐라고", "뭐라고요", "설명")
    add(Cmd.SAVE, "save", "bookmark", "저장", "저장해")
}

class Coach(
    private val p: Progress,
    private val voice: Voice,
    private val ears: Ears,
    private val tutorProvider: () -> Tutor?,
    private val scope: CoroutineScope,
    /** 커리큘럼 수업 번호(0..259)별 내장 수업 (AI 없이도 1년 과정 진행). 없으면 null. */
    private val offline: (Int) -> Lesson? = { null },
    /** 레벨별로 한국인이 자주 틀리는 표현 목록 (채점·교정 때 참고). */
    private val learnerNotes: (Int) -> String = { "" },
) {
    private val _state = MutableStateFlow(CoachState())
    val state: StateFlow<CoachState> = _state.asStateFlow()

    private val paused = MutableStateFlow(false)
    @Volatile private var pending: Cmd? = null
    private var job: Job? = null
    private var ticker: Job? = null
    private var segEnd = 0L
    private var lastEn = ""
    private var lastKo = ""
    /** 지금 영어로 말하는 선생님. 한국어 설명은 늘 하나 쌤. */
    private var teacher: Teacher = Teachers.EMMA
    private fun useTeacher(t: Teacher) { teacher = t; _state.update { it.copy(teacherId = t.id) } }

    private class Stop : Exception()

    // ---------------- 외부 조작 (화면 버튼, 운전대 버튼, 음성 명령) ----------------
    private var gen = 0
    private var micWarned = false

    fun start(plan: Plan) {
        if (job?.isActive == true && _state.value.running) return
        job?.cancel(); ticker?.cancel()
        val my = ++gen
        pending = null; paused.value = false; micWarned = false
        _state.value = CoachState(running = true, status = Status.PREPARING)
        ticker = scope.launch {
            while (isActive && gen == my) {
                delay(1000)
                if (!paused.value) {
                    p.addSecond()
                    _state.update { it.copy(elapsedSec = it.elapsedSec + 1) }
                    if (_state.value.elapsedSec % 15 == 0) p.save()
                }
            }
        }
        job = scope.launch {
            try { run(plan) } catch (_: Stop) { } catch (e: CancellationException) { throw e } catch (e: Exception) {
                _state.update { it.copy(notice = "오류: ${e.message}") }
            } finally {
                p.save()
                if (gen == my) { ticker?.cancel(); _state.update { it.copy(running = false, status = Status.IDLE) } }
            }
        }
    }

    fun stop() {
        pending = Cmd.STOP; paused.value = false; voice.stop(); ears.cancel(); job?.cancel(); ticker?.cancel()
        gen++
        _state.update { it.copy(running = false, status = Status.IDLE) }
    }
    fun pause() { paused.value = true; voice.stop(); ears.cancel(); _state.update { it.copy(status = Status.PAUSED) } }
    fun resume() { paused.value = false }
    fun togglePause() { if (paused.value) resume() else pause() }
    fun skip() { pending = Cmd.SKIP; voice.stop(); ears.cancel() }
    fun repeat() { pending = Cmd.REPEAT; voice.stop(); ears.cancel() }
    val isPaused get() = paused.value

    // ---------------- 기본 동작 ----------------
    private suspend fun gate() {
        if (pending == Cmd.STOP) throw Stop()
        if (paused.value) {
            val t0 = System.currentTimeMillis()
            paused.first { !it }
            segEnd += System.currentTimeMillis() - t0   // 멈춘 시간(전화 등)만큼 구간 시간을 늘려 준다
            _state.update { it.copy(status = Status.SPEAKING) }
        }
    }

    private fun show(en: String? = null, ko: String? = null) {
        _state.update { it.copy(en = en ?: it.en, ko = ko ?: it.ko) }
    }

    /** 말하기. 화면에는 영어/한국어를 함께 띄운다. */
    private suspend fun say(text: String, lang: Lang, rate: Float? = null, en: String? = null, ko: String? = null) {
        gate()
        if (en != null || ko != null) show(en, ko)
        if (lang == Lang.EN && text.isNotBlank()) { lastEn = text; if (ko != null) lastKo = ko }
        _state.update { it.copy(status = Status.SPEAKING) }
        _state.update { it.copy(teacherId = if (lang == Lang.EN) teacher.id else Teachers.HANA.id) }
        // 건너뛰기/다시 버튼이 눌렸으면 남은 말은 생략하고 바로 처리하러 간다
        if (pending == Cmd.SKIP || pending == Cmd.REPEAT) return
        val r = rate ?: (if (lang == Lang.EN) p.rate else 0.95f)
        val who = if (lang == Lang.EN) teacher else Teachers.HANA
        voice.say(text, lang, r, who)
        if (paused.value) { gate(); if (pending == null) voice.say(text, lang, r, who) }   // 멈췄던 문장은 다시 들려준다
        gate()
        if (pending == null) delay(p.gapMs.toLong())   // 문장 사이에 숨 돌릴 틈 (너무 빠르지 않게)
    }

    private suspend fun ko(text: String) = say(text, Lang.KO)
    private suspend fun en(text: String, rate: Float? = null) = say(text, Lang.EN, rate)

    /** 듣기. 음성 명령이면 pending 에 넣고 "" 를 돌려준다. 마이크가 없으면 null. */
    private suspend fun listen(maxMs: Long = p.waitSec * 1000L, expect: String = ""): String? {
        gate()
        if (pending != null) return ""          // 이미 눌린 버튼 명령부터 처리
        delay(500)                               // 블루투스로 나온 선생님 목소리 끝이 마이크에 섞이지 않게
        voice.beep()
        _state.update { it.copy(status = Status.LISTENING, heard = "") }
        val said = if (expect.isBlank()) ears.listen(maxMs) else ears.listen(maxMs, expect)
        if (pending == Cmd.STOP) throw Stop()
        if (paused.value) { gate(); if (pending == null) pending = Cmd.REPEAT; return "" }   // 멈춤은 틀린 걸로 치지 않고 다시 묻기
        if (said == null) {
            if (!micWarned) {
                micWarned = true
                _state.update { it.copy(notice = "마이크를 쓸 수 없어요. 휴대폰 설정에서 마이크 권한을 허용해 주세요. 지금은 듣기만 진행해요.") }
                say("마이크를 쓸 수 없어서 오늘은 듣기만 할게요. 차를 세운 뒤 마이크 권한을 허용해 주세요.", Lang.KO)
            }
            return null
        }
        _state.update { it.copy(heard = said) }
        command(said)?.let { pending = it; return "" }
        return said
    }

    /** 대답 전체가 명령어일 때만 명령으로 본다 ("I'm Korean", "Next Friday" 같은 대답은 명령이 아님). */
    private fun command(t: String): Cmd? {
        val s = t.lowercase().replace(Regex("[^\\p{L}\\p{N} ]"), " ").replace(Regex("\\s+"), " ").trim()
            .removeSuffix(" please").removeSuffix(" 해 줘").removeSuffix(" 해줘").removeSuffix(" 해 주세요").removeSuffix(" 주세요").trim()
        return COMMANDS[s]
    }

    /** 처리한 명령: 반복이 필요하면 true. */
    private suspend fun handle(c: Cmd): Boolean {
        pending = null
        return when (c) {
            Cmd.PAUSE -> { pause(); gate(); true }
            Cmd.REPEAT -> true
            Cmd.SLOWER -> { p.rate = (p.rate - 0.1f).coerceAtLeast(0.6f); p.save(); en("Okay, slower.", 1f); true }
            Cmd.KOREAN -> { if (lastKo.isNotBlank()) ko(lastKo) else ko("방금 문장을 천천히 다시 들려드릴게요."); en(lastEn, p.rate - 0.15f); true }
            Cmd.HINT -> true
            Cmd.SAVE -> { p.saveExpression(lastEn, lastKo); p.save(); ko("표현을 저장했어요."); true }
            Cmd.SKIP -> false
            Cmd.STOP -> throw Stop()
        }
    }

    private fun timeUp() = System.currentTimeMillis() > segEnd
    private val wantKorean get() = p.koreanHelp == KoreanHelp.ALWAYS || (p.koreanHelp == KoreanHelp.SMART && p.level <= 2)

    // ---------------- 유사도 (따라 말하기 채점) ----------------
    /** 단어로 나누기. I'm / I am 처럼 줄임말은 풀어서 비교한다 (음성 인식이 어느 쪽으로 적을지 모르므로). */
    private fun toks(s: String) = s.lowercase().replace('’', '\'')
        .replace("won't", "will not").replace("can't", "can not").replace("cannot", "can not").replace("n't", " not")
        .replace("'m", " am").replace("'re", " are").replace("'ll", " will").replace("'ve", " have").replace("'d", " would")
        .replace(Regex("[^a-z0-9 ]"), " ").split(Regex("\\s+")).filter { it.isNotBlank() }

    /** 발음 때문에 한두 글자 다르게 인식된 단어도 맞은 걸로 본다 (coffee/copy 는 아니지만 coffee/coffees, bought/boat 정도). */
    private fun near(a: String, b: String): Boolean {
        if (a == b) return true
        val n = minOf(a.length, b.length)
        if (n < 4) return false
        val d = edit(a, b)
        return d <= 1 || (n >= 7 && d <= 2)
    }
    private fun edit(a: String, b: String): Int {
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1); cur[0] = i
            for (j in 1..b.length) cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            prev = cur
        }
        return prev[b.length]
    }
    /** target 단어 중 said 에서 찾은 비율 (조금 다르게 인식된 단어도 인정). */
    private fun sim(a: String, b: String): Double {
        val bb = toks(b); if (bb.isEmpty()) return 0.0
        val names = toks(p.nameEn + " " + p.surnameEn).toSet()
        val n = bb.count { it !in names }; if (n == 0) return 1.0
        return (n - missing(a, b).size).toDouble() / n
    }

    // ---------------- AI ----------------
    private fun system(): String {
        val lv = Content.level(p.level)
        return """You are the voice of DRIVE ENGLISH AI, a warm, encouraging English conversation teacher for a Korean adult who is driving a car right now.
Everything you write is read aloud by text-to-speech: plain sentences only, no markdown, no emoji, no lists, no parentheses, no romanization.
Never ask the learner to look at the screen, read, or write anything.
Learner level ${lv.n} of 4 (${lv.name}): ${lv.desc}. Keep each English sentence under ${lv.maxWords} words.
Teach natural spoken English that Americans and Britons really use, not textbook phrases. For lower levels use easy words; for higher levels use natural native expressions and polite business phrasing where it fits.
Korean must be natural spoken Korean in 해요체, short and friendly, and explain meaning or nuance simply.
English lines are spoken by ${teacher.name} (${teacher.accent} English): ${teacher.persona} Use spelling and words natural for that accent.
When asked for JSON, reply with one JSON object only, no code fences.${com.driveenglish.ai.data.Personal.describe(p).let { if (it.isBlank()) "" else "\n$it" }}${learnerNotes(p.level).let { if (it.isBlank()) "" else "\nTypical mistakes of Korean learners at this level; when you see one, name it kindly in the Korean tip:\n$it" }}"""
    }

    private suspend fun ask(prompt: String, depth: Depth = Depth.FAST, history: List<Turn> = emptyList()): JSONObject? {
        val t = tutorProvider() ?: return null
        return withContext(Dispatchers.IO) {
            runCatching { extractJson(t.complete(system(), history + Turn("user", prompt), depth)) }
                .onFailure { e -> _state.update { it.copy(notice = e.message ?: "AI 오류") } }
                .getOrNull()
        }
    }

    /** focus 가 없으면 1년 커리큘럼의 index 번째 수업 설계도에 맞춰 만든다. */
    private suspend fun lessonFor(focus: String?, index: Int = p.cur): Lesson {
        val plan = Curriculum.day(index)
        val cacheable = focus == null && index == p.cur
        if (cacheable && p.lessonCur == p.cur && p.lessonJson.isNotBlank()) {
            runCatching { return com.driveenglish.ai.data.Personal.apply(Lesson.fromJson(JSONObject(p.lessonJson)), p) }
        }
        _state.update { it.copy(status = Status.PREPARING, en = "Preparing today's lesson…", ko = "AI가 레벨에 맞는 수업을 만들고 있어요") }
        val known = p.words.keys.toList().takeLast(120).joinToString(", ").ifBlank { "none" }
        val o = ask("""Design one day's lesson for this VOICE-ONLY driving app.
${focus?.let { "Focus: $it." } ?: "This is lesson ${plan.index + 1} of a 260-lesson one-year course (week ${plan.week.n}, day ${plan.day}: ${plan.title}).\n${plan.focus}"}
Keep the level strictly at ${Content.level(if (focus == null) plan.week.level else p.level).name}: ${Content.level(if (focus == null) plan.week.level else p.level).desc}.
Do not reuse these already-learned words: $known
Return JSON exactly in this shape:
{"title":"short Korean lesson title",
"words":[{"en":"word","ko":"Korean meaning","ex":"short natural example","exKo":"Korean translation","exWhyKo":"why"}] (exactly 5),
"grammar":{"title":"short name of one conversational grammar point","explainKo":"2 or 3 short spoken Korean sentences explaining it simply","examples":[{"en":"","ko":"","whyKo":"why"}] (3),"prompts":[{"ko":"Korean sentence the learner must say in English","answer":"natural English"}] (3)},
"expressions":[{"en":"key expression","ko":"natural Korean meaning","whyKo":"why"}] (exactly 5),
"scene":{"title":"Korean title","setupKo":"one Korean sentence that sets the scene","role":"who you play, e.g. hotel clerk","missionKo":"one Korean sentence: the learner's mission in this role-play, e.g. 직원에게 여기 처음 왔다고 말해 보세요","questions":[{"q":"what your role says or asks","qKo":"Korean meaning of q","model":"natural answer the learner could give","hintKo":"short Korean hint telling what to say"}] (4)},
"freetalk":{"topic":"Korean topic","opener":"friendly opening question","openerKo":"Korean meaning"}}
Every "why" field (exWhyKo, whyKo) is one or two short spoken Korean sentences in 해요체 explaining WHY it is said this way: word order, the small word that matters, tense, politeness, what natives really say, or the typical Korean mistake. Not a translation. Write English words in Hangul pronunciation, e.g. 캔 아이 겟.""", Depth.CAREFUL)
        val fromAi = o?.let { runCatching { Lesson.fromJson(it) }.getOrNull() }
        if (fromAi == null && tutorProvider() == null) _state.update { s -> s.copy(notice = "AI 키가 없어 내장 수업으로 진행해요. 설정에서 Claude 또는 ChatGPT 키를 넣으면 매일 새 수업과 채점이 돼요.") }
        val lesson = fromAi ?: (if (focus == null) offline(plan.index) else null) ?: Content.fallback(if (focus == null) plan.week.level else p.level)
        if (cacheable && fromAi != null) { p.lessonDate = p.today(); p.lessonLevel = p.level; p.lessonCur = p.cur; p.lessonJson = lesson.toJson().toString(); p.save() }
        return com.driveenglish.ai.data.Personal.apply(lesson, p)
    }

    // ---------------- 학습 단계 ----------------
    /** 정답 문장 중 사용자가 말하지 않은 단어들 (발음/누락 피드백용). */
    private fun missing(said: String, target: String): List<String> {
        val pool = toks(said).toMutableList()
        val miss = mutableListOf<String>()
        val names = toks(p.nameEn + " " + p.surnameEn).toSet()
        for (t in toks(target)) {
            if (t in names) continue
            val i = pool.indexOf(t).takeIf { it >= 0 } ?: pool.indexOfFirst { near(it, t) }
            if (i >= 0) pool.removeAt(i) else miss += t
        }
        return miss
    }

    private fun record(item: com.driveenglish.ai.data.CoachItem) {
        _state.update { it.copy(coaching = (it.coaching + item).takeLast(40)) }
    }

    /** 따라 말하기: 들려주고 → 따라 → 점수 → 안 들린 부분만 다시 → 한 번 더 기회. */
    private suspend fun repeatDrill(enText: String, koText: String, whyKo: String = "") {
        var tries = 0
        var rounds = 0
        // 왜 그렇게 말하는지 먼저 설명하고 나서 따라 하게 한다
        if (whyKo.isNotBlank()) say(whyKo, Lang.KO, en = enText, ko = koText + "\n💡 " + whyKo)
        while (tries < 2 && rounds++ < 6) {
            say(if (rounds == 1) "따라 해 보세요." else "다시 따라 해 보세요.", Lang.KO, en = enText, ko = if (whyKo.isNotBlank()) koText + "\n💡 " + whyKo else koText)
            en(enText)
            // 따라 말하기는 문장이 길수록 더 오래 기다린다 (단어당 0.7초 더)
            val said = listen(p.waitSec * 1000L + toks(enText).size * 700L, expect = enText) ?: run { en(enText, (p.rate + 0.15f).coerceAtMost(1.1f)); return }
            val pc = pending
            if (pc != null) { if (handle(pc)) continue else return }
            if (said.isBlank()) { tries++; if (tries < 2) ko("잘 안 들렸어요. 조금 더 크게, 천천히 따라 해 보세요."); continue }
            val s = sim(said, enText)
            val score = (s * 100).toInt()
            p.pron += score; p.addSkill(0, score)
            if (s >= 0.95) { en(listOf("Perfect!", "Great!", "Very good!").random(), 1f); return }
            val miss = missing(said, enText)
            if (s >= 0.7 && miss.size <= 1) {
                if (miss.isEmpty()) { en("Good!", 1f); return }
                _state.update { it.copy(fix = "‘${miss[0]}’ 부분이 잘 안 들렸어요") }
                say("좋아요! ${miss[0]} 부분이 잘 안 들렸어요. 그 부분만 다시 말해 볼까요?", Lang.KO)
                en(miss[0], p.rate - 0.15f)
                val again = listen(expect = miss[0]) ?: return
                pending = null
                if (sim(again, miss[0]) >= 1.0) en("Perfect!", 1f) else { en(miss[0], p.rate - 0.2f); en("Good. Let's keep going.", 1f) }
                return
            }
            if (miss.isNotEmpty()) _state.update { it.copy(fix = "안 들린 부분: " + miss.take(4).joinToString(", ")) }
            if (tries == 0) {
                if (miss.size in 1..3) ko(miss.joinToString(", ") + " 부분이 잘 안 들렸어요. 천천히 한 번 더 들어 보세요.")
                else en("Almost. Listen once more.", 1f)
                en(enText, p.rate - 0.15f)
            } else { p.addReview(enText, koText); en("Okay, let's keep going.", 1f) }
            tries++
        }
    }

    /**
     * 질문 → 대답 → AI 판정 → 잘한 점 / 아쉬운 점(한국어) → 자연스러운 표현 → 다시 말하기 → 자동으로 다음.
     * koreanPrompt 이면 한국어로 묻고(문법 연습), 아니면 영어 질문 후 한국어 설명.
     */
    private suspend fun quiz(kind: String, q: String, qKo: String, model: String, hintKo: String, koreanPrompt: Boolean) {
        var attempt = 0
        var repeatQ = true
        var hinted = false
        var rounds = 0
        while (attempt < 3 && rounds++ < 8) {
            if (repeatQ) {
                if (koreanPrompt) { say("영어로 말해 보세요. $qKo", Lang.KO, en = "?", ko = qKo) }
                else { say(q, Lang.EN, en = q, ko = qKo); if (wantKorean && qKo.isNotBlank()) ko(qKo) }
                repeatQ = false
            }
            _state.update { it.copy(fix = "") }
            val said = listen()
            if (said == null) { en("You can say,", 1f); say(model, Lang.EN, en = model, ko = qKo); delay(2500); return }
            val c = pending
            if (c != null) {
                when (c) {
                    Cmd.SKIP -> { pending = null; return }
                    Cmd.HINT -> { pending = null; hinted = true; ko("힌트. ${hintKo.ifBlank { "이렇게 시작해 보세요." }}"); if (hintKo.isBlank()) en(model.split(" ").take(3).joinToString(" ")) }
                    Cmd.KOREAN -> { pending = null; ko(qKo.ifBlank { "질문을 다시 들려드릴게요." }); repeatQ = !koreanPrompt }
                    else -> { handle(c); repeatQ = true }
                }
                continue
            }
            if (said.isBlank()) {
                attempt++; hinted = true
                when (attempt) {
                    1 -> { if (hintKo.isNotBlank()) ko("힌트. $hintKo") else { ko("힌트. 이렇게 시작해 보세요."); en(model.split(" ").take(2).joinToString(" "), p.rate - 0.1f) } }
                    2 -> { ko("괜찮아요. 정답을 천천히 들려드릴게요. 따라 말해 보세요."); say(model, Lang.EN, p.rate - 0.15f, en = model, ko = qKo) }
                }
                continue
            }
            _state.update { it.copy(status = Status.THINKING) }
            val g = grade(kind, if (koreanPrompt) qKo else q, model, said)
            p.asked += 1
            skills(g, said, model, hinted || attempt > 0)
            record(com.driveenglish.ai.data.CoachItem(if (koreanPrompt) qKo else q, said, g.ok, g.natural, g.naturalKo, g.goodKo, g.tipKo))
            if (g.ok) {
                p.correct += 1; p.save()
                if (g.natural.isNotBlank() && sim(g.natural, said) < 0.85) {
                    _state.update { it.copy(fix = "더 자연스럽게: ${g.natural}") }
                    en("${g.feedback.ifBlank { "Great!" }} You can also say,", 1f)
                    say(g.natural, Lang.EN, en = g.natural, ko = g.naturalKo)
                    if (wantKorean && g.tipKo.isNotBlank()) ko(g.tipKo)
                } else en(g.feedback.ifBlank { "Excellent!" }, 1f)
                return
            }
            p.addReview(model, qKo.ifBlank { q })
            val fix = g.natural.ifBlank { model }
            _state.update { it.copy(fix = "이렇게 바꿔 보세요: $fix") }
            if (g.goodKo.isNotBlank()) ko("잘한 점. ${g.goodKo}")
            if (g.tipKo.isNotBlank()) ko("아쉬운 점. ${g.tipKo}")
            en("Try saying,", 1f); say(fix, Lang.EN, en = fix, ko = g.naturalKo.ifBlank { qKo })
            val again = listen() ?: return
            pending = null
            if (again.isNotBlank() && sim(again, fix) >= 0.6) { p.correct += 0.5; en("Excellent! Let's move on.", 1f); p.save(); return }
            en(fix, p.rate - 0.15f); en("Good try. Let's move on.", 1f); return
        }
        // 세 번 다 대답이 없거나 명령만 반복됐으면: 정답을 들려주고 복습 목록에 넣는다
        ko("정답은 이렇게 말해요.")
        say(model, Lang.EN, en = model, ko = qKo)
        en(model, p.rate - 0.15f)
        p.addReview(model, qKo.ifBlank { q })
    }

    private data class Grade(
        val ok: Boolean, val natural: String, val naturalKo: String, val feedback: String,
        val goodKo: String, val tipKo: String, val vocab: Int?, val grammar: Int?, val clarity: Int?,
    )

    /** 어휘·문법·명료성(AI 점수)과 유창성(말한 길이, 힌트 여부)을 실력 기록에 더한다. */
    private fun skills(g: Grade, said: String, model: String, helped: Boolean) {
        g.vocab?.let { p.addSkill(1, it) }
        g.grammar?.let { p.addSkill(2, it) }
        g.clarity?.let { p.addSkill(3, it) }
        val ratio = toks(said).size.toDouble() / maxOf(3, toks(model).size)
        p.addSkill(4, ((ratio.coerceAtMost(1.0) * 100) * (if (helped) 0.75 else 1.0)).toInt())
    }

    private suspend fun grade(kind: String, prompt: String, model: String, said: String): Grade {
        val local = sim(said, model)
        val o = ask("""Grade one spoken answer. Task: $kind.
Prompt: "$prompt"
A good answer: "$model"
Learner said (speech-to-text, may contain recognition errors; the learner may also have answered in Korean): "$said"
Judge by meaning and the key expression, not exact words. Accept small slips, missing articles and natural alternatives as correct.
If the learner answered in Korean, it is not correct; give the English for what they meant.
Return JSON:
{"ok":true or false,
"natural":"the most natural English way to say what the learner meant, empty if already natural",
"naturalKo":"Korean meaning of natural, empty if natural is empty",
"feedback":"short English praise, max 6 words",
"goodKo":"one short Korean sentence on what the learner did well, empty if nothing",
"tipKo":"one or two short Korean sentences on what to fix and why, naming the wrong and right words, e.g. want 뒤에는 동사가 바로 못 와요. want go 가 아니라 want to go 예요. Empty if nothing to fix",
"vocab":0-100,"grammar":0-100,"clarity":0-100}""")
        fun sc(k: String) = if (o != null && o.has(k)) o.optInt(k).coerceIn(0, 100) else null
        return if (o != null) Grade(o.optBoolean("ok"), o.optString("natural"), o.optString("naturalKo"), o.optString("feedback"),
            o.optString("goodKo"), o.optString("tipKo"), sc("vocab"), sc("grammar"), sc("clarity"))
        else Grade(local >= 0.6, if (local >= 0.6) "" else model, "", if (local >= 0.6) "Good job!" else "", "", "", null, null, null)
    }

    /**
     * 단어 먼저: 오늘 단어를 하나씩 천천히 → 뜻 → 단어만 따라 말하기 → 예문 → 예문 따라 말하기.
     * 다 배우면 한국어 뜻을 듣고 영어 단어를 말하는 확인 퀴즈. 단어는 시간이 다 돼도 끝까지 한다.
     */
    private suspend fun segWords(l: Lesson) {
        val slow = (p.rate - 0.15f).coerceAtLeast(0.6f)
        val due = p.dueReviews(3)
        if (due.isNotEmpty()) {
            ko("먼저 지난번에 어려웠던 표현을 복습해요.")
            for (r in due) {
                if (timeUp()) break
                say(r.ko, Lang.KO, en = "?", ko = r.ko); ko("영어로 말해 보세요.")
                val said = listen(expect = r.en)
                val rc = pending
                if (rc != null) { if (rc == Cmd.SKIP) { pending = null; continue } else handle(rc) }
                if (said != null && said.isNotBlank() && sim(said, r.en) >= 0.65) { p.passReview(r); en("Great!", 1f) }
                else { say(r.en, Lang.EN, en = r.en, ko = r.ko); en(r.en, slow); if (said != null) listen(expect = r.en) }
                pending = null
            }
        }
        if (l.words.isEmpty()) return
        ko("오늘의 단어 ${l.words.size}개를 먼저 익혀 볼게요. 단어를 천천히 들려드릴게요. 삐 소리가 나면 따라 말해 보세요.")
        for ((i, w) in l.words.withIndex()) {
            ko("${i + 1}번째 단어.")
            say(w.en, Lang.EN, slow, en = w.en, ko = w.ko)
            ko(w.ko)
            repeatDrill(w.en, w.ko)
            if (pending == Cmd.STOP) throw Stop()
            if (w.ex.isNotBlank()) {
                ko("예문으로 들어 볼게요.")
                say(w.ex, Lang.EN, slow, en = w.ex, ko = w.exKo)
                ko(w.exKo)
                repeatDrill(w.ex, w.exKo, w.exWhy)
            }
            p.words.putIfAbsent(w.en, w.ko); p.save()
        }
        // 확인 퀴즈: 뜻 → 영어 단어
        ko("잘했어요. 방금 배운 단어를 확인해 볼게요. 한국어 뜻을 듣고 영어 단어를 말해 보세요.")
        for (w in l.words) {
            say(w.ko, Lang.KO, en = "?", ko = w.ko)
            val said = listen(expect = w.en)
            val rc = pending
            if (rc != null) { pending = null; if (rc == Cmd.STOP) throw Stop(); if (rc == Cmd.PAUSE) handle(rc) }
            if (said == null) { say(w.en, Lang.EN, slow, en = w.en, ko = w.ko); continue }
            if (said.isNotBlank() && sim(said, w.en) >= 0.5) { en("Right! ${w.en}.", 1f); p.addSkill(1, 100) }
            else {
                p.addSkill(1, 40)
                ko("정답은")
                say(w.en, Lang.EN, slow, en = w.en, ko = w.ko)
                en(w.en, slow)
                p.addReview(w.en, w.ko)
            }
        }
    }

    private suspend fun segGrammar(l: Lesson) {
        val g = l.grammar
        say("오늘의 문법. ${g.title}", Lang.KO, en = g.title, ko = "")
        say(g.explainKo, Lang.KO, ko = g.explainKo)
        for (e in g.examples) { if (timeUp()) break; say(e.en, Lang.EN, en = e.en, ko = e.ko); ko(e.ko); if (e.why.isNotBlank()) ko(e.why) }
        for (pr in g.prompts) { if (timeUp()) break; quiz("Translate the Korean sentence into natural English using today's grammar (${g.title})", pr.answer, pr.ko, pr.answer, "", koreanPrompt = true) }
        if (g.title !in p.grammar) p.grammar += g.title
        p.save()
    }

    private suspend fun segExpressions(l: Lesson) {
        ko("실전 표현입니다. 뜻과 왜 그렇게 말하는지 설명하고, 따라 말해 볼게요.")
        for (x in l.expressions) {
            if (timeUp()) break
            say(x.en, Lang.EN, 1f, en = x.en, ko = x.ko)
            ko(x.ko)
            repeatDrill(x.en, x.ko, x.why)
        }
    }

    private suspend fun segScene(l: Lesson) {
        val sc = l.scene
        val before = teacher
        useTeacher(Teachers.forRole(sc.role + " " + sc.title, teacher))
        say("상황 회화. ${sc.setupKo}", Lang.KO, en = sc.title, ko = sc.setupKo)
        if (teacher != before) ko("이번 상대는 ${teacher.name}. ${teacher.roleKo} 예요.")
        if (sc.missionKo.isNotBlank()) say("미션. ${sc.missionKo}", Lang.KO, ko = "미션: ${sc.missionKo}")
        for (q in sc.questions) {
            if (timeUp()) break
            quiz("Answer the role-play line naturally. You play: ${sc.role}", q.q, q.qKo, q.model, q.hintKo, koreanPrompt = false)
        }
        useTeacher(before)
    }

    private suspend fun segFree(l: Lesson, topicOverride: String?) {
        val topic = topicOverride ?: l.freeTopic.ifBlank { "오늘 하루" }
        ko("AI 프리토킹. 주제는 $topic 입니다. 편하게 대답하세요. 모르는 건 한국어로 말해도 돼요.")
        var question = if (topicOverride == null) l.freeOpener else ""
        var questionKo = if (topicOverride == null) l.freeOpenerKo else ""
        if (question.isBlank()) {
            val o = ask("Start a friendly chat about \"$topic\". Return JSON: {\"q\":\"one easy opening question\",\"ko\":\"Korean meaning\"}")
            question = o?.optString("q").orEmpty().ifBlank { "So, tell me about your day." }
            questionKo = o?.optString("ko").orEmpty()
        }
        if (tutorProvider() == null) {
            ko("AI 키가 없어서 오늘은 질문만 드릴게요. 설정에서 키를 넣으면 진짜 대화를 할 수 있어요.")
            for (q in listOf(question, "Why do you think so?", "Can you tell me more?")) { if (timeUp()) break; en(q); listen() }
            return
        }
        val history = mutableListOf<Pair<String, String>>()
        while (!timeUp() && history.size < 15) {
            say(question, Lang.EN, en = question, ko = questionKo)
            if (wantKorean && questionKo.isNotBlank()) ko(questionKo)
            val said = listen((p.waitSec * 1500L)) ?: break
            val fc = pending
            if (fc != null) {
                when (fc) {
                    Cmd.SKIP -> { pending = null; return }
                    Cmd.HINT -> { pending = null; ko("한국어로 말해도 괜찮아요. 영어로 바꿔 드릴게요.") }
                    Cmd.KOREAN -> { pending = null; ko(questionKo.ifBlank { "질문을 천천히 다시 할게요." }); en(question, p.rate - 0.15f) }
                    else -> handle(fc)
                }
                continue
            }
            if (said.isBlank()) { en("Take your time.", 1f); if (wantKorean) ko("천천히 생각해도 돼요. 한국어로 말해도 괜찮아요."); continue }
            history += question to said
            _state.update { it.copy(status = Status.THINKING) }
            val convo = history.joinToString("\n") { "You: ${it.first}\nLearner: ${it.second}" }
            val o = ask("""You are chatting like a friendly native speaker in a car, about "$topic".
Conversation so far:
$convo
If the learner spoke Korean, give the English for what they meant as "fix".
Reply naturally to the learner's last answer in one short sentence, then ask exactly one new follow-up question. Keep it short.
Return JSON: {"ok":true if understandable English,"fix":"a more natural English version of the learner's last answer, empty if already natural","fixKo":"Korean meaning of fix","goodKo":"one short Korean sentence on what they did well","tipKo":"one or two short Korean sentences on what to fix and why, naming the wrong and right words, empty if no fix","vocab":0-100,"grammar":0-100,"clarity":0-100,"reply":"your reply plus question","replyKo":"Korean meaning of reply"}""")
            p.asked += 1
            if (o == null) { question = "Interesting! Tell me more."; questionKo = "흥미롭네요! 더 얘기해 주세요."; continue }
            val fg = Grade(o.optBoolean("ok", true), o.optString("fix"), o.optString("fixKo"), "", o.optString("goodKo"), o.optString("tipKo"),
                o.optInt("vocab", -1).takeIf { it >= 0 }, o.optInt("grammar", -1).takeIf { it >= 0 }, o.optInt("clarity", -1).takeIf { it >= 0 })
            skills(fg, said, question, false)
            record(com.driveenglish.ai.data.CoachItem(question, said, fg.ok, fg.natural, fg.naturalKo, fg.goodKo, fg.tipKo))
            if (o.optBoolean("ok", true)) p.correct += 1
            val fix = o.optString("fix")
            if (fix.isNotBlank() && sim(fix, said) < 0.85) {
                _state.update { it.copy(fix = "더 자연스럽게: $fix") }
                en("You could say,", 1f); say(fix, Lang.EN, en = fix, ko = o.optString("fixKo"))
                o.optString("tipKo").takeIf { it.isNotBlank() && wantKorean }?.let { ko(it) }
                p.addReview(fix, "프리토킹: $topic")
            }
            question = o.optString("reply").ifBlank { "Tell me more." }
            questionKo = o.optString("replyKo")
            p.save()
        }
        en("That was a great chat!", 1f)
    }

    // ---------------- 전체 흐름 ----------------
    private suspend fun run(plan: Plan) {
        val segs = when (plan) {
            Plan.Today, is Plan.Lesson -> listOf(0, 1, 2, 3, 4)
            is Plan.Course -> listOf(2, 3, 4)
            is Plan.Free -> listOf(4)
            Plan.Words -> listOf(0)
            Plan.GrammarOnly -> listOf(1)
        }
        val a0 = p.asked; val c0 = p.correct
        // 오늘 수업을 이미 다 끝냈으면 다음 수업을 처음부터 (중간에 멈춘 수업은 이어서)
        if (plan == Plan.Today && (p.doneToday().containsAll((0..4).toList()) || p.doneLesson != p.cur)) p.doneByDay.remove(p.today())
        if (plan == Plan.Today) p.doneLesson = p.cur
        val hello = com.driveenglish.ai.data.Personal.split(p.nameKo).first.ifBlank { p.nameKo }
        ko(if (hello.isNotBlank()) "${hello}님, 드라이브 잉글리시 시작합니다. 안전 운전하세요." else "드라이브 잉글리시 시작합니다. 안전 운전하세요.")
        val index = if (plan is Plan.Lesson) plan.index else p.cur
        val dp = Curriculum.day(index)
        val topic = when (plan) { is Plan.Course -> plan.topic; is Plan.Free -> plan.topic; else -> null }
        useTeacher(if (topic != null) Teachers.forRole(topic, if (plan is Plan.Free) Teachers.JAKE else Teachers.EMMA) else Teachers.byId(dp.week.teacher))
        // 자유 회화는 주제만 있으면 되므로 수업을 새로 만들지 않는다 (기다림 없음)
        val lesson = if (plan is Plan.Free) com.driveenglish.ai.data.Personal.apply(Content.fallback(p.level), p) else lessonFor(if (plan is Plan.Course) plan.topic else null, index)
        _state.update { it.copy(lessonTitle = if (topic != null) topic else "${dp.week.n}주 ${dp.day}일 · ${dp.week.title}") }
        if (plan is Plan.Course) ko("오늘의 주제는 ${plan.topic} 입니다.")
        else if (plan == Plan.Today || plan is Plan.Lesson) {
            ko("${dp.week.n}주차 ${dp.day}일째, ${dp.title}. 이번 주 주제는 ${dp.week.title} 이에요. 오늘의 수업은 ${lesson.title} 입니다.")
            if (dp.day == 1 && !dp.week.test) ko("이번 주 목표. ${dp.week.goal}.")
            ko("선생님은 ${teacher.name}. ${teacher.roleKo} 예요.")
        }
        var aF = -1.0; var cF = 0.0
        for (i in segs) {
            val seg = Content.SEGMENTS[i]
            if (plan == Plan.Today && i in p.doneToday()) continue
            val minutes = if (plan is Plan.Free || plan == Plan.Words || plan == Plan.GrammarOnly) seg.minutes * 2 else seg.minutes
            segEnd = System.currentTimeMillis() + minutes * 60_000L
            if (i == 3 && (plan == Plan.Today || plan is Plan.Lesson) && dp.day == 3) segEnd += 3 * 60_000L   // 롤플레이 날은 상황 회화를 길게
            _state.update { it.copy(segIndex = i, segName = seg.name, fix = "", heard = "") }
            when (i) {
                0 -> segWords(lesson)
                1 -> segGrammar(lesson)
                2 -> segExpressions(lesson)
                3 -> segScene(lesson)
                4 -> { aF = p.asked; cF = p.correct; segFree(lesson, (plan as? Plan.Free)?.topic) }
            }
            if (plan == Plan.Today) { p.markDone(i); p.save() }
        }
        val asked = p.asked - a0
        val acc = if (asked >= 1) (((p.correct - c0) / asked) * 100).toInt().coerceIn(0, 100) else null
        // 진도 판정은 채점이 엄격한 앞 구간(문법·상황 회화) 위주로. 프리토킹은 너그러워서 제외.
        val structured = (if (aF >= 0) aF else p.asked) - a0
        val passAcc = if (structured >= 3) ((((if (aF >= 0) cF else p.correct) - c0) / structured) * 100).toInt().coerceIn(0, 100) else acc
        var next: String? = null
        var moved = false
        if (plan == Plan.Today) {
            p.day++
            if (asked < 3) next = "오늘은 채점된 대답이 적어서 같은 수업을 한 번 더 할게요."
            else { val before = p.cur; next = p.advance(passAcc); moved = p.cur == before + 1 }
            p.doneLesson = -1
        }
        val minutes = _state.value.elapsedSec / 60
        p.sessions += com.driveenglish.ai.data.SessionLog(p.today(), acc, p.level, minutes, plan.kind)
        val msg = buildString {
            append("오늘 학습 완료! ${minutes}분 공부했어요.")
            if (acc != null) append(" 회화 정답률은 ${acc}퍼센트예요.")
            val due = p.review.count { it.due <= java.time.LocalDate.now().plusDays(1).toString() }
            if (due > 0) append(" 내일 복습할 표현이 ${due}개 있어요.")
            next?.let { append(" $it") }
            if (plan == Plan.Today && moved) p.adjustLevel()?.let { append(" $it") }
        }
        if (_state.value.coaching.isNotEmpty()) { p.lastCoaching.clear(); p.lastCoaching += _state.value.coaching }
        p.save()
        say(msg, Lang.KO, en = "Great job today!", ko = msg)
        if (_state.value.coaching.isNotEmpty()) ko("차를 세운 뒤에 앱에서 오늘 고친 표현을 확인해 보세요.")
    }
}
