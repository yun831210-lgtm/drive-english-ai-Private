package com.driveenglish.ai.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.driveenglish.ai.ai.ClaudeTutor
import com.driveenglish.ai.data.CoachItem
import com.driveenglish.ai.data.Content
import com.driveenglish.ai.data.Curriculum
import com.driveenglish.ai.data.Teacher
import com.driveenglish.ai.data.Teachers
import com.driveenglish.ai.data.KoreanHelp
import com.driveenglish.ai.data.SKILLS
import com.driveenglish.ai.data.wordDiff
import com.driveenglish.ai.engine.Plan
import com.driveenglish.ai.engine.Status
import kotlin.math.cos
import kotlin.math.sin

// 깔끔한 학습앱 톤: 파랑(주색) + 초록(잘함) + 주황(주의) + 빨강(틀림). 운전 모드만 검정 + 차선 노랑.
// 자세한 규칙은 docs/design/design-guide.md
val Sign = Color(0xFF3461F0)
val SignLight = Color(0xFF5B7CFA)
val Deep = Color(0xFF14204A)
val Lane = Color(0xFFFFD23F)
val Bad = Color(0xFFE5484D)
val Good = Color(0xFF1FAE6B)
val Warn = Color(0xFFF2A93B)
private val Purple = Color(0xFF8B5CF6)
private val Sky = Color(0xFF0EA5E9)
private val Pink = Color(0xFFEC4899)
private val Slate = Color(0xFF475569)

// 모양 토큰: 카드 20dp, 작은 타일 14dp, 버튼 16dp
private val CardShape = RoundedCornerShape(20.dp)
private val TileShape = RoundedCornerShape(14.dp)
private val ButtonShape = RoundedCornerShape(16.dp)

enum class Screen { TRAVEL, BUSINESS, TALK, CURRICULUM }

/** 아래 탭 (펼친 폴드에서는 왼쪽 세로 탭). */
enum class Tab(val label: String, val mark: String) { HOME("홈", "⌂"), LEARN("배우기", "▶"), RECORDS("기록", "▤"), TEACHERS("선생님", "☺"), SETTINGS("설정", "⚙") }

/** res/drawable(-nodpi) 에 이름이 [name] 인 그림이 있으면 그 id, 없으면 0. (선생님 사진 등 선택 이미지용) */
@Suppress("DiscouragedApi")
@Composable
private fun drawableId(name: String): Int {
    val context = LocalContext.current
    return remember(name) { context.resources.getIdentifier(name, "drawable", context.packageName) }
}

/** 지금 화면이 어두운 테마인지 (MaterialTheme 배경 밝기로 판단). */
@Composable
private fun darkUi() = MaterialTheme.colorScheme.background.luminance() < 0.5f

/** 주의(주황) 글자색: 밝은 화면에서는 대비를 위해 진한 주황. */
@Composable
private fun warnText() = if (darkUi()) Warn else Color(0xFFB7791F)

/**
 * 선생님 동그라미 아바타.
 * res/drawable-nodpi/teacher_<id>.png 가 있으면 그 사진, 없으면 이름 첫 글자 + 고유 색.
 */
@Composable
fun Avatar(t: Teacher, size: Int = 44, ring: Boolean = false) {
    val context = LocalContext.current
    @Suppress("DiscouragedApi")
    val photo = remember(t.id) { context.resources.getIdentifier("teacher_" + t.id, "drawable", context.packageName) }
    Box(
        Modifier.size(size.dp).clip(CircleShape).background(Color(t.color))
            .then(if (ring) Modifier.border(3.dp, Color.White, CircleShape) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (photo != 0) Image(
            painter = painterResource(photo), contentDescription = t.name, contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize().clip(CircleShape)
        )
        else Text(t.name.removePrefix("Officer ").take(1), color = Color.White, fontWeight = FontWeight.Black, fontSize = (size * 0.42f).sp)
    }
}

/** 레벨 배지 그림 (res/drawable-nodpi/level_<n>.png). 없으면 아무것도 그리지 않는다. */
@Composable
private fun LevelBadge(level: Int, size: Dp) {
    val id = drawableId("level_$level")
    if (id != 0) Image(painterResource(id), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(size))
}

@Composable
fun DriveEnglishApp(m: AppModel) {
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) darkColorScheme(
        primary = Color(0xFF7D9BFF), onPrimary = Color(0xFF0D1220), secondary = Good, tertiary = Warn, error = Bad,
        background = Color(0xFF0D1220), onBackground = Color(0xFFE8ECF8), surface = Color(0xFF171E33), onSurface = Color(0xFFE8ECF8),
        surfaceVariant = Color(0xFF232C47), onSurfaceVariant = Color(0xFFA9B3CF), outlineVariant = Color(0xFF2C3654),
        secondaryContainer = Color(0xFF26345F), onSecondaryContainer = Color(0xFFDCE4FF)
    )
    else lightColorScheme(
        primary = Sign, onPrimary = Color.White, secondary = Good, tertiary = Warn, error = Bad,
        background = Color(0xFFF5F7FB), onBackground = Color(0xFF111A33), surface = Color.White, onSurface = Color(0xFF111A33),
        surfaceVariant = Color(0xFFEEF2FF), onSurfaceVariant = Color(0xFF5B6478), outlineVariant = Color(0xFFE3E8F4),
        secondaryContainer = Color(0xFFE6ECFF), onSecondaryContainer = Color(0xFF1F3BB3)
    )
    MaterialTheme(colorScheme = scheme) {
        val state by m.coach.state.collectAsState()
        var tab by rememberSaveable { mutableStateOf(Tab.HOME) }
        var sub by remember { mutableStateOf<Screen?>(null) }
        var showCoaching by remember { mutableStateOf(false) }
        LaunchedEffect(state.running) { if (!state.running && state.coaching.isNotEmpty()) showCoaching = true }
        // 차에서 앱이 열리면(모드 및 루틴) 5초 뒤 자동 출발. 화면을 누르면 취소.
        var countdown by remember { mutableIntStateOf(if (!m.autoStartHandled && m.progress.autoStart && m.micGranted()) 5 else 0) }
        LaunchedEffect(Unit) {
            m.autoStartHandled = true
            while (countdown > 0) { kotlinx.coroutines.delay(1000); if (countdown > 0) countdown-- ; if (countdown == 0) m.start(Plan.Today) }
        }
        if (countdown > 0 && !state.running) {
            Box(Modifier.fillMaxSize().background(Deep).clickable { countdown = -1 }.safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("$countdown", color = Lane, fontSize = 120.sp, fontWeight = FontWeight.Black)
                    Text("초 뒤 오늘의 20분 영어를 시작해요", color = Color.White, fontSize = 22.sp, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(24.dp))
                    Text("화면을 누르면 취소", color = Color(0xFFC9D3F5), fontSize = 16.sp)
                }
            }
        } else Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            when {
                state.running -> DriveScreen(m)
                showCoaching -> { BackHandler { showCoaching = false }; CoachingScreen(state.coaching) { showCoaching = false } }
                else -> MainTabs(m, tab, { tab = it }, sub, { sub = it })
            }
        }
    }
}

/** 탭 + (배우기 탭 안의) 하위 화면. 좁은 화면은 아래 탭, 펼친 폴드는 왼쪽 세로 탭. */
@Composable
private fun MainTabs(m: AppModel, tab: Tab, setTab: (Tab) -> Unit, sub: Screen?, setSub: (Screen?) -> Unit) {
    BackHandler(enabled = sub != null || tab != Tab.HOME) { if (sub != null) setSub(null) else setTab(Tab.HOME) }
    val crash by m.crashReport.collectAsState()
    crash?.let { report ->
        val ctx = LocalContext.current
        AlertDialog(
            onDismissRequest = { m.crashReport.value = null },
            title = { Text("지난번에 앱이 꺼졌어요") },
            text = { Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) { Text(report, fontSize = 14.sp) } },
            confirmButton = { TextButton(onClick = { m.crashReport.value = null }) { Text("확인") } },
            dismissButton = {
                TextButton(onClick = {
                    val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("오류 내용", "DRIVE ENGLISH AI ${com.driveenglish.ai.BuildConfig.VERSION_NAME}\n$report"))
                    m.crashReport.value = null
                }) { Text("오류 내용 복사") }
            },
        )
    }
    val body = @Composable { mod: Modifier ->
        Box(mod) {
            when (tab) {
                Tab.HOME -> HomeScreen(m) { setTab(it) }
                Tab.LEARN -> when (sub) {
                    null -> LearnScreen(m) { setSub(it) }
                    Screen.TRAVEL -> TopicScreen("해외여행 영어", "AI가 공항·호텔·식당 직원이나 현지인 역할을 맡아요. 약 10분: 표현 → 롤플레이 → 프리토킹.", Content.TRAVEL, { setSub(null) }) { m.start(Plan.Course("$it (해외여행)")) }
                    Screen.BUSINESS -> TopicScreen("비즈니스 영어", "정중한 표현과 원어민이 실제로 쓰는 표현을 함께 배워요.", Content.BUSINESS, { setSub(null) }) { m.start(Plan.Course("$it (비즈니스)")) }
                    Screen.TALK -> TopicScreen("AI 자유 회화", "주제를 고르면 AI가 외국인 친구처럼 10분 동안 대화해요. 모르면 한국어로 말해도 돼요.", Content.TALK, { setSub(null) }) { m.start(Plan.Free(it)) }
                    Screen.CURRICULUM -> CurriculumScreen(m) { setSub(null) }
                }
                Tab.RECORDS -> RecordsTabs(m)
                Tab.TEACHERS -> TeachersScreen(m, null)
                Tab.SETTINGS -> SettingsScreen(m)
            }
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth > 700.dp) {
            Row(Modifier.fillMaxSize()) {
                NavigationRail(Modifier.fillMaxHeight(), containerColor = MaterialTheme.colorScheme.surface) {
                    Spacer(Modifier.height(12.dp))
                    Tab.entries.forEach { t ->
                        NavigationRailItem(selected = tab == t, onClick = { setSub(null); setTab(t) },
                            icon = { Text(t.mark, fontSize = 20.sp) }, label = { Text(t.label, fontSize = 13.sp) })
                    }
                }
                body(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize()) {
                body(Modifier.weight(1f).fillMaxWidth())
                NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
                    Tab.entries.forEach { t ->
                        NavigationBarItem(selected = tab == t, onClick = { setSub(null); setTab(t) },
                            icon = { Text(t.mark, fontSize = 20.sp) }, label = { Text(t.label, fontSize = 12.sp, maxLines = 1) })
                    }
                }
            }
        }
    }
}

/** 화면 위쪽 탭 (기록·설정 안의 작은 구역 나누기). */
@Composable
private fun TopTabs(items: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    ScrollableTabRow(selectedTabIndex = selected, edgePadding = 12.dp, containerColor = MaterialTheme.colorScheme.background,
        modifier = Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))) {
        items.forEachIndexed { i, t ->
            Tab(selected = selected == i, onClick = { onSelect(i) }, modifier = Modifier.heightIn(min = 52.dp),
                text = { Text(t, fontSize = 15.sp, fontWeight = if (selected == i) FontWeight.Bold else FontWeight.Medium) })
        }
    }
}

@Composable
private fun RecordsTabs(m: AppModel) {
    var i by rememberSaveable { mutableIntStateOf(0) }
    Column(Modifier.fillMaxSize()) {
        TopTabs(listOf("학습 기록", "코칭 정리", "저장한 표현"), i) { i = it }
        Box(Modifier.weight(1f)) {
            when (i) {
                0 -> RecordsScreen(m, null)
                1 -> CoachingScreen(m.progress.lastCoaching, null)
                else -> SavedScreen(m, null)
            }
        }
    }
}

// ---------------- 공통 부품 ----------------

/** 화면 틀: (뒤로) + 큰 제목 + 설명 + 내용. 펼친 폴드에서도 너무 넓어지지 않게 가운데 정렬. */
@Composable
private fun Page(title: String, onBack: (() -> Unit)?, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)), contentAlignment = Alignment.TopCenter) {
        Column(
            Modifier.widthIn(max = 1100.dp).fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            if (onBack != null) TextButton(onClick = onBack, modifier = Modifier.heightIn(min = 48.dp), contentPadding = PaddingValues(horizontal = 4.dp)) {
                Text("← 뒤로", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(title, fontSize = 28.sp, lineHeight = 34.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.padding(top = if (onBack == null) 8.dp else 0.dp, bottom = if (subtitle == null) 12.dp else 4.dp))
            if (subtitle != null) Text(subtitle, fontSize = 15.sp, lineHeight = 22.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(bottom = 16.dp))
            content()
            Spacer(Modifier.height(20.dp))
        }
    }
}

/** 구역 제목 (카드 묶음 위). */
@Composable
private fun SectionHeader(title: String, hint: String? = null) {
    Row(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 10.dp), verticalAlignment = Alignment.Bottom) {
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onBackground, modifier = Modifier.weight(1f))
        if (hint != null) Text(hint, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** 흰 카드 (둥근 20dp + 부드러운 그림자). onClick 이 있으면 카드 전체가 눌린다. */
@Composable
private fun Panel(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, padding: Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier.shadow(3.dp, CardShape, ambientColor = Color(0x1A1D2B6B), spotColor = Color(0x261D2B6B)).clip(CardShape)
            .background(MaterialTheme.colorScheme.surface)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(padding),
        content = content
    )
}

/** 작은 알약 모양 라벨. */
@Composable
private fun Pill(text: String, color: Color, modifier: Modifier = Modifier, strong: Boolean = false) {
    Text(
        text, color = if (strong) Color.White else color, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        modifier = modifier.clip(RoundedCornerShape(50)).background(if (strong) color else color.copy(alpha = .12f)).padding(horizontal = 12.dp, vertical = 5.dp)
    )
}

/** 이모지 대신 쓰는 작은 아이콘 타일 (색 배경 + 짧은 글자). */
@Composable
private fun MonoTile(label: String, color: Color, size: Dp = 36.dp) {
    val ink = if (darkUi()) lerp(color, Color.White, .4f) else color
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.32f)).background(color.copy(alpha = if (darkUi()) .24f else .14f)), contentAlignment = Alignment.Center) {
        Text(label, color = ink, fontWeight = FontWeight.ExtraBold, fontSize = (size.value * 0.4f).sp, maxLines = 1)
    }
}

/** 숫자 + 설명 타일 (기록 화면 KPI). */
@Composable
private fun KpiTile(value: String, label: String, color: Color, modifier: Modifier = Modifier) {
    Panel(modifier, padding = 16.dp) {
        Box(Modifier.size(width = 28.dp, height = 6.dp).clip(RoundedCornerShape(3.dp)).background(color))
        Spacer(Modifier.height(10.dp))
        Text(value, fontSize = 26.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1, color = MaterialTheme.colorScheme.onSurface)
        Text(label, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

/** 빈 화면 안내 (res/drawable-nodpi/empty_state.png 가 있으면 그림도 함께). */
@Composable
private fun EmptyState(text: String) {
    Panel(Modifier.fillMaxWidth(), padding = 24.dp) {
        val id = drawableId("empty_state")
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            if (id != 0) {
                Image(painterResource(id), contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.size(140.dp))
                Spacer(Modifier.height(12.dp))
            }
            Text(text, fontSize = 15.sp, lineHeight = 22.sp, textAlign = TextAlign.Center, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** 설정용 줄: 글자 + 오른쪽 스위치. 줄 전체가 48dp 이상 눌림 영역. */
@Composable
private fun SwitchRow(text: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(TileShape).clickable { onChange(!checked) }.padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, fontSize = 15.sp, lineHeight = 21.sp, modifier = Modifier.weight(1f).padding(end = 12.dp))
        Switch(checked, onChange)
    }
}

/** 설정용 줄: 라디오 + 글자(+ 설명). */
@Composable
private fun RadioRow(selected: Boolean, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(TileShape).clickable { onClick() }.padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected, onClick)
        Spacer(Modifier.width(4.dp))
        content()
    }
}

/** 작은 도움말 글자. */
@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) {
    Text(text, fontSize = 13.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = modifier)
}

// ---------------- 홈 (한 화면: 인사 + 오늘의 수업 + 출발) ----------------
@Composable
fun HomeScreen(m: AppModel, go: (Tab) -> Unit) {
    val v by m.version.collectAsState()
    val p = m.progress
    key(v) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth > 700.dp
            Page(if (p.nameKo.isNotBlank()) "${com.driveenglish.ai.data.Personal.split(p.nameKo).first.ifBlank { p.nameKo }}님, 안녕하세요" else "DRIVE ENGLISH AI", null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Row(verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(Sign.copy(alpha = .1f)).padding(start = 6.dp, end = 12.dp, top = 4.dp, bottom = 4.dp)) {
                        LevelBadge(p.level, 22.dp)
                        Text("${p.level}단계 · ${Content.level(p.level).name}", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary,
                            fontSize = 14.sp, modifier = Modifier.padding(start = 6.dp))
                    }
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50)).clickable { go(Tab.SETTINGS) }, contentAlignment = Alignment.Center) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 6.dp)) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(if (m.hasAi) Good else Warn))
                            Text(if (m.hasAi) (if (p.provider == "openai") "ChatGPT 연결됨" else "Claude 연결됨") else "내장 수업으로 진행",
                                color = if (m.hasAi) Good else warnText(), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.TopCenter) {
                    TodayCard(m, Modifier.widthIn(max = 720.dp).fillMaxWidth(), wide)
                }
            }
        }
    }
}

// ---------------- 배우기 탭 ----------------
@Composable
fun LearnScreen(m: AppModel, open: (Screen) -> Unit) {
    val items = listOf(
        MenuItem("단어 공부", "새 단어 + 틀린 표현 복습", "W", Good, 0) { m.start(Plan.Words) },
        MenuItem("문법 공부", "회화에 쓰는 문법 하나씩", "G", Warn, 0) { m.start(Plan.GrammarOnly) },
        MenuItem("여행 영어", "공항·호텔·식당 등 상황별", "Tr", Sky, 0) { open(Screen.TRAVEL) },
        MenuItem("비즈니스 영어", "회의·전화·협상·이메일", "Biz", Slate, 0) { open(Screen.BUSINESS) },
        MenuItem("AI 자유 회화", "외국인 친구처럼 10분 대화", "AI", Pink, 0) { open(Screen.TALK) },
        MenuItem("1년 커리큘럼", "52주 260수업 · 지금 ${m.progress.weekNumber()}주차", "52", Sign, 0) { open(Screen.CURRICULUM) },
    )
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cols = if (maxWidth > 700.dp) 3 else 2
        Page("배우기", null, subtitle = "오늘의 수업 말고 따로 연습하고 싶은 것을 골라요.") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                items.chunked(cols).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                        row.forEach { MenuTile(it, Modifier.weight(1f).fillMaxHeight()) }
                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

@Composable
private fun TodayCard(m: AppModel, modifier: Modifier, wide: Boolean = false) {
    val p = m.progress
    val done = p.doneToday()
    Column(
        modifier.shadow(8.dp, RoundedCornerShape(26.dp), ambientColor = Sign.copy(alpha = .25f), spotColor = Sign.copy(alpha = .35f))
            .clip(RoundedCornerShape(26.dp))
            .background(Brush.linearGradient(listOf(Sign, SignLight))).padding(22.dp)
    ) {
        // 선택: res/drawable-nodpi/home_hero.png 가 있으면 카드 위쪽에 그림
        val heroId = drawableId("home_hero")
        if (heroId != 0) {
            Image(painterResource(heroId), contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().height(if (wide) 150.dp else 110.dp).clip(RoundedCornerShape(18.dp)))
            Spacer(Modifier.height(16.dp))
        }
        val today = p.dayPlan()
        val t = Teachers.byId(today.week.teacher)
        Text("오늘의 수업", color = Color.White.copy(alpha = .9f), fontSize = 13.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.clip(RoundedCornerShape(50)).background(Color.White.copy(alpha = .16f)).padding(horizontal = 10.dp, vertical = 4.dp))
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(t, 56, ring = true)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text("${today.week.n}주차 ${today.day}일 · ${today.title}", color = Color.White.copy(alpha = .85f), fontSize = 14.sp)
                Text(today.week.title, color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.ExtraBold, lineHeight = 31.sp)
                Text("선생님 ${t.name} · ${t.roleKo}", color = Color.White.copy(alpha = .85f), fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(12.dp))
        Text(if (done.size == 5) "오늘 코스를 모두 달렸어요. 한 번 더 하면 다음 수업으로 넘어가요." else "목표: ${today.week.goal}",
            color = Color.White.copy(alpha = .94f), fontSize = 15.sp, lineHeight = 21.sp)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(Color.White.copy(alpha = .22f))) {
                Box(Modifier.fillMaxWidth(((p.cur + 1f) / Curriculum.TOTAL).coerceIn(0.02f, 1f)).fillMaxHeight().clip(RoundedCornerShape(4.dp)).background(Lane))
            }
            Text("  1년 과정 ${p.cur + 1}/${Curriculum.TOTAL}", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(16.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Content.SEGMENTS.forEachIndexed { i, s ->
                Column(Modifier.weight(s.minutes.toFloat())) {
                    Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(if (i in done) Good else Color.White.copy(alpha = .22f)))
                    Spacer(Modifier.height(4.dp))
                    Text("${s.name.removePrefix("오늘의 ").removePrefix("핵심 ").removePrefix("실전 ").removePrefix("AI ")} ${s.minutes}분", color = Color.White.copy(alpha = .85f), fontSize = 11.sp, maxLines = 1)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        // 오늘 몇 분? (장거리면 길게, 짧은 거리면 짧게. 시간이 남으면 다음 수업으로 이어서)
        var mins by remember { mutableIntStateOf(p.lastMinutes) }
        Text("오늘은 몇 분?", color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(6.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(5, 10, 20, 30, 60).forEach { n ->
                val on = mins == n
                Box(Modifier.weight(1f).heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (on) Lane else Color.White.copy(alpha = .16f)).clickable { mins = n }, contentAlignment = Alignment.Center) {
                    Text(if (n == 60) "1시간" else "${n}분", color = if (on) Color.Black else Color.White, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(
            onClick = { m.start(Plan.Today, mins) },
            modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Sign),
            shape = RoundedCornerShape(20.dp),
            elevation = ButtonDefaults.buttonElevation(defaultElevation = 2.dp)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("출발하기", fontSize = 28.sp, fontWeight = FontWeight.Black)
                Text("${com.driveenglish.ai.engine.minutesKo(mins)} · " + when (done.size) { 0 -> "오늘 학습 시작"; 5 -> "다음 수업"; else -> "이어서 하기 (${done.size}/5 구간)" }, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Spacer(Modifier.height(14.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("${p.todayMinutes()}분" to "오늘", "${p.streak()}일" to "연속", "${p.words.size}" to "배운 단어", "${p.xp}" to p.rank()).forEach { (a, b) ->
                Column(Modifier.weight(1f).clip(TileShape).background(Color.White.copy(alpha = .14f)).padding(vertical = 10.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(a, color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1); Text(b, color = Color.White.copy(alpha = .85f), fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

private data class MenuItem(val title: String, val desc: String, val mark: String, val color: Color, val group: Int, val action: () -> Unit)

@Composable
private fun MenuTile(item: MenuItem, modifier: Modifier) {
    val drive = item.title == "운전 모드"
    Column(
        modifier.heightIn(min = 104.dp).shadow(if (drive) 0.dp else 3.dp, CardShape, ambientColor = Color(0x1A1D2B6B), spotColor = Color(0x261D2B6B))
            .clip(CardShape)
            .background(if (drive) Deep else MaterialTheme.colorScheme.surface)
            .clickable { item.action() }.padding(16.dp)
    ) {
        if (drive) Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(Lane), contentAlignment = Alignment.Center) {
            Text(item.mark, color = Color.Black, fontWeight = FontWeight.Black, fontSize = 14.sp)
        } else MonoTile(item.mark, item.color, 32.dp)
        Spacer(Modifier.height(10.dp))
        Text(item.title, fontWeight = FontWeight.Bold, fontSize = 16.sp, color = if (drive) Lane else MaterialTheme.colorScheme.onSurface, maxLines = 1)
        Text(item.desc, fontSize = 13.sp, lineHeight = 18.sp, color = if (drive) Color(0xFFC9D3F5) else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun TopicScreen(title: String, desc: String, topics: List<String>, back: () -> Unit, pick: (String) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cols = if (maxWidth > 700.dp) 3 else 2
        Page(title, back, subtitle = desc) {
            SectionHeader("상황을 골라 주세요", "${topics.size}개")
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                topics.withIndex().chunked(cols).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.height(IntrinsicSize.Min)) {
                        row.forEach { (i, t) ->
                            Panel(Modifier.weight(1f).fillMaxHeight().heightIn(min = 96.dp), onClick = { pick(t) }, padding = 16.dp) {
                                MonoTile("%02d".format(i + 1), listOf(Sign, Good, Warn, Purple, Sky, Pink)[i % 6], 34.dp)
                                Spacer(Modifier.height(10.dp))
                                Text(t, fontSize = 16.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                            }
                        }
                        repeat(cols - row.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
}

// ---------------- 운전 모드 (검정 + 큰 글자 + 노랑, 안전 우선: 손대지 않고 말로 조작) ----------------
@Composable
fun DriveScreen(m: AppModel) {
    val s by m.coach.state.collectAsState()
    val partial by m.partial.collectAsState()
    BackHandler { m.stop() }
    BoxWithConstraints(Modifier.fillMaxSize().background(Color(0xFF05070D)).safeDrawingPadding().padding(16.dp)) {
        val wide = maxWidth > 700.dp
        val stage = @Composable { mod: Modifier ->
            Column(mod, verticalArrangement = Arrangement.Center) {
                val pillColor = when (s.status) { Status.LISTENING -> Lane; Status.SPEAKING -> Sign; Status.PAUSED -> Bad; else -> Color(0xFF3A3F4F) }
                Text(s.status.label, color = if (s.status == Status.LISTENING) Color.Black else Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 18.sp,
                    modifier = Modifier.clip(RoundedCornerShape(50)).background(pillColor).padding(horizontal = 18.dp, vertical = 8.dp))
                Spacer(Modifier.height(16.dp))
                Text(s.en, color = Color.White, fontSize = if (wide) 54.sp else 38.sp, fontWeight = FontWeight.ExtraBold, lineHeight = if (wide) 60.sp else 44.sp)
                Spacer(Modifier.height(8.dp))
                Text(s.ko, color = Color(0xFFC9D2EA), fontSize = if (wide) 28.sp else 22.sp)
                Spacer(Modifier.height(12.dp))
                val heard = if (s.status == Status.LISTENING) partial else s.heard
                if (heard.isNotBlank()) Text("내가 말한 것: $heard", color = Lane, fontSize = 20.sp)
                if (s.fix.isNotBlank()) Text(s.fix, color = Color(0xFF9FE0BD), fontSize = 20.sp)
                if (s.notice.isNotBlank()) Text(s.notice, color = Color(0xFFFF9A8F), fontSize = 15.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }
        val controls = @Composable { mod: Modifier ->
            Column(mod, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(onClick = { m.coach.togglePause() }, modifier = Modifier.fillMaxWidth().heightIn(min = 96.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Lane, contentColor = Color.Black), shape = RoundedCornerShape(20.dp)) {
                    Text(if (s.status == Status.PAUSED) "계속하기" else "일시정지", fontSize = 26.sp, fontWeight = FontWeight.Black)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    listOf("다시 듣기" to { m.coach.repeat() }, "건너뛰기" to { m.coach.skip() }, "종료" to { m.stop() }).forEach { (t, f) ->
                        OutlinedButton(onClick = f, modifier = Modifier.weight(1f).heightIn(min = 72.dp), shape = RoundedCornerShape(18.dp),
                            border = androidx.compose.foundation.BorderStroke(1.5.dp, Color(0xFF3A4260)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)) { Text(t, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
                    }
                }
                Text("말로 조작: 다시 · 다음 · 힌트 · 천천히 · 한국어 · 저장 · 멈춰\n운전대 버튼: 재생/일시정지 · 다음=건너뛰기 · 이전=다시 듣기",
                    color = Color(0xFF8D97B5), fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                val t = Teachers.byId(s.teacherId)
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                    Avatar(t, 48)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text("${t.name} · ${s.segName.ifBlank { "준비" }}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp, maxLines = 1)
                        if (s.lessonTitle.isNotBlank()) Text(s.lessonTitle, color = Color(0xFF9AA6C8), fontSize = 14.sp, maxLines = 1)
                    }
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (s.endsAt > 0) {
                        val left = ((s.endsAt - System.currentTimeMillis()) / 1000).coerceAtLeast(0) + 0 * s.elapsedSec
                        Text("남은 %d:%02d".format(left / 60, left % 60), color = Lane, fontWeight = FontWeight.ExtraBold, fontSize = 22.sp)
                    } else Text("%d:%02d".format(s.elapsedSec / 60, s.elapsedSec % 60), color = Lane, fontWeight = FontWeight.ExtraBold, fontSize = 24.sp)
                    Text("${s.xp}점" + if (s.combo >= 2) " · ${s.combo}연속" else "", color = Color(0xFF9FE0BD), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                }
            }
            Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Content.SEGMENTS.forEachIndexed { i, seg ->
                    Box(Modifier.weight(seg.minutes.toFloat()).height(10.dp).clip(RoundedCornerShape(5.dp))
                        .background(if (i < s.segIndex || i in m.progress.doneToday()) Lane else if (i == s.segIndex) Lane.copy(alpha = .5f) else Color.White.copy(alpha = .12f)))
                }
            }
            if (wide) Row(Modifier.fillMaxSize().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(28.dp), verticalAlignment = Alignment.CenterVertically) {
                stage(Modifier.weight(1.5f)); controls(Modifier.weight(1f))
            } else Column(Modifier.fillMaxSize().padding(top = 12.dp)) {
                stage(Modifier.weight(1f).fillMaxWidth()); controls(Modifier.fillMaxWidth())
            }
        }
    }
}

// ---------------- 코칭 정리 (내 문장 vs 교정 문장) ----------------
@Composable
fun CoachingScreen(items: List<CoachItem>, done: (() -> Unit)?) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 700.dp
        Page("코칭 정리", null, subtitle = "이번 학습에서 말한 문장이에요. 빨간 단어는 고칠 부분, 초록 단어는 바뀐 표현이에요.") {
            if (items.isEmpty()) EmptyState("아직 코칭 기록이 없어요. 학습을 한 번 마치면 여기에 정리돼요.")
            else {
                val fixes = items.count { !(it.ok && (it.natural.isBlank() || it.natural.equals(it.said, true))) }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 14.dp)) {
                    Pill("문장 ${items.size}개", Sign)
                    Pill("잘한 문장 ${items.size - fixes}", Good)
                    if (fixes > 0) Pill("다듬을 문장 $fixes", Bad)
                }
            }
            if (wide) items.chunked(2).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(bottom = 14.dp)) {
                    row.forEach { CoachCard(it, Modifier.weight(1f)) }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            } else items.forEach { CoachCard(it, Modifier.fillMaxWidth()); Spacer(Modifier.height(14.dp)) }
            Spacer(Modifier.height(6.dp))
            if (done != null) Button(onClick = done, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = ButtonShape) { Text("코칭 완료하기", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable
private fun CoachCard(c: CoachItem, modifier: Modifier = Modifier) {
    Panel(modifier) {
        val needsFix = c.natural.isNotBlank() && !c.natural.equals(c.said, true)
        val (mine, fixed) = if (needsFix) wordDiff(c.said, c.natural) else (c.said.split(" ").map { it to false } to emptyList())
        val good = c.ok && !needsFix
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(26.dp).clip(CircleShape).background(if (good) Good else Bad), contentAlignment = Alignment.Center) {
                Text(if (good) "✓" else "!", color = Color.White, fontWeight = FontWeight.Black, fontSize = 14.sp)
            }
            Spacer(Modifier.width(8.dp))
            Text(c.prompt, fontSize = 13.sp, lineHeight = 18.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f), maxLines = 2)
        }
        Spacer(Modifier.height(12.dp))
        // 내 문장 (고칠 단어 빨강)
        Column(Modifier.fillMaxWidth().clip(TileShape).background((if (good) Good else Bad).copy(alpha = .07f)).padding(12.dp)) {
            Text("내 문장", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = if (good) Good else Bad)
            Spacer(Modifier.height(2.dp))
            Text(buildAnnotatedString {
                mine.forEach { (w, changed) ->
                    if (changed) withStyle(SpanStyle(color = Bad, background = Bad.copy(alpha = .14f))) { append(w) } else append(w)
                    append(" ")
                }
            }, fontSize = 18.sp, lineHeight = 26.sp, color = MaterialTheme.colorScheme.onSurface)
        }
        if (needsFix) {
            Spacer(Modifier.height(8.dp))
            // 교정 문장 (바뀐 단어 초록)
            Column(Modifier.fillMaxWidth().clip(TileShape).background(Good.copy(alpha = .08f)).padding(12.dp)) {
                Text(if (c.ok) "더 자연스러운 표현" else "교정", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Good)
                Spacer(Modifier.height(2.dp))
                Text(buildAnnotatedString {
                    fixed.forEach { (w, changed) ->
                        if (changed) withStyle(SpanStyle(color = Good, fontWeight = FontWeight.Bold, background = Good.copy(alpha = .14f))) { append(w) } else append(w)
                        append(" ")
                    }
                }, fontSize = 18.sp, lineHeight = 26.sp, color = MaterialTheme.colorScheme.onSurface)
                if (c.naturalKo.isNotBlank()) Text(c.naturalKo, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (c.goodKo.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text("잘한 점", color = Good, fontSize = 13.sp, fontWeight = FontWeight.Bold); Text(c.goodKo, fontSize = 15.sp, lineHeight = 21.sp)
        }
        if (c.tipKo.isNotBlank()) {
            Spacer(Modifier.height(8.dp))
            Text("아쉬운 점", color = warnText(), fontSize = 13.sp, fontWeight = FontWeight.Bold); Text(c.tipKo, fontSize = 15.sp, lineHeight = 21.sp)
        }
    }
}

// ---------------- 기록 + 실력 레이더 ----------------
@Composable
fun RecordsScreen(m: AppModel, back: (() -> Unit)?) {
    val p = m.progress
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 700.dp
        Page("나의 학습 기록", back) {
            val kpis = listOf(
                Triple("${p.totalMinutes()}분", "누적 학습", Sign),
                Triple(p.accuracy()?.let { "$it%" } ?: "-", "회화 정답률", Good),
                Triple(p.pronAvg()?.let { "$it%" } ?: "-", "따라 말하기", Warn),
                Triple("${p.words.size}", "배운 단어", Purple),
            )
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                kpis.chunked(if (wide) 4 else 2).forEach { row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) { row.forEach { (a, b, c) -> KpiTile(a, b, c, Modifier.weight(1f)) } }
                }
            }
            val first = p.firstWeekSkills(); val recent = p.recentWeekSkills()
            val skills = @Composable { mod: Modifier ->
                Column(mod) {
                    SectionHeader("실력 변화")
                    Panel(Modifier.fillMaxWidth()) {
                        if (recent.all { it == null }) Hint("학습을 하면 발음·어휘·문법·명료성·유창성 점수가 여기에 쌓여요.")
                        else {
                            Radar(first.takeIf { p.hasTwoWeeks() }, recent, Modifier.fillMaxWidth().height(300.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                if (p.hasTwoWeeks()) Text("■ 첫 주", color = Color.Gray, fontSize = 13.sp)
                                Text("■ 최근 7일", color = Sign, fontSize = 13.sp)
                            }
                            Spacer(Modifier.height(10.dp))
                            SKILLS.forEachIndexed { i, name ->
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 5.dp)) {
                                    Text(name, modifier = Modifier.width(64.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                                    Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.outlineVariant)) {
                                        Box(Modifier.fillMaxWidth((recent[i] ?: 0) / 100f).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(Good))
                                    }
                                    val diff = if (p.hasTwoWeeks() && first[i] != null && recent[i] != null) recent[i]!! - first[i]!! else null
                                    Text("${recent[i] ?: "-"}%" + (diff?.let { if (it > 0) " ↑$it" else if (it < 0) " ↓${-it}" else "" } ?: ""),
                                        modifier = Modifier.width(90.dp).padding(start = 8.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                                        color = if ((diff ?: 0) > 0) Good else MaterialTheme.colorScheme.onSurface)
                                }
                            }
                        }
                    }
                }
            }
            val week = @Composable { mod: Modifier ->
                Column(mod) {
                    SectionHeader("최근 7일", "목표 20분")
                    Panel(Modifier.fillMaxWidth()) {
                        val days = p.last7(); val mx = maxOf(20, days.maxOf { it.second })
                        Row(Modifier.height(160.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Bottom) {
                            days.forEach { (d, min) ->
                                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                                    Text("$min", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Box(Modifier.fillMaxWidth().height((110 * min / mx).coerceAtLeast(3).dp).clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp))
                                        .background(if (min >= 20) Lane else Sign))
                                    Spacer(Modifier.height(4.dp))
                                    Text(d.substring(5).replace("-", "/"), fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                    SectionHeader("월별 변화")
                    Panel(Modifier.fillMaxWidth()) {
                        val months = p.months()
                        if (months.isEmpty()) Hint("아직 기록이 없어요.")
                        months.forEachIndexed { i, mo ->
                            if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                            Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(mo.month, fontWeight = FontWeight.Bold, modifier = Modifier.width(84.dp))
                                Text("${mo.minutes}분", modifier = Modifier.weight(1f))
                                Text("정답률 ${mo.acc?.let { "$it%" } ?: "-"}", modifier = Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 14.sp)
                                Text("레벨 ${mo.level}", color = MaterialTheme.colorScheme.primary, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            }
            if (wide) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) { skills(Modifier.weight(1f)); week(Modifier.weight(1f)) }
            else { skills(Modifier.fillMaxWidth()); week(Modifier.fillMaxWidth()) }

            SectionHeader("자주 틀리는 표현", "자동 복습")
            Panel(Modifier.fillMaxWidth()) {
                val weak = p.review.sortedByDescending { it.miss }.take(15)
                if (weak.isEmpty()) Hint("틀린 표현이 생기면 여기에 모이고, 1·3·7·14·30일 뒤에 다시 나와요.")
                weak.forEachIndexed { i, r ->
                    if (i > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(Modifier.fillMaxWidth().padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(r.en, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            Text("${r.ko} · 다음 복습 ${r.due}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Pill("${r.miss}번 틀림", Bad)
                    }
                }
            }
            SectionHeader("배운 문법")
            Panel(Modifier.fillMaxWidth()) {
                if (p.grammar.isEmpty()) Hint("아직 없어요.")
                p.grammar.forEach { g ->
                    Row(Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(6.dp).clip(CircleShape).background(Sign)); Spacer(Modifier.width(10.dp)); Text(g, fontSize = 15.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun Radar(before: List<Int?>?, after: List<Int?>, modifier: Modifier) {
    val ink = MaterialTheme.colorScheme.onSurface
    val grid = MaterialTheme.colorScheme.outlineVariant
    Canvas(modifier) {
        val c = Offset(size.width / 2, size.height / 2)
        val r = minOf(size.width, size.height) / 2 - 56f
        fun pt(i: Int, v: Float): Offset {
            val a = Math.toRadians((-90 + i * 72).toDouble())
            return Offset(c.x + (r * v * cos(a)).toFloat(), c.y + (r * v * sin(a)).toFloat())
        }
        for (ring in 1..4) {
            val path = Path(); for (i in 0..4) { val q = pt(i, ring / 4f); if (i == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y) }; path.close()
            drawPath(path, grid, style = Stroke(2f))
        }
        for (i in 0..4) drawLine(grid, c, pt(i, 1f), 2f)
        fun poly(vals: List<Int?>, fill: Color, line: Color) {
            val path = Path(); for (i in 0..4) { val q = pt(i, (vals[i] ?: 0) / 100f); if (i == 0) path.moveTo(q.x, q.y) else path.lineTo(q.x, q.y) }; path.close()
            drawPath(path, fill); drawPath(path, line, style = Stroke(4f))
        }
        before?.let { poly(it, Color.Gray.copy(alpha = .25f), Color.Gray) }
        poly(after, Sign.copy(alpha = .35f), Sign)
        val paint = android.graphics.Paint().apply { color = ink.toArgb(); textSize = 34f; textAlign = android.graphics.Paint.Align.CENTER; isAntiAlias = true; isFakeBoldText = true }
        for (i in 0..4) {
            val q = pt(i, 1.18f)
            drawContext.canvas.nativeCanvas.drawText("${SKILLS[i]} ${after[i]?.let { "$it%" } ?: "-"}", q.x, q.y + 12f, paint)
        }
    }
}

// ---------------- 저장한 표현 ----------------
@Composable
fun SavedScreen(m: AppModel, back: (() -> Unit)?) {
    var tick by remember { mutableIntStateOf(0) }
    Page("저장한 표현", back, subtitle = "학습 중에 \"저장\" 또는 \"save\" 라고 말하면 방금 들은 표현이 여기에 모여요.") {
        key(tick) {
            if (m.progress.saved.isEmpty()) EmptyState("아직 저장한 표현이 없어요.")
            m.progress.saved.toList().forEach { l ->
                Panel(Modifier.fillMaxWidth().padding(bottom = 12.dp), padding = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(4.dp).height(40.dp).clip(RoundedCornerShape(2.dp)).background(Warn))
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(l.en, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
                            Text(l.ko, fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        TextButton(onClick = { m.progress.saved.remove(l); m.touch(); tick++ }, modifier = Modifier.heightIn(min = 48.dp),
                            colors = ButtonDefaults.textButtonColors(contentColor = Bad)) { Text("삭제", fontWeight = FontWeight.SemiBold) }
                    }
                }
            }
        }
    }
}

// ---------------- 설정 (위쪽 탭으로 구역 나눔, 바꾸면 바로 저장) ----------------
@Composable
fun SettingsScreen(m: AppModel) {
    val p = m.progress
    var section by rememberSaveable { mutableIntStateOf(0) }
    var nameKo by remember { mutableStateOf(p.nameKo) }
    var nameEn by remember { mutableStateOf(p.nameEn) }
    var surnameEn by remember { mutableStateOf(p.surnameEn) }
    var gender by remember { mutableStateOf(p.gender) }
    var provider by remember { mutableStateOf(p.provider) }
    var claudeKey by remember { mutableStateOf(p.claudeKey) }
    var claudeModel by remember { mutableStateOf(p.claudeModel) }
    var openaiKey by remember { mutableStateOf(p.openaiKey) }
    var openaiModel by remember { mutableStateOf(p.openaiModel) }
    var level by remember { mutableIntStateOf(p.level) }
    var auto by remember { mutableStateOf(p.autoLevel) }
    var rate by remember { mutableFloatStateOf(p.rate) }
    var wait by remember { mutableFloatStateOf(p.waitSec.toFloat()) }
    var help by remember { mutableStateOf(p.koreanHelp) }
    var call by remember { mutableStateOf(p.pauseOnCall) }
    var autoStart by remember { mutableStateOf(p.autoStart) }
    var engine by remember { mutableStateOf(p.voiceEngine) }
    var stt by remember { mutableStateOf(p.sttEngine) }
    var carMic by remember { mutableStateOf(p.carMic) }
    var gap by remember { mutableFloatStateOf(p.gapMs / 1000f) }
    fun save() {
        if (level != p.level) p.jumpToLevel(level)
        p.nameKo = nameKo.trim(); p.nameEn = nameEn.trim(); p.surnameEn = surnameEn.trim(); p.gender = gender
        p.provider = provider; p.claudeKey = claudeKey.trim(); p.claudeModel = claudeModel; p.openaiKey = openaiKey.trim(); p.openaiModel = openaiModel.trim()
        p.voiceEngine = engine; p.sttEngine = stt; p.autoLevel = auto; p.rate = rate; p.waitSec = wait.toInt(); p.koreanHelp = help; p.pauseOnCall = call; p.autoStart = autoStart
        p.carMic = carMic; p.gapMs = (gap * 1000).toInt()
        m.touch()
    }
    // 무엇이든 바꾸면 곧바로 저장 (저장 버튼 없이)
    LaunchedEffect(nameKo, nameEn, surnameEn, gender, provider, claudeKey, claudeModel, openaiKey, openaiModel, level, auto, help, call, autoStart, engine, stt, carMic) { save() }
    DisposableEffect(Unit) { onDispose { save() } }
    val keyField = @Composable { value: String, label: String, onChange: (String) -> Unit ->
        OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            shape = TileShape, visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
    }
    val chips = @Composable { options: List<Pair<String, String>>, selected: String, onPick: (String) -> Unit ->
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            options.forEach { (k, t) ->
                val on = selected == k
                Box(Modifier.weight(1f).heightIn(min = 52.dp).clip(TileShape)
                    .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
                    .clickable { onPick(k) }, contentAlignment = Alignment.Center) {
                    Text(t, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    val sliderRow = @Composable { label: String, shown: String ->
        Row(Modifier.padding(top = 6.dp)) { Text(label, fontSize = 15.sp, modifier = Modifier.weight(1f)); Text(shown, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary) }
    }
    Column(Modifier.fillMaxSize()) {
        TopTabs(listOf("내 정보", "AI 연결", "목소리·듣기", "학습"), section) { save(); section = it }
        Box(Modifier.weight(1f)) {
            when (section) {
                0 -> Page("내 정보", null, subtitle = "이름과 성별을 넣으면 수업의 예문·상황극이 내 이름으로 바뀌고, 남자·여자에 맞는 표현으로 연습해요.") {
                    Panel(Modifier.fillMaxWidth()) {
                        OutlinedTextField(nameKo, { v ->
                            nameKo = v
                            val (_, en, sur) = com.driveenglish.ai.data.Personal.split(v)
                            nameEn = en; surnameEn = sur
                        }, label = { Text("내 이름 (예: 김윤호)") }, singleLine = true, shape = TileShape, modifier = Modifier.fillMaxWidth())
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(top = 8.dp)) {
                            OutlinedTextField(nameEn, { nameEn = it }, label = { Text("영어 이름") }, singleLine = true, shape = TileShape, modifier = Modifier.weight(1f))
                            OutlinedTextField(surnameEn, { surnameEn = it }, label = { Text("영어 성") }, singleLine = true, shape = TileShape, modifier = Modifier.weight(1f))
                        }
                        Hint("영어 이름은 자동으로 채워져요. 여권이나 명함에 쓰는 표기가 다르면 고쳐 주세요. 원어민 선생님이 이 이름으로 불러요.", Modifier.padding(top = 6.dp))
                        Text("성별", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 16.dp, bottom = 8.dp))
                        chips(listOf("m" to "남자", "f" to "여자"), gender) { gender = it }
                        Hint("상황극에서 Mr. / Ms. 로 부르는 것, my wife / my husband 같은 표현이 성별에 맞게 바뀌어요.", Modifier.padding(top = 8.dp))
                    }
                }
                1 -> Page("AI 연결", null, subtitle = "키가 없어도 1년 내장 수업으로 공부할 수 있어요. 키를 넣으면 매일 새 수업, AI 채점, 자유 대화가 돼요.") {
                    Panel(Modifier.fillMaxWidth()) {
                        chips(listOf("claude" to "Claude", "openai" to "ChatGPT"), provider) { provider = it }
                        Spacer(Modifier.height(8.dp))
                        if (provider == "claude") {
                            keyField(claudeKey, "Claude API 키 (sk-ant-...)") { claudeKey = it }
                            Text("모델", fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 12.dp, bottom = 2.dp))
                            ClaudeTutor.MODELS.forEach { mdl ->
                                RadioRow(claudeModel == mdl, { claudeModel = mdl }) {
                                    Column {
                                        Text(mdl, fontSize = 15.sp)
                                        Hint(when { mdl.contains("opus") -> "가장 똑똑함, 기본"; mdl.contains("sonnet") -> "빠르고 저렴"; else -> "가장 빠르고 가장 저렴" })
                                    }
                                }
                            }
                            Hint("키 발급: console.anthropic.com → API Keys", Modifier.padding(top = 4.dp))
                        } else {
                            keyField(openaiKey, "OpenAI API 키 (sk-...)") { openaiKey = it }
                            OutlinedTextField(openaiModel, { openaiModel = it }, label = { Text("모델 이름") }, singleLine = true, shape = TileShape,
                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
                            Hint("키 발급: platform.openai.com → API keys", Modifier.padding(top = 6.dp))
                        }
                        if (p.claudeKey.isBlank() && p.embeddedClaude.isNotBlank() || p.openaiKey.isBlank() && p.embeddedOpenai.isNotBlank())
                            Text("앱에 넣어 둔 가족용 키를 쓰고 있어요. 따로 넣지 않아도 돼요.", color = Good, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(top = 8.dp))
                        Hint("키는 이 휴대폰 안에만 저장되고, 선택한 AI 회사로만 전송돼요. 사용한 만큼 그 회사에 요금이 나가요.", Modifier.padding(top = 6.dp))
                    }
                    Spacer(Modifier.height(14.dp))
                    Panel(Modifier.fillMaxWidth()) {
                        val ctx = LocalContext.current
                        var msg by remember { mutableStateOf("") }
                        Text("가족 폰에 AI 설정 나눠 주기", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Hint("내 폰에서 키를 넣고 [보내기] → 카카오톡으로 가족에게 보내요. 가족 폰에서는 받은 메시지를 길게 눌러 복사한 뒤 [붙여넣기]를 누르면 끝. 이름·진도는 사람마다 따로예요.", Modifier.padding(top = 4.dp, bottom = 10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(onClick = {
                                save()
                                val code = com.driveenglish.ai.data.ShareCode.encode(p)
                                val text = "DRIVE ENGLISH AI 설정 공유 코드예요. 이 메시지를 복사해서 앱의 설정 → AI 연결 → 붙여넣기를 누르세요.\n$code"
                                ctx.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                                    .putExtra(android.content.Intent.EXTRA_TEXT, text), "설정 보내기"))
                            }, modifier = Modifier.weight(1f).heightIn(min = 52.dp), shape = TileShape, enabled = claudeKey.isNotBlank() || openaiKey.isNotBlank()) { Text("보내기", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                            Button(onClick = {
                                val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                val clip = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
                                if (com.driveenglish.ai.data.ShareCode.apply(clip, p)) {
                                    provider = p.provider; claudeKey = p.claudeKey; claudeModel = p.claudeModel; openaiKey = p.openaiKey; openaiModel = p.openaiModel
                                    engine = p.voiceEngine; stt = p.sttEngine
                                    msg = "설정을 가져왔어요!"
                                } else msg = "복사한 글에서 공유 코드를 찾지 못했어요. 메시지 전체를 복사했는지 확인해 주세요."
                            }, modifier = Modifier.weight(1f).heightIn(min = 52.dp), shape = TileShape) { Text("붙여넣기", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                        }
                        if (msg.isNotBlank()) Text(msg, fontSize = 14.sp, color = if (msg.startsWith("설정을")) Good else Bad, modifier = Modifier.padding(top = 8.dp))
                        Hint("공유 코드에는 키가 들어 있어요. 가족 대화방에만 보내 주세요.", Modifier.padding(top = 6.dp))
                    }
                }
                2 -> Page("목소리·듣기", null) {
                    Panel(Modifier.fillMaxWidth()) {
                        Text("선생님 목소리", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        listOf("local" to "휴대폰 AI 목소리 · 자연스러운 원어민 (무료, 인터넷 없이)", "device" to "휴대폰 기본 음성 (무료)", "openai" to "OpenAI 원어민 음성 (유료)").forEach { (k, t) ->
                            RadioRow(engine == k, { engine = k }) { Text(t, fontSize = 15.sp) }
                        }
                        if (engine == "local") {
                            LocalModelCard(m, com.driveenglish.ai.voice.LocalModels.Kind.VOICE, onDelete = { engine = "device" })
                            Hint("영어는 선생님마다 다른 AI 원어민 목소리로 읽어요. 처음 보는 단어가 든 문장만 기본 음성으로 읽어요.", Modifier.padding(top = 6.dp))
                            Text("한국어 설명도 자연스럽게 (선택)", fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(top = 12.dp))
                            LocalModelCard(m, com.driveenglish.ai.voice.LocalModels.Kind.KOREAN_VOICE, onDelete = {})
                            Hint("받지 않으면 한국어는 휴대폰 기본 음성으로 읽어요.", Modifier.padding(top = 6.dp))
                        }
                        Text("내 목소리 알아듣기", fontWeight = FontWeight.Bold, fontSize = 16.sp, modifier = Modifier.padding(top = 12.dp))
                        listOf("local" to "휴대폰 AI 듣기 · 멀리서도 잘 들림 (무료, 인터넷 없이)", "device" to "휴대폰 음성 인식 (무료)", "openai" to "OpenAI 음성 인식 (유료)").forEach { (k, t) ->
                            RadioRow(stt == k, { stt = k }) { Text(t, fontSize = 15.sp) }
                        }
                        if (stt == "local") {
                            LocalModelCard(m, com.driveenglish.ai.voice.LocalModels.Kind.FAST_EARS, onDelete = {})
                            LocalModelCard(m, com.driveenglish.ai.voice.LocalModels.Kind.EARS, onDelete = {})
                            LocalModelCard(m, com.driveenglish.ai.voice.LocalModels.Kind.VAD, onDelete = {})
                            Hint("휴대폰 안의 AI가 목소리가 나는 순간과 멈춘 순간을 알아채고(차 소음과 구분), 빠른 듣기 AI가 바로 글자로 바꿔요. 영어로 따라 말할 때 잘 안 들리면 정밀 듣기(Whisper)로 한 번 더 들어요. 요금도 인터넷도 필요 없어요.", Modifier.padding(top = 6.dp))
                        }
                        if ((engine == "openai" || stt == "openai")) {
                            keyField(openaiKey, "OpenAI API 키 (목소리·듣기용)") { openaiKey = it }
                            Hint(if (stt == "openai") "OpenAI 음성 인식: 휴대폰이 직접 녹음하면서 작은 목소리는 키우고 잡음은 줄여서 보내요. 짧은 대답 하나에 몇 원 정도 들어요."
                                else "선생님마다 다른 원어민 목소리로 읽어 줘요. 같은 문장은 저장해 두고 다시 요금이 나가지 않아요.", Modifier.padding(top = 6.dp))
                        }
                        HorizontalDivider(Modifier.padding(vertical = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        SwitchRow("차량 마이크로 듣기 (블루투스 핸즈프리, 시험 기능)", carMic) { carMic = it }
                        Hint("휴대폰 음성 인식을 쓸 때, 대답을 듣는 동안만 운전석 가까이 있는 차 마이크를 써요. 차에 따라 소리가 통화처럼 바뀌거나 잘 안 될 수 있어요.")
                    }
                    Spacer(Modifier.height(14.dp))
                    Panel(Modifier.fillMaxWidth()) {
                        sliderRow("영어 속도", "${"%.2f".format(rate)}x")
                        Slider(rate, { rate = it }, onValueChangeFinished = { save() }, valueRange = 0.6f..1.1f)
                        sliderRow("대답 기다리는 시간", "${wait.toInt()}초")
                        Slider(wait, { wait = it }, onValueChangeFinished = { save() }, valueRange = 6f..25f)
                        sliderRow("문장 사이 쉬는 시간", "${"%.1f".format(gap)}초")
                        Slider(gap, { gap = it }, onValueChangeFinished = { save() }, valueRange = 0.2f..2f)
                        Hint("목소리가 기계 같으면: 휴대폰 설정 → 일반 → 글자 읽어주기 → 기본 엔진을 Google 음성 인식 및 합성으로 바꾸고 영어 음성 데이터를 설치해 주세요.")
                    }
                }
                else -> Page("학습", null, subtitle = "앱 버전 ${com.driveenglish.ai.BuildConfig.VERSION_NAME}") {
                    Panel(Modifier.fillMaxWidth()) {
                        Text("레벨 (1년 과정 시작 위치)", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        Content.LEVELS.forEach { lv ->
                            RadioRow(level == lv.n, { level = lv.n }) {
                                Column(Modifier.weight(1f).padding(vertical = 4.dp)) {
                                    Text("${lv.n}단계 · ${lv.name}", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                    Hint(lv.desc)
                                }
                                LevelBadge(lv.n, 36.dp)
                            }
                        }
                        SwitchRow("실력에 맞춰 진도 자동 조정", auto) { auto = it }
                    }
                    Spacer(Modifier.height(14.dp))
                    Panel(Modifier.fillMaxWidth()) {
                        Text("한국어 설명", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                        KoreanHelp.entries.forEach { h -> RadioRow(help == h, { help = h }) { Text(h.label, fontSize = 15.sp) } }
                        HorizontalDivider(Modifier.padding(vertical = 6.dp), color = MaterialTheme.colorScheme.outlineVariant)
                        SwitchRow("전화가 오면 자동 일시정지, 끊으면 다시 시작", call) { call = it }
                        SwitchRow("앱을 열면 5초 뒤 자동으로 출발", autoStart) { autoStart = it }
                        Hint("차에 타면 자동으로 켜기: 휴대폰 설정 → 모드 및 루틴 → 루틴 → + → 조건: 블루투스 기기 연결(내 차) → 실행: 앱 열기(DRIVE ENGLISH AI).")
                    }
                }
            }
        }
    }
}

// ---------------- 1년 커리큘럼 지도 ----------------
@Composable
fun CurriculumScreen(m: AppModel, back: () -> Unit) {
    val v by m.version.collectAsState()
    val p = m.progress
    var open by remember { mutableIntStateOf(Curriculum.week(p.cur).n) }
    key(v) {
        Page("1년 커리큘럼", back, subtitle = "왕초보부터 중급까지 52주, 주 5일 하루 20분. 매주 5일째는 복습과 미션, 13·26·39·52주는 레벨 테스트예요. 문장은 AI 선생님이 매일 새로 만들어요.") {
            Panel(Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("진도 ${p.percentDone()}%", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, modifier = Modifier.weight(1f))
                    Pill("${p.cur + 1}번째 수업", Sign)
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    (1..4).forEach { lv ->
                        val start = Curriculum.firstOfLevel(lv); val end = start + 13 * Curriculum.DAYS_PER_WEEK
                        val f = ((p.cur - start).toFloat() / (end - start)).coerceIn(0f, 1f)
                        Column(Modifier.weight(1f)) {
                            Box(Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(5.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                                if (f > 0f) Box(Modifier.fillMaxWidth(f).fillMaxHeight().clip(RoundedCornerShape(5.dp)).background(Sign))
                            }
                            Spacer(Modifier.height(4.dp))
                            Text("${lv}단계 ${Content.level(lv).name}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
            Curriculum.WEEKS.forEach { wk ->
                if ((wk.n - 1) % 13 == 0) {
                    val lv = Content.level(wk.level)
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 18.dp, bottom = 8.dp)) {
                        LevelBadge(lv.n, 32.dp)
                        Text("${lv.n}단계 · ${lv.name}", fontSize = 18.sp, fontWeight = FontWeight.ExtraBold, color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 8.dp))
                        Text("  ${wk.n}~${wk.n + 12}주", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                val start = (wk.n - 1) * Curriculum.DAYS_PER_WEEK
                val now = p.cur in start until start + Curriculum.DAYS_PER_WEEK
                val past = p.cur >= start + Curriculum.DAYS_PER_WEEK
                val t = Teachers.byId(wk.teacher)
                Column(
                    Modifier.fillMaxWidth().padding(bottom = 10.dp)
                        .then(if (now) Modifier.shadow(4.dp, CardShape, ambientColor = Sign.copy(alpha = .2f), spotColor = Sign.copy(alpha = .3f)) else Modifier)
                        .clip(CardShape)
                        .background(if (now) Sign.copy(alpha = .10f) else MaterialTheme.colorScheme.surface)
                        .border(if (now) 2.dp else 1.dp, if (now) Sign else MaterialTheme.colorScheme.outlineVariant, CardShape)
                        .clickable { open = if (open == wk.n) 0 else wk.n }.padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(40.dp).clip(CircleShape).background(if (past) Good else if (now) Sign else if (wk.test) Warn else MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center) {
                            Text(if (past) "✓" else "${wk.n}", color = if (past || now || wk.test) Color.White else MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.Bold)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(wk.title, fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f, fill = false))
                                if (now) { Spacer(Modifier.width(8.dp)); Pill("이번 주", Sign, strong = true) }
                            }
                            Text(if (wk.test) "총정리 · 테스트" else wk.grammar, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                        }
                        if (!wk.test) Avatar(t, 36)
                    }
                    if (open == wk.n) {
                        Spacer(Modifier.height(12.dp))
                        Column(Modifier.fillMaxWidth().clip(TileShape).background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = .6f)).padding(12.dp)) {
                            Text("목표: ${wk.goal}", fontSize = 14.sp, lineHeight = 20.sp)
                            if (wk.key.isNotBlank()) Text("대표 표현: ${wk.key}", fontSize = 14.sp, lineHeight = 20.sp, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.SemiBold)
                            if (!wk.test) Text("상황: ${wk.scene} · 선생님 ${t.name}", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Spacer(Modifier.height(6.dp))
                        (0 until Curriculum.DAYS_PER_WEEK).forEach { d ->
                            val lesson = Curriculum.day(start + d)
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Text("${d + 1}일", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(32.dp))
                                Text(lesson.title, modifier = Modifier.weight(1f), fontWeight = if (lesson.index == p.cur) FontWeight.Bold else FontWeight.Normal,
                                    color = if (lesson.index == p.cur) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                                TextButton(onClick = { m.start(Plan.Lesson(lesson.index)) }, modifier = Modifier.heightIn(min = 48.dp)) { Text("▶ 듣기", fontWeight = FontWeight.SemiBold) }
                            }
                        }
                        if (!now) OutlinedButton(onClick = { p.jumpTo(start); m.touch() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(top = 4.dp), shape = TileShape) {
                            Text("오늘 수업을 ${wk.n}주차부터 이어 하기")
                        }
                    }
                }
            }
        }
    }
}

// ---------------- 선생님 소개 ----------------
@Composable
fun TeachersScreen(m: AppModel, back: (() -> Unit)?) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val cols = if (maxWidth > 700.dp) 2 else 1
        Page("선생님 소개", back, subtitle = "상황에 맞춰 선생님이 바뀌어요. 한국어 설명은 늘 하나 쌤이 맡고, 영어는 그 상황의 원어민 선생님이 말해요. 누르면 목소리를 들어 볼 수 있어요.") {
            val accent = mapOf("US" to "미국 억양", "GB" to "영국 억양", "AU" to "호주 억양", "KO" to "한국어")
            Teachers.ALL.chunked(cols).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(bottom = 12.dp).height(IntrinsicSize.Min)) {
                    row.forEach { t ->
                        Panel(Modifier.weight(1f).fillMaxHeight()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Avatar(t, 64)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(t.name, fontWeight = FontWeight.ExtraBold, fontSize = 19.sp)
                                    Text(t.roleKo, fontSize = 14.sp, lineHeight = 19.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.height(6.dp))
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Box(Modifier.size(10.dp).clip(CircleShape).background(Color(t.color)))
                                        Text(accent[t.accent].orEmpty(), fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(start = 6.dp))
                                    }
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            FilledTonalButton(onClick = { m.preview(t) }, shape = TileShape, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) {
                                Text("▶ 목소리 들어 보기", fontWeight = FontWeight.SemiBold)
                            }
                            val weeks = Curriculum.WEEKS.filter { !it.test && it.teacher == t.id }.map { it.n }
                            if (weeks.isNotEmpty()) Hint("담당: " + weeks.joinToString(", ") { "${it}주" }, Modifier.padding(top = 10.dp))
                        }
                    }
                    if (row.size < cols) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}


/** 휴대폰 AI 모델 상태: 내려받기 / 받는 중 / 준비됨 / 실패. */
@Composable
fun LocalModelCard(m: AppModel, kind: com.driveenglish.ai.voice.LocalModels.Kind, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    val st by com.driveenglish.ai.voice.LocalModels.state(kind).collectAsState()
    Column(Modifier.fillMaxWidth().padding(top = 8.dp).clip(TileShape).background(MaterialTheme.colorScheme.surfaceVariant).padding(14.dp)) {
        val part = when (kind) {
            com.driveenglish.ai.voice.LocalModels.Kind.VOICE -> com.driveenglish.ai.voice.CrashGuard.Part.VOICE
            com.driveenglish.ai.voice.LocalModels.Kind.KOREAN_VOICE -> com.driveenglish.ai.voice.CrashGuard.Part.KOREAN
            com.driveenglish.ai.voice.LocalModels.Kind.FAST_EARS -> com.driveenglish.ai.voice.CrashGuard.Part.FAST_EARS
            com.driveenglish.ai.voice.LocalModels.Kind.VAD -> com.driveenglish.ai.voice.CrashGuard.Part.VAD
            else -> com.driveenglish.ai.voice.CrashGuard.Part.EARS
        }
        var off by remember { mutableStateOf(com.driveenglish.ai.voice.CrashGuard.isOff(part)) }
        if (off) {
            Text("이 기능을 쓰다가 앱이 꺼진 적이 있어서 꺼 두었어요. 지금은 휴대폰 기본 기능으로 대신해요.", color = Bad, fontSize = 14.sp)
            OutlinedButton(onClick = { com.driveenglish.ai.voice.CrashGuard.turnOn(part); off = false }, shape = TileShape, modifier = Modifier.padding(top = 6.dp)) { Text("다시 켜 보기") }
            return@Column
        }
        when (val s = st) {
            is com.driveenglish.ai.voice.LocalModels.State.Ready -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("✓ ${kind.title} 준비됨", fontWeight = FontWeight.Bold, color = Good, fontSize = 15.sp)
                        Hint("휴대폰에 ${com.driveenglish.ai.voice.LocalModels.sizeMb(ctx, kind)}MB 저장됨")
                    }
                    if (!com.driveenglish.ai.voice.LocalModels.isBundled(ctx, kind))
                        OutlinedButton(onClick = { m.deleteModel(kind); onDelete() }, shape = TileShape) { Text("지우기") }
                }
            }
            is com.driveenglish.ai.voice.LocalModels.State.Downloading -> {
                Text("${kind.title} ${if (com.driveenglish.ai.voice.LocalModels.isBundled(ctx, kind)) "준비" else "내려받는"} 중… ${s.percent}%", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                LinearProgressIndicator(progress = { s.percent / 100f }, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp))
                Hint("${s.note} · 다른 화면으로 가도 계속 받아요")
            }
            else -> {
                if (s is com.driveenglish.ai.voice.LocalModels.State.Failed) Text("내려받지 못했어요: ${s.why}", color = Bad, fontSize = 14.sp, modifier = Modifier.padding(bottom = 6.dp))
                Text("처음 한 번만 AI 모델을 내려받아요 (약 ${kind.approxMb}MB, 와이파이 권장).", fontSize = 14.sp)
                Hint("받기 전에는 휴대폰 기본 기능으로 수업해요.", Modifier.padding(top = 2.dp))
                Button(onClick = { m.downloadModel(kind) }, shape = TileShape, modifier = Modifier.fillMaxWidth().padding(top = 8.dp).heightIn(min = 52.dp)) {
                    Text(if (s is com.driveenglish.ai.voice.LocalModels.State.Failed) "다시 받기" else "내려받기", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}
