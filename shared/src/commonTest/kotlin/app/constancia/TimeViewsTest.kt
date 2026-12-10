package app.constancia

import app.constancia.domain.DayState
import app.constancia.domain.bestMoodMonth
import app.constancia.domain.classifyDay
import app.constancia.domain.monthDayStates
import app.constancia.domain.monthSummary
import app.constancia.domain.yearStartMonday
import app.constancia.model.Checkin
import app.constancia.model.CheckinStatus
import app.constancia.model.FrequencyType
import app.constancia.model.GoalType
import app.constancia.model.Habit
import app.constancia.model.Session
import app.constancia.model.isoDayNumberCompat
import app.constancia.model.toLocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private fun habit(
    id: String = "h1",
    frequencyType: FrequencyType = FrequencyType.DAILY,
    paused: Boolean = false,
    createdAt: String = "2026-01-01T12:00:00Z",
) = Habit(
    id = id,
    name = "Hábito $id",
    icon = "check",
    color = 0L,
    goalType = GoalType.BINARY,
    targetQuantity = 1.0,
    quantityUnit = "",
    frequencyType = frequencyType,
    daysOfWeek = emptyList(),
    weeklyTarget = 3,
    session = Session.MANHA,
    reminderEnabled = false,
    reminderTime = "",
    paused = paused,
    createdAt = createdAt,
    sortOrder = 0,
)

private fun checkin(habitId: String, date: String, status: CheckinStatus = CheckinStatus.DONE) =
    Checkin(id = "$habitId-$date", habitId = habitId, date = date, quantity = 1.0, status = status)

class TimeViewsTest {

    private val today = "2026-12-10".toLocalDate()

    @Test
    fun classifyDay_doneWhenAllDueDone() {
        val h1 = habit("h1")
        val h2 = habit("h2")
        val checkins = listOf(
            checkin("h1", "2026-12-08"),
            checkin("h2", "2026-12-08"),
        )
        assertEquals(
            DayState.DONE,
            classifyDay(listOf(h1, h2), checkins, "2026-12-08".toLocalDate(), today = today),
        )
    }

    @Test
    fun classifyDay_partialWhenSomeDone() {
        val h1 = habit("h1")
        val h2 = habit("h2")
        val checkins = listOf(checkin("h1", "2026-12-08"))
        assertEquals(
            DayState.PARTIAL,
            classifyDay(listOf(h1, h2), checkins, "2026-12-08".toLocalDate(), today = today),
        )
    }

    @Test
    fun classifyDay_missedWhenDueAndNothingDone() {
        val h1 = habit("h1")
        assertEquals(
            DayState.MISSED,
            classifyDay(listOf(h1), emptyList(), "2026-12-08".toLocalDate(), today = today),
        )
    }

    @Test
    fun classifyDay_skippedWhenAllDueSkipped() {
        val h1 = habit("h1")
        val checkins = listOf(checkin("h1", "2026-12-08", CheckinStatus.SKIPPED))
        assertEquals(
            DayState.SKIPPED,
            classifyDay(listOf(h1), checkins, "2026-12-08".toLocalDate(), today = today),
        )
    }

    @Test
    fun classifyDay_skippedWhenAllDueForgivenByPause() {
        val h1 = habit("h1")
        assertEquals(
            DayState.SKIPPED,
            classifyDay(
                listOf(h1), emptyList(), "2026-12-08".toLocalDate(),
                forgivenByHabit = mapOf("h1" to setOf("2026-12-08")),
                today = today,
            ),
        )
    }

    @Test
    fun classifyDay_offWhenNothingDue() {
        // Hábito criado depois do dia: nada devido nele.
        val h1 = habit("h1", createdAt = "2026-12-09T12:00:00Z")
        assertEquals(
            DayState.OFF,
            classifyDay(listOf(h1), emptyList(), "2026-12-08".toLocalDate(), today = today),
        )
    }

    @Test
    fun classifyDay_futureAfterToday() {
        val h1 = habit("h1")
        assertEquals(
            DayState.FUTURE,
            classifyDay(listOf(h1), emptyList(), "2026-12-11".toLocalDate(), today = today),
        )
    }

    @Test
    fun classifyDay_partialBeatsSkippedWhenOneDoneOneSkipped() {
        val h1 = habit("h1")
        val h2 = habit("h2")
        val checkins = listOf(
            checkin("h1", "2026-12-08"),
            checkin("h2", "2026-12-08", CheckinStatus.SKIPPED),
        )
        assertEquals(
            DayState.PARTIAL,
            classifyDay(listOf(h1, h2), checkins, "2026-12-08".toLocalDate(), today = today),
        )
    }

    @Test
    fun monthSummary_countsDonePartialMissed() {
        val states = mapOf(
            "2026-12-01".toLocalDate() to DayState.DONE,
            "2026-12-02".toLocalDate() to DayState.PARTIAL,
            "2026-12-03".toLocalDate() to DayState.DONE,
            "2026-12-04".toLocalDate() to DayState.MISSED,
            "2026-12-05".toLocalDate() to DayState.SKIPPED,
            "2026-12-06".toLocalDate() to DayState.OFF,
            "2026-12-07".toLocalDate() to DayState.FUTURE,
        )
        assertEquals(Triple(2, 1, 1), monthSummary(states))
    }

    @Test
    fun monthDayStates_coversWholeMonth() {
        val h1 = habit("h1")
        val states = monthDayStates(
            listOf(h1), listOf(checkin("h1", "2026-12-01")),
            2026, 12, today = today,
        )
        assertEquals(31, states.size)
        assertEquals(DayState.DONE, states["2026-12-01".toLocalDate()])
        assertEquals(DayState.MISSED, states["2026-12-02".toLocalDate()])
        assertEquals(DayState.FUTURE, states["2026-12-11".toLocalDate()])
    }

    @Test
    fun yearStartMonday_isMondayOfWeekContainingJan1() {
        // 2026-01-01 é quinta: a segunda da semana é 2025-12-29.
        val start = yearStartMonday(2026)
        assertEquals("2025-12-29", start.toString())
        assertEquals(1, start.isoDayNumberCompat())
    }

    @Test
    fun bestMoodMonth_picksHighestAverageWithAtLeastThree() {
        val byMonth = mapOf(
            10 to listOf(5, 5),
            11 to listOf(4, 4, 4),
            12 to listOf(3, 5, 5, 5),
        )
        assertEquals(12, bestMoodMonth(byMonth))
    }

    @Test
    fun bestMoodMonth_nullWhenNoMonthQualifies() {
        assertNull(bestMoodMonth(mapOf(10 to listOf(5, 5), 11 to listOf(4))))
    }
}
