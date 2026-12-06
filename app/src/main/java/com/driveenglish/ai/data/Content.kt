package com.driveenglish.ai.data

data class LevelInfo(val n: Int, val name: String, val desc: String, val maxWords: Int)

object Content {
    val LEVELS = listOf(
        LevelInfo(1, "왕초보", "알파벳과 기초 발음, 기초 단어, 인사·자기소개·숫자·시간, 짧은 문장 따라 말하기", 6),
        LevelInfo(2, "초급", "일상생활 필수 회화, 기초 문법, 필수 동사, 질문하고 대답하기", 9),
        LevelInfo(3, "초중급", "해외여행 실전 회화, 식당·호텔·공항·쇼핑, 전화 영어, 문제 해결", 12),
        LevelInfo(4, "중급", "비즈니스 영어, 회의·이메일·전화, 의견 제시와 협상, 자유 대화", 16),
    )
    fun level(n: Int) = LEVELS[(n - 1).coerceIn(0, 3)]

    val TRAVEL = listOf("공항 입국 심사", "비행기 탑승", "기내 서비스 요청", "호텔 체크인·체크아웃", "식당 예약", "음식 주문",
        "쇼핑과 가격 문의", "택시 이용", "길 찾기", "관광지에서 질문하기", "분실물·긴급 상황", "현지인과 가벼운 대화")
    val BUSINESS = listOf("비즈니스 자기소개", "회사 소개", "해외 바이어 응대", "미팅과 회의", "전화 영어", "업무 일정 조율",
        "제품 설명", "가격과 조건 협상", "거래처와 대화", "이메일 영어 표현", "출장 영어", "프레젠테이션")
    val TALK = listOf("오늘 하루", "주말 계획", "좋아하는 음식", "여행 경험", "일과 직장", "취미", "영화와 드라마", "가족과 친구")

    /** 하루 20분: 단어 3, 문법 3, 표현 4, 상황 회화 5, 프리토킹 5. */
    data class Seg(val key: String, val name: String, val minutes: Int)
    val SEGMENTS = listOf(Seg("w", "오늘의 단어", 6), Seg("g", "핵심 문법", 3), Seg("e", "실전 표현", 3), Seg("c", "상황 회화", 5), Seg("f", "AI 프리토킹", 3))

    private fun w(en: String, ko: String, ex: String, exKo: String) = Word(en, ko, ex, exKo)
    private fun l(en: String, ko: String) = Line(en, ko)
    private fun p(ko: String, answer: String) = Prompt(ko, answer)
    private fun q(q: String, qKo: String, model: String, hintKo: String) = SceneQ(q, qKo, model, hintKo)

    /** 인터넷이나 AI 가 안 될 때 쓰는 레벨별 기본 수업. */
    fun fallback(level: Int): Lesson = when (level.coerceIn(1, 4)) {
        1 -> Lesson("카페에서 인사하고 주문하기",
            listOf(w("coffee", "커피", "Can I get a coffee?", "커피 한 잔 주실래요?"), w("water", "물", "Some water, please.", "물 좀 주세요."),
                w("hot", "뜨거운, 더운", "It's hot today.", "오늘 더워요."), w("cold", "차가운, 추운", "I want something cold.", "차가운 거 마시고 싶어요."),
                w("please", "부탁해요", "One, please.", "하나 주세요.")),
            Grammar("I'd like ~ (~ 주세요)", "아이드 라이크는 원하는 걸 정중하게 말할 때 써요. 아이 원트보다 훨씬 부드럽게 들려요.",
                listOf(l("I'd like a coffee.", "커피 주세요."), l("I'd like some water.", "물 좀 주세요."), l("I'd like this one.", "이걸로 할게요.")),
                listOf(p("물 좀 주세요.", "I'd like some water."), p("이걸로 할게요.", "I'd like this one."), p("커피 한 잔 주세요.", "I'd like a coffee."))),
            listOf(l("Hi, how are you?", "안녕하세요, 잘 지내세요?"), l("I'm good, thanks.", "잘 지내요, 고마워요."), l("Can I get this to go?", "포장해 주실래요?"),
                l("How much is it?", "얼마예요?"), l("Have a good one.", "좋은 하루 보내세요.")),
            Scene("카페 주문", "카페에 왔어요. 저는 직원이에요.", "barista", listOf(
                q("Hi! What can I get for you?", "뭘 드릴까요?", "I'd like a coffee, please.", "커피 주세요는 아이드 라이크 어 커피예요."),
                q("Hot or iced?", "따뜻한 거요, 아이스요?", "Iced, please.", "아이스 플리즈라고 하면 돼요."),
                q("For here or to go?", "드시고 가세요, 가져가세요?", "To go, please.", "가져갈 거면 투 고예요."),
                q("Anything else?", "더 필요한 거 있으세요?", "No, that's it. Thanks.", "없으면 노, 댓츠 잇이라고 해요."))),
            "좋아하는 음료", "What do you like to drink in the morning?", "아침에 뭐 마시는 거 좋아해요?")
        2 -> Lesson("주말 이야기하기",
            listOf(w("weekend", "주말", "How was your weekend?", "주말 어땠어요?"), w("usually", "보통", "I usually sleep late.", "저는 보통 늦게 자요."),
                w("tired", "피곤한", "I'm a little tired.", "좀 피곤해요."), w("plan", "계획", "Do you have any plans?", "계획 있어요?"),
                w("relax", "쉬다", "I just want to relax.", "그냥 쉬고 싶어요.")),
            Grammar("과거형 (했어요)", "지난 일을 말할 땐 동사 끝에 이디를 붙여요. 플레이는 플레이드, 워치는 워치드예요. 고는 웬트처럼 모양이 바뀌는 것도 있어요.",
                listOf(l("I watched a movie.", "영화를 봤어요."), l("I went to the park.", "공원에 갔어요."), l("I stayed home.", "집에 있었어요.")),
                listOf(p("어제 영화를 봤어요.", "I watched a movie yesterday."), p("집에 있었어요.", "I stayed home."), p("공원에 갔어요.", "I went to the park."))),
            listOf(l("How was your weekend?", "주말 어땠어요?"), l("It was pretty good.", "꽤 좋았어요."), l("Not much.", "별거 없었어요."),
                l("What about you?", "당신은요?"), l("Sounds fun!", "재밌었겠네요!")),
            Scene("동료와 월요일 아침", "월요일 아침, 외국인 동료가 말을 걸어요.", "coworker", listOf(
                q("Hey! How was your weekend?", "주말 어땠어요?", "It was pretty good.", "좋았으면 잇 워즈 프리티 굿이에요."),
                q("What did you do?", "뭐 했어요?", "I watched a movie at home.", "과거형으로 아이 워치드처럼 말해요."),
                q("Nice. Was it good?", "좋네요. 재밌었어요?", "Yes, it was really good.", "예스, 잇 워즈 굿이라고 해요."),
                q("Any plans for this week?", "이번 주 계획 있어요?", "Not really. Just work.", "별로 없으면 낫 릴리예요."))),
            "주말", "So, what do you usually do on weekends?", "주말에는 보통 뭐 해요?")
        3 -> Lesson("호텔 체크인과 문제 해결",
            listOf(w("reservation", "예약", "I have a reservation.", "예약했어요."), w("check in", "체크인하다", "Can I check in now?", "지금 체크인할 수 있나요?"),
                w("available", "이용 가능한", "Is breakfast available?", "조식 되나요?"), w("problem", "문제", "There's a problem with my room.", "방에 문제가 있어요."),
                w("extra", "추가의", "Can I get an extra towel?", "수건 하나 더 받을 수 있을까요?")),
            Grammar("Could you ~? (~해 주실 수 있나요?)", "쿠쥬는 부탁할 때 가장 정중하고 자연스러운 표현이에요. 캔 유보다 부드럽게 들려요.",
                listOf(l("Could you help me?", "도와주실 수 있나요?"), l("Could you call a taxi?", "택시 좀 불러 주실 수 있나요?"), l("Could you say that again?", "다시 말해 주실 수 있나요?")),
                listOf(p("택시 좀 불러 주실 수 있나요?", "Could you call a taxi for me?"), p("다시 말해 주실 수 있나요?", "Could you say that again?"), p("짐 좀 맡아 주실 수 있나요?", "Could you keep my bags?"))),
            listOf(l("I have a reservation under Kim.", "김으로 예약했어요."), l("What time is checkout?", "체크아웃은 몇 시예요?"),
                l("The air conditioner isn't working.", "에어컨이 안 돼요."), l("Could I get a late checkout?", "체크아웃 늦게 할 수 있을까요?"), l("Is there Wi-Fi in the room?", "방에 와이파이 있나요?")),
            Scene("호텔 프런트", "호텔에 도착했어요. 저는 프런트 직원이에요.", "hotel front desk clerk", listOf(
                q("Good evening! Checking in?", "체크인하세요?", "Yes, I have a reservation under Kim.", "예약했으면 아이 해브 어 레저베이션이에요."),
                q("Can I see your passport, please?", "여권 보여 주시겠어요?", "Sure, here you go.", "여기요는 히어 유 고예요."),
                q("You're in room twelve oh four. Anything else?", "1204호예요. 더 필요한 거 있으세요?", "What time is breakfast?", "조식 시간을 물어보세요."),
                q("Is everything okay with your room?", "방은 괜찮으세요?", "The air conditioner isn't working.", "에어컨이 안 되면 이즌트 워킹이에요."))),
            "여행 경험", "Where's the best place you've ever traveled?", "지금까지 가 본 곳 중에 어디가 제일 좋았어요?")
        else -> Lesson("회의에서 의견 말하기",
            listOf(w("agenda", "안건", "Let's go over the agenda.", "안건을 살펴보죠."), w("suggest", "제안하다", "I'd suggest we wait.", "기다리는 걸 제안해요."),
                w("deadline", "마감", "The deadline is Friday.", "마감은 금요일이에요."), w("concern", "우려", "My main concern is cost.", "제 가장 큰 우려는 비용이에요."),
                w("follow up", "후속 연락하다", "I'll follow up by email.", "이메일로 다시 연락드릴게요.")),
            Grammar("I'd suggest -ing / I think we should", "의견을 부드럽게 말할 때 아이드 서제스트 뒤에 동사 아이엔지를 붙이거나, 아이 띵크 위 슈드를 써요. 강요가 아니라 제안처럼 들려요.",
                listOf(l("I'd suggest moving the meeting.", "회의를 옮기는 걸 제안해요."), l("I think we should start small.", "작게 시작하는 게 좋겠어요."), l("I'd suggest checking the numbers first.", "숫자부터 확인하는 걸 제안해요.")),
                listOf(p("회의를 다음 주로 옮기는 걸 제안해요.", "I'd suggest moving the meeting to next week."), p("작게 시작하는 게 좋을 것 같아요.", "I think we should start small."), p("가격부터 확인하는 걸 제안해요.", "I'd suggest checking the price first."))),
            listOf(l("Let's get started.", "시작하죠."), l("Could you walk me through it?", "차근차근 설명해 주실래요?"), l("That makes sense.", "일리가 있네요."),
                l("I see your point, but...", "무슨 말씀인지 알겠지만..."), l("Let's circle back to that.", "그건 나중에 다시 얘기하죠.")),
            Scene("바이어와 가격 협상", "해외 바이어와 화상 회의 중이에요. 저는 바이어예요.", "overseas buyer", listOf(
                q("Thanks for joining. Shall we get started?", "시작할까요?", "Sure, let's get started.", "렛츠 겟 스타티드예요."),
                q("Your price is a bit high for us.", "가격이 좀 높네요.", "I see your point, but our quality is much better.", "아이 씨 유어 포인트, 벗으로 시작해 보세요."),
                q("Could you offer a discount for a larger order?", "대량 주문이면 할인 가능한가요?", "We could offer five percent off for over a thousand units.", "위 쿠드 오퍼로 시작해요."),
                q("What's your delivery time?", "납기는 얼마나 걸려요?", "It usually takes about three weeks.", "잇 유주얼리 테익스로 말해요."))),
            "일과 직장", "So tell me, what does a typical workday look like for you?", "보통 하루 일과가 어떻게 돼요?")
    }
}
