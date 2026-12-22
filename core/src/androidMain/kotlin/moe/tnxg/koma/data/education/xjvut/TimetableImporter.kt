package moe.tnxg.koma.data.education.xjvut

import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlin.time.Clock
import kotlinx.datetime.LocalDate
import moe.tnxg.koma.domain.calendar.today
import kotlinx.serialization.json.*
import moe.tnxg.koma.data.education.cas.termFromIndex
import moe.tnxg.koma.data.education.http.EduHttp
import moe.tnxg.koma.data.education.zhengfang.*
import moe.tnxg.koma.domain.model.*
import okhttp3.FormBody

internal class TimetableImporter(private val http: EduHttp) {
    private class WeekCourses(val rows: List<JsonElement>, val student: String?)
    private val assessments = AssessmentImporter(http)
    var diagnostics: List<Diagnostic> = emptyList()
        private set

    suspend fun fetch(): TimetableSnapshot {
        val page = http.follow(Endpoints.SSO)
        if (!Endpoints.isIndex(page.url)) throw IOException("课表获取失败，请重新登录")
        val date = today()
        var term = termFromIndex(page.text) ?: guessTerm(date)
        var weeks = optionalJson(Endpoints.WEEKS, term)
        var meta = zfTermWeeks(weeks) ?: throw IOException("教务周次表无效，无法确定开学日期，请稍后重新导入")
        // Zhengfang can switch its default before the previous term's exams finish.
        if (LocalDate.parse(meta.startDate) > date) {
            val previous = term.previousSemester()
                ?: throw IOException("下学期尚未开始，暂时无法确定本学期")
            val previousWeeks = optionalJson(Endpoints.WEEKS, previous)
            val previousMeta = zfTermWeeks(previousWeeks)?.takeIf { LocalDate.parse(it.startDate) <= date }
                ?: throw IOException("下学期尚未开始，暂时无法获取本学期课表")
            term = previous
            weeks = previousWeeks
            meta = previousMeta
        }
        val numbers = (weeks as JsonArray).map { week ->
            val number = (week as? JsonObject)?.get("zs")?.jsonPrimitive?.contentOrNull
                ?: throw IOException("教务周次表无效")
            if (!Regex("^\\d+$").matches(number)) throw IOException("教务周次表无效")
            number
        }
        // Weeks and the optional time grid are independent; fetch them at the same time.
        return coroutineScope {
            val gate = Semaphore(WEEK_CONCURRENCY)
            val examSchedule = async { assessments.fetch(term) }
            val times = async { optionalJson(Endpoints.TIMES, term) }
            val perWeek = numbers.map { number ->
                async { gate.withPermit { fetchWeek(term, number) } }
            }.awaitAll()
            val rows = perWeek.flatMap { it.rows }
            val studentName = perWeek.firstNotNullOfOrNull { it.student }
            val parsed = parseZfWeekly(JsonArray(rows))
            diagnostics = parsed.diagnostics
            // An authenticated timetable can have no classes, including during an exam-only term.
            if (rows.isNotEmpty() && parsed.courses.isEmpty()) throw IOException("教务课程格式无效，暂时无法导入")
            TimetableSnapshot("xjvut", term, Semester(termLabel(term), meta.startDate, meta.totalWeeks),
                zfTimeGrid(times.await()), parsed.courses, studentName, Clock.System.now().toString(), examSchedule.await())
        }
    }

    private suspend fun fetchWeek(term: Term, number: String): WeekCourses {
        val body = FormBody.Builder().add("xnm", term.xnm).add("xqm", term.xqm).add("zs", number)
            .add("kblx", "1").add("doType", "app").build()
        val result = http.call(Endpoints.COURSES, body, ajaxHeaders + ("Referer" to Endpoints.SSO))
        val response = parseJson(result.text) as? JsonObject
            ?: throw IOException("第 $number 周课表获取失败，请重新登录")
        val courses = response["kbList"] as? JsonArray
            ?: throw IOException("第 $number 周课表获取失败，请重新登录")
        val student = ((response["xsxx"] as? JsonObject)?.get("XM") as? JsonPrimitive)?.contentOrNull?.trim()
            ?.takeIf(String::isNotEmpty)
        val rows = courses.map { course ->
            val fields = course as? JsonObject ?: throw IOException("第 $number 周课表格式无效")
            // Actual weekly placement wins over stale semester-level zcd values.
            JsonObject(fields + ("zcd" to JsonPrimitive(number)))
        }
        return WeekCourses(rows, student)
    }

    private suspend fun optionalJson(url: String, term: Term): JsonElement? {
        return try {
            val body = FormBody.Builder().add("xnm", term.xnm).add("xqm", term.xqm).build()
            parseJson(http.call(url, body, ajaxHeaders).text)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: IOException) { null }
    }
    private fun parseJson(text: String): JsonElement? = try { Json.parseToJsonElement(text) }
        catch (_: IllegalArgumentException) { null }
    private val ajaxHeaders = mapOf("X-Requested-With" to "XMLHttpRequest", "Accept" to "application/json, text/javascript, */*; q=0.01")

    private fun Term.previousSemester(): Term? = when (xqm) {
        "12" -> copy(xqm = "3")
        "16" -> copy(xqm = "12")
        "3" -> xnm.toIntOrNull()?.let { Term((it - 1).toString(), "12") }
        else -> null
    }
    private companion object { const val WEEK_CONCURRENCY = 4 }
}
