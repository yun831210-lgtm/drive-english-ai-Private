# DRIVE ENGLISH AI — QA / 코드 리뷰 보고서

Scope: Coach.kt, Progress.kt, Curriculum.kt, Content.kt, Lesson.kt, Teachers.kt, ai/*, voice/*, AppModel.kt, MainActivity.kt, AndroidManifest.xml, and Screens.kt (functional issues only).
Method: I read the code carefully (it cannot be built here) and ran the engine on the JVM with fakes.
Repro harness: `/tmp/claude-0/s/140970747684/scratchpad/jvmcheck/src/main/kotlin/SimQA.kt` (mainClass `SimQAKt`, `gradle -q run --offline`). Findings tagged **[proven]** were reproduced there; **[read]** means confirmed by reading the code; **[plausible]** means likely but depends on device or vendor behaviour.
Screens.kt was being rewritten by another agent during this review, so its line numbers are as of the time of the review.

---

## 심각도 높음 (High)

### H1. Normal answers are treated as voice commands, which can cause an endless loop [proven]
`Coach.kt:174-187` (`command`), used at `:170`, `:285`, `:330-337`, `:491-499`.
Any answer of 3 words or fewer that *contains* a keyword becomes a command:
- "I'm Korean." / "Korean food." → `Cmd.KOREAN`
- "Next Friday." / "Next to the bank." → `SKIP`
- "Stop here, please." (taxi scene, week 33) → `PAUSE`. The lesson freezes until a button is pressed.
- "Help me." → `HINT`
- "Save time." (week 46) → `SAVE`
- "See you again." → `REPEAT`

The KOREAN, HINT, REPEAT, SAVE and SLOWER paths do not increment `tries`/`attempt` in `repeatDrill` (`:285`) or `quiz` (`:333-337`), and neither loop checks `timeUp()`. If the learner keeps giving the same correct answer, the loop never ends.
Repro (scenario A): ears always return "I'm Korean". After 1.5 s the coach is still on the first expression drill after **1,132 listens**. With instant fakes the loop never suspends, and it ran out of heap.
Fix:
- Match commands only as the whole utterance (`^(korean|한국어로|...)$`), or require a wake word such as "teacher, skip".
- Never treat utterances containing "I'm / it's / to / please" as commands.
- Count every command toward `attempt`/`tries`, with a hard cap (for example 6 loop passes per item), and check `timeUp()` inside `quiz`/`repeatDrill`.
- Remove "stop" from PAUSE because it is common in role-plays. Keep "멈춰 / 일시정지".

### H2. No foreground service: mic and TTS stop working when the user switches to navigation or locks the phone [read / strongly argued]
`AndroidManifest.xml` (no service, no `FOREGROUND_SERVICE*` permissions). `MainActivity.kt:143-149` keeps the screen on only while the Activity is visible.
Scenario: the driver opens T map / Kakao Navi / Google Maps on top of the app, or the screen locks. From Android 11 (API 30), an app in the background without a `microphone` foreground service is denied mic capture (recording is silenced). Many recognizers also return `ERROR_CLIENT` or `ERROR_INSUFFICIENT_PERMISSIONS`. `AndroidEars` maps the first to `""` (silence) and the second to `null` (no mic). The lesson keeps talking but cannot hear the learner: every answer counts as silence, or the session silently becomes listen-only, which then auto-passes tests (see H6). The process can also be killed while it runs only in a ViewModel.
Fix: run the `Coach` in a `Service` started with `startForeground(..., FOREGROUND_SERVICE_TYPE_MICROPHONE or MEDIA_PLAYBACK)`. Declare `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MICROPHONE`, `FOREGROUND_SERVICE_MEDIA_PLAYBACK` and `POST_NOTIFICATIONS` (API 33+), and add a notification with pause/skip actions. Start it while the Activity is in the foreground; that is allowed for microphone type. Move `MediaSession` into the service as well.

### H3. Calling `stop()` then `start()` quickly corrupts state and leaks the ticker [proven]
`Coach.kt:101-125`.
`stop()` cancels `job` but not `ticker`. The job may stay in "cancelling" state for a long time because `ask()` runs a blocking HTTP call inside `withContext(Dispatchers.IO)`, which is not interruptible. During that time `job.isActive == false`, so a new `start()` launches a second job and **overwrites `ticker`**. When the old job finally finishes, its `finally` block:
- cancels the *new* ticker;
- sets `running=false, status=IDLE` while the new lesson is still speaking. The UI drops back to Home, `KEEP_SCREEN_ON` is cleared, and `car.end()` abandons audio focus.

The old ticker is never cancelled. It keeps adding seconds to `secByDay` for as long as the process lives, which inflates minutes and streak.
Repro (scenario E): 2.5 s after the second start, `running=false` while voice lines keep coming. After `stop()`, `elapsed` and stored seconds keep increasing (5→8 in 3 s).
Fix:
- In `start()`, `job?.cancel()`, then launch a new job that first calls `oldJob?.join()`. Or hold the job and ticker in local vals and only touch shared state `if (job === me)`.
- Cancel `ticker` in `stop()`.
- Wrap blocking SDK calls in `runInterruptible(Dispatchers.IO) { ... }` so cancellation interrupts OkHttp.

### H4. After 3 silent attempts the learner never hears the correct answer; grammar prompts give no hint [proven]
`Coach.kt:339-343` and `:440` (grammar `quiz(..., hintKo = "")`).
With `hintKo` blank, each silence plays only "천천히 다시 말해 보세요." After the third silence `while (attempt < 3)` exits and the quiz moves to the next prompt. The model answer is never spoken and nothing is added to the review list.
Repro (scenario B): "영어로 말해 보세요. 물 좀 주세요." → silence ×3 → "천천히 다시 말해 보세요" ×3 → next prompt. "I'd like some water." is never said.
A true beginner on week 1 will often be silent, so this is the most common path for the target user.
Fix:
- On the 1st silence, say the first 2–3 words of the answer.
- On the 2nd silence, say the full answer slowly and call `repeatDrill(model, qKo)`.
- After the loop, always speak the model answer and call `p.addReview(model, qKo)`.
- Ask the AI to fill `hintKo` for grammar prompts too, since `Lesson.Prompt` has no hint field.

### H5. The fallback (offline) lesson is cached and reused after an AI key is added [proven]
`Coach.kt:242-262`.
Whether the lesson came from the AI or from `Content.fallback()` (no key, network down, JSON error), it is stored with `lessonCur = cur`. The cache check at `:243` only compares `lessonCur == cur`.
Scenario: on first launch autoStart runs before the user has entered a key. The café fallback lesson is cached for lesson 0. After the user adds a Claude key, "Today" still plays the same fallback lesson until the curriculum position changes. A single tunnel outage during preparation has the same effect.
Repro (scenario D): after setting the tutor, the spoken title is still "카페에서 인사하고 주문하기".
Fix: cache only AI-generated lessons (for example `if (cacheable && o != null)`), or store an `isFallback` flag and regenerate when a tutor is available. Also clear `lessonJson` when the provider or key changes in Settings.

### H6. Level tests and the day-5 review are passed automatically when no answer was graded [proven]
`Progress.kt:233` (`if (d.day == DAYS_PER_WEEK && acc != null)`), `Coach.kt:573-576`.
`acc == null` whenever `p.asked` did not move. That happens when the mic is denied or unavailable (`listen()` returns null, so `quiz` returns early), when every item is skipped, or when the app is in the background (H2). `advance(null)` then moves on, including from a **level test** to the next level.
Repro (scenario F): week 13 day 5 (test) with no mic → cur 64→65, level 1→2.
Fix:
- On test days and day 5, require `acc != null && asked >= N` to pass. Otherwise keep `cur` and say "오늘은 답을 못 들어서 테스트를 다음에 다시 할게요."
- More generally, do not advance `cur` when `asked == 0`.

### H7. TeacherVoice: `stop()` does not cancel an OpenAI synthesis in progress [read]
`TeacherVoice.kt:326-346`, `:374`.
`stop()` only stops an existing MediaPlayer (`stopPlay`). If pause, skip or stop is pressed while `synthesize()` is downloading (typically 0.5–3 s, longer on a car connection), the MP3 arrives afterwards and `play(file)` starts anyway. You hear a full sentence while the screen says "일시정지", or after "종료" while the old job is still finishing (see H3).
Concurrent `say` calls make it worse. `AppModel.preview()` calls `voice.stop()` and launches a new `say`. Tapping ▶ twice, or tapping preview and then starting a lesson, plays two MediaPlayers at once. Only the last one is held in `player`/`stopPlay`, so the first cannot be stopped.
Fix:
- Keep an `AtomicInteger generation`. `stop()` increments it; `say()` captures it before synthesizing and returns without playing if it changed.
- Serialize `say` with a `Mutex`.
- Keep the preview `Job` and cancel it in `AppModel.start()`.
- `invokeOnCancellation` should also clear `stopPlay`/`player`.

---

## 심각도 중간 (Medium)

### M1. Skip / Repeat pressed while TTS is speaking only take effect after a full listening window [proven]
`Coach.kt:129-130`, `:147-155`, `:161-172`.
`skip()` sets `pending` and cuts the current sentence, but `say()`/`gate()` ignore `pending` except STOP. All remaining sentences play, then `listen()` opens the mic for the full `waitSec` (or 1.5× that in free talk), and only then is SKIP handled. Anything the learner says in that window is discarded.
Pressing skip during an intro (grammar explanation, scene setup) only skips the *next quiz item*.
Repro (scenario C, waitSec=3): skip on "coffee" → "커피", "Can I get a coffee?", "커피 한 잔…", "Repeat after me.", "Can I get a coffee?" still play, then a 3.4 s listen, then the next word.
Fix:
- Have `gate()` throw a `SkipSignal` when `pending == SKIP`. Catch it per item (in each `for` loop) so the item ends immediately.
- For REPEAT, re-say `lastEn`/`lastKo` at once.
- In `listen()`, if `pending != null` before `ears.listen`, return `""` without listening.

### M2. Pausing loses content and penalizes the learner; the segment clock keeps running while paused [read]
`Coach.kt:126`, `:147-155`, `:167`, `:204`, `:561`.
- `pause()` cuts the current sentence and it is never replayed. Example: a call arrives during the quiz question. After the auto-resume (`AppModel.kt:87`) the learner hears a beep and must answer a question they never heard.
- Pausing during listening returns `""` after resume. `quiz` counts it as a failed attempt and speaks a hint; `repeatDrill` says "잘 안 들렸어요".
- `segEnd` is wall-clock time. A 5-minute call during the 5-minute scene segment means the segment is over when the call ends.

Fix:
- In `say()`, if `paused` became true during `voice.say`, wait in `gate()` and then say the same text again.
- In `listen()`, after a pause, return a sentinel and re-ask the question without counting an attempt.
- Track paused time and extend `segEnd` by it, or use a pause-aware clock (sum of `elapsedSec`).

### M3. "Done today" segments carry over to a different lesson [proven]
`Progress.kt:157-158`, `:222`, `Coach.kt:559`.
`doneByDay` is keyed only by date. If the learner did words and grammar today, then changes level in Settings (`jumpToLevel`) or picks "N주차부터 이어 하기" on the curriculum map (`jumpTo`), the new lesson skips its words and grammar.
Repro (scenario G): segments 0 and 1 marked done, `jumpTo(50)` → Today runs only `[2, 3, 4]` of week 11 day 1.
Fix: store `doneLesson = cur` with the set (for example a key of `"$date#$cur"`), or clear `doneByDay[today]` in `jumpTo()`.

### M4. One weak session can push the learner back two weeks [proven]
`Coach.kt:576`, `:585`, `Progress.kt:231-264`.
On day 5 with acc < 50, `advance()` repeats the week. In the same session `adjustLevel()` sees 3 sessions under 40% and goes back one more week. The "repeat week" path writes no `"jump"` marker, so the same low sessions keep counting.
Repro (scenario H): week 5 day 5, acc 30 → cur 15 (week 4), with both messages spoken.
Manual `jumpTo()` (curriculum map, level change) also writes no marker, so accuracy from another level drives the next adjustment.
Fix: call `adjustLevel()` only when `advance()` did not already regress. Append a `"jump"` SessionLog in `advance()` regressions and in `jumpTo()`.

### M5. AI calls can block for minutes; FAST grading uses the slowest models [read + SDK bytecode check]
`ClaudeTutor.kt:22-35`, `OpenAiTutor.kt:110-124`.
- No explicit timeouts. In anthropic-java 3.17.0 the non-streaming timeout is computed from `max_tokens`, clamped to 30–600 s (`RequestOptions.Builder.timeoutFromMaxTokensNonStreaming`). OpenAI defaults to 10 minutes. Both use `maxRetries(2)`.
- In a tunnel, a single grading turn can leave the driver with "생각 중" silence for minutes. A lesson design call (`maxTokens 16000`, Opus, effort MEDIUM) commonly takes tens of seconds at the start of every drive.
- The default `claude-opus-5-5` for per-answer grading, and `gpt-5-mini` without a reasoning effort setting, add several seconds per answer.

Fix:
- `.timeout(Duration.ofSeconds(20))` for FAST and about 90 s for CAREFUL, with `maxRetries(1)`.
- Use Haiku/Sonnet (or `reasoningEffort(LOW/MINIMAL)` on OpenAI) for FAST turns.
- Prefetch the next lesson at the end of today's session (`lessonFor(null, p.cur)` after `advance`) so tomorrow starts immediately.
- Consider `response_format=json_object` on OpenAI.

### M6. Plan.Free (AI 자유 회화) first generates a full curriculum lesson it doesn't use [read]
`Coach.kt:549`, `:569`.
For `Plan.Free`, `lessonFor(null, index)` runs the full CAREFUL lesson design (or loads the cache), but `segFree` uses only the topic override. The free-talk menu therefore waits for a 5-section lesson to be designed before saying anything.
Fix: for `Plan.Free`, skip `lessonFor` and use a stub lesson (or the cached one only if it exists).

### M7. Audio focus is not regained after a permanent loss [read]
`CarAudio.kt:237`, `AppModel.kt:62`.
On `AUDIOFOCUS_LOSS` the coach pauses. Pressing play on the steering wheel calls `coach.resume()` only, so the lesson resumes on top of the music app.
Some navigation apps request permanent `AUDIOFOCUS_GAIN` for voice guidance [plausible]. The lesson then pauses and never resumes by itself. The `requestAudioFocus` result is also ignored, so starting during a call proceeds without focus.
Fix: have `onPlay` call `car.begin()` (re-request focus) before `resume()`, and re-request on every resume. Track `AUDIOFOCUS_GAIN` after `LOSS_TRANSIENT`.

### M8. Mic permission denied: the lesson silently becomes listen-only [read]
`MainActivity.kt:135` (empty callback), `AndroidEars.kt:70`, `Coach.kt:283`, `:328`, `:490`.
Nothing tells the user that the mic is unavailable. Quizzes speak "You can say…" without asking first, and progress still advances (H6).
Fix:
- In `Coach.listen()`, on the first `null` set a notice and say once: "마이크 권한이 없어서 듣기만 진행해요. 차를 세운 뒤 설정에서 마이크를 허용해 주세요."
- On the Home screen, show a "마이크 허용" button that re-requests permission or opens app settings.

### M9. Speech recognizer edge cases: possible hang, and silent failures [plausible]
`AndroidEars.kt:56-90`.
- After `onBeginningOfSpeech`, the only safeguard is `stopListening()` after 25 s. If a vendor recognizer never delivers `onResults`/`onError` after that (seen on some Samsung builds), `listen` never returns and the lesson hangs. Fix: wrap in `withTimeoutOrNull(maxWaitMs + 30_000)` and call `cancel()`.
- `ERROR_NETWORK`, `ERROR_SERVER`, `ERROR_LANGUAGE_NOT_SUPPORTED/UNAVAILABLE` (possible with the API 34 language-detection extras) and `ERROR_CLIENT` all become `""`. If the error is permanent, free talk loops "Take your time…" every few seconds for the whole segment (`Coach.kt:501`). Fix: count consecutive immediate errors. After 2, retry without the language-detection extras. After 3, report "음성 인식이 안 돼요" and treat it as `null`.
- The `MainScope()` is never cancelled in `shutdown()`.

### M10. Tail of TTS over Bluetooth is heard by the mic [plausible]
`Coach.kt:163-165`, `AndroidVoice.kt:193-196`.
A2DP adds about 150–400 ms of latency after the TTS `onDone`. The recognizer starts 220 ms after a beep, so the end of the teacher's sentence and the beep can come out of the car speakers while the mic is open. In `repeatDrill` the prompt *is* the target sentence, so the echo can score high and wrongly give "Perfect!".
Fix: when the output device is BT A2DP (`AudioManager.getDevices(GET_DEVICES_OUTPUTS)` contains `TYPE_BLUETOOTH_A2DP`), wait about 500 ms after `say` and after the beep before `startListening`. Optionally ignore results that exactly equal the last TTS text when they arrive within 1 s.

### M11. Auto-start fires only once per ViewModel lifetime [read]
`Screens.kt:145-148` (`DriveEnglishApp`), `AppModel.autoStartHandled`.
The Bixby routine "open app on car BT connect" reopens a `singleTask` Activity that is often still alive in memory (Galaxy Fold has plenty of RAM). `autoStartHandled` is already true, so no countdown appears. The feature only works after the process has been killed.
Fix: reset the flag in `onStart` or `onNewIntent` when the app was in the background for more than about 10 minutes and no lesson is running, and trigger the countdown again.

---

## 심각도 낮음 (Low)

- **L1. Car display updated every second** (`AppModel.kt:77-79`). Each ticker tick re-sends `setMetadata` and `setPlaybackState`, which floods AVRCP; some head units flicker or reset the track display. Use `coach.state.map { Triple(it.en, it.ko, it.status==PAUSED) }.distinctUntilChanged()`.
- **L2. Previous answer shown at the start of each listen** (`Screens.kt:504`; `AppModel.partial` is never reset). Fix: `partial.value = ""` when listening starts (for example in `AndroidEars.once` or `Coach.listen`).
- **L3. `lastEn` / `lastKo` point at the wrong sentence.** "Repeat after me." is stored with the target's Korean (`Coach.kt:281`). Feedback lines ("Perfect!", "Excellent! Let's move on.") overwrite `lastEn` but keep the old `lastKo` (`:150`). Saying "저장" during a Korean-prompted quiz therefore saves a feedback line with a mismatched meaning. Fix: update `lastEn` only for content lines, by passing an explicit flag.
- **L4. End of the course** (`Progress.kt:237`). At cur 259 every "Today" replays the same cached final test, says "1년 과정을 모두 마쳤어요" each time, and an acc under 60 sends the learner back to week 49. Fix: add a post-course mode (free talk or review rotation).
- **L5. Test weeks get the extra 3 minutes of role-play on the wrong day** (`Coach.kt:562`). The extra time goes to `dp.day == 3`, but in test weeks the role-play day is day 4 (`TEST_DAY_NAMES[3]`).
- **L6. Accuracy is dominated by lenient free talk** (`Coach.kt:511-517`). Up to 15 free-talk turns with `ok` defaulting to true count the same as the 3 grammar and 4 scene items. Test and day-5 gating (60% / 50%) is therefore mostly measured on free talk. Fix: gate on quiz items only (separate `asked`/`correct` counters per segment).
- **L7. English read by the Korean voice.** `say("오늘의 문법. ${g.title}", Lang.KO)` (`Coach.kt:437`). AI or curriculum titles like "be동사 I am / You are" are read by the Korean voice, including "슬래시". Speak `explainKo` only, or split the English part into an EN `say`.
- **L8. TeacherVoice resilience.** `failures >= 3` disables the OpenAI voice for the rest of the process, including already-cached files (`TeacherVoice.kt:321`). `trim()` deletes by creation time, not last use. Fix: reset `failures` after about 5 minutes, use cached files even when failures ≥ 3, and `setLastModified` on cache hits.
- **L9. Progress load is all-or-nothing** (`Progress.kt:69-121`). One bad value aborts the rest of `load()` (inside `runCatching`), and the next `save()` overwrites the stored blob with defaults, losing keys and progress. Fix: wrap each field (or section) separately, and keep a backup copy of the raw JSON when parsing fails.
- **L10. Error notices never clear.** `notice` (`Coach.kt:117`, `:234`) is never cleared after a later success. Fix: clear it on the next successful `ask`.
- **L11. Some call modes are not detected** (`CarAudio.kt:285`). `inCall` ignores `MODE_CALL_SCREENING` (API 30+), `MODE_CALL_REDIRECT` and `MODE_COMMUNICATION_REDIRECT` (API 33+).
- **L12. Back gesture ends the lesson without confirmation** (`Screens.kt:491`, `BackHandler { m.stop() }`). An accidental edge swipe on the Fold ends the lesson. Pausing first would be safer.
- **L13. Text-heavy coaching screen opens automatically** (`Screens.kt:143`). The coaching screen appears as soon as the lesson ends, possibly while the car is still moving. Consider showing it only when the user taps it, or after a "차를 세웠어요" confirmation.
- **L14. Keys stored in plain text** in SharedPreferences. `allowBackup=false` limits the exposure. Consider `EncryptedSharedPreferences` / Keystore.
- **L15. Old SDK clients are never closed.** `ClaudeTutor`/`OpenAiTutor` instances are recreated on every key or model change, and the old clients' OkHttp pools are never closed. Minor.

---

## AI 레이어 점검 결과 (No-issue confirmations)

- **Key routing:** `AppModel.tutor()` sends the Claude key only to `ClaudeTutor` and the OpenAI key only to `OpenAiTutor`, based on `provider`. The OpenAI key also goes to OpenAI TTS when `voiceEngine == "openai"`; the Settings text discloses this.
- **Logging and messages:** there are no `Log`/`println` calls in the app. `TutorException` messages and the `notice`/"오류:" strings never include the key.
- **JSON extraction:** `extractJson` (first `{` to last `}`) tolerates code fences and surrounding prose. `Lesson.fromJson` requires words, expressions and scene questions. `grade()` falls back to the local similarity score.
- **TTS-friendly output:** the system prompt forbids markdown, emoji, lists, parentheses and romanization, and forbids asking the learner to look or read. The grading prompt asks for short Korean tips. Two remaining risks: `feedback` ("max 6 words") is not enforced, and `reply` may run long at level 4. Both are acceptable.

## 학습 설계 리뷰 (true beginner Korean adult)

1. **Silence handling (H4)** is the biggest learning issue. Beginners need "hint → full answer → repeat after me", never a silent move to the next item.
2. **Grammar output on day 1:** the AI is asked to produce Korean→English translation prompts on day 1. For week 1, the first prompt should be a repeat-after-me of an example, then substitution ("I'm Minsu" → say your name), then free translation.
3. **Pacing of words (3 min):** up to 3 review items run first, then 5 words × (word, meaning, example, meaning, "Repeat after me", example, listen, feedback). That is about 45–60 s per word, so `timeUp()` usually cuts words 4–5, and they are never added to `p.words`. Either budget 5 min, or drop the extra example pass for level 1 and cap reviews at 2.
4. **Expressions:** each phrase is heard 5 times (native, slow, native, then "Repeat after me" plus the phrase again). This is good for level 1, but too long for levels 3–4. Consider scaling by level.
5. **Thresholds:** a 50% bar on day 5 and 60% on the test are reasonable, but they are measured mostly on lenient free talk (L6) and are skipped entirely when nothing was graded (H6). A one-session failure costs a whole week, or two (M4). Suggestion: repeat only days 4–5 on the first failure, and the whole week only after a second failure.
6. **Korean help:** `SMART` gives Korean for levels 1–2 only, which is fine. In `KoreanHelp.OFF`, Korean-prompted grammar and all corrections are still in Korean (by design). The "I'm Korean" command collision (H1) is especially likely in weeks 1–2 (nationality questions).
7. **Driving safety:** I found no prompt that asks the user to look or read. The end-of-lesson line says to check the screen *after stopping*, which is good. Remaining concerns are the auto-opening coaching screen (L13) and the countdown "화면을 누르면 취소" (acceptable).

## Compose UI (functional)

- I found no crash risks in the parts I reviewed: list indexes are guarded, `mx >= 20` avoids division by zero, `substring(5)` runs on ISO dates, and `BoxWithConstraints` wide/narrow switching is fine. `configChanges` covers fold/unfold, so there is no Activity recreation mid-lesson.
- Functional issues found: M3 (segment bar and "이어서 하기 (n/5)" show the wrong progress after `jumpTo`), M11 (auto-start), L2, L12, L13.
- `SettingsScreen` saves twice (Back button + `onDispose`). This is harmless because `jumpToLevel` is idempotent.

## 재현 결과 요약 (SimQA.kt output)

```
A. after 1.5s: running=true seg=2 listens=1132 (still on first expression drill)
B. "영어로 말해 보세요. 물 좀 주세요." → listen "" → "천천히 다시 말해 보세요." ×3 → next prompt (answer never spoken)
C. skip on "coffee" → 4 more sentences + full listen window, then next word
D. after adding key, title spoken: "…오늘의 수업은 카페에서 인사하고 주문하기 입니다." (fallback reused)
E. 2.5s after second start: running=false status=SPEAKING; after stop(): elapsed 5->8, stored seconds 5->8 (leaked ticker)
F. week 13 day 5 test, no mic: cur 64 -> 65, level 1 -> 2
G. segments run=[2, 3, 4] for a new lesson after jumpTo(50)
H. week5 day5 acc=30 -> cur=15 (week 4): advance + adjustLevel both regress
```
