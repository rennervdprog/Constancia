package app.constancia.domain

import app.constancia.model.Checkin
import app.constancia.model.Habit
import app.constancia.model.habitActiveFrom
import app.constancia.model.isoDayNumberCompat
import app.constancia.model.toLocalDate
import app.constancia.model.toYmd
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/**
 * Fase 4 (Pacote Tempo) — lógica pura do estado de um dia e das
 * visões de tempo (calendário mensal, ano em pixels). Tudo lê do
 * banco local que já existe; nada de nuvem.
 *
 * O estado do dia segue a linguagem do mapa de calor dos hábitos
 * (DiaryLogic.heatGrid): fechado = todos os devidos feitos; parcial
 * = parte feita; pulado = todos os devidos pulados ou perdoados por
 * pausa; sem fazer = devido e nada feito; sem devido = neutro.
 * Pulos e pausas NUNCA contam como perda.
 */
enum class DayState { FUTURE, OFF, DONE, PARTIAL, SKIPPED, MISSED }

/**
 * Classifica um dia pelos hábitos devidos nele. [checkins] são os
 * check-ins de todos os hábitos (o filtro por hábito é interno);
 * [forgivenByHabit] mapeia habitId -> datas perdoadas por pausa.
 */
fun classifyDay(
    habits: List<Habit>,
    checkins: List<Checkin>,
    date: LocalDate,
    forgivenByHabit: Map<String, Set<String>> = emptyMap(),
    today: LocalDate,
): DayState {
    if (date > today) return DayState.FUTURE
    val ymd = date.toYmd()
    val byHabit = checkins.groupBy { it.habitId }
    val due = habits.filter { isDueOn(it, date, habitActiveFrom(it.createdAt)) }
    if (due.isEmpty()) return DayState.OFF
    var done = 0
    var skipped = 0
    for (h in due) {
        val hcs = byHabit[h.id].orEmpty()
        val doneDates = satisfiedDates(h, doneDatesFor(h, donePairs(hcs)))
        when {
            doneDates.contains(ymd) -> done++
            skippedDatesFor(hcs).contains(ymd) ||
                forgivenByHabit[h.id].orEmpty().contains(ymd) -> skipped++
        }
    }
    return when {
        done == due.size -> DayState.DONE
        done > 0 -> DayState.PARTIAL
        skipped == due.size -> DayState.SKIPPED
        else -> DayState.MISSED
    }
}

/** Estado de cada dia de um mês (só dias <= hoje têm estado real). */
fun monthDayStates(
    habits: List<Habit>,
    checkins: List<Checkin>,
    year: Int,
    month: Int,
    forgivenByHabit: Map<String, Set<String>> = emptyMap(),
    today: LocalDate,
): Map<LocalDate, DayState> {
    val first = LocalDate(year, month, 1)
    val daysInMonth = first.plus(DatePeriod(months = 1)).toEpochDays() -
        first.toEpochDays()
    return (0 until daysInMonth).associate { offset ->
        val day = first.plus(DatePeriod(days = offset))
        day to classifyDay(habits, checkins, day, forgivenByHabit, today)
    }
}

/** Contagem do resumo do mês: (fechados, parciais, sem fazer). */
fun monthSummary(states: Map<LocalDate, DayState>): Triple<Int, Int, Int> {
    var done = 0
    var partial = 0
    var missed = 0
    for (state in states.values) {
        when (state) {
            DayState.DONE -> done++
            DayState.PARTIAL -> partial++
            DayState.MISSED -> missed++
            else -> Unit
        }
    }
    return Triple(done, partial, missed)
}

/**
 * Segunda-feira da semana que contém 1º de janeiro — o início da
 * grade do ano em pixels (colunas = semanas, 7 linhas seg..dom).
 */
fun yearStartMonday(year: Int): LocalDate {
    val jan1 = LocalDate(year, 1, 1)
    val lead = jan1.isoDayNumberCompat() - 1 // seg = 0
    return jan1.minus(DatePeriod(days = lead))
}

/** Melhor mês do ano pelo humor médio (mín. 3 registros; null se nenhum). */
fun bestMoodMonth(moodsByMonth: Map<Int, List<Int>>): Int? {
    var bestMonth: Int? = null
    var bestAvg = 0.0
    for ((month, moods) in moodsByMonth) {
        if (moods.size < 3) continue
        val avg = moods.average()
        if (bestMonth == null || avg > bestAvg) {
            bestMonth = month
            bestAvg = avg
        }
    }
    return bestMonth
}
