package moe.tnxg.koma.data.education.xjvut

import java.io.IOException
import kotlinx.datetime.LocalDate
import kotlinx.serialization.json.*
import moe.tnxg.koma.data.education.http.EduHttp
import moe.tnxg.koma.domain.model.Assessment
import moe.tnxg.koma.domain.model.Term
import okhttp3.FormBody

internal class AssessmentImporter(private val http: EduHttp) {
    suspend fun fetch(term: Term): List<Assessment>? = try {
        val assessments = linkedSetOf<Assessment>()
        var page = 1
        do {
            val form = FormBody.Builder().add("xnm", term.xnm).add("xqm", term.xqm)
                .add("queryModel.showCount", "15").add("queryModel.currentPage", page.toString())
                .add("queryModel.sortName", "").add("queryModel.sortOrder", "asc")
                .add("_search", "false").build()
            val response = http.call(Endpoints.ASSESSMENTS_QUERY, form,
                mapOf("X-Requested-With" to "XMLHttpRequest", "Referer" to Endpoints.ASSESSMENTS_INDEX))
            val data = Json.parseToJsonElement(response.text) as? JsonObject ?: invalidResponse()
            val rows = data["items"] as? JsonArray ?: invalidResponse()
            val lastPage = data.field("totalPage")?.toIntOrNull()?.takeIf { it >= 0 } ?: invalidResponse()
            if (rows.isEmpty() && page < lastPage) invalidResponse()
            rows.forEach { row ->
                val item = row as? JsonObject ?: invalidResponse()
                if (item.field("xnm")?.let { it != term.xnm } == true ||
                    item.field("xqm")?.let { it != term.xqm } == true) invalidResponse()
                item.assessment()?.let(assessments::add)
            }
            page++
        } while (page <= lastPage)
        assessments.sortedWith(compareBy(Assessment::date, Assessment::start, Assessment::end))
    } catch (_: IOException) {
        null
    } catch (_: IllegalArgumentException) {
        null
    }
}

private fun invalidResponse(): Nothing = throw IOException("考核安排查询未完成")
private fun JsonObject.field(key: String): String? = (get(key) as? JsonPrimitive)?.contentOrNull?.trim()?.takeIf(String::isNotEmpty)
private val assessmentTime = Regex("""(\d{4}-\d{2}-\d{2})\s*\(\s*(\d{1,2}):(\d{2})\s*-\s*(\d{1,2}):(\d{2})\s*\)""")

private fun JsonObject.assessment(): Assessment? {
    val name = field("kcmc") ?: return null
    val time = assessmentTime.matchEntire(field("kssj") ?: return null) ?: return null
    val (dateText, startHour, startMinute, endHour, endMinute) = time.destructured
    val date = try { LocalDate.parse(dateText) } catch (_: IllegalArgumentException) { return null }
    val start = minuteOfDay(startHour, startMinute) ?: return null
    val end = minuteOfDay(endHour, endMinute)?.takeIf { it > start } ?: return null
    return Assessment(name, date, start, end, field("khfs"), field("ksmc"), field("cdmc"), field("cdxqmc"))
}

private fun minuteOfDay(hour: String, minute: String): Int? {
    val h = hour.toInt()
    val m = minute.toInt()
    return if (h in 0..23 && m in 0..59) h * 60 + m else null
}
