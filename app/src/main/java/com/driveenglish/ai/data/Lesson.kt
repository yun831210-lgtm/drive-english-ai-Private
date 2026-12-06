package com.driveenglish.ai.data

import org.json.JSONArray
import org.json.JSONObject

/** exWhy / why: 왜 그렇게 말하는지 한국어 설명 (따라 말하기 전에 들려준다). */
data class Word(val en: String, val ko: String, val ex: String, val exKo: String, val exWhy: String = "")
data class Line(val en: String, val ko: String, val why: String = "")
data class Prompt(val ko: String, val answer: String)
data class Grammar(val title: String, val explainKo: String, val examples: List<Line>, val prompts: List<Prompt>)
data class SceneQ(val q: String, val qKo: String, val model: String, val hintKo: String)
data class Scene(val title: String, val setupKo: String, val role: String, val questions: List<SceneQ>, val missionKo: String = "")
data class Lesson(
    val title: String,
    val words: List<Word>,
    val grammar: Grammar,
    val expressions: List<Line>,
    val scene: Scene,
    val freeTopic: String,
    val freeOpener: String,
    val freeOpenerKo: String,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("title", title)
        put("words", JSONArray(words.map { JSONObject().put("en", it.en).put("ko", it.ko).put("ex", it.ex).put("exKo", it.exKo).put("exWhyKo", it.exWhy) }))
        put("grammar", JSONObject().apply {
            put("title", grammar.title); put("explainKo", grammar.explainKo)
            put("examples", JSONArray(grammar.examples.map { JSONObject().put("en", it.en).put("ko", it.ko).put("whyKo", it.why) }))
            put("prompts", JSONArray(grammar.prompts.map { JSONObject().put("ko", it.ko).put("answer", it.answer) }))
        })
        put("expressions", JSONArray(expressions.map { JSONObject().put("en", it.en).put("ko", it.ko).put("whyKo", it.why) }))
        put("scene", JSONObject().apply {
            put("title", scene.title); put("setupKo", scene.setupKo); put("role", scene.role); put("missionKo", scene.missionKo)
            put("questions", JSONArray(scene.questions.map { JSONObject().put("q", it.q).put("qKo", it.qKo).put("model", it.model).put("hintKo", it.hintKo) }))
        })
        put("freetalk", JSONObject().put("topic", freeTopic).put("opener", freeOpener).put("openerKo", freeOpenerKo))
    }

    companion object {
        private fun JSONObject.s(k: String) = optString(k, "").trim()
        private fun <T> JSONArray?.list(f: (JSONObject) -> T): List<T> =
            if (this == null) emptyList() else (0 until length()).mapNotNull { optJSONObject(it)?.let(f) }

        /** AI 가 만든 JSON 또는 저장해 둔 JSON 을 읽는다. 형식이 모자라면 예외. */
        fun fromJson(o: JSONObject): Lesson {
            val g = o.getJSONObject("grammar")
            val sc = o.getJSONObject("scene")
            val ft = o.optJSONObject("freetalk") ?: JSONObject()
            val l = Lesson(
                title = o.s("title"),
                words = o.optJSONArray("words").list { Word(it.s("en"), it.s("ko"), it.s("ex"), it.s("exKo"), it.s("exWhyKo")) }.filter { it.en.isNotEmpty() },
                grammar = Grammar(
                    g.s("title"), g.s("explainKo"),
                    g.optJSONArray("examples").list { Line(it.s("en"), it.s("ko"), it.s("whyKo")) },
                    g.optJSONArray("prompts").list { Prompt(it.s("ko"), it.s("answer")) },
                ),
                expressions = o.optJSONArray("expressions").list { Line(it.s("en"), it.s("ko"), it.s("whyKo")) }.filter { it.en.isNotEmpty() },
                scene = Scene(
                    sc.s("title"), sc.s("setupKo"), sc.s("role"),
                    sc.optJSONArray("questions").list { SceneQ(it.s("q"), it.s("qKo"), it.s("model"), it.s("hintKo")) }.filter { it.q.isNotEmpty() },
                    sc.s("missionKo"),
                ),
                freeTopic = ft.s("topic"), freeOpener = ft.s("opener"), freeOpenerKo = ft.s("openerKo"),
            )
            require(l.words.isNotEmpty() && l.expressions.isNotEmpty() && l.scene.questions.isNotEmpty()) { "lesson incomplete" }
            return l
        }
    }
}

/** 응답 문자열에서 JSON 객체 부분만 꺼낸다 (코드펜스나 앞뒤 문장이 섞여도 동작). */
fun extractJson(text: String): JSONObject {
    val a = text.indexOf('{'); val b = text.lastIndexOf('}')
    require(a >= 0 && b > a) { "no json" }
    return JSONObject(text.substring(a, b + 1))
}
