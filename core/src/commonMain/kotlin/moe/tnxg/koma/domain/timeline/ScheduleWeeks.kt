package moe.tnxg.koma.domain.timeline

import moe.tnxg.koma.domain.calendar.weekIndex
import moe.tnxg.koma.domain.model.TimetableSnapshot

fun scheduleWeeks(snapshot: TimetableSnapshot, startDate: String): IntRange {
    var first = 1
    var last = snapshot.semester.totalWeeks.coerceAtLeast(1)
    for (assessment in snapshot.assessments.orEmpty()) {
        val week = weekIndex(startDate, assessment.date)
        first = minOf(first, week)
        last = maxOf(last, week)
    }
    return first..last
}
