package moe.tnxg.koma.feature.home.week

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.datetime.LocalDate
import moe.tnxg.koma.domain.calendar.*
import moe.tnxg.koma.domain.model.Course
import moe.tnxg.koma.domain.model.TimetableSnapshot
import moe.tnxg.koma.domain.timeline.scheduleWeeks
import moe.tnxg.koma.feature.home.dock.dockPress
import moe.tnxg.koma.ui.component.icon.KomaGlyph
import moe.tnxg.koma.ui.component.icon.KomaIcon
import moe.tnxg.koma.ui.component.text.KomaText
import moe.tnxg.koma.ui.platform.PlatformBackHandler
import moe.tnxg.koma.ui.theme.KomaTheme
import moe.tnxg.koma.app.preferences.LocalAppPreferences
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop

@Composable
internal fun WeekScreen(
    snapshot: TimetableSnapshot, startDate: String, selected: LocalDate, today: LocalDate, minutes: Int,
    onSelect: (LocalDate) -> Unit, onDay: (LocalDate) -> Unit, onToday: () -> Unit,
    active: Boolean, recenter: Int, onOverlayChanged: (Boolean) -> Unit,
) {
    val c = KomaTheme.colors
    val prefs = LocalAppPreferences.current
    val backdrop = rememberLayerBackdrop { drawRect(c.bg); drawContent() }
    val weeks = remember(snapshot, startDate) { scheduleWeeks(snapshot, startDate) }
    val initial = weekIndex(startDate, selected).coerceIn(weeks)
    val pager = rememberPagerState(initialPage = initial - weeks.first, pageCount = { weeks.last - weeks.first + 1 })
    val week = pager.settledPage + weeks.first
    val scope = rememberCoroutineScope()
    val schedule = remember(snapshot, startDate, week, prefs.showOtherWeekCourses) {
        displayWeekSchedule(snapshot, startDate, week, prefs.showOtherWeekCourses)
    }
    val assessmentCounts = remember(snapshot.assessments) { snapshot.assessments.orEmpty().groupingBy { it.date }.eachCount() }
    fun showWeekend(dates: List<LocalDate>): Boolean =
        prefs.showWeekend || dates.drop(5).any(assessmentCounts::containsKey)
    val showWeekend = showWeekend(schedule.days.map { it.date })
    val count = remember(schedule, showWeekend) { schedule.days.take(if(showWeekend)7 else 5)
        .sumOf { day -> day.groups.sumOf { group -> group.courses.count { moe.tnxg.koma.domain.model.courseHeldOnWeek(it, week) } } } }
    var selector by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<List<Course>>(emptyList()) }
    var pickedDate by remember { mutableStateOf(selected) }
    SideEffect{onOverlayChanged(selector || picked.isNotEmpty())}
    DisposableEffect(Unit){onDispose{onOverlayChanged(false)}}
    val currentWeek = weekIndex(startDate, today)
    val latestSelect by rememberUpdatedState(onSelect)
    val selectedWeekday = isoWeekday(selected)
    val arrow by animateFloatAsState(if (selector) 180f else 0f, tween(if(prefs.reduceMotion)0 else 200))
    LaunchedEffect(week,active) {
        if(active)latestSelect(schedule.days[selectedWeekday - 1].date)
    }
    PlatformBackHandler(active, onToday)
    fun goTo(target: Int) {
        scope.launch {
            val next=target.coerceIn(weeks) - weeks.first
            if(prefs.reduceMotion) pager.scrollToPage(next) else pager.animateScrollToPage(next, animationSpec = tween(220))
        }
    }
    LaunchedEffect(recenter){if(recenter>0)goTo(currentWeek)}
    Box(Modifier.fillMaxSize().background(c.bg)) {
        Column(Modifier.fillMaxSize().layerBackdrop(backdrop).statusBarsPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.dockPress { selector = !selector }.padding(vertical = 2.dp),
                    verticalAlignment = Alignment.Bottom) {
                    KomaText(if (week in 1..snapshot.semester.totalWeeks) "第 $week 周" else "考核安排",
                        size = 23, weight = FontWeight.ExtraBold, letterSpacing = -.6f)
                    KomaIcon(KomaGlyph.Down, if (selector) "收起周次选择" else "选择周次",
                        Modifier.padding(start = 4.dp, bottom = 4.dp).size(14.dp)
                            .graphicsLayer { rotationZ = arrow }, c.ink4)
                    val exams = schedule.days.sumOf { assessmentCounts[it.date] ?: 0 }
                    val summary = when {
                        exams == 0 -> "$count 节课"
                        count == 0 -> "$exams 场考核"
                        else -> "$count 节课 · $exams 场考核"
                    }
                    KomaText(summary, Modifier.padding(start = 7.dp, bottom = 3.dp),
                        size = 10.5f, weight = FontWeight.Medium, color = c.ink4)
                }
                Spacer(Modifier.width(12.dp).weight(1f))
                KomaText(snapshot.semester.name, size = 12.5f, weight = FontWeight.SemiBold, color = c.ink3, maxLines = 1)
            }
            WeekDayHeader(schedule.days.take(if(showWeekend)7 else 5), schedule.days[selectedWeekday - 1].date, today,
                week.takeIf { it in 1..snapshot.semester.totalWeeks }, assessmentCounts, { selector = true }, onDay)
            Box(Modifier.fillMaxWidth().weight(1f).navigationBarsPadding()) {
                HorizontalPager(pager, Modifier.fillMaxSize(), key = { it }) { page ->
                    val data = remember(snapshot, startDate, page, weeks.first, prefs.showOtherWeekCourses) {
                        displayWeekSchedule(snapshot, startDate, page + weeks.first, prefs.showOtherWeekCourses)
                    }
                    Box(Modifier.fillMaxSize().padding(horizontal = 8.dp, vertical = 4.dp)) {
                        WeekGrid(data, snapshot.timeGrid, today, minutes, showWeekend(data.days.map { it.date }), Modifier.fillMaxSize()) { day, courses ->
                            pickedDate = day; picked = courses
                        }
                        if (data.days.all { it.groups.isEmpty() }) {
                            KomaText("本周暂无课程", Modifier.align(Alignment.Center).padding(bottom = 24.dp),
                                size = 13, color = c.ink3)
                        }
                    }
                }
            }
        }
        if (currentWeek in weeks && week != currentWeek) {
            val shape = RoundedCornerShape(99.dp)
            Row(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 80.dp)
                .shadow(14.dp, shape, ambientColor = c.accent.copy(alpha = .22f), spotColor = c.accent.copy(alpha = .28f))
                .background(c.accent, shape).border(1.dp, Color.White.copy(alpha = .12f), shape).clip(shape)
                .semantics { contentDescription = "回到本周" }
                .dockPress { goTo(currentWeek) }.padding(horizontal = 14.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                KomaIcon(KomaGlyph.Location, null, Modifier.size(13.dp), Color.White)
                KomaText("回本周", size = 11, weight = FontWeight.Bold, color = Color.White)
            }
        }
        WeekSelector(selector, snapshot, startDate, week, today, { selector = false; goTo(it) }, { selector = false })
        CourseDrawer(picked, pickedDate, backdrop) { picked = emptyList() }
    }
}
