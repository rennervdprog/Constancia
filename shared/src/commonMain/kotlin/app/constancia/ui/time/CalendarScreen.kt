package app.constancia.ui.time

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowLeft
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.constancia.AppDeps
import app.constancia.domain.DayState
import app.constancia.domain.MONTHS_PT
import app.constancia.domain.forgivenDates
import app.constancia.domain.monthDayStates
import app.constancia.domain.monthSummary
import app.constancia.model.PauseInterval
import app.constancia.model.isoDayNumberCompat
import app.constancia.model.toLocalDate
import app.constancia.model.toYmd
import app.constancia.model.todayYmd
import app.constancia.theme.constanciaExtra
import app.constancia.ui.common.BackRow
import kotlinx.coroutines.delay
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.minus
import kotlinx.datetime.plus

/**
 * Fase 4 (Pacote Tempo) — Calendário mensal: a grade do mês na
 * linguagem do mapa de calor (fechado = roxo cheio; parcial =
 * lavanda; sem fazer = número riscado, sem vermelho; pulado/descanso
 * = contorno; hoje = borda roxa; futuro = apagado e não abre).
 * Tocar num dia abre a Tela do Dia; tocar em hoje avisa que hoje
 * está na aba Hoje. Não avança além do mês atual.
 */
@Composable
fun CalendarScreen(
    deps: AppDeps,
    modifier: Modifier = Modifier,
    initialMonth: String? = null,
    onConsumedInitialMonth: () -> Unit = {},
    onBack: () -> Unit,
    onOpenDayPage: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    val todayDate = todayYmd().toLocalDate()
    val currentMonth = LocalDate(todayDate.year, todayDate.monthNumber, 1)
    var viewMonth by remember {
        mutableStateOf(initialMonth?.let { parseMonthStart(it) } ?: currentMonth)
    }
    LaunchedEffect(initialMonth) {
        if (initialMonth != null) onConsumedInitialMonth()
    }
    var hint by remember { mutableStateOf<String?>(null) }

    val habits by remember { deps.habits.habitsFlow() }
        .collectAsState(initial = emptyList())
    var pauses by remember {
        mutableStateOf<Map<String, List<PauseInterval>>>(emptyMap())
    }
    LaunchedEffect(Unit) { pauses = deps.habits.allPauseIntervals() }

    val fromYmd = viewMonth.minus(DatePeriod(days = 7)).toYmd()
    val lastDay = viewMonth.plus(DatePeriod(months = 1))
        .minus(DatePeriod(days = 1))
    val checkins by remember(fromYmd, lastDay) {
        deps.checkins.checkinsInRangeFlow(fromYmd, lastDay.toYmd())
    }.collectAsState(initial = emptyList())

    val forgivenByHabit = remember(pauses, todayDate) {
        pauses.mapValues { (_, intervals) ->
            forgivenDates(intervals, todayDate.toYmd())
        }
    }
    val states = remember(habits, checkins, forgivenByHabit, viewMonth, todayDate) {
        monthDayStates(
            habits, checkins, viewMonth.year, viewMonth.monthNumber,
            forgivenByHabit, todayDate,
        )
    }
    val (doneCount, partialCount, missedCount) = monthSummary(states)

    val isCurrentMonth = viewMonth == currentMonth
    LaunchedEffect(hint) {
        if (hint != null) {
            delay(2500)
            hint = null
        }
    }

    val lead = viewMonth.isoDayNumberCompat() - 1 // segunda = 0
    val daysInMonth = viewMonth.plus(DatePeriod(months = 1)).toEpochDays() -
        viewMonth.toEpochDays()
    val totalCells = lead + daysInMonth
    val weeks = (totalCells + 6) / 7

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .testTag("cal_list"),
        contentPadding = PaddingValues(
            start = 20.dp, top = 10.dp, end = 20.dp, bottom = 118.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            BackRow(
                title = "Calendário",
                subtitle = "Toque num dia para abrir a página dele",
                onBack = onBack,
                backTag = "cal_back",
            )
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(scheme.surface)
                        .border(1.dp, extra.lineSoft, CircleShape)
                        .clickable {
                            viewMonth = viewMonth.minus(DatePeriod(months = 1))
                        }
                        .testTag("cal_month_prev"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.KeyboardArrowLeft,
                        contentDescription = "Mês anterior",
                        tint = scheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = MONTHS_PT[viewMonth.monthNumber - 1]
                        .replaceFirstChar { it.uppercase() } +
                        " de ${viewMonth.year}",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    color = scheme.onSurface,
                    modifier = Modifier.testTag("cal_month_title"),
                )
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(scheme.surface)
                        .border(1.dp, extra.lineSoft, CircleShape)
                        .then(if (isCurrentMonth) Modifier.alpha(0.35f) else Modifier)
                        .clickable(enabled = !isCurrentMonth) {
                            viewMonth = viewMonth.plus(DatePeriod(months = 1))
                        }
                        .testTag("cal_month_next"),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.KeyboardArrowRight,
                        contentDescription = "Próximo mês",
                        tint = scheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
        item {
            Text(
                text = if (isCurrentMonth) "Você está no mês atual"
                else "Mês passado — toque num dia para abrir a página dele",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    listOf("SEG", "TER", "QUA", "QUI", "SEX", "SÁB", "DOM")
                        .forEach { label ->
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontWeight = FontWeight.ExtraBold,
                                    letterSpacing = 0.06.em,
                                ),
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                        }
                }
                for (week in 0 until weeks) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        for (col in 0 until 7) {
                            val cellIndex = week * 7 + col
                            val dayOffset = cellIndex - lead
                            if (dayOffset < 0 || dayOffset >= daysInMonth) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f),
                                )
                            } else {
                                val day = viewMonth.plus(
                                    DatePeriod(days = dayOffset),
                                )
                                val state = states[day] ?: DayState.OFF
                                CalendarDayCell(
                                    day = day,
                                    state = state,
                                    isToday = day == todayDate,
                                    onOpenDayPage = onOpenDayPage,
                                    onTodayHint = {
                                        hint = "Hoje já está na aba Hoje"
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (hint != null) {
            item {
                Text(
                    text = hint.orEmpty(),
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    color = scheme.primary,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("cal_today_hint"),
                )
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CalendarLegendItem(
                    swatch = LegendSwatch.Filled,
                    label = "Dia fechado",
                )
                CalendarLegendItem(
                    swatch = LegendSwatch.Partial,
                    label = "Parcial",
                )
                CalendarLegendItem(
                    swatch = LegendSwatch.Skipped,
                    label = "Pulado/descanso",
                )
                CalendarLegendItem(
                    swatch = LegendSwatch.Missed,
                    label = "Sem fazer",
                )
            }
        }
        item {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(scheme.surface)
                    .border(1.dp, extra.lineSoft, RoundedCornerShape(20.dp))
                    .padding(16.dp)
                    .testTag("cal_month_summary"),
            ) {
                Text(
                    text = "Resumo do mês",
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    color = scheme.onSurface,
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "$doneCount " +
                        if (doneCount == 1) "dia fechado" else "dias fechados",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface,
                )
                Text(
                    text = "$partialCount " +
                        if (partialCount == 1) "dia parcial" else "dias parciais",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface,
                )
                Text(
                    text = "$missedCount " +
                        if (missedCount == 1) "dia sem fazer" else "dias sem fazer",
                    style = MaterialTheme.typography.bodyMedium,
                    color = scheme.onSurface,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Pulos e pausas não contam como perda.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }
        }
    }
}

private enum class LegendSwatch { Filled, Partial, Skipped, Missed }

/** "yyyy-MM" -> o dia 1 do mês. */
private fun parseMonthStart(yyyyMm: String): LocalDate =
    LocalDate(
        yyyyMm.substring(0, 4).toInt(),
        yyyyMm.substring(5, 7).toInt(),
        1,
    )

@Composable
private fun CalendarLegendItem(swatch: LegendSwatch, label: String) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(
                    when (swatch) {
                        LegendSwatch.Filled -> scheme.primary
                        LegendSwatch.Partial -> scheme.primaryContainer
                        LegendSwatch.Skipped -> scheme.surface
                        LegendSwatch.Missed -> scheme.surface
                    },
                )
                .then(
                    when (swatch) {
                        LegendSwatch.Skipped ->
                            Modifier.border(1.dp, extra.lineSoft, RoundedCornerShape(4.dp))
                        else -> Modifier
                    },
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (swatch == LegendSwatch.Missed) {
                Box(
                    modifier = Modifier
                        .width(8.dp)
                        .height(1.dp)
                        .background(scheme.onSurfaceVariant),
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RowScope.CalendarDayCell(
    day: LocalDate,
    state: DayState,
    isToday: Boolean,
    onOpenDayPage: (String) -> Unit,
    onTodayHint: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    val ymd = day.toYmd()
    val isFuture = state == DayState.FUTURE
    val shape = RoundedCornerShape(12.dp)
    val bg = when (state) {
        DayState.DONE -> scheme.primary
        DayState.PARTIAL -> scheme.primaryContainer
        else -> Color.Transparent
    }
    val borderColor = when {
        isToday -> scheme.primary
        state == DayState.SKIPPED -> extra.lineSoft
        else -> null
    }
    val numberColor = when (state) {
        DayState.DONE -> scheme.onPrimary
        DayState.PARTIAL -> scheme.primary
        DayState.FUTURE -> scheme.onSurfaceVariant.copy(alpha = 0.35f)
        DayState.OFF -> scheme.onSurfaceVariant
        else -> scheme.onSurface
    }
    Box(
        modifier = Modifier
            .weight(1f)
            .aspectRatio(1f)
            .clip(shape)
            .background(bg)
            .then(
                if (borderColor != null) {
                    Modifier.border(
                        if (isToday) 2.5.dp else 1.dp,
                        borderColor,
                        shape,
                    )
                } else {
                    Modifier
                },
            )
            .then(
                if (isFuture) Modifier
                else Modifier.clickable {
                    if (isToday) onTodayHint() else onOpenDayPage(ymd)
                },
            )
            .testTag("cal_day_$ymd"),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = day.dayOfMonth.toString(),
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.sp,
                    fontWeight = if (isToday || state == DayState.DONE) {
                        FontWeight.ExtraBold
                    } else {
                        FontWeight.SemiBold
                    },
                ),
                color = numberColor,
                textDecoration = if (state == DayState.MISSED) {
                    TextDecoration.LineThrough
                } else {
                    null
                },
            )
            if (state == DayState.PARTIAL) {
                Box(
                    modifier = Modifier
                        .width(14.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(scheme.primary),
                )
            }
        }
    }
}
