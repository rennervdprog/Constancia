package app.constancia.domain

import app.constancia.model.Checkin
import app.constancia.model.CheckinStatus
import app.constancia.model.DiaryEntry
import app.constancia.model.FrequencyType
import app.constancia.model.Habit
import app.constancia.model.TaskItem
import app.constancia.model.habitActiveFrom
import app.constancia.model.isoDayNumberCompat
import app.constancia.model.toLocalDate
import app.constancia.model.toYmd
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/**
 * Lógica pura do diário turbinado (100% testável, sem Compose):
 * perguntas do dia, sequência de escrita, etiquetas, calendário de humor
 * e o cartão Padrões (diário × hábitos, calculado dos dados reais).
 */

val DIARY_TAGS = listOf(
    "Trabalho", "Família", "Treino", "Estudo",
    "Praia", "Estresse", "Descanso", "Saúde",
)

val DIARY_PROMPTS = listOf(
    "Qual foi o melhor momento de hoje, por menor que seja?",
    "O que você fez hoje que o você de um ano atrás agradeceria?",
    "O que pesou hoje — e o que ajudou a carregar?",
    "Se hoje tivesse um título de capítulo, qual seria?",
    "Do que você quer mais amanhã? E do que quer menos?",
)

val MOOD_LABELS = listOf("Péssimo", "Ruim", "Ok", "Bom", "Ótimo")

/** Cores do humor 1..5 (protótipo final: escala própria, NÃO a cor da marca). */
val MOOD_COLORS_HEX = listOf(0xFFD64541, 0xFFE07B2A, 0xFFE9C46A, 0xFF43A673, 0xFF0B7A55)

val ENERGY_LABELS = listOf("", "Esgotado", "Baixa", "Normal", "Boa", "A mil")

/** Índice da pergunta do dia: gira pelo dia do mês (igual ao protótipo). */
fun promptIndexFor(date: LocalDate): Int = date.dayOfMonth % DIARY_PROMPTS.size

fun promptFor(date: LocalDate): String = DIARY_PROMPTS[promptIndexFor(date)]

fun nextPromptIndex(current: Int): Int = (current + 1) % DIARY_PROMPTS.size

/**
 * Sequência de dias seguidos escrevendo no diário. Se hoje ainda não tem
 * registro, a sequência pode vir de ontem (igual ao protótipo).
 */
fun diaryStreak(entryDates: Set<String>, today: LocalDate): Int {
    var cursor = if (entryDates.contains(today.toYmd())) {
        today
    } else {
        today.minus(DatePeriod(days = 1))
    }
    var streak = 0
    var guard = 0
    while (guard++ < 3700 && entryDates.contains(cursor.toYmd())) {
        streak++
        cursor = cursor.minus(DatePeriod(days = 1))
    }
    return streak
}

/** Rótulo de um dia no histórico/detalhe: "Hoje", "Ontem" ou "Segunda, 12 de out". */
fun diaryDayLabel(date: LocalDate, today: LocalDate): String = when (date) {
    today -> "Hoje"
    today.minus(DatePeriod(days = 1)) -> "Ontem"
    else -> {
        val wd = DOW_FULL[appDayIndex(date)]
        val capitalized = wd.replaceFirstChar { it.uppercase() }
        "$capitalized, ${date.dayOfMonth} de ${MONTHS[date.monthNumber - 1]}"
    }
}

private fun appDayIndex(date: LocalDate): Int {
    // DOW_FULL é indexado 0=domingo..6=sábado (convenção do app).
    val iso = date.isoDayNumberCompat()
    return if (iso == 7) 0 else iso
}

/** Busca nos registros: casa com o texto, as etiquetas e o rótulo do dia. */
fun diaryMatchesQuery(entry: DiaryEntry, query: String, today: LocalDate): Boolean {
    val q = query.trim().lowercase()
    if (q.isEmpty()) return true
    val hay = (
        entry.note + " " + entry.tags.joinToString(" ") + " " +
            diaryDayLabel(entry.date.toLocalDate(), today)
        ).lowercase()
    return hay.contains(q)
}

// ---------------------------------------------------------------------------
// Cartão Padrões: humor com/sem o hábito mais presente nos dias registrados
// ---------------------------------------------------------------------------

data class DiaryPattern(
    val habit: Habit,
    val avgWith: Double,
    val avgWithout: Double,
    val countWith: Int,
    val countWithout: Int,
    val totalEntries: Int,
) {
    /** Título do cartão (textos do protótipo, com o nome do hábito no lugar de "treino"). */
    val headline: String
        get() {
            val diff = avgWith - avgWithout
            val name = habit.name.lowercase()
            return when {
                diff > 0.3 -> "Seu humor sobe nos dias de $name"
                diff < -0.3 -> "Seu humor cai nos dias de $name"
                else -> "${habit.name} e humor andam juntos por aqui"
            }
        }
}

/**
 * Escolhe o hábito com mais dias feitos entre os dias que têm registro de
 * humor e compara a média de humor com/sem ele. Só retorna resultado com
 * pelo menos 2 registros em cada grupo (regra do protótipo).
 */
fun computeDiaryPattern(
    entries: List<DiaryEntry>,
    habits: List<Habit>,
    checkins: List<Checkin>,
): DiaryPattern? {
    val moodEntries = entries.filter { it.mood != null }
    if (moodEntries.size < 4 || habits.isEmpty()) return null
    var best: DiaryPattern? = null
    var bestScore = -1
    for (habit in habits) {
        val doneDates = doneDatesFor(habit, donePairs(checkins.filter { it.habitId == habit.id }))
        val with = moodEntries.filter { doneDates.contains(it.date) }
        val without = moodEntries.filter { !doneDates.contains(it.date) }
        if (with.size < 2 || without.size < 2) continue
        // Pontuação: prioriza quem tem mais dias "com" e grupos equilibrados.
        val score = with.size * 10 + minOf(with.size, without.size)
        if (score > bestScore) {
            bestScore = score
            best = DiaryPattern(
                habit = habit,
                avgWith = with.map { it.mood ?: 0 }.average(),
                avgWithout = without.map { it.mood ?: 0 }.average(),
                countWith = with.size,
                countWithout = without.size,
                totalEntries = moodEntries.size,
            )
        }
    }
    return best
}

// ---------------------------------------------------------------------------
// Semana (cartão "Sua semana" da tela Hoje) e mapa de calor (aba Hábitos)
// ---------------------------------------------------------------------------

/**
 * Fração de conclusão de cada dia da semana atual (segunda..domingo),
 * com EXATAMENTE a mesma definição do anel da Hoje (B8, auditoria
 * 2026-12-12): hábitos visíveis no dia (devidos ou "sempre no Hoje",
 * nunca pausados) feitos + tarefas do fluxo do dia feitas + diário
 * registrado, sobre esse total (o diário sempre conta 1). Antes a
 * pílula media só hábitos devidos e podia pintar "dia fechado" com
 * tarefa/diário pendentes — ou o contrário. -1.0 = dia futuro.
 */
fun weekFractions(
    habits: List<Habit>,
    checkins: List<Checkin>,
    today: LocalDate,
    tasks: List<TaskItem> = emptyList(),
    diaryDates: Set<String> = emptySet(),
    timeZone: kotlinx.datetime.TimeZone = kotlinx.datetime.TimeZone.currentSystemDefault(),
): List<Double> {
    val monday = weekStartOf(today)
    val checkinsByHabit = checkins.groupBy { it.habitId }
    val doneByHabit = habits.associate { h ->
        h.id to doneDatesFor(h, donePairs(checkinsByHabit[h.id].orEmpty()))
    }
    val activeFromByHabit = habits.associate { h ->
        h.id to habitActiveFrom(h.createdAt)
    }
    return (0..6).map { offset ->
        val day = monday.plus(DatePeriod(days = offset))
        if (day > today) {
            -1.0
        } else {
            val visible = habits.filter {
                !it.paused &&
                    (it.showInToday || isDueOn(it, day, activeFromByHabit[it.id]))
            }
            val habitsDone = visible.count {
                doneByHabit[it.id].orEmpty().contains(day.toYmd())
            }
            val flowTasks = dayFlowTasks(tasks, day)
            val tasksDone = flowTasks.count { it.done }
            val diaryDone = if (day.toYmd() in diaryDates) 1 else 0
            val total = visible.size + flowTasks.size + 1
            (habitsDone + tasksDone + diaryDone).toDouble() / total
        }
    }
}

/**
 * Dias PASSADOS da semana atual com pendência não concluída — a base
 * do traço nas pílulas da Hoje (pedido do Renner, 2026-11-07): dia
 * devido de hábito (não feito, não pulado, não perdoado por pausa) ou
 * tarefa com prazo naquele dia ainda aberta. Hábito de meta semanal
 * (WEEKLY_X) nunca marca a semana corrente: a meta dele ainda pode
 * ser batida nos dias seguintes. Hoje e dias futuros nunca entram.
 */
fun weekMissedDays(
    habits: List<Habit>,
    checkins: List<Checkin>,
    tasks: List<TaskItem>,
    today: LocalDate,
    forgivenByHabit: Map<String, Set<String>> = emptyMap(),
): Set<LocalDate> {
    val monday = weekStartOf(today)
    val checkinsByHabit = checkins.groupBy { it.habitId }
    return (0..6).map { monday.plus(DatePeriod(days = it)) }
        .filter { it < today }
        .filter { day ->
            val ymd = day.toYmd()
            val habitMiss = habits.any { h ->
                if (h.frequencyType == FrequencyType.WEEKLY_X) {
                    false
                } else {
                    val hcs = checkinsByHabit[h.id].orEmpty()
                    isDueOn(h, day, habitActiveFrom(h.createdAt)) &&
                        !satisfiedDates(
                            h, doneDatesFor(h, donePairs(hcs)),
                        ).contains(ymd) &&
                        !skippedDatesFor(hcs).contains(ymd) &&
                        !forgivenByHabit[h.id].orEmpty().contains(ymd)
                }
            }
            val taskMiss = tasks.any { t -> !t.done && taskEffDate(t) == ymd }
            habitMiss || taskMiss
        }.toSet()
}

enum class HeatCell { FUTURE, OFF, DONE, PARTIAL, SKIPPED, MISSED }

/**
 * Segunda-feira (início da semana na grade do mapa de calor) da semana
 * de [date]. Recomendação aprovada 2026-12-12: a grade, as bolinhas do
 * cartão e o "X de Y" da meta semanal usam a MESMA janela seg–dom
 * (padrão do calendário) — antes a grade era dom–sáb e no domingo as
 * bolinhas discordavam do X de Y lado a lado.
 */
fun heatGridStart(today: LocalDate, weeks: Int = 18): LocalDate {
    // isoDayNumber: 1=seg..7=dom. Segunda da semana atual = hoje - (iso - 1).
    val daysSinceMonday = today.isoDayNumberCompat() - 1
    return today.minus(DatePeriod(days = daysSinceMonday + (weeks - 1) * 7))
}

/**
 * Grade do mapa de calor: [weeks] colunas (semanas, começando na
 * segunda), 7 linhas (seg..dom). Estado de cada dia: futuro, não
 * devido (off), feito, parcial (progresso sem bater a meta), pulado
 * (item 4) ou devido-não-feito.
 */
fun heatGrid(
    habit: Habit,
    checkins: List<Checkin>,
    today: LocalDate,
    weeks: Int = 18,
): List<List<HeatCell>> {
    val start = heatGridStart(today, weeks)
    val doneDates = doneDatesFor(habit, donePairs(checkins))
    val skippedDates = skippedDatesFor(checkins)
    val progressDates = checkins
        .filter { it.status == CheckinStatus.DONE && it.quantity > 0.0 }
        .map { it.date }.toSet()
    val activeFrom = habitActiveFrom(habit.createdAt)
    return (0 until weeks).map { col ->
        (0..6).map { row ->
            val day = start.plus(DatePeriod(days = col * 7 + row))
            val ymd = day.toYmd()
            when {
                day > today -> HeatCell.FUTURE
                // M2 (varredura 2026-10-30): o fato registrado vem
                // ANTES do "era devido?" — pausar o hábito hoje não
                // apaga o histórico (isDueOn responde false para tudo
                // enquanto pausado e as 18 semanas viravam OFF).
                doneDates.contains(ymd) -> HeatCell.DONE
                skippedDates.contains(ymd) -> HeatCell.SKIPPED
                progressDates.contains(ymd) -> HeatCell.PARTIAL
                !isDueOn(habit, day, activeFrom) -> HeatCell.OFF
                else -> HeatCell.MISSED
            }
        }
    }
}

/**
 * Taxa de conclusão dos últimos 30 dias (0..1) sobre todos os hábitos.
 * O denominador são os dias DEVIDOS de cada hábito (recomendação
 * aprovada 2026-12-12): diário/dias-fixos contam os dias devidos via
 * [isDueOn] (folga e criação respeitadas); WEEKLY_X conta a META
 * semanal por semana seg–dom (limitada aos dias da semana dentro da
 * janela) — antes ele era devido todo dia e um 3×/semana perfeito
 * travava em ~43%.
 */
fun completionRateLast30(
    habits: List<Habit>,
    checkins: List<Checkin>,
    today: LocalDate,
): Double {
    val from = today.minus(DatePeriod(days = 29))
    val checkinsByHabit = checkins.groupBy { it.habitId }
    var due = 0
    var done = 0
    habits.forEach { h ->
        val doneDates = doneDatesFor(
            h, donePairs(checkinsByHabit[h.id].orEmpty()),
        )
        val activeFrom = habitActiveFrom(h.createdAt)
        if (h.frequencyType == FrequencyType.WEEKLY_X && !h.paused &&
            h.weeklyTarget > 0
        ) {
            // Por semana seg–dom: devido = meta limitada aos dias da
            // semana dentro da janela (e a partir da criação); feito =
            // check-ins da semana, no teto do devido (extra não passa
            // de 100%).
            var weekStart = weekStartOf(from)
            while (weekStart <= today) {
                val weekEnd = weekStart.plus(DatePeriod(days = 6))
                var eligible = 0
                var day = maxOf(weekStart, from)
                val lastDay = minOf(weekEnd, today)
                while (day <= lastDay) {
                    if (activeFrom == null || day >= activeFrom) eligible++
                    day = day.plus(DatePeriod(days = 1))
                }
                val weekDue = minOf(h.weeklyTarget, eligible)
                if (weekDue > 0) {
                    val weekDone = doneDates.count { ymd ->
                        val d = ymd.toLocalDate()
                        d >= weekStart && d <= weekEnd && d >= from &&
                            d <= today &&
                            (activeFrom == null || d >= activeFrom)
                    }
                    due += weekDue
                    done += minOf(weekDone, weekDue)
                }
                weekStart = weekStart.plus(DatePeriod(days = 7))
            }
        } else {
            var day = from
            while (day <= today) {
                val ymd = day.toYmd()
                if (doneDates.contains(ymd)) {
                    // M2: dia FEITO conta sempre (devido + feito) — o
                    // flag de pausa atual não apaga o passado da taxa.
                    due++
                    done++
                } else if (isDueOn(h, day, activeFrom)) {
                    due++
                }
                day = day.plus(DatePeriod(days = 1))
            }
        }
    }
    return if (due == 0) 0.0 else done.toDouble() / due
}
