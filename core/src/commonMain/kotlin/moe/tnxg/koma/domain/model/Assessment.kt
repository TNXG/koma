package moe.tnxg.koma.domain.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable

@Serializable
data class Assessment(
    val courseName: String,
    val date: LocalDate,
    val start: Int,
    val end: Int,
    val type: String? = null,
    val title: String? = null,
    val room: String? = null,
    val campus: String? = null,
) {
    val label: String get() = title ?: type ?: "考核"
}
