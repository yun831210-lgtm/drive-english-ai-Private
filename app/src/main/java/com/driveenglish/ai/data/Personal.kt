package com.driveenglish.ai.data

/**
 * 학습자 이름·성별 맞춤.
 *  - 한글 이름을 영어 표기로 바꾸고 (김윤호 → 성 Kim, 이름 Yunho)
 *  - 내장 수업에 있는 예시 이름 "민수 / Minsu" 를 내 이름으로, 성별에 맞게 "my wife" 같은 표현을 바꾼다.
 */
object Personal {
    private val SURNAMES = mapOf(
        "김" to "Kim", "이" to "Lee", "박" to "Park", "최" to "Choi", "정" to "Jung", "강" to "Kang", "조" to "Cho", "윤" to "Yoon",
        "장" to "Jang", "임" to "Lim", "한" to "Han", "오" to "Oh", "서" to "Seo", "신" to "Shin", "권" to "Kwon", "황" to "Hwang",
        "안" to "Ahn", "송" to "Song", "류" to "Ryu", "유" to "Yoo", "전" to "Jeon", "홍" to "Hong", "고" to "Ko", "문" to "Moon",
        "양" to "Yang", "손" to "Son", "배" to "Bae", "백" to "Baek", "허" to "Heo", "노" to "Noh", "남" to "Nam", "심" to "Shim",
        "하" to "Ha", "곽" to "Kwak", "성" to "Sung", "차" to "Cha", "주" to "Joo", "우" to "Woo", "구" to "Koo", "민" to "Min",
        "나" to "Na", "진" to "Jin", "엄" to "Eom", "채" to "Chae", "원" to "Won", "천" to "Chun", "방" to "Bang", "공" to "Kong",
        "현" to "Hyun", "함" to "Ham", "변" to "Byun", "염" to "Yeom", "여" to "Yeo", "추" to "Choo", "도" to "Do", "석" to "Seok",
        "선" to "Sun", "설" to "Seol", "마" to "Ma", "길" to "Gil", "연" to "Yeon", "표" to "Pyo", "명" to "Myung", "기" to "Ki",
        "반" to "Ban", "왕" to "Wang", "금" to "Keum", "옥" to "Ok", "육" to "Yook", "인" to "In", "맹" to "Maeng", "제" to "Je",
        "모" to "Mo", "탁" to "Tak", "국" to "Kook", "은" to "Eun", "편" to "Pyeon", "용" to "Yong", "경" to "Kyung", "봉" to "Bong",
        "지" to "Ji", "황보" to "Hwangbo", "남궁" to "Namgung", "제갈" to "Jegal", "선우" to "Sunwoo", "독고" to "Dokgo",
    )
    private val INIT = arrayOf("g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "", "j", "jj", "ch", "k", "t", "p", "h")
    private val VOW = arrayOf("a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae", "oe", "yo", "u", "wo", "we", "wi", "yu", "eu", "ui", "i")
    private val FIN = arrayOf("", "k", "k", "k", "n", "n", "n", "t", "l", "k", "m", "l", "l", "l", "p", "l", "m", "p", "p", "t", "t", "ng", "t", "t", "k", "t", "p", "t")

    /** 국어의 로마자 표기법(단순판). 이름이라 음절마다 따로 적는다: 윤호 → Yunho. */
    fun romanize(ko: String): String {
        val sb = StringBuilder()
        for ((i, ch) in ko.withIndex()) {
            val c = ch.code - 0xAC00
            if (c !in 0 until 11172) { sb.append(ch); continue }
            val ini = INIT[c / 588]; val v = VOW[(c % 588) / 28]; val f = FIN[c % 28]
            // 모음 앞의 ㄹ 이 첫소리면 r, 받침 ㄹ 다음 ㄹ 은 l
            val first = if (ini == "r" && i > 0 && sb.endsWith("l")) "l" else ini
            sb.append(first).append(v).append(f)
        }
        return sb.toString().replaceFirstChar { it.uppercase() }
    }

    /** "김윤호" → ("윤호", "Yunho", "Kim"). 두 글자 이름은 성이 없는 걸로 본다. */
    fun split(full: String): Triple<String, String, String> {
        val n = full.trim().replace(" ", "")
        if (n.isEmpty()) return Triple("", "", "")
        if (n.any { it in 'a'..'z' || it in 'A'..'Z' }) {
            val parts = full.trim().split(Regex("\\s+"))
            return Triple(parts.first(), parts.first().replaceFirstChar { it.uppercase() }, if (parts.size > 1) parts.last().replaceFirstChar { it.uppercase() } else "")
        }
        val two = n.take(2)
        val sur = when {
            n.length >= 4 && SURNAMES.containsKey(two) -> two
            n.length >= 3 && SURNAMES.containsKey(n.take(1)) -> n.take(1)
            else -> ""
        }
        val given = n.removePrefix(sur)
        return Triple(given, romanize(given), SURNAMES[sur] ?: (if (sur.isNotEmpty()) romanize(sur) else ""))
    }

    /** 한국어 이름 뒤 조사: 받침이 있으면 이에요/이라고, 없으면 예요/라고. */
    private fun hasFinal(s: String): Boolean { val c = s.lastOrNull()?.code?.minus(0xAC00) ?: return false; return c in 0 until 11172 && c % 28 != 0 }

    /** 내장 수업의 예시 이름·성별 표현을 학습자에 맞게 바꾼다. 이름이 없으면 그대로. */
    fun apply(l: Lesson, p: Progress): Lesson {
        val en = p.nameEn.trim(); val koFull = p.nameKo.trim()
        val ko = if (koFull.isNotEmpty()) split(koFull).first.ifBlank { koFull } else ""
        val female = p.gender == "f"
        if (en.isEmpty() && ko.isEmpty() && !female) return l
        fun t(s: String): String {
            var r = s
            if (en.isNotEmpty()) r = r.replace("Minsu", en)
            if (ko.isNotEmpty()) {
                val f = hasFinal(ko)
                r = r.replace("민수예요", ko + if (f) "이에요" else "예요")
                    .replace("민수라고", ko + if (f) "이라고" else "라고")
                    .replace("민수", ko)
            }
            if (female) {
                if (Regex("\\bwife\\b", RegexOption.IGNORE_CASE).containsMatchIn(r)) {
                    r = r.replace(Regex("\\bShe's\\b"), "He's").replace(Regex("\\bShe\\b"), "He").replace(Regex("\\bshe\\b"), "he")
                        .replace(Regex("\\bher\\b"), "his")
                }
                r = r.replace("wife", "husband").replace("Wife", "Husband").replace("와이프", "허즈번드")
                    .replace("아내는", "남편은").replace("아내가", "남편이").replace("아내를", "남편을").replace("아내와", "남편과")
                    .replace("아내예요", "남편이에요").replace("아내라고", "남편이라고").replace("아내랑", "남편이랑").replace("아내", "남편")
                    .replace(", sir?", ", ma'am?").replace(" sir.", " ma'am.")
            }
            return r
        }
        fun w(x: Word) = Word(t(x.en), t(x.ko), t(x.ex), t(x.exKo), t(x.exWhy))
        fun ln(x: Line) = Line(t(x.en), t(x.ko), t(x.why))
        return Lesson(
            title = t(l.title),
            words = l.words.map(::w),
            grammar = Grammar(t(l.grammar.title), t(l.grammar.explainKo), l.grammar.examples.map(::ln), l.grammar.prompts.map { Prompt(t(it.ko), t(it.answer)) }),
            expressions = l.expressions.map(::ln),
            scene = Scene(t(l.scene.title), t(l.scene.setupKo), l.scene.role, l.scene.questions.map { SceneQ(t(it.q), t(it.qKo), t(it.model), t(it.hintKo)) }, t(l.scene.missionKo)),
            freeTopic = t(l.freeTopic), freeOpener = t(l.freeOpener), freeOpenerKo = t(l.freeOpenerKo),
        )
    }

    /** AI 에게 주는 학습자 소개 한 줄. */
    fun describe(p: Progress): String {
        if (p.nameEn.isBlank() && p.gender.isBlank()) return ""
        val g = when (p.gender) { "m" -> "a man"; "f" -> "a woman"; else -> "an adult" }
        val name = p.nameEn.ifBlank { "the learner" }
        val formal = if (p.surnameEn.isNotBlank() && p.gender.isNotBlank()) " In formal scenes (hotel, airport, business) staff call the learner ${if (p.gender == "f") "Ms." else "Mr."} ${p.surnameEn}." else ""
        return "The learner is $name, $g from Korea. Use the learner's real name in role-plays and in model answers about themself (e.g. I'm $name), and use words that fit their gender (e.g. my ${if (p.gender == "f") "husband" else "wife"}).$formal"
    }
}
