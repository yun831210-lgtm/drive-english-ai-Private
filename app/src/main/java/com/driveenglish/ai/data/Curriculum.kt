package com.driveenglish.ai.data

/**
 * 1년 커리큘럼: 52주 × 주 5일 = 260 수업. 왕초보(1~13주) → 초급(14~26주) → 초중급·여행(27~39주) → 중급·비즈니스(40~52주).
 * 13·26·39·52주는 총정리 + 레벨 테스트 주간. 매주 5일째는 그 주 복습 + 미션.
 * 국제 기준(CEFR) A0 → A1 → A2 → B1 수준을 목표로 짰다. 실제 문장은 AI 가 이 설계도에 맞춰 매일 새로 만든다.
 */
data class Week(
    val n: Int,               // 1..52
    val level: Int,           // 1..4
    val title: String,        // 주제
    val goal: String,         // 이번 주가 끝나면 할 수 있는 것
    val grammar: String,      // 이번 주 문법 (한국어 설명용 이름)
    val key: String,          // 대표 표현 (영어)
    val scene: String,        // 롤플레이 상황
    val teacher: String,      // 선생님 id
    val test: Boolean = false,
)

data class DayPlan(val index: Int, val week: Week, val day: Int, val title: String, val focus: String)

object Curriculum {
    const val DAYS_PER_WEEK = 5
    private fun w(n: Int, lv: Int, title: String, goal: String, grammar: String, key: String, scene: String, t: String) =
        Week(n, lv, title, goal, grammar, key, scene, t)
    private fun test(n: Int, lv: Int, title: String) =
        Week(n, lv, title, "${Content.level(lv).name} 단계 내용을 막힘없이 말할 수 있어요", "지난 12주 핵심 문법 복습", "", "지난 12주 상황 총정리", "emma", true)

    val WEEKS = listOf(
        // ── 1단계 왕초보 (A0 → A1) ──
        w(1, 1, "인사와 이름", "처음 만난 사람과 인사하고 이름을 말할 수 있어요", "be동사 I am / You are", "Hi, I'm Minsu. Nice to meet you.", "모임에서 처음 만난 사람과 인사", "emma"),
        w(2, 1, "나라와 직업", "어디서 왔는지, 무슨 일을 하는지 말할 수 있어요", "be동사 의문문 Are you ~? / a, an", "I'm from Korea. I'm an engineer.", "외국인 동료와 자기소개", "emma"),
        w(3, 1, "숫자, 나이, 전화번호", "숫자를 듣고 말하고, 전화번호를 주고받을 수 있어요", "What's ~? / How old ~?", "My number is 010-1234-5678.", "새 친구와 연락처 교환", "emma"),
        w(4, 1, "시간과 요일", "시간과 요일을 묻고 답할 수 있어요", "It's ~ o'clock / on + 요일", "What time is it? It's three thirty.", "친구와 만날 시간 정하기", "emma"),
        w(5, 1, "가족과 친구 소개", "가족과 친구를 소개할 수 있어요", "소유격 my, your, his, her / This is ~", "This is my wife. She's a teacher.", "가족 사진 보여 주며 소개", "emma"),
        w(6, 1, "좋아하는 것", "좋아하는 것과 싫어하는 것을 말할 수 있어요", "일반동사 현재 I like / I don't like", "I like coffee, but I don't like tea.", "친구와 취향 이야기", "jake"),
        w(7, 1, "카페에서 주문", "카페에서 혼자 주문할 수 있어요", "Can I get ~? / I'd like ~", "Can I get an iced americano, please?", "카페 주문", "jake"),
        w(8, 1, "음식과 맛", "음식 맛과 느낌을 말할 수 있어요", "형용사 It's + delicious, spicy, sweet", "It's really good. It's a little spicy.", "친구와 점심 먹기", "jake"),
        w(9, 1, "나의 하루", "하루 일과를 순서대로 말할 수 있어요", "현재 습관 + 3인칭 -s He works + at, in, on", "I get up at seven. I go to work by car.", "하루 일과 이야기", "emma"),
        w(10, 1, "질문하기", "Do you ~? 로 상대에게 질문할 수 있어요", "Do you ~? / Does he ~?", "Do you like movies? Does she work here?", "동네 친구와 서로 묻고 답하기", "jake"),
        w(11, 1, "장소와 위치", "장소가 어디에 있는지 묻고 답할 수 있어요", "Where is ~? / Is there ~? / 위치 전치사 next to, near", "Where is the restroom? It's next to the elevator.", "건물 안에서 화장실 찾기", "mia"),
        w(12, 1, "날씨와 기분", "날씨와 오늘 기분을 말할 수 있어요", "It's + 날씨 / I'm + 기분", "It's cold today. I'm a little tired.", "이웃과 날씨 이야기", "mia"),
        test(13, 1, "1단계 총정리 · 레벨 테스트"),
        // ── 2단계 초급 (A1 → A2) ──
        w(14, 2, "지금 하는 일", "지금 무엇을 하고 있는지 말할 수 있어요", "현재진행형 I'm ~ing", "I'm driving to work right now.", "친구에게 전화로 지금 상황 말하기", "emma"),
        w(15, 2, "어제 한 일", "어제 한 일을 말할 수 있어요", "과거형 (규칙) worked, watched", "I worked late and watched TV yesterday.", "동료와 어제 이야기", "emma"),
        w(16, 2, "주말 이야기", "주말에 한 일을 묻고 답할 수 있어요", "과거 의문문 Did you ~? / 불규칙 went, ate", "What did you do last weekend? I went hiking.", "월요일 아침 동료와 대화", "jake"),
        w(17, 2, "계획 말하기", "앞으로의 계획을 말할 수 있어요", "be going to", "I'm going to visit my parents this weekend.", "친구와 주말 계획", "jake"),
        w(18, 2, "약속 잡기", "약속을 제안하고 시간을 정할 수 있어요", "Let's ~ / How about ~? / 결정·제안 I'll ~", "Are you free on Friday? How about dinner?", "친구와 저녁 약속", "jake"),
        w(19, 2, "부탁하기", "정중하게 부탁할 수 있어요", "Can you ~? / Could you ~? / 능력 I can ~", "Could you help me with this?", "이웃에게 도움 부탁", "emma"),
        w(20, 2, "쇼핑하기", "물건 가격과 사이즈를 물어볼 수 있어요", "this, that, these / Do you have ~?", "How much is this? Do you have it in a medium?", "옷 가게에서 쇼핑", "mia"),
        w(21, 2, "식당에서", "식당에서 자리 요청부터 계산까지 할 수 있어요", "I'll have ~ / Can we get ~?", "I'll have the steak. Can we get the check?", "식당 주문과 계산", "jake"),
        w(22, 2, "전화 영어 기초", "전화를 걸고 받을 수 있어요", "Can I speak to ~? / This is ~", "Hi, this is Minsu. Can I speak to Sarah?", "전화로 사람 찾기", "grace"),
        w(23, 2, "몸이 아플 때", "아픈 곳과 증상을 말할 수 있어요", "I have a ~ / My ~ hurts", "I have a headache. My back hurts.", "약국에서 증상 말하기", "emma"),
        w(24, 2, "비교하기", "두 가지를 비교해서 말할 수 있어요", "비교급 bigger, better, more ~ than", "This one is cheaper than that one.", "두 물건 비교해서 고르기", "mia"),
        w(25, 2, "경험 말하기", "해 본 경험을 묻고 답할 수 있어요", "현재완료 경험 Have you ever ~?", "Have you ever been to Japan? Yes, twice.", "여행 경험 이야기", "mia"),
        test(26, 2, "2단계 총정리 · 레벨 테스트"),
        // ── 3단계 초중급 · 해외여행 (A2 → B1) ──
        w(27, 3, "공항 체크인과 탑승", "공항 카운터에서 체크인하고 좌석을 요청할 수 있어요", "Could I ~? / I'd prefer ~", "Could I have an aisle seat, please?", "항공사 카운터 체크인", "grace"),
        w(28, 3, "기내 서비스", "기내에서 필요한 것을 요청할 수 있어요", "Would it be possible to ~? / Could I get ~?", "Could I get another blanket, please?", "비행기 안 승무원에게 요청", "grace"),
        w(29, 3, "입국 심사", "입국 심사 질문에 자신 있게 답할 수 있어요", "목적 to부정사 / for + 기간", "I'm here on vacation for a week.", "입국 심사대", "brown"),
        w(30, 3, "호텔 체크인·체크아웃", "호텔에서 체크인, 요청, 체크아웃을 할 수 있어요", "I have a reservation under ~ / 현재완료 I've booked", "I have a reservation under Kim.", "호텔 프런트", "grace"),
        w(31, 3, "식당 예약과 주문", "전화로 예약하고 메뉴를 추천받을 수 있어요", "would like to / What do you recommend?", "I'd like to make a reservation for two at seven.", "레스토랑 예약과 주문", "jake"),
        w(32, 3, "쇼핑과 교환·환불", "이유를 말하며 교환·환불을 요청할 수 있어요", "because / It's too ~", "I'd like to return this. It's too small.", "매장에서 환불 요청", "mia"),
        w(33, 3, "택시와 대중교통", "목적지를 말하고 걸리는 시간과 요금을 물을 수 있어요", "How long does it take? / It takes ~", "How long does it take to get to the airport?", "택시 타기", "mia"),
        w(34, 3, "길 찾기", "길을 묻고 설명을 알아들을 수 있어요", "간접의문문 Could you tell me where ~?", "Could you tell me how to get to the station?", "길에서 현지인에게 길 묻기", "mia"),
        w(35, 3, "관광지와 티켓", "관광지에서 티켓과 정보를 물어볼 수 있어요", "Is there ~? / Are there any ~?", "Are there any guided tours today?", "박물관 매표소", "mia"),
        w(36, 3, "문제 해결", "물건 분실, 방 고장 같은 문제를 설명할 수 있어요", "과거형 + 현재완료 I've lost ~ / It doesn't work", "I think I've lost my wallet.", "호텔 방 문제 신고", "grace"),
        w(37, 3, "긴급 상황", "긴급 상황에서 도움을 요청할 수 있어요", "should / I need ~ right away", "I need a doctor. Should I go to the hospital?", "약국·병원에서 도움 요청", "emma"),
        w(38, 3, "현지인과 스몰토크", "여행지에서 현지인과 가볍게 대화할 수 있어요", "현재완료 계속 I've been here for ~", "I've been here for three days. I love it.", "카페 옆자리 현지인과 대화", "mia"),
        test(39, 3, "3단계 총정리 · 레벨 테스트"),
        // ── 4단계 중급 · 비즈니스 (B1) ──
        w(40, 4, "비즈니스 자기소개", "회사와 내 역할을 소개할 수 있어요", "be in charge of / be responsible for", "I'm in charge of overseas sales.", "해외 파트너와 첫 미팅", "daniel"),
        w(41, 4, "회사와 제품 소개", "우리 회사와 주력 제품을 소개할 수 있어요", "수동태 is made, is used / specialize in", "Our company specializes in auto parts.", "회사 소개", "daniel"),
        w(42, 4, "바이어 응대", "방문한 바이어를 맞이하고 안내할 수 있어요", "Let me ~ / I'll ~ for you", "Thank you for coming. Let me show you around.", "사무실 방문 바이어 맞이", "daniel"),
        w(43, 4, "회의 참여", "회의에서 동의, 반대, 의견을 말할 수 있어요", "I think ~ / I see your point, but ~", "I see your point, but I have a different idea.", "팀 회의", "daniel"),
        w(44, 4, "전화·화상 회의", "통화 중 다시 묻고, 확인하고, 마무리할 수 있어요", "Could you repeat ~? / Just to confirm, ~", "Sorry, you're breaking up. Could you say that again?", "해외 거래처와 화상 회의", "daniel"),
        w(45, 4, "일정 조율", "미팅 일정을 제안하고 변경할 수 있어요", "Would ~ work for you? / reschedule", "Would Tuesday afternoon work for you?", "미팅 일정 잡기", "daniel"),
        w(46, 4, "제품 설명", "제품의 장점을 쉽게 설명할 수 있어요", "allow / help + 사람 + to ~", "It helps you save time and money.", "고객에게 제품 설명", "daniel"),
        w(47, 4, "가격·조건 협상", "가격과 조건을 제안하고 협상할 수 있어요", "조건문 If you ~, we can ~", "If you order 500 units, we can offer a discount.", "가격 협상", "daniel"),
        w(48, 4, "이메일 표현 말로 익히기", "업무 메일에 쓰는 표현을 말로 할 수 있어요", "I'm writing to ~ / I'd appreciate it if ~", "I'm writing to follow up on our meeting.", "메일 내용 구두 보고", "daniel"),
        w(49, 4, "해외 출장", "출장지 공항·호텔·거래처에서 말할 수 있어요", "I'm here on business / I'm meeting ~", "I'm here on business. I'm meeting a client tomorrow.", "출장지 호텔과 거래처", "grace"),
        w(50, 4, "프레젠테이션", "발표를 순서대로 이끌 수 있어요", "First, next, finally / Let me walk you through ~", "Let me walk you through our plan.", "짧은 발표와 질의응답", "daniel"),
        w(51, 4, "네트워킹과 스몰토크", "업무 행사에서 자연스럽게 대화하고 마무리할 수 있어요", "가정법 If I were ~ / I wish ~", "It was great talking to you. Let's keep in touch.", "업계 행사 네트워킹", "daniel"),
        test(52, 4, "1년 총정리 · 최종 테스트"),
    )

    val TOTAL = WEEKS.size * DAYS_PER_WEEK   // 260

    private val DAY_NAMES = listOf("핵심 표현 익히기", "묻고 답하기", "상황 롤플레이", "내 이야기로 말하기", "주간 복습 + 미션")
    private val TEST_DAY_NAMES = listOf("1~4주 복습", "5~8주 복습", "9~12주 복습", "실전 롤플레이 총정리", "레벨 테스트")

    fun week(index: Int): Week = WEEKS[(index.coerceIn(0, TOTAL - 1)) / DAYS_PER_WEEK]
    fun levelOf(index: Int) = week(index).level
    fun firstOfLevel(level: Int) = WEEKS.indexOfFirst { it.level == level.coerceIn(1, 4) } * DAYS_PER_WEEK
    fun weekStart(index: Int) = (index.coerceIn(0, TOTAL - 1) / DAYS_PER_WEEK) * DAYS_PER_WEEK

    fun day(index: Int): DayPlan {
        val i = index.coerceIn(0, TOTAL - 1)
        val wk = week(i)
        val d = i % DAYS_PER_WEEK
        return DayPlan(i, wk, d + 1, if (wk.test) TEST_DAY_NAMES[d] else DAY_NAMES[d], focus(wk, d))
    }

    /** 앞의 12주(같은 단계) 목록. 테스트 주간 복습용. */
    private fun quarter(wk: Week) = WEEKS.filter { it.level == wk.level && !it.test }

    private fun focus(wk: Week, d: Int): String {
        if (wk.test) {
            val q = quarter(wk)
            val part = when (d) { 0 -> q.take(4); 1 -> q.drop(4).take(4); 2 -> q.drop(8); else -> q }
            val list = part.joinToString("; ") { "week ${it.n} ${it.title} (grammar: ${it.grammar}, key: ${it.key})" }
            return when (d) {
                in 0..2 -> "Review lesson. Mix words, grammar and expressions from: $list. Re-use the key expressions; no new grammar."
                3 -> "Review role-play day. Combine several situations from: $list into one longer role-play."
                else -> "LEVEL TEST day for level ${wk.level}. Questions should check every week of this level: $list. Make the scene a realistic mixed test, slightly challenging but fair."
            }
        }
        val base = "Curriculum week ${wk.n} of 52, level ${wk.level}. Theme: ${wk.title}. Can-do goal (Korean): ${wk.goal}. " +
            "Grammar of the week: ${wk.grammar}. Key expression: \"${wk.key}\". Role-play situation: ${wk.scene}."
        val day = when (d) {
            0 -> "Day 1: introduce the theme. Words and expressions are the core ones for this theme. Grammar: present it from scratch, very simply."
            1 -> "Day 2: question-and-answer practice. Expressions are mostly questions and their answers. Grammar: practice its question and negative forms."
            2 -> "Day 3: role-play day. The scene is the main event: make it longer and realistic for '${wk.scene}'."
            3 -> "Day 4: personal talk. Expressions help the learner talk about their own life using this theme; the free-talk topic is personal."
            else -> "Day 5: weekly review and mission. Reuse words and expressions from days 1 to 4 of this week rather than new ones; the scene is a mission that needs everything from this week."
        }
        return "$base $day"
    }
}
