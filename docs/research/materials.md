# DRIVE ENGLISH AI 교재 리서치 노트

작성일 2026-12-06. 대상: 운전 중 음성으로만 하루 20분 배우는 왕초보 한국인 성인. 커리큘럼 `Curriculum.kt` 52주 기준.

이 노트와 함께 만든 데이터 파일:
- `app/src/main/assets/wordbank.json`: 52주 × 20개 = 1,040개. 일반 주간 48주에 겹치지 않는 표현 960개, 테스트 주간 4주는 그 단계 복습.
- `app/src/main/assets/korean_errors.json`: 한국인이 자주 하는 실수 100개. 문법, 콩글리시, 발음 포함, 레벨 1~4.

어휘 목록은 아래 자료를 방향 잡는 데만 썼어요. 단어 선택과 예문은 모두 새로 썼고, 어떤 목록도 그대로 옮기지 않았어요.

---

## 1. 참고 자료와 핵심 내용

| # | 자료 | URL | 이 앱에 주는 의미 |
|---|------|-----|------------------|
| 1 | CEFR Companion Volume (Council of Europe, 2018/2020) | https://rm.coe.int/cefr-companion-volume-with-new-descriptors-2018/1680787989 | 말하기 상호작용 할 수 있어요 기준의 원본이에요. 2001년판 기술문을 대체해요. |
| 2 | CEFR 자기평가표, Table 2 | https://www.coe.int/en/web/common-european-framework-reference-languages/table-3-cefr-3.3-common-reference-levels-qualitative-aspects-of-spoken-language-use , https://www.kcl.ac.uk/language-centre/assets/can-do-statements-cefr.pdf | 레벨별 기준이에요. **A1**: 상대가 천천히 반복하고 도와주면 간단히 상호작용하고, 아주 익숙한 주제로 간단한 질문에 묻고 답해요. **A2**: 익숙한 일상 주제에서 간단하고 직접적인 정보를 주고받고, 아주 짧은 사교적 대화를 해요. **B1**: 여행 중 생기는 대부분의 상황을 처리하고, 익숙한 주제 대화에 준비 없이 들어가요. |
| 3 | NGSL / NGSL-Spoken (Browne, Culligan, Phillips) | https://www.newgeneralservicelist.com/new-general-service-list , https://newgeneralservicelist.com/ngsl-spoken | NGSL 약 2,800단어로 일반 영어의 약 92%를 이해할 수 있어요. **NGSL-Spoken 1.2는 721단어로 대본 없는 구어의 약 90%** 를 차지해요. 왕초보 말하기는 이 작은 핵심부터 해야 해요. |
| 4 | Oxford 3000/5000, CEFR 등급 | https://www.oxfordlearnersdictionaries.com/about/wordlists/oxford3000-5000 , https://teachingenglishwithoxford.oup.com/2019/11/11/oxford-3000️-eltoc/ | 2019년 개정 Oxford 3000은 대략 **A1 900, A2 800, B1 700, B2 600** 단어예요. 레벨별 어휘 목표의 기준선으로 써요. 별도로 Oxford Phrase List 650개 구문도 있어요. |
| 5 | Cambridge English Vocabulary Profile (EVP) | https://www.englishprofile.org , https://www.oxfordlearnersdictionaries.com/about/wordlists/cefr | 단어 하나가 아니라 단어의 **뜻마다** A1~B2 등급을 매겨요. 예를 들어 check 는 계산서 뜻과 확인하다 뜻의 레벨이 달라요. 레벨별 공식 단어 수는 확인하지 못했어요. |
| 6 | Nation (2006), van Zeeland & Schmitt (2012), Schmitt 외 (2015) | https://www.wgtn.ac.nz/__data/assets/pdf_file/0018/1626120/2006-How-large-a-vocab.pdf , https://www.lextutor.ca/cover/papers/schmitt_cobb_etal_2015.pdf | 구어의 **95% 이해에 2,000~3,000 단어족**, 98% 이해에 6,000~7,000 단어족이 필요해요. 1년 목표는 95% 쪽에 다가가는 것이 현실적이에요. |
| 7 | Cepeda 외 (2006, 2009) 분산 학습; 확장 간격과 동일 간격 L2 어휘 연구 (SSLA) | https://www.cambridge.org/core/journals/studies-in-second-language-acquisition/article/effects-of-expanding-and-equal-spacing-on-second-language-vocabulary-learning/D1D796306985C52F9BE7A1200AC50DB9 | 간격을 두는 것 자체의 효과가 가장 커요. 최적 간격은 기억해야 하는 기간에 비례해 늘어나요. 확장 간격의 이점은 작지만 유의미해요. 어려운 항목은 인출 기회가 더 많이 필요해요. |
| 8 | 한국인 학습자 오류: Cambridge Korean learner 자료, MSU 관사 학위논문 (Lee 2012), 한국 학술지 구어 오류 연구 | https://www.cambridge.org/elt/blog/wp-content/uploads/2020/03/Korean.pdf , https://d.lib.msu.edu/etd/366 , https://www.earticle.net/Article/A285631 | 구어 문법 오류 중 **관사 약 43%, 전치사 약 24%** 로 두 가지가 가장 많아요. 관사 오류는 한국어 명사가 셀 수 있는지를 따지지 않는 것과 관련 있어요. 문법 오류 대부분은 의사소통을 막지 않는다는 결과도 있어서, 교정은 의미가 바뀌는 오류부터 해야 해요. |
| 9 | 한국인 모음 삽입·종성 연구: de Jong & Park (2012, SSLA), Kim (2018, Stony Brook), 학습자 발화 대 외래어 비교 | https://cambridge.org/core/journals/studies-in-second-language-acquisition/article/vowel-epenthesis-and-segment-identity-in-korean-learners-of-english/ADB49C8EFEDC2BF3392C34A5BB77FF9D , https://linguistics.stonybrook.edu/_pdf/dissertation/Jungyeon_Kim_2018_dissertation.pdf , https://koreascience.kr/article/JAKO200828837392219.page?lang=en | 자음군 사이에 으 를 넣거나 자음을 빼요. 예: street, left. 실제 학습자 발화에서는 끝 파열음 뒤 모음 삽입이 약 3%로, 외래어 표기의 49%보다 훨씬 적어요. 그러니 milk-eu 는 초급 표지로만 다루고, 자음군과 강세에 더 힘을 주는 게 좋아요. |
| 10 | 콩글리시 목록 (Wikipedia Konglish, Lingodeer, Promova 등) | https://en.wikipedia.org/wiki/Konglish , https://blog.lingodeer.com/konglish/ , https://promova.com/blog/konglish | hand phone, eye shopping, fighting, skinship, service, meeting(소개팅), one room 등을 확인했어요. 운전 앱이라 handle, back mirror, punk, oil 같은 **자동차 콩글리시** 를 따로 추가했어요. |

---

## 2. 레벨별 어휘 목표 (권장)

말하기 위주 앱이라 **말할 수 있는 어휘(능동)** 와 **알아듣는 어휘(수동)** 를 나눠서 잡아요.

| 단계 | 주차 | CEFR | 누적 능동 목표 | 누적 수동 목표 | 근거 |
|------|------|------|---------------|---------------|------|
| 1 | 1~13 | A0→A1 | 300~400 | 600 | NGSL-Spoken 721 중 기능어와 빈출 표현 절반 |
| 2 | 14~26 | A1→A2 | 700~800 | 1,300 | Oxford A1+A2 약 1,700의 절반 이상 |
| 3 | 27~39 | A2→B1 | 1,100~1,200 | 2,000 | 구어 95% 이해 하한선 2,000 단어족 |
| 4 | 40~52 | B1 | 1,500 | 2,500~3,000 | Oxford B1까지 약 2,400, 업무 어휘 추가 |

- wordbank.json 960개는 주제 핵심 표현이에요. 나머지는 AI가 매일 만드는 문장 속 기능어(the, it, get, take 등)로 채워져요. 그래서 위 목표는 wordbank와 수업 문장을 합친 수치예요.
- **하루 새 표현은 4~6개로 제한하세요.** 주 20개면 하루 4개, 5일째는 복습이에요. 운전 중에는 작업 기억 여유가 적어서 더 늘리면 안 돼요.
- 예문 길이 상한(L1 6단어, L2 9단어, L3 12단어, L4 16단어)은 wordbank에 그대로 적용했어요. 앱 TTS 문장에도 같은 상한을 쓰는 걸 권장해요.

## 3. 간격 반복 설계 (권장)

- 복습 간격은 **새로 배운 날 기준 +1일, +3일, +7일, +14일, +30일**, 이후 테스트 주간에 한 번 더예요. 분산 효과가 확장 여부보다 크니까 간격을 정확히 지키는 것보다 빠뜨리지 않는 게 더 중요해요.
- 하루 20분은 대략 이렇게 나눠요. 복습 5분(지난 항목 인출), 새 표현 10분, 롤플레이 5분. **복습을 수업 맨 앞에** 둬야 빠지지 않아요.
- 틀린 항목은 간격을 처음(+1일)으로 되돌리고, 세 번 연속 맞히면 다음 단계로 올려요. 운전 중에는 화면을 못 보니까 맞음, 틀림 판정은 음성 인식 결과로만 해요.
- 인출 형식은 **한국어를 듣고 영어로 말하기** 가 기본이에요. 그대로 따라 말하기는 처음 노출 때만 써요.
- 테스트 주간(13, 26, 39, 52)은 그 단계에서 가장 어려운 20개를 다시 써요. wordbank.json의 테스트 주간 항목은 모두 같은 단계 일반 주간에서 가져왔어요.

## 4. 순서가 어긋난 주차 (Curriculum.kt 검토)

| 우선순위 | 주차 | 문제 | 제안 |
|---------|------|------|------|
| 1 | 28 ↔ 29 | 입국 심사(28)가 기내 서비스(29)보다 먼저 나와요. 실제 여행 순서는 체크인, 기내, 입국이에요. | 28과 29를 바꿔요. 내용은 그대로 둬도 돼요. |
| 2 | 9, 10 | 3인칭 단수 -s (She works, He likes)를 명시적으로 가르치는 주가 없어요. 그런데 10주차에 갑자기 Does she ~? 가 나와요. 한국인의 대표 오류예요 (korean_errors: He like coffee). | 9주차 문법을 현재 습관과 he·she 의 -s 로 바꾸거나, 10주차 앞 이틀을 3인칭 -s 에 써요. |
| 3 | 35 → 11 | There is / Are there 가 35주차(L3)에 처음 나와요. A1 핵심 구문이고 11주차 장소·위치에 꼭 필요해요 (Is there a restroom here?). | 11주차 문법에 Is there ~? 를 추가해요. 35주차는 Are there any ~? 와 수량 표현 복습으로 둬요. |
| 4 | 51 | 가정법 If I were / I wish 는 B1 후반에서 B2 문법이에요. 대표 표현 Let's keep in touch 와도 관계없고, 스몰토크 목표와도 맞지 않아요. | 51주차 문법을 꼬리 질문과 맞장구(So do I, Same here, How about you?)로 바꿔요. 가정법은 52주 범위 밖으로 빼거나 선택 과제로 둬요. |
| 5 | 미래 will 없음 | be going to(17주차)만 있고, 즉석 결정·약속·제안의 will (I'll call you, I'll have ~)을 가르치는 주가 없어요. 그런데 21, 42주차 대표 표현에 I'll 이 나와요. | 18 또는 19주차 문법에 I'll ~ 즉석 결정과 제안을 추가해요. |
| 6 | can 능력 없음 | can 이 부탁(Can I get, Can you)으로만 나오고, 할 수 있다 (I can swim, I can't speak Spanish)는 안 나와요. A1 필수예요. | 6주차 취향에 can, can't 를 붙이거나 10주차 질문에 Can you ~? 능력 질문을 추가해요. |
| 7 | 셀 수 있는 명사·some/any | 관사·복수 오류가 한국인 오류 1위인데 a/an(2주차) 말고는 셀 수 있음, 셀 수 없음, some, any 를 다루지 않아요. | 7주차 카페(some water, a coffee)나 20주차 쇼핑에서 짧게 다뤄요. |
| 8 | 3주차 | How old are you? 를 어른끼리 첫 만남에서 쓰면 영어권에서는 실례일 수 있어요. | 롤플레이 질문을 How old is your son? 처럼 제3자 질문으로 바꿔요. wordbank는 이미 이렇게 반영했어요. |
| 9 | 48주차 | 이메일 표현은 화면을 못 보는 운전 앱에서 효과가 떨어져요. | 제목을 메일·보고 표현 말로 하기로 유지하되, 실제 롤플레이는 전화로 후속 연락하기로 바꿔요 (I'm calling to follow up on ~). |
| 10 | 22주차 | 전화 영어는 시각 단서가 없어서 A2 초입에는 어려워요. 다만 운전 중 듣기 연습으로는 오히려 잘 맞아요. | 순서는 유지하고 듣기 속도를 느리게 시작하도록 권장해요. |

## 5. 오류 교정 운영 (korean_errors.json 활용)

- **의미가 바뀌는 오류를 먼저 고쳐요.** 발음 r/l (rice, lice), f/p (fan, pan, fork, pork), 콩글리시 (meeting, service)가 여기에 해당해요. 관사 누락 같은 오류는 의미가 통하니까 한 수업에 1~2번만 지적해요.
- 레벨 필드로 현재 단계 이하 항목만 쓰세요. 레벨 1에서는 발음·콩글리시·주어 생략 위주로 써요.
- tag 분포: pronunciation 24, konglish 20, preposition 12, tense 7, article 5, plural 4, 기타 28. 레벨 분포: L1 43, L2 27, L3 18, L4 12.
- 발음 항목의 wrong 은 원어민에게 잘못 들리는 형태예요. 예: lice, pan, milk-eu. TTS로 wrong 을 읽어 주면 혼란스러울 수 있으니 **right 만 TTS로 읽고 wrong 은 한국어 설명으로만** 쓰는 걸 권장해요.

## 6. 확인하지 못한 것

- 이 세션에서는 newgeneralservicelist.com 과 일부 PDF 호스트에 직접 접속할 수 없었어요. 그래서 NGSL·NGSL-Spoken 수치(2,800단어 약 92%, 721단어 약 90%)는 검색 결과 요약으로만 확인했어요.
- CEFR 자기평가표 문구는 검색 결과로 확인했어요. A1, A2, B1 레벨 배정은 표준 자기평가표 기준이지만 원문 PDF를 직접 열어 보지는 못했어요.
- EVP 레벨별 공식 단어 수는 찾지 못했어요. 제3자 추정치는 A1 약 500~600, A2 약 1,000~1,500, B1 약 2,000 이상으로 서로 달라요.
- 한국인 r/l, f/p, v/b 오류는 교육 현장에서 잘 알려진 사실이에요. 하지만 이번 검색에서는 한국인만 대상으로 한 정량 연구를 찾지 못했어요. 모음 삽입·종성 연구만 한국인 대상이에요.
- 관사 43%, 전치사 24% 수치는 한국 학술지 한 편의 요약에서 가져온 거예요. 표본 크기는 확인하지 못했어요.
- 여행·업무 구문 빈도는 공개된 정량 목록을 찾지 못했어요. 3·4단계 wordbank는 시나리오 필수도(이 표현 없이 그 상황을 처리할 수 있는가)를 기준으로 골랐어요.
