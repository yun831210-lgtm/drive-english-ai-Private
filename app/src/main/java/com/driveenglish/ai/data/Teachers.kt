package com.driveenglish.ai.data

/**
 * 상황별 선생님. 각자 말투, 억양(미국/영국/호주), 목소리(기기 음성 높낮이 · OpenAI 음성)가 다르다.
 * 하나 쌤은 한국어로 설명해 주는 진행자, 나머지는 영어로 대화하는 원어민 역할.
 */
data class Teacher(
    val id: String,
    val name: String,
    val roleKo: String,
    val accent: String,        // "US", "GB", "AU", "KO"
    val female: Boolean,
    val pitch: Float,          // 기기 음성 높낮이 (1.0 기본)
    val openAiVoice: String,   // OpenAI 음성 이름
    val color: Long,           // 화면 아바타 색
    val persona: String,       // AI 에게 주는 성격 설명
    val voiceStyle: String,    // OpenAI 음성 말투 지시
)

object Teachers {
    val HANA = Teacher("hana", "하나 쌤", "한국어 진행 코치", "KO", true, 1.05f, "shimmer", 0xFF3461F0,
        "A warm Korean bilingual coach who explains in natural Korean.",
        "Warm, calm Korean teacher. Speak clearly at a relaxed pace.")
    val EMMA = Teacher("emma", "Emma", "기초 회화 선생님 · 미국", "US", true, 1.1f, "coral", 0xFF1FAE6B,
        "Emma, a patient and cheerful American teacher who loves beginners. Short, simple sentences, lots of praise.",
        "Cheerful, patient American teacher speaking slowly and very clearly to a beginner.")
    val JAKE = Teacher("jake", "Jake", "동네 친구 · 카페 바리스타 · 미국", "US", false, 0.95f, "ash", 0xFFF2A93B,
        "Jake, a laid-back American barista and friend. Casual everyday English, friendly jokes, natural contractions.",
        "Relaxed, friendly young American man, casual and upbeat.")
    val GRACE = Teacher("grace", "Grace", "호텔·항공 직원 · 영국", "GB", true, 1.0f, "fable", 0xFF8B5CF6,
        "Grace, a polite British hotel and airline staff member. Courteous service English.",
        "Polite, professional British service staff, clear and courteous.")
    val BROWN = Teacher("brown", "Officer Brown", "입국 심사관 · 미국", "US", false, 0.85f, "onyx", 0xFF475569,
        "Officer Brown, a calm but formal immigration officer. Short, direct questions.",
        "Formal, calm immigration officer. Neutral, direct, not unfriendly.")
    val MIA = Teacher("mia", "Mia", "여행지 현지인 · 호주", "AU", true, 1.15f, "nova", 0xFFEC4899,
        "Mia, a bubbly Australian local who loves chatting with travelers. Friendly small talk.",
        "Bubbly, friendly Australian woman chatting with a traveler.")
    val DANIEL = Teacher("daniel", "Daniel", "비즈니스 코치 · 미국", "US", false, 0.9f, "echo", 0xFF0EA5E9,
        "Daniel, a professional American business coach and client. Polite, clear business English and natural workplace phrases.",
        "Confident, professional American businessman, clear and polite.")

    val ALL = listOf(HANA, EMMA, JAKE, GRACE, BROWN, MIA, DANIEL)
    fun byId(id: String) = ALL.firstOrNull { it.id == id } ?: EMMA

    /** 역할 이름으로 어울리는 선생님 고르기 (AI 가 만든 롤플레이 역할에 맞춤). */
    fun forRole(role: String, fallback: Teacher): Teacher {
        val r = role.lowercase()
        // 영어는 단어 단위로 비교 ("friendly" 가 "friend" 로 잡히지 않게), 한국어는 포함 여부로
        val words = r.split(Regex("[^a-z가-힣-]+")).filter { it.isNotBlank() }.toSet()
        fun hit(keys: List<String>) = keys.any { k ->
            if (k.first() in 'a'..'z') (if (' ' in k) Regex("\\b" + Regex.escape(k) + "\\b").containsMatchIn(r) else (k in words || k + "s" in words)) else k in r
        }
        return when {
            hit(listOf("immigration", "officer", "customs", "border", "입국", "세관")) -> BROWN
            hit(listOf("hotel", "airline", "flight", "attendant", "front desk", "clerk", "receptionist", "check-in", "호텔", "비행기", "기내", "공항", "출장", "체크인", "승무원")) -> GRACE
            hit(listOf("buyer", "client", "manager", "colleague", "boss", "partner", "business", "interviewer", "coworker", "비즈니스", "회사", "바이어", "회의", "미팅", "전화", "일정", "제품", "협상", "거래", "이메일", "프레젠테이션", "발표", "동료", "업무")) -> DANIEL
            hit(listOf("barista", "waiter", "server", "cashier", "friend", "driver", "neighbor", "카페", "식당", "음식", "주문", "친구", "이웃")) -> JAKE
            hit(listOf("local", "tourist", "guide", "traveler", "stranger", "shop", "쇼핑", "택시", "길", "관광", "현지인", "여행", "가게", "매장")) -> MIA
            else -> fallback
        }
    }
}
