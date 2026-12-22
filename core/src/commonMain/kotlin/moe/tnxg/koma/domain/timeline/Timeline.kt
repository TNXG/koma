package moe.tnxg.koma.domain.timeline

import kotlinx.datetime.LocalDate
import moe.tnxg.koma.domain.calendar.*
import moe.tnxg.koma.domain.model.TimetableSnapshot

const val MIN_GAP_MINUTES = 40

fun buildTimeline(snapshot: TimetableSnapshot, startDate: String, today: LocalDate, nowMinutes: Int): List<TimelineBlock> {
    val termStart = LocalDate.parse(startDate)
    val out = mutableListOf<TimelineBlock>()
    var nextMarked = false
    val assessmentsByDate = snapshot.assessments.orEmpty().groupBy { it.date }
    val weeks = scheduleWeeks(snapshot, startDate)
    for (offset in (weeks.first - 1) * 7 until weeks.last * 7) {
        val date = addDays(termStart, offset)
        val iso = date.toString()
        val rows = coursesOnDate(snapshot, startDate, date).map { item ->
            val state: RowState
            val pct: Float
            when {
                date < today || date == today && item.end != null && item.end <= nowMinutes -> {
                    state = RowState.Past; pct = 100f
                }
                date == today && item.start != null && item.start <= nowMinutes -> {
                    state = RowState.Now
                    pct = (nowMinutes - item.start) * 100f / ((item.end ?: item.start) - item.start).coerceAtLeast(1)
                }
                date == today && !nextMarked -> { nextMarked = true; state = RowState.Next; pct = 0f }
                else -> { state = RowState.Later; pct = 0f }
            }
            CourseRow(item.course, item.start, item.end, state, pct)
        }
        val weekday = isoWeekday(date)
        val week = weeks.first + (offset - (weeks.first - 1) * 7) / 7
        val assessments = assessmentsByDate[date].orEmpty()
        if (weekday == 1) out += WeekBlock(iso, week, week in 1..snapshot.semester.totalWeeks)
        if (rows.isNotEmpty() || assessments.isNotEmpty() || weekday == 1) {
            val diff = daysBetween(today, date)
            val relative = listOf("今天", "明天", "后天").getOrNull(diff)
            val stops = if (assessments.isEmpty()) rows else (rows + assessments.map(::AssessmentStop))
                .sortedBy { it.startMinute() ?: Int.MAX_VALUE }
            out += DayBlock(iso, date, relative, week, withGaps(stops, date, today, nowMinutes), rows)
        } else {
            val previous = out.lastOrNull()
            if (previous is FreeBlock && isoWeekday(previous.end) != 7) {
                out[out.lastIndex] = previous.copy(end = date, days = previous.days + 1)
            } else out += FreeBlock(iso, date, date, if (weekday >= 6) "周末" else "无课", 1)
        }
    }
    return out
}

private fun Stop.startMinute(): Int? = when (this) {
    is CourseRow -> start
    is AssessmentStop -> assessment.start
    is GapStop -> start
}

private fun withGaps(rows: List<Stop>, date: LocalDate, today: LocalDate, now: Int): List<Stop> = buildList {
    var previousEnd: Int? = null
    rows.forEach { row ->
        val end = previousEnd
        val start = row.startMinute()
        if (end != null && start != null && start - end >= MIN_GAP_MINUTES) {
            val state = when {
                date < today || date == today && start <= now -> RowState.Past
                date == today && end <= now -> RowState.Now
                else -> RowState.Later
            }
            add(GapStop(end, start, start - end, state))
        }
        add(row)
        val rowEnd = when (row) {
            is CourseRow -> row.end
            is AssessmentStop -> row.assessment.end
            is GapStop -> row.end
        }
        previousEnd = rowEnd?.let { maxOf(it, end ?: it) }
    }
}

fun blockAnchors(blocks: List<TimelineBlock>): Map<String, String> = buildMap {
    blocks.forEach { block ->
        when (block) {
            is DayBlock -> put(block.anchor, block.anchor)
            is FreeBlock -> repeat(block.days) { put(addDays(block.start, it).toString(), block.anchor) }
            is WeekBlock -> Unit
        }
    }
}

fun countCoursesByDay(blocks: List<TimelineBlock>): Map<String, Int> = blocks.filterIsInstance<DayBlock>()
    .associate { it.anchor to it.courses.size }

fun describeDay(snapshot: TimetableSnapshot, startDate: String, date: LocalDate, today: LocalDate, nowMinutes: Int): DaySummary {
    val start = LocalDate.parse(startDate)
    val week = weekIndex(startDate, date)
    val assessments = snapshot.assessments.orEmpty().count { it.date == date }
    val assessmentLabel = "$assessments 场考核"
    if (week < 1) return DaySummary(listOf(if (assessments > 0) assessmentLabel else "距离开学 ${daysBetween(date, start)} 天"), false)
    if (week > snapshot.semester.totalWeeks) return DaySummary(listOf(if (assessments > 0) assessmentLabel else "学期已结束"), false)
    val rows = coursesOnDate(snapshot, startDate, date)
    val last = when {
        rows.isEmpty() && assessments > 0 -> assessmentLabel
        rows.isEmpty() -> "无课"
        date == today -> "${rows.size} 节课，剩 ${rows.count { it.end == null || it.end > nowMinutes }} 节"
        else -> "${rows.size} 节课"
    }
    val summary = if (rows.isNotEmpty() && assessments > 0) "$last · $assessmentLabel" else last
    return DaySummary(listOf("第 $week 周", if (week % 2 == 1) "单周" else "双周", summary),
        rows.isEmpty() && assessments == 0)
}
