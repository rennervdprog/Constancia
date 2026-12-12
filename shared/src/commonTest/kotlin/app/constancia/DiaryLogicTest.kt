package app.constancia

import app.constancia.domain.HeatCell
import app.constancia.domain.computeDiaryPattern
import app.constancia.domain.diaryDayLabel
import app.constancia.domain.diaryMatchesQuery
import app.constancia.domain.diaryStreak
import app.constancia.domain.heatGrid
import app.constancia.domain.completionRateLast30
import app.constancia.domain.promptFor
import app.constancia.domain.promptIndexFor
import app.constancia.domain.weekFractions
import app.constancia.domain.weekDoneCount
import app.constancia.domain.weekMissedDays
import app.constancia.model.Checkin
import app.constancia.model.CheckinStatus
import app.constancia.model.TaskItem
import app.constancia.model.DiaryEntry
import app.constancia.model.FrequencyType
import app.constancia.model.GoalType
import app.constancia.model.Habit
import app.constancia.model.Session
import kotlinx.datetime.LocalDate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DiaryLogicTest {

    // Quarta-feira, 21 de outubro de 2026.
    private val today = LocalDate(2026, 10, 21)

    private fun habit(id: String = "h1", name: String = "Treino") = Habit(
        id = id,
        name = name,
        icon = "gym",
        color = 1L,
        goalType = GoalType.BINARY,
        targetQuantity = 1.0,
        quantityUnit = "",
        frequencyType = FrequencyType.DAILY,
        daysOfWeek = emptyList(),
        weeklyTarget = 3,
        session = Session.MANHA,
        reminderEnabled = false,
        reminderTime = "",
        paused = false,
        createdAt = "",
        sortOrder = 0,
    )

    private fun entry(date: String, mood: Int?, note: String = "", tags: List<String> = emptyList()) =
        DiaryEntry(id = "e-$date", date = date, mood = mood, note = note, tags = tags)

    private fun checkin(habitId: String, date: String, qty: Double = 1.0) =
        Checkin(id = "c-$habitId-$date", habitId = habitId, date = date, quantity = qty)

    @Test
    fun promptRotatesByDayOfMonth() {
        assertEquals(0, promptIndexFor(LocalDate(2026, 10, 20))) // 20 % 5 = 0
        assertEquals(1, promptIndexFor(LocalDate(2026, 10, 21)))
        assertEquals(
            "Qual foi o melhor momento de hoje, por menor que seja?",
            promptFor(LocalDate(2026, 10, 20)),
        )
    }

    @Test
    fun streakCountsBackFromTodayOrYesterday() {
        val dates = setOf("2026-10-21", "2026-10-20", "2026-10-19", "2026-10-17")
        assertEquals(3, diaryStreak(dates, today))
        // Sem hoje: a sequência de ontem continua valendo.
        assertEquals(2, diaryStreak(setOf("2026-10-20", "2026-10-19"), today))
        // Buraco ontem quebra tudo.
        assertEquals(0, diaryStreak(setOf("2026-10-19"), today))
        assertEquals(0, diaryStreak(emptySet(), today))
    }

    @Test
    fun dayLabels() {
        assertEquals("Hoje", diaryDayLabel(today, today))
        assertEquals("Ontem", diaryDayLabel(LocalDate(2026, 10, 20), today))
        assertEquals("Segunda, 19 de out", diaryDayLabel(LocalDate(2026, 10, 19), today))
    }

    @Test
    fun searchMatchesNoteTagsAndDayLabel() {
        val e = entry("2026-10-19", 4, note = "Dia de praia com a família", tags = listOf("Praia"))
        assertTrue(diaryMatchesQuery(e, "praia", today))
        assertTrue(diaryMatchesQuery(e, "segunda", today))
        assertTrue(diaryMatchesQuery(e, "", today))
        assertTrue(!diaryMatchesQuery(e, "trabalho", today))
    }

    @Test
    fun patternComparesMoodWithAndWithoutHabit() {
        val treino = habit()
        val entries = listOf(
            entry("2026-10-12", 5), entry("2026-10-13", 5), entry("2026-10-14", 4),
            entry("2026-10-15", 2), entry("2026-10-16", 3), entry("2026-10-17", 2),
        )
        val checkins = listOf(
            checkin("h1", "2026-10-12"), checkin("h1", "2026-10-13"), checkin("h1", "2026-10-14"),
        )
        val pattern = computeDiaryPattern(entries, listOf(treino), checkins)
        assertNotNull(pattern)
        assertEquals("Treino", pattern?.habit?.name)
        assertEquals(14.0 / 3, pattern?.avgWith ?: 0.0, 0.001)
        assertEquals(7.0 / 3, pattern?.avgWithout ?: 0.0, 0.001)
        assertEquals("Seu humor sobe nos dias de treino", pattern?.headline)
    }

    @Test
    fun patternNeedsTwoEntriesPerGroup() {
        val treino = habit()
        val entries = listOf(
            entry("2026-10-12", 5), entry("2026-10-13", 3), entry("2026-10-14", 2),
        )
        val checkins = listOf(checkin("h1", "2026-10-12"))
        assertNull(computeDiaryPattern(entries, listOf(treino), checkins))
        assertNull(computeDiaryPattern(emptyList(), listOf(treino), checkins))
    }

    @Test
    fun weekFractionsMarkDonePendingAndFuture() {
        val h = habit()
        // Semana de 19 (seg) a 25 (dom) de outubro; hoje = quarta 21.
        // B8: a pílula usa a mesma conta do anel (hábito + tarefa +
        // diário) — segunda só fecha com os três feitos.
        val checkins = listOf(checkin("h1", "2026-10-19"), checkin("h1", "2026-10-20"))
        val tasks = listOf(
            TaskItem(
                id = "t1", title = "Feita segunda", dueTime = null,
                done = true, date = "2026-10-19", dueDate = "2026-10-19",
                completedAt = "2026-10-19T12:00:00Z",
            ),
        )
        val fractions = weekFractions(
            listOf(h), checkins, today,
            tasks = tasks,
            diaryDates = setOf("2026-10-19"),
        )
        assertEquals(7, fractions.size)
        assertEquals(1.0, fractions[0]) // segunda: hábito+tarefa+diário
        assertEquals(0.5, fractions[1]) // terça: só o hábito (diário falta)
        assertEquals(0.0, fractions[2]) // hoje pendente
        assertEquals(-1.0, fractions[3]) // futuro
        assertEquals(-1.0, fractions[6])
    }

    @Test
    fun weekFractionsCountShowInTodayAndIgnorePaused() {
        // "Sempre no Hoje" entra na conta mesmo fora do dia devido
        // (igual ao anel); pausado nunca entra (B8/B9).
        val always = habit(id = "h2").copy(
            frequencyType = FrequencyType.DAYS_OF_WEEK,
            daysOfWeek = listOf(2), // só segunda (1=dom..7=sáb)
            showInToday = true,
        )
        val paused = habit(id = "h3").copy(paused = true)
        val fractions = weekFractions(
            listOf(always, paused), emptyList(), today,
            diaryDates = setOf("2026-10-21"),
        )
        // Quarta: hábito visível pendente + diário feito = 1 de 2.
        assertEquals(0.5, fractions[2])
    }

    @Test
    fun weekMissedDaysFlagsOnlyPastPendingDays() {
        val h = habit()
        // Seg 19 feita; ter 20 pendente; hoje (21) pendente NÃO entra.
        val checkins = listOf(checkin("h1", "2026-10-19"))
        val missed = weekMissedDays(listOf(h), checkins, emptyList(), today)
        assertEquals(setOf(LocalDate(2026, 10, 20)), missed)
    }

    @Test
    fun weekMissedDaysForgivesSkipAndPause() {
        val h = habit()
        val skipped = Checkin(
            id = "c-skip", habitId = "h1", date = "2026-10-19",
            quantity = 0.0, status = CheckinStatus.SKIPPED,
        )
        // Seg pulada (perdoada); ter perdoada por pausa informada.
        val missed = weekMissedDays(
            listOf(h), listOf(skipped), emptyList(), today,
            forgivenByHabit = mapOf("h1" to setOf("2026-10-20")),
        )
        assertTrue(missed.isEmpty())
    }

    @Test
    fun weekMissedDaysCountsOpenTaskAndIgnoresWeeklyHabit() {
        val weekly = habit(id = "h2").copy(
            frequencyType = FrequencyType.WEEKLY_X, weeklyTarget = 3,
        )
        val task = TaskItem(
            id = "t1", title = "Ligar para o banco", dueTime = null,
            done = false, date = "2026-10-20", dueDate = "2026-10-20",
        )
        // Hábito semanal sem nenhum check-in: a semana ainda corre,
        // nada de traço. A tarefa aberta de terça marca o dia.
        val missed = weekMissedDays(
            listOf(weekly), emptyList(), listOf(task), today,
        )
        assertEquals(setOf(LocalDate(2026, 10, 20)), missed)
        val doneTask = task.copy(done = true)
        assertTrue(
            weekMissedDays(listOf(weekly), emptyList(), listOf(doneTask), today)
                .isEmpty(),
        )
    }

    @Test
    fun heatGridKeepsHistoryWhenHabitPaused() {
        // M2 (varredura): pausar hoje não apaga o que foi feito —
        // a célula de segunda continua DONE mesmo com paused = true.
        val h = habit().copy(paused = true)
        val checkins = listOf(checkin("h1", "2026-10-19"))
        val grid = heatGrid(h, checkins, today)
        val lastWeek = grid.last()
        assertEquals(HeatCell.DONE, lastWeek[0]) // segunda 19 feita (pausado agora)
        assertEquals(HeatCell.OFF, lastWeek[1]) // terça 20: pausado, nada feito
    }

    @Test
    fun completionRateCountsDoneDaysOfPausedHabit() {
        // M2: a taxa de 30 dias conta os dias feitos de um hábito
        // pausado hoje (antes o denominador e o numerador o ignoravam).
        val h = habit().copy(paused = true)
        val checkins = listOf(
            checkin("h1", "2026-10-21"),
            checkin("h1", "2026-10-20"),
        )
        assertEquals(1.0, completionRateLast30(listOf(h), checkins, today))
    }

    @Test
    fun completionRateWeeklyHabitCountsWeeklyTargetNotCalendarDays() {
        // Recomendação aprovada 2026-12-12: hábito 3×/semana feito
        // sempre ≈ 100% (antes travava em ~43%: devido todo dia).
        val h = habit().copy(
            frequencyType = FrequencyType.WEEKLY_X, weeklyTarget = 3,
        )
        val dates = listOf(
            "2026-09-22", "2026-09-23", "2026-09-24",
            "2026-09-28", "2026-09-30", "2026-10-02",
            "2026-10-05", "2026-10-07", "2026-10-09",
            "2026-10-12", "2026-10-14", "2026-10-16",
            "2026-10-19", "2026-10-20", "2026-10-21",
        )
        val checkins = dates.map { checkin("h1", it) }
        assertEquals(1.0, completionRateLast30(listOf(h), checkins, today))
        // Check-in extra além da meta não passa de 100%.
        val extra = checkins + listOf(
            checkin("h1", "2026-09-25"), checkin("h1", "2026-09-26"),
        )
        assertEquals(1.0, completionRateLast30(listOf(h), extra, today))
        // Metade da meta na última semana derruba a taxa.
        val partial = checkins.dropLast(2)
        assertTrue(
            completionRateLast30(listOf(h), partial, today) < 1.0,
        )
    }

    @Test
    fun sundayBelongsToSameWeekInGridAndWeekCount() {
        // Recomendação aprovada 2026-12-12: no domingo, bolinhas e
        // "X de Y" contam a mesma semana seg–dom.
        val h = habit()
        val sunday = LocalDate(2026, 10, 25)
        val checkins = listOf(
            checkin("h1", "2026-10-19"), // segunda
            checkin("h1", "2026-10-25"), // domingo (hoje)
        )
        val lastWeek = heatGrid(h, checkins, sunday).last()
        assertEquals(HeatCell.DONE, lastWeek[0]) // segunda
        assertEquals(HeatCell.DONE, lastWeek[6]) // domingo fecha a semana
        assertEquals(
            2,
            weekDoneCount(
                setOf("2026-10-19", "2026-10-25"), "2026-10-25",
            ),
        )
    }

    @Test
    fun heatGridHas18WeeksAndMarksTodayDone() {
        val h = habit()
        val checkins = listOf(checkin("h1", "2026-10-21"), checkin("h1", "2026-10-19"))
        val grid = heatGrid(h, checkins, today)
        assertEquals(18, grid.size)
        assertTrue(grid.all { it.size == 7 })
        // Última coluna = semana atual seg–dom (seg 19 .. dom 25):
        // seg=índice 0, qua=índice 2 — mesma janela do "X de Y".
        val lastWeek = grid.last()
        assertEquals(HeatCell.DONE, lastWeek[0]) // segunda 19 feita
        assertEquals(HeatCell.MISSED, lastWeek[1]) // terça 20 devida, não feita
        assertEquals(HeatCell.DONE, lastWeek[2]) // hoje feito
        assertEquals(HeatCell.FUTURE, lastWeek[3]) // quinta 22 é futuro
        assertEquals(HeatCell.FUTURE, lastWeek[6]) // domingo 25 fecha a semana
    }
}
