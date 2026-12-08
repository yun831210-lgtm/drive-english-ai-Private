package com.driveenglish.ai.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate

/** 안드로이드 SharedPreferences 를 감싸는 작은 저장소 인터페이스 (테스트 때 바꿔 끼울 수 있게). */
interface KeyValue {
    fun get(key: String): String?
    fun put(key: String, value: String)
}

enum class KoreanHelp(val label: String) { ALWAYS("항상 한국어 설명"), SMART("모를 때만 한국어 설명"), OFF("영어만") }

data class ReviewItem(val en: String, val ko: String, var box: Int, var due: String, var miss: Int)
/** 실력 5가지: 발음, 어휘, 문법, 명료성, 유창성 */
val SKILLS = listOf("발음", "어휘", "문법", "명료성", "유창성")

/** 코칭 정리 한 줄: 내가 한 말과 교정. */
data class CoachItem(
    val prompt: String, val said: String, val ok: Boolean,
    val natural: String, val naturalKo: String, val goodKo: String, val tipKo: String,
)

data class SessionLog(val date: String, val acc: Int?, val level: Int, val minutes: Int, val kind: String)

/** 설정 + 학습 기록. 모든 값은 기기 안에만 저장된다. */
class Progress(private val kv: KeyValue) {
    // 설정
    var provider = "claude"            // "claude" 또는 "openai"
    var claudeKey = ""
    var claudeModel = "claude-opus-5-5"
    var openaiKey = ""
    var openaiModel = "gpt-5-mini"
    var level = 1
    var autoLevel = true
    var rate = 0.9f                    // 영어 말하기 속도 (휴대폰 AI 목소리에서 0.9 = 원어민 보통 속도)
    var waitSec = 12                   // 대답 기다리는 시간
    var nameKo = ""                    // 내 이름 (한글, 예: 김윤호)
    var nameEn = ""                    // 영어로 부를 이름 (예: Yunho)
    var surnameEn = ""                 // 영어 성 (예: Kim) — Mr./Ms. 로 부를 때
    var gender = ""                    // "m" 남자, "f" 여자, "" 미정
    var lastMinutes = 20               // 지난번에 고른 학습 시간 (분)
    var xp = 0                         // 경험치 (맞히면 +10, 연속 정답 보너스)
    var memory = ""                    // AI 가 기억하는 나 (강점·자주 틀리는 것·관심사), AI 가 매번 고쳐 씀
    var story = ""                     // 미니 드라마 지난 줄거리
    /** 앱을 만들 때 넣어 둔 키 (저장하지 않음, 내가 넣은 키가 우선). */
    var embeddedClaude = ""
    var embeddedOpenai = ""
    fun claudeKeyEff() = claudeKey.ifBlank { embeddedClaude }
    fun openaiKeyEff() = openaiKey.ifBlank { embeddedOpenai }
    var sttEngine = "local"            // 음성 인식: "local" (휴대폰 AI, 기본) / "device" (휴대폰 기본) / "openai" (유료)
    var carMic = false                 // 듣는 동안 차량(블루투스) 마이크 사용
    var gapMs = 250                    // 문장 사이 쉬는 시간
    var koreanHelp = KoreanHelp.ALWAYS
    var pauseOnCall = true
    var autoStart = true               // 앱을 열면 몇 초 뒤 자동으로 출발
    var voiceEngine = "local"          // "local" (휴대폰 AI 목소리, 기본) / "device" (기기 기본 음성) / "openai" (유료)

    // 기록
    val secByDay = mutableMapOf<String, Int>()
    val words = linkedMapOf<String, String>()      // 영어 → 뜻
    val grammar = mutableListOf<String>()
    var asked = 0.0
    var correct = 0.0
    val pron = mutableListOf<Int>()
    val review = mutableListOf<ReviewItem>()
    val sessions = mutableListOf<SessionLog>()
    val doneByDay = mutableMapOf<String, MutableSet<Int>>()
    var day = 0
    var lessonDate = ""
    var lessonLevel = 0
    var cur = 0                        // 1년 커리큘럼에서 지금 들을 수업 번호 (0..259)
    var lessonCur = -1
    var doneLesson = -1                // 오늘 끝낸 구간(doneByDay)이 어느 수업 것인지
    // 이어 하기: doneLesson 수업에서 끝낸 구간들(날짜와 상관없이), 하다가 멈춘 구간과 그 안의 위치
    val segDone = mutableSetOf<Int>()
    var resumeSeg = -1
    var resumeItem = 0
    var lessonJson = ""
    val skillSum = mutableMapOf<String, DoubleArray>()   // 날짜 → 5개 실력 합계
    val skillCnt = mutableMapOf<String, IntArray>()
    val saved = mutableListOf<Line>()                     // 저장한 표현
    val lastCoaching = mutableListOf<CoachItem>()         // 마지막 학습의 코칭 정리

    init { load() }

    private fun load() {
        val raw = kv.get("progress") ?: return
        runCatching {
            val o = JSONObject(raw)
            provider = o.optString("provider", provider)
            claudeKey = o.optString("claudeKey", "")
            claudeModel = o.optString("claudeModel", claudeModel)
            openaiKey = o.optString("openaiKey", "")
            openaiModel = o.optString("openaiModel", openaiModel)
            level = o.optInt("level", 1)
            autoLevel = o.optBoolean("autoLevel", true)
            rate = o.optDouble("rate", 0.9).toFloat()
            waitSec = o.optInt("waitSec", 12)
            carMic = o.optBoolean("carMic", false)
            sttEngine = o.optString("sttEngine", "local")
            lastMinutes = o.optInt("lastMinutes", 20); xp = o.optInt("xp", 0); memory = o.optString("memory", ""); story = o.optString("story", "")
            nameKo = o.optString("nameKo", ""); nameEn = o.optString("nameEn", ""); surnameEn = o.optString("surnameEn", ""); gender = o.optString("gender", "")
            gapMs = o.optInt("gapMs", 400)
            // 설정 2판: 첫 테스트에서 "진행이 빠르다"는 의견 → 예전 기본값(0.9배속, 8초)을 쓰던 사람은 더 느긋하게
            if (o.optInt("settingsVer", 1) < 2) { if (rate >= 0.9f) rate = 0.8f; if (waitSec <= 8) waitSec = 12 }
            koreanHelp = runCatching { KoreanHelp.valueOf(o.optString("koreanHelp")) }.getOrDefault(KoreanHelp.ALWAYS)
            pauseOnCall = o.optBoolean("pauseOnCall", true)
            autoStart = o.optBoolean("autoStart", true)
            voiceEngine = o.optString("voiceEngine", "local")
            // 설정 3판: 휴대폰 AI 목소리·듣기가 앱에 들어가서 기본으로 (무료 기본 기능을 쓰던 사람만 바꾼다. 유료 OpenAI 선택은 그대로)
            // 설정 4판: "전체적으로 느리다" → 기본 속도를 쓰던 사람은 조금 빠르게
            if (o.optInt("settingsVer", 1) < 4) { if (rate in 0.75f..0.85f) rate = 0.9f; if (gapMs >= 600) gapMs = 400 }
            // 설정 5판: "대화하는 느낌으로 조금 더 빠르게" → 문장 사이 틈을 줄인다
            if (o.optInt("settingsVer", 1) < 5) { if (gapMs in 300..500) gapMs = 250 }
            if (o.optInt("settingsVer", 1) < 3) { if (voiceEngine == "device") voiceEngine = "local"; if (sttEngine == "device") sttEngine = "local" }
            cur = o.optInt("cur", Curriculum.firstOfLevel(level)).coerceIn(0, Curriculum.TOTAL - 1)
            lessonCur = o.optInt("lessonCur", -1)
            doneLesson = o.optInt("doneLesson", -1)
            o.optJSONArray("segDone")?.let { a -> segDone.clear(); for (i in 0 until a.length()) segDone += a.optInt(i) }
            resumeSeg = o.optInt("resumeSeg", -1); resumeItem = o.optInt("resumeItem", 0)
            level = Curriculum.levelOf(cur)
            o.optJSONObject("sec")?.let { s -> s.keys().forEach { secByDay[it] = s.optInt(it) } }
            o.optJSONObject("words")?.let { s -> s.keys().forEach { words[it] = s.optString(it) } }
            o.optJSONArray("grammar")?.let { a -> for (i in 0 until a.length()) grammar += a.optString(i) }
            asked = o.optDouble("asked", 0.0); correct = o.optDouble("correct", 0.0)
            o.optJSONArray("pron")?.let { a -> for (i in 0 until a.length()) pron += a.optInt(i) }
            o.optJSONArray("review")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.let {
                    review += ReviewItem(it.optString("en"), it.optString("ko"), it.optInt("box"), it.optString("due"), it.optInt("miss"))
                }
            }
            o.optJSONArray("sessions")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.let {
                    sessions += SessionLog(it.optString("date"), if (it.has("acc")) it.optInt("acc") else null, it.optInt("level"), it.optInt("min"), it.optString("kind"))
                }
            }
            o.optJSONObject("done")?.let { s ->
                s.keys().forEach { k -> val a = s.optJSONArray(k); doneByDay[k] = (0 until (a?.length() ?: 0)).map { a!!.optInt(it) }.toMutableSet() }
            }
            day = o.optInt("day", 0)
            lessonDate = o.optString("lessonDate", ""); lessonLevel = o.optInt("lessonLevel", 0); lessonJson = o.optString("lessonJson", "")
            o.optJSONObject("skills")?.let { s ->
                s.keys().forEach { k ->
                    val a = s.optJSONArray(k) ?: return@forEach
                    skillSum[k] = DoubleArray(5) { a.optDouble(it, 0.0) }
                    skillCnt[k] = IntArray(5) { a.optInt(it + 5, 0) }
                }
            }
            o.optJSONArray("saved")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { saved += Line(it.optString("en"), it.optString("ko")) } }
            o.optJSONArray("coaching")?.let { a ->
                for (i in 0 until a.length()) a.optJSONObject(i)?.let {
                    lastCoaching += CoachItem(it.optString("prompt"), it.optString("said"), it.optBoolean("ok"), it.optString("natural"),
                        it.optString("naturalKo"), it.optString("goodKo"), it.optString("tipKo"))
                }
            }
        }
    }

    @Synchronized
    fun save() {
        val o = JSONObject()
        o.put("provider", provider).put("claudeKey", claudeKey).put("claudeModel", claudeModel)
        o.put("openaiKey", openaiKey).put("openaiModel", openaiModel)
        o.put("level", level).put("autoLevel", autoLevel).put("rate", rate.toDouble()).put("waitSec", waitSec)
        o.put("nameKo", nameKo).put("nameEn", nameEn).put("surnameEn", surnameEn).put("gender", gender)
        o.put("lastMinutes", lastMinutes).put("xp", xp).put("memory", memory).put("story", story)
        o.put("sttEngine", sttEngine).put("carMic", carMic).put("gapMs", gapMs).put("settingsVer", 5)
        o.put("koreanHelp", koreanHelp.name).put("pauseOnCall", pauseOnCall).put("autoStart", autoStart)
        o.put("voiceEngine", voiceEngine).put("cur", cur).put("lessonCur", lessonCur).put("doneLesson", doneLesson).put("segDone", JSONArray(segDone.toList())).put("resumeSeg", resumeSeg).put("resumeItem", resumeItem)
        o.put("sec", JSONObject(secByDay as Map<*, *>))
        o.put("words", JSONObject(words as Map<*, *>))
        o.put("grammar", JSONArray(grammar))
        o.put("asked", asked).put("correct", correct)
        o.put("pron", JSONArray(pron.takeLast(300)))
        o.put("review", JSONArray(review.map { JSONObject().put("en", it.en).put("ko", it.ko).put("box", it.box).put("due", it.due).put("miss", it.miss) }))
        o.put("sessions", JSONArray(sessions.takeLast(400).map {
            JSONObject().put("date", it.date).put("level", it.level).put("min", it.minutes).put("kind", it.kind).apply { it.acc?.let { a -> put("acc", a) } }
        }))
        o.put("done", JSONObject().apply { doneByDay.filterKeys { it >= LocalDate.now().minusDays(3).toString() }.forEach { (k, v) -> put(k, JSONArray(v.toList())) } })
        o.put("skills", JSONObject().apply {
            skillSum.forEach { (k, v) -> val c = skillCnt[k] ?: IntArray(5); put(k, JSONArray(v.toList() + c.map { it.toDouble() })) }
        })
        o.put("saved", JSONArray(saved.map { JSONObject().put("en", it.en).put("ko", it.ko) }))
        o.put("coaching", JSONArray(lastCoaching.map {
            JSONObject().put("prompt", it.prompt).put("said", it.said).put("ok", it.ok).put("natural", it.natural)
                .put("naturalKo", it.naturalKo).put("goodKo", it.goodKo).put("tipKo", it.tipKo)
        }))
        o.put("day", day).put("lessonDate", lessonDate).put("lessonLevel", lessonLevel).put("lessonJson", lessonJson)
        kv.put("progress", o.toString())
    }

    // ---------- 계산 ----------
    fun today(): String = LocalDate.now().toString()
    fun todayMinutes() = (secByDay[today()] ?: 0) / 60
    fun doneToday(): Set<Int> = doneByDay[today()] ?: emptySet()
    fun markDone(seg: Int) { doneByDay.getOrPut(today()) { mutableSetOf() } += seg; segDone += seg; if (resumeSeg == seg) { resumeSeg = -1; resumeItem = 0 } }
    /** 새 수업을 처음부터: 이어 하기 기록을 지운다. */
    fun resetResume() { segDone.clear(); resumeSeg = -1; resumeItem = 0 }
    fun addSecond() { val t = today(); secByDay[t] = (secByDay[t] ?: 0) + 1 }
    fun totalMinutes() = secByDay.values.sum() / 60
    fun accuracy(): Int? = if (asked >= 1) ((correct / asked) * 100).toInt().coerceIn(0, 100) else null
    fun pronAvg(): Int? = pron.takeLast(50).takeIf { it.isNotEmpty() }?.average()?.toInt()

    /** 경험치 등급 (운전 테마). */
    fun rank(x: Int = xp): String = RANKS.last { x >= it.first }.second
    fun nextRank(): Pair<Int, String>? = RANKS.firstOrNull { xp < it.first }

    fun streak(): Int {
        var d = LocalDate.now()
        if ((secByDay[d.toString()] ?: 0) < 60) d = d.minusDays(1)
        var n = 0
        while ((secByDay[d.toString()] ?: 0) >= 60) { n++; d = d.minusDays(1) }
        return n
    }

    fun last7(): List<Pair<String, Int>> = (6 downTo 0).map { LocalDate.now().minusDays(it.toLong()).toString() }.map { it to (secByDay[it] ?: 0) / 60 }

    data class Month(val month: String, val minutes: Int, val acc: Int?, val level: Int)
    fun months(): List<Month> {
        val keys = (secByDay.keys.map { it.take(7) } + sessions.map { it.date.take(7) }).toSortedSet().reversed().take(6)
        return keys.map { m ->
            val s = sessions.filter { it.date.startsWith(m) }
            val accs = s.mapNotNull { it.acc }
            Month(m, secByDay.filterKeys { it.startsWith(m) }.values.sum() / 60, accs.takeIf { it.isNotEmpty() }?.average()?.toInt(), s.lastOrNull()?.level ?: level)
        }
    }

    // ---------- 실력 5가지 ----------
    /** idx: 0 발음, 1 어휘, 2 문법, 3 명료성, 4 유창성. value 0~100. */
    fun addSkill(idx: Int, value: Int) {
        val t = today()
        skillSum.getOrPut(t) { DoubleArray(5) }[idx] += value.coerceIn(0, 100).toDouble()
        skillCnt.getOrPut(t) { IntArray(5) }[idx]++
    }
    private fun avgOver(days: Collection<String>): List<Int?> = (0 until 5).map { i ->
        var s = 0.0; var c = 0
        days.forEach { d -> skillSum[d]?.let { s += it[i] }; skillCnt[d]?.let { c += it[i] } }
        if (c == 0) null else (s / c).toInt()
    }
    /** 처음 7일(기록 시작 기준)과 최근 7일의 실력 평균. */
    fun firstWeekSkills(): List<Int?> {
        val first = skillSum.keys.minOrNull() ?: return List(5) { null }
        val start = LocalDate.parse(first)
        return avgOver((0L until 7L).map { start.plusDays(it).toString() })
    }
    fun recentWeekSkills(): List<Int?> = avgOver((0L until 7L).map { LocalDate.now().minusDays(it).toString() })
    fun hasTwoWeeks(): Boolean = skillSum.keys.minOrNull()?.let { LocalDate.parse(it).isBefore(LocalDate.now().minusDays(6)) } ?: false

    fun saveExpression(en: String, ko: String) { if (en.isNotBlank() && saved.none { it.en.equals(en, true) }) saved += Line(en, ko) }

    // ---------- 복습 (1→3→7→14→30일 간격) ----------
    private val gaps = listOf(1L, 3L, 7L, 14L, 30L)
    fun addReview(en: String, ko: String) {
        val r = review.firstOrNull { it.en.equals(en, true) }
        val due = LocalDate.now().plusDays(1).toString()
        if (r != null) { r.box = 0; r.due = due; r.miss++ } else review += ReviewItem(en, ko, 0, due, 1)
    }
    fun passReview(r: ReviewItem) {
        r.box++
        if (r.box >= gaps.size) review.remove(r) else r.due = LocalDate.now().plusDays(gaps[r.box]).toString()
    }
    fun dueReviews(limit: Int) = review.filter { it.due <= today() }.take(limit)

    // ---------- 1년 커리큘럼 ----------
    fun dayPlan() = Curriculum.day(cur)
    fun jumpTo(index: Int) { cur = index.coerceIn(0, Curriculum.TOTAL - 1); level = Curriculum.levelOf(cur); lessonDate = "" }
    fun jumpToLevel(n: Int) { if (Curriculum.levelOf(cur) != n) jumpTo(Curriculum.firstOfLevel(n)) }
    fun weekNumber() = Curriculum.week(cur).n
    fun percentDone() = cur * 100 / Curriculum.TOTAL

    /**
     * 오늘 수업을 끝냈을 때. 다음 수업으로 넘어간다.
     * 주간 복습일(5일째) 정답률이 50% 미만이면 그 주를 한 번 더, 레벨 테스트를 통과 못 하면 마지막 3주를 다시 듣는다.
     */
    fun advance(acc: Int?): String? {
        val d = Curriculum.day(cur)
        if (d.day == Curriculum.DAYS_PER_WEEK && acc != null) {
            if (d.week.test && acc < 60) { jumpTo(Curriculum.weekStart(cur) - 3 * Curriculum.DAYS_PER_WEEK); return "레벨 테스트는 조금 아쉬웠어요. 마지막 3주를 한 번 더 복습하고 다시 도전해요." }
            if (!d.week.test && acc < 50) { jumpTo(Curriculum.weekStart(cur)); return "이번 주 내용을 한 번 더 복습할게요. 반복이 실력이에요." }
        }
        if (cur >= Curriculum.TOTAL - 1) return "1년 과정을 모두 마쳤어요! 정말 대단해요. 이제 중급 회화를 자유롭게 연습해 보세요."
        val before = Curriculum.levelOf(cur)
        jumpTo(cur + 1)
        val nd = Curriculum.day(cur)
        return when {
            Curriculum.levelOf(cur) != before -> "축하해요! ${Content.level(level).name} 단계로 올라갑니다. 다음 주제는 ${nd.week.title} 이에요."
            nd.day == 1 -> "이번 주 끝! 다음 주 주제는 ${nd.week.title} 이에요."
            else -> null
        }
    }

    /** 최근 4번 정답률 90% 이상이면 다음 주로 건너뛰고, 3번 연속 40% 미만이면 한 주 앞으로 돌아간다. */
    fun adjustLevel(): String? {
        if (!autoLevel) return null
        val s = sessions.takeLastWhile { it.kind != "jump" }.filter { it.kind == "today" && it.acc != null }.takeLast(4)
        if (s.size < 3) return null
        val d = Curriculum.day(cur)
        if (s.size >= 4 && s.all { it.acc!! >= 90 } && d.day != 1 && !d.week.test) {
            jumpTo(Curriculum.weekStart(cur) + Curriculum.DAYS_PER_WEEK)
            sessions += SessionLog(today(), null, level, 0, "jump")
            return "너무 잘하고 있어요! 다음 주 내용으로 건너뛸게요."
        }
        if (s.takeLast(3).all { it.acc!! < 40 } && cur >= Curriculum.DAYS_PER_WEEK) {
            jumpTo(Curriculum.weekStart(cur) - Curriculum.DAYS_PER_WEEK)
            sessions += SessionLog(today(), null, level, 0, "jump")
            return "조금 어려웠죠? 지난주 내용으로 돌아가서 천천히 다지고 갈게요."
        }
        return null
    }
}

val RANKS = listOf(0 to "초보 운전", 300 to "동네 한 바퀴", 1000 to "시내 주행", 2500 to "고속도로 주행", 5000 to "장거리 여행자", 10000 to "국제 운전면허", 20000 to "영어 레이서")
