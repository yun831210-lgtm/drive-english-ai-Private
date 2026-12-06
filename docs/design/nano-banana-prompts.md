# Nano Banana(Gemini) 이미지 프롬프트 모음

DRIVE ENGLISH AI 에 들어갈 그림을 Google Gemini 의 이미지 생성(Nano Banana)으로 만드는 방법이에요.
프롬프트는 영어로 그대로 복사해서 붙여 넣으면 돼요. 그림이 없어도 앱은 지금처럼 동작해요
(선생님은 색 동그라미 + 첫 글자, 홈 카드는 그림 없이). 그림을 넣으면 자동으로 바뀌어요.

## 0. 만들 파일 한눈에 보기

| # | 그림 | 파일 이름 | 넣을 곳 | 최종 크기 |
|---|---|---|---|---|
| 1 | 하나 쌤 (한국어 코치) | `teacher_hana.png` | `app/src/main/res/drawable-nodpi/` | 512×512 |
| 2 | Emma | `teacher_emma.png` | 〃 | 512×512 |
| 3 | Jake | `teacher_jake.png` | 〃 | 512×512 |
| 4 | Grace | `teacher_grace.png` | 〃 | 512×512 |
| 5 | Officer Brown | `teacher_brown.png` | 〃 | 512×512 |
| 6 | Mia | `teacher_mia.png` | 〃 | 512×512 |
| 7 | Daniel | `teacher_daniel.png` | 〃 | 512×512 |
| 8 | 홈 대표 그림 | `home_hero.png` | 〃 | 1600×640 (가로로 긴 띠) |
| 9 | 레벨 배지 1 왕초보 | `level_1.png` | 〃 | 512×512, 배경 투명 |
| 10 | 레벨 배지 2 초급 | `level_2.png` | 〃 | 512×512, 배경 투명 |
| 11 | 레벨 배지 3 초중급 | `level_3.png` | 〃 | 512×512, 배경 투명 |
| 12 | 레벨 배지 4 중급 | `level_4.png` | 〃 | 512×512, 배경 투명 |
| 13 | 빈 화면 그림 | `empty_state.png` | 〃 | 600×600 |
| 14 | 앱 아이콘 원본 | `ic_launcher_art.png` | Claude 에게 전달 (아래 설명) | 1024×1024 |

파일 이름 규칙(안드로이드): **영어 소문자, 숫자, 밑줄(_)만**. 띄어쓰기·대문자·한글·하이픈(-) 금지.
같은 이름으로 `.png` 와 `.webp` 를 동시에 두면 안 돼요(빌드 오류). 둘 중 하나만.

앱이 그림을 찾는 곳:
- `teacher_<id>` → 모든 선생님 동그라미 아바타 (홈, 운전 모드, 커리큘럼, 선생님 소개)
- `home_hero` → 홈의 파란 "오늘의 수업" 카드 맨 위
- `level_1`~`level_4` → 홈 레벨 표시, 설정의 레벨 목록, 커리큘럼 단계 제목 옆
- `empty_state` → 코칭 정리·저장한 표현이 비어 있을 때

---

## 1. 일관성 팁 (꼭 읽어 주세요)

1. **첫 장(하나 쌤)을 먼저 만들고** 마음에 들 때까지 다시 생성하세요.
2. 마음에 들면 **같은 대화창에서** 다음 선생님을 이렇게 요청하세요:
   > Keep exactly the same illustration style, framing, lighting, line quality and level of detail as the previous image. Now draw a new, different person: (아래 인물 설명 붙여 넣기)
3. 스타일이 흔들리면 첫 그림을 **다시 첨부**하고 "Use this image only as a style reference. Do not copy the face." 라고 덧붙이세요.
4. 배지 4개도 같은 방식: 1번 배지를 먼저 확정 → 같은 대화에서 2·3·4번.
5. 모든 인물은 **가상의 인물**이에요. 실제 사람(연예인·정치인 등) 이름을 넣지 마세요.
6. 주요 내용은 **가운데**에 오도록 프롬프트에 넣어 두었어요. 동그라미로 잘려도 얼굴이 잘리지 않아요.

### 공통 스타일 문장 (모든 선생님 프롬프트 앞에 이미 들어 있음)

```
STYLE: original modern flat vector illustration for a premium language-learning app, soft subtle gradients and gentle shading, clean rounded shapes, no harsh outlines, friendly approachable expression, natural proportions (not chibi, not anime), soft even studio lighting, high detail on the face, minimal clothing detail. Head-and-shoulders portrait, centered, facing the viewer, looking at the camera, shoulders visible, top of the head fully inside the frame with a little space above it, face occupying about the middle 55% of the image so it still looks good when cropped to a circle. Plain solid pastel background with no objects, no patterns, no text, no logos, no watermark-like marks, no frame. Square 1:1, 1024x1024. Fictional person, must not resemble any real person or celebrity.
```

---

## 2. 선생님 7명 (정사각형 1024×1024)

배경색은 앱의 선생님 색(Teachers.kt)을 아주 연하게 한 색이에요.

### 2-1. 하나 쌤 — `teacher_hana.png` (앱 색 #3461F0 → 배경 연한 파랑 #E3EAFE)

```
STYLE: original modern flat vector illustration for a premium language-learning app, soft subtle gradients and gentle shading, clean rounded shapes, no harsh outlines, friendly approachable expression, natural proportions (not chibi, not anime), soft even studio lighting, high detail on the face, minimal clothing detail. Head-and-shoulders portrait, centered, facing the viewer, looking at the camera, shoulders visible, top of the head fully inside the frame with a little space above it, face occupying about the middle 55% of the image so it still looks good when cropped to a circle. Plain solid pastel background with no objects, no patterns, no text, no logos, no watermark-like marks, no frame. Square 1:1, 1024x1024. Fictional person, must not resemble any real person or celebrity.

SUBJECT: a warm Korean woman in her early 30s, a bilingual English coach. Shoulder-length straight black hair with soft side-swept bangs, kind eyes, warm gentle smile. Wearing a soft navy-blue cardigan over a white round-neck top, small simple stud earrings. Calm, trustworthy, encouraging.
BACKGROUND: solid pastel blue #E3EAFE.
```

### 2-2. Emma — `teacher_emma.png` (#1FAE6B → 연한 민트 #DDF5E9)

```
(위 STYLE 문단 그대로)

SUBJECT: a cheerful American woman in her late 20s, a patient teacher for beginners. Light-brown wavy hair in a loose low ponytail with a few strands framing the face, light freckles, big bright open smile. Wearing a mint-green knit sweater over a white collar. Energetic, kind, encouraging.
BACKGROUND: solid pastel mint green #DDF5E9.
```

### 2-3. Jake — `teacher_jake.png` (#F2A93B → 연한 살구 #FDEFD6)

```
(위 STYLE 문단 그대로)

SUBJECT: a laid-back Latino American man in his mid 20s who works as a café barista. Short dark curly hair, light stubble, relaxed friendly grin. Wearing a plain warm-orange t-shirt under a plain brown canvas barista apron (no logo, no text). Casual, funny, easygoing neighborhood friend.
BACKGROUND: solid pastel apricot #FDEFD6.
```

### 2-4. Grace — `teacher_grace.png` (#8B5CF6 → 연한 라벤더 #ECE4FE)

```
(위 STYLE 문단 그대로)

SUBJECT: a polite British woman of South Asian heritage in her early 30s, working as hotel front-desk and airline staff. Dark hair in a neat low bun, small pearl earrings, composed professional smile. Wearing a fitted navy blazer with a softly tied lavender neck scarf, generic uniform with no airline or hotel logo, no name tag text. Courteous, elegant, helpful.
BACKGROUND: solid pastel lavender #ECE4FE.
```

### 2-5. Officer Brown — `teacher_brown.png` (#475569 → 연한 회청색 #E4E9F0)

```
(위 STYLE 문단 그대로)

SUBJECT: a calm middle-aged immigration officer, a man in his late 40s. Short neatly trimmed salt-and-pepper hair, clean-shaven, steady eyes, small polite neutral smile, not stern. Wearing a plain slate-grey uniform shirt with simple shoulder epaulettes, a dark tie, NO badges, NO flags, NO patches, NO insignia of any real country or agency, no name tag text. Formal but approachable.
BACKGROUND: solid pastel blue-grey #E4E9F0.
```

### 2-6. Mia — `teacher_mia.png` (#EC4899 → 연한 핑크 #FCE4F1)

```
(위 STYLE 문단 그대로)

SUBJECT: a bubbly Australian woman in her mid 20s, a friendly local who loves chatting with travelers. Sun-kissed skin, long wavy sandy-blonde hair, a few freckles, sunglasses pushed up on top of her head, wide happy smile. Wearing a casual coral-pink linen shirt. Sunny, outgoing, relaxed beach-town vibe (but plain background).
BACKGROUND: solid pastel pink #FCE4F1.
```

### 2-7. Daniel — `teacher_daniel.png` (#0EA5E9 → 연한 하늘 #DBF1FC)

```
(위 STYLE 문단 그대로)

SUBJECT: a confident African-American businessman in his mid 30s, a business English coach. Short neat hair, well-groomed short beard, confident warm smile. Wearing a light-blue dress shirt with an open collar under a charcoal suit jacket, no tie. Professional, clear, polite, approachable.
BACKGROUND: solid pastel sky blue #DBF1FC.
```

> 같은 대화에서 이어 만들 때는 STYLE 문단 대신 "Keep exactly the same illustration style ... as the previous image." 한 줄 + SUBJECT/BACKGROUND 만 붙여도 돼요.

---

## 3. 앱 아이콘 — `ic_launcher_art.png` (1024×1024, 글자 없음)

```
Original app icon artwork for a language-learning app used while driving. Concept: a road seen from above-front, curving gently into the distance, with a dashed yellow center line, merging with a rounded speech bubble — the road can flow out of the speech bubble's tail, or the speech bubble floats above the road's vanishing point. Simple, bold, geometric, flat vector with very soft gradients, premium and friendly. Colors: background a smooth gradient from royal blue #3461F0 (bottom-left) to periwinkle #5B7CFA (top-right); road in white; center line in sunny yellow #FFD23F; speech bubble in white with a small yellow accent. All important shapes must sit inside the central 60% of the canvas (Android adaptive icon safe zone), with the background filling the whole square edge to edge. No text, no letters, no numbers, no car brand, no logo of any existing company, no border, no drop shadow outside the shape, no rounded-corner mask (full square). Square 1:1, 1024x1024.
```

넣는 방법: 이 아이콘은 안드로이드의 "적응형 아이콘"(배경 층 + 앞 층) 구조라서 파일만 복사해서는 바뀌지 않아요.
**PNG 를 Claude 에게 올리고 "앱 아이콘으로 바꿔 줘"** 라고 하면 앞 층/배경 층으로 나눠 연결해 줘요.
(직접 하려면 Android Studio → `res` 오른쪽 클릭 → New → Image Asset → Foreground: 이 PNG, Background: #3461F0, Resize 로 안전영역 맞추기.)
Play 스토어용 512×512 아이콘도 같은 PNG 를 줄여서 쓰면 돼요.

---

## 4. 홈 대표 그림 — `home_hero.png` (가로로 긴 띠)

홈 화면 파란 카드 맨 위에 둥근 사각형으로 들어가요(접은 화면 높이 128dp, 펼친 화면 170dp, 가운데 기준으로 잘림).

```
Original wide illustration for the home screen of a premium English-learning app for commuters. Scene: a calm morning drive on an open highway seen from slightly behind and above a small friendly generic car (no brand, no logo, no license plate text), the road curving toward a soft sunrise; above the road float two or three rounded white speech bubbles with no text inside, suggesting a friendly conversation. Flat vector illustration with soft gradients, clean rounded shapes, same style as a modern edtech app. Color palette: blues from #3461F0 to #5B7CFA and light sky #DCE5FD, white, and small accents of sunny yellow #FFD23F; gentle and airy, not busy. Keep all important content in a horizontal band through the vertical middle of the image (the top and bottom 20% may be cropped). No people's faces, no text, no letters, no numbers, no logos. Aspect ratio 16:9, high resolution.
```

자르기: 16:9 결과를 **1600×640** (가로:세로 = 2.5:1) 로 가운데 기준 자르기.

---

## 5. 레벨 배지 4개 — `level_1.png` ~ `level_4.png`

작은 크기(22~40dp)로 보이므로 단순하고 굵게. **배경은 투명**이 필요해요(Nano Banana 는 진짜 투명 배경을 잘 못 만들어서 흰 배경으로 만든 뒤 지워요 — 아래 6장 참고).

1번을 먼저 확정한 뒤 같은 대화에서 2~4번을 요청하세요.

```
Original flat vector badge icon for a language-learning app level system, level 1 of 4: "absolute beginner". Shape: a rounded shield-like badge, front view, centered, filling about 80% of the canvas. Design: a single small sprout with two leaves growing from a short road line, simple and bold, readable at very small size (24px). Colors: fresh green #1FAE6B badge with a lighter green inner ring, white sprout, a tiny sunny yellow #FFD23F accent. Soft gentle gradient, no harsh outlines, no text, no letters, no numbers. Isolated on a pure flat white background (#FFFFFF), no shadow on the background. Square 1:1, 1024x1024.
```

같은 대화에서 이어서:

```
Keep exactly the same badge shape, size, style and lighting as the previous image. Level 2 of 4: "beginner". Design: a young plant with four leaves on the road line. Colors: sky blue #0EA5E9 badge, white plant, tiny yellow #FFD23F accent. No text, no numbers. Pure white background.
```

```
Keep exactly the same badge shape, size, style and lighting as the previous image. Level 3 of 4: "pre-intermediate". Design: a small tree with a round crown beside a curving road. Colors: royal blue #3461F0 badge, white tree, tiny yellow #FFD23F accent. No text, no numbers. Pure white background.
```

```
Keep exactly the same badge shape, size, style and lighting as the previous image. Level 4 of 4: "intermediate". Design: a full tree with a small star above it beside a road reaching the horizon. Colors: violet #8B5CF6 badge with a thin golden #FFD23F rim, white tree and star. No text, no numbers. Pure white background.
```

---

## 6. 빈 화면 그림 — `empty_state.png`

코칭 정리·저장한 표현이 아직 비어 있을 때 흰 카드 가운데에 140dp 로 보여요.

```
Original small spot illustration for an empty state in a premium language-learning app. A friendly empty speech bubble with three soft dots inside resting on a gentle curved road line, with a tiny yellow star and a small leaf nearby, as if waiting for the first conversation. Flat vector with soft gradients, clean rounded shapes, calm and encouraging. Colors: light periwinkle #DCE5FD and royal blue #3461F0, white, small accents of sunny yellow #FFD23F and green #1FAE6B. Centered with generous empty margin around it (subject about 65% of the canvas). Pure flat white background (#FFFFFF), no text, no letters, no numbers. Square 1:1, 1024x1024.
```

---

## 7. 크기 줄이기 · 변환 방법

가장 쉬운 방법은 **8장처럼 Claude 에게 원본을 그대로 주는 것**이에요. 직접 하고 싶으면:

### ImageMagick (Windows/Mac/Linux 공통, 무료)

```bash
# 선생님 (1024 → 512)
magick hana_original.png -resize 512x512 -strip teacher_hana.png

# 홈 그림 (16:9 → 1600x640, 가운데 기준 자르기)
magick hero_original.png -resize 1600x -gravity center -crop 1600x640+0+0 +repage -strip home_hero.png

# 배지 (흰 배경 지우고 512로)  ※ 배지 안의 흰색이 같이 지워지면 -fuzz 값을 낮추거나 Claude 에게 맡기세요
magick badge1_original.png -fuzz 6% -fill none -draw "alpha 0,0 floodfill" -resize 512x512 -strip level_1.png

# 빈 화면 그림
magick empty_original.png -resize 600x600 -strip empty_state.png
```

### Mac 기본 기능만 쓸 때

```bash
sips -Z 512 hana_original.png --out teacher_hana.png
```

### 앱 크기를 더 줄이고 싶으면 WebP (선택)

```bash
cwebp -q 85 teacher_hana.png -o teacher_hana.webp   # 그 다음 teacher_hana.png 는 지우기 (같은 이름 2개 금지)
```

다 만든 파일은 `app/src/main/res/drawable-nodpi/` 폴더에 넣으세요(폴더가 없으면 만드세요).
`drawable-nodpi` 는 "화면 밀도에 따라 늘리거나 줄이지 말 것"이라는 뜻이라 사진·일러스트에 알맞아요.

---

## 8. Claude 에게 이미지 주는 방법

1. Gemini 에서 그림을 열고 **다운로드(원본 크기)** 로 저장해요.
2. (선택) 파일 이름을 위 표대로 바꿔요. 안 바꿔도 돼요 — 3번에서 알려 주면 돼요.
3. Claude 채팅창에 클립 버튼(또는 끌어다 놓기)으로 **여러 장을 한 번에 올리고** 이렇게 적어요:
   > 이 이미지들을 앱에 넣어줘. 1번은 하나 쌤, 2번은 Emma, ... 마지막은 앱 아이콘이야.
4. Claude 가 크기 조정 · 배경 투명 처리 · WebP 변환 · 올바른 폴더에 넣기 · 앱 아이콘 연결 · 빌드 확인까지 해 줘요.
5. 마음에 안 드는 그림은 그 선생님 것만 다시 만들어서 같은 방법으로 주면 바꿔 줘요.
