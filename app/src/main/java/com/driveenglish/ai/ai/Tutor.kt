package com.driveenglish.ai.ai

/** 대화 한 턴. role 은 "user" 또는 "assistant". */
data class Turn(val role: String, val text: String)

/** 응답 깊이. 회화 한 턴은 빠르게(FAST), 하루 수업 만들기는 조금 더 신중하게(CAREFUL). */
enum class Depth { FAST, CAREFUL }

/** Claude 와 ChatGPT 를 같은 방식으로 부르기 위한 공통 인터페이스. 모두 블로킹 호출이므로 IO 스레드에서 부른다. */
interface Tutor {
    val name: String
    fun complete(system: String, turns: List<Turn>, depth: Depth): String
}

class TutorException(message: String, cause: Throwable? = null) : Exception(message, cause)
