package app.constancia.ui.time

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.constancia.AppDeps
import app.constancia.domain.ENERGY_LABELS
import app.constancia.domain.MOOD_LABELS
import app.constancia.domain.DOW_FULL
import app.constancia.domain.MONTHS_PT
import app.constancia.domain.dayFlowTasks
import app.constancia.domain.dueDateLabel
import app.constancia.domain.fmtQty
import app.constancia.domain.isDueOn
import app.constancia.model.CheckinStatus
import app.constancia.model.GoalType
import app.constancia.model.Habit
import app.constancia.model.HabitStatus
import app.constancia.model.Session
import app.constancia.model.TaskItem
import app.constancia.model.habitActiveFrom
import app.constancia.model.isoDayNumberCompat
import app.constancia.model.isoToAppDay
import app.constancia.model.toLocalDate
import app.constancia.model.todayYmd
import app.constancia.theme.constanciaExtra
import app.constancia.ui.common.BackRow
import app.constancia.ui.common.MoodFace
import app.constancia.ui.common.habitColorOf
import app.constancia.ui.common.habitIcon
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.Instant
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.minus
import kotlinx.datetime.toLocalDateTime

/**
 * Fase 4 (Pacote Tempo) — Tela do Dia: a página de um dia qualquer.
 * Herói com o resumo do dia, hábitos com o estado de cada um naquele
 * dia, tarefas com o status, e o diário. Marcar algo feito num dia
 * passado pede a mesma confirmação dos "dias passados" (sem trava).
 * A Hoje continua composta embaixo; esta tela abre por cima de tudo.
 */
@Composable
fun DayPageScreen(
    deps: AppDeps,
    dateYmd: String,
    onBack: () -> Unit,
    onOpenCalendar: (String) -> Unit,
    onOpenDiary: (String) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    val scope = rememberCoroutineScope()
    val date = dateYmd.toLocalDate()
    val todayDate = todayYmd().toLocalDate()
    val isPast = date < todayDate

    val statuses by remember(dateYmd) { deps.habits.statusForDateFlow(dateYmd) }
        .collectAsState(initial = emptyList())
    val dueStatuses = statuses.filter {
        isDueOn(it.habit, date, habitActiveFrom(it.habit.createdAt))
    }
    val allTasks by remember { deps.tasks.allTasksFlow() }
        .collectAsState(initial = emptyList())
    val dayTasks = dayFlowTasks(allTasks, date)
    val entry by remember(dateYmd) { deps.diary.entryForDateFlow(dateYmd) }
        .collectAsState(initial = null)

    var pastConfirm by remember { mutableStateOf<Pair<String, () -> Unit>?>(null) }

    val doneHabits = dueStatuses.count { it.isDoneToday }
    val doneTasks = dayTasks.count { it.done }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(scheme.background)
            .windowInsetsPadding(WindowInsets.statusBars)
            .testTag("day_page_list"),
        contentPadding = PaddingValues(
            start = 20.dp, top = 10.dp, end = 20.dp, bottom = 118.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            BackRow(
                title = dayPageTitle(date),
                subtitle = relativeLabel(date, todayDate),
                onBack = onBack,
                backTag = "day_page_back",
            )
        }
        if (isPast) {
            item {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(scheme.primaryContainer)
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .testTag("day_page_past_badge"),
                ) {
                    Text(
                        text = "DIA PASSADO",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.ExtraBold,
                            letterSpacing = 0.08.em,
                        ),
                        color = scheme.primary,
                    )
                }
            }
        }
        item {
            DayHero(
                doneHabits = doneHabits,
                totalHabits = dueStatuses.size,
                doneTasks = doneTasks,
                totalTasks = dayTasks.size,
                mood = entry?.mood,
                sleepHours = entry?.sleepHours,
            )
        }
        item {
            DaySectionTitle(
                title = "Hábitos",
                count = if (dueStatuses.isEmpty()) null
                else "$doneHabits de ${dueStatuses.size} feitos",
            )
        }
        item {
            DayCard {
                if (dueStatuses.isEmpty()) {
                    Text(
                        text = "Nenhum hábito devido neste dia.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    dueStatuses.forEachIndexed { index, status ->
                        if (index > 0) HorizontalDivider(color = extra.pageLine)
                        DayHabitRow(
                            status = status,
                            dateYmd = dateYmd,
                            isPast = isPast,
                            onToggle = {
                                val habit = status.habit
                                val isQuantity = habit.goalType == GoalType.QUANTITY
                                val act: () -> Unit = {
                                    scope.launch {
                                        if (isQuantity) {
                                            if (status.isDoneToday) {
                                                deps.checkins.remove(habit.id, dateYmd)
                                            } else {
                                                deps.checkins.setQuantity(
                                                    habit.id, dateYmd,
                                                    habit.targetQuantity,
                                                )
                                            }
                                        } else {
                                            deps.checkins.toggle(habit.id, dateYmd)
                                        }
                                    }
                                }
                                if (!status.isDoneToday && isPast) {
                                    pastConfirm = habit.name to act
                                } else {
                                    act()
                                }
                            },
                            onSkip = {
                                scope.launch { deps.checkins.skip(status.habit.id, dateYmd) }
                            },
                            onUnskip = {
                                scope.launch { deps.checkins.unskip(status.habit.id, dateYmd) }
                            },
                        )
                    }
                }
            }
        }
        item {
            DaySectionTitle(
                title = "Tarefas",
                count = if (dayTasks.isEmpty()) null
                else "$doneTasks de ${dayTasks.size} feitas",
            )
        }
        item {
            DayCard {
                if (dayTasks.isEmpty()) {
                    Text(
                        text = "Nenhuma tarefa neste dia.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                } else {
                    dayTasks.forEachIndexed { index, task ->
                        if (index > 0) HorizontalDivider(color = extra.pageLine)
                        DayTaskRow(
                            task = task,
                            onToggle = {
                                val act: () -> Unit = {
                                    scope.launch {
                                        deps.tasks.setDone(task.id, !task.done)
                                    }
                                }
                                if (!task.done && isPast) {
                                    pastConfirm = task.title to act
                                } else {
                                    act()
                                }
                            },
                        )
                    }
                }
            }
        }
        item {
            DaySectionTitle(title = "Diário", count = null)
        }
        item {
            DayDiaryCard(
                entryNote = entry?.note,
                mood = entry?.mood,
                energy = entry?.energy,
                sleepHours = entry?.sleepHours,
                hasEntry = entry != null,
                onOpenDiary = { onOpenDiary(dateYmd) },
            )
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(onClick = { onOpenCalendar(dateYmd) })
                    .testTag("day_page_month_link")
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = "Ver o mês de ${MONTHS_PT[date.monthNumber - 1]}",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    color = scheme.primary,
                )
                Spacer(Modifier.width(6.dp))
                Icon(
                    Icons.Filled.ArrowForward,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }

    // Confirmação do registro retroativo — o mesmo diálogo da Hoje
    // ("dias passados"): marcar feito num dia passado pede um gesto
    // consciente, sem travar a correção.
    pastConfirm?.let { (label, action) ->
        AlertDialog(
            onDismissRequest = { pastConfirm = null },
            title = { Text("Registrar como feito?") },
            text = {
                val whenText = if (
                    date == todayDate.minus(DatePeriod(days = 1))
                ) {
                    "ontem"
                } else {
                    "em " + dueDateLabel(date, todayDate).lowercase()
                }
                Text(
                    "“" + label + "” ficou sem concluir " + whenText +
                        ". Marcar como feito naquele dia?",
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pastConfirm = null
                        action()
                    },
                    modifier = Modifier.testTag("past_confirm_btn"),
                ) { Text("Registrar") }
            },
            dismissButton = {
                TextButton(onClick = { pastConfirm = null }) {
                    Text("Cancelar")
                }
            },
        )
    }
}

/** Título da página: "Terça, 2 de dezembro". */
private fun dayPageTitle(date: LocalDate): String =
    DOW_FULL[isoToAppDay(date.isoDayNumberCompat()) - 1] + ", " +
        date.dayOfMonth + " de " + MONTHS_PT[date.monthNumber - 1]

/** Posição relativa do dia ("Ontem", "Há 5 dias", "Semana passada"). */
private fun relativeLabel(date: LocalDate, today: LocalDate): String {
    val diff = today.toEpochDays() - date.toEpochDays()
    return when {
        diff < 0 -> "Hoje"
        diff == 0 -> "Hoje"
        diff == 1 -> "Ontem"
        diff == 2 -> "Anteontem"
        diff <= 6 -> "Há $diff dias"
        diff <= 13 -> "Semana passada"
        diff <= 27 -> "Há ${diff / 7} semanas"
        else -> "Há mais de um mês"
    }
}

private fun sessionLabel(session: Session): String = when (session) {
    Session.MANHA -> "Manhã"
    Session.TARDE -> "Tarde"
    Session.NOITE -> "Noite"
}

private fun freqShort(habit: Habit, weekDone: Int): String = when (habit.frequencyType) {
    app.constancia.model.FrequencyType.DAILY -> "todo dia"
    app.constancia.model.FrequencyType.WEEKLY_X ->
        habit.weeklyTarget.toString() + "x por semana"
    app.constancia.model.FrequencyType.DAYS_OF_WEEK -> habit.daysOfWeek
        .mapNotNull {
            listOf("dom", "seg", "ter", "qua", "qui", "sex", "sáb").getOrNull(it - 1)
        }
        .joinToString(", ")
        .ifBlank { "dias fixos" }
}

/** "Feita com atraso" segue a regra dos Relatórios: dia da conclusão (UTC) depois do prazo. */
private fun taskLate(task: TaskItem): Boolean {
    val due = task.dueDate ?: return false
    val doneDay = task.completedAt?.take(10) ?: return false
    return doneDay > due
}

/** "Feita às 09:40" — hora local da conclusão, quando dá para ler. */
private fun completedTimeLabel(task: TaskItem): String? {
    val instant = task.completedAt ?: return null
    val local = runCatching {
        Instant.parse(instant).toLocalDateTime(TimeZone.currentSystemDefault())
    }.getOrNull() ?: return null
    val hh = local.hour.toString().padStart(2, '0')
    val mm = local.minute.toString().padStart(2, '0')
    return "Feita às $hh:$mm"
}

@Composable
private fun DayHero(
    doneHabits: Int,
    totalHabits: Int,
    doneTasks: Int,
    totalTasks: Int,
    mood: Int?,
    sleepHours: Double?,
) {
    val shape = RoundedCornerShape(28.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 18.dp,
                shape = shape,
                spotColor = Color(0xFF2A0A54).copy(alpha = 0.55f),
                ambientColor = Color(0xFF2A0A54).copy(alpha = 0.55f),
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF4B1D96),
                        Color(0xFF38106E),
                        Color(0xFF1E0740),
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(420f, 620f),
                ),
            )
            .testTag("day_page_summary"),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 70.dp, y = (-90).dp)
                .size(250.dp)
                .border(34.dp, Color.White.copy(alpha = 0.07f), CircleShape),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-26).dp, y = 120.dp)
                .size(190.dp)
                .border(26.dp, Color.White.copy(alpha = 0.05f), CircleShape),
        )
        Column(modifier = Modifier.padding(20.dp)) {
            Text(
                text = "RESUMO DO DIA",
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.12.em,
                ),
                color = Color(0xFFC9AFF7),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (totalHabits == 0) "Sem hábitos devidos"
                else "$doneHabits de $totalHabits hábitos feitos",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontSize = 21.sp,
                ),
                color = Color.White,
            )
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                DayHeroChip(
                    text = "$doneTasks de $totalTasks tarefas",
                    modifier = Modifier.weight(1f),
                )
                DayHeroChip(
                    text = if (mood == null) "Sem humor"
                    else "Humor $mood · ${MOOD_LABELS[mood - 1]}",
                    modifier = Modifier.weight(1f),
                )
                DayHeroChip(
                    text = if (sleepHours == null) "Sono não registrado"
                    else "Dormiu ${fmtQty(sleepHours)}h",
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun DayHeroChip(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(999.dp))
            .background(Color.White.copy(alpha = 0.14f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
            ),
            color = Color.White,
            maxLines = 2,
        )
    }
}

@Composable
private fun DaySectionTitle(title: String, count: String?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(
                fontWeight = FontWeight.ExtraBold,
            ),
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (count != null) {
            Text(
                text = count,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun DayCard(content: @Composable ColumnScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.surface)
            .border(
                1.dp,
                MaterialTheme.constanciaExtra.lineSoft,
                RoundedCornerShape(20.dp),
            ),
        content = content,
    )
}

@Composable
private fun DayCheckCircle(
    done: Boolean,
    onToggle: () -> Unit,
    tag: String,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .testTag(tag)
            .background(if (done) scheme.primary else Color.Transparent)
            .then(
                if (done) Modifier
                else Modifier.border(2.5.dp, extra.checkBorder, CircleShape),
            )
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center,
    ) {
        if (done) {
            Icon(
                Icons.Filled.Check,
                contentDescription = "Concluído",
                tint = scheme.onPrimary,
                modifier = Modifier.size(17.dp),
            )
        }
    }
}

@Composable
private fun DayHabitRow(
    status: HabitStatus,
    dateYmd: String,
    isPast: Boolean,
    onToggle: () -> Unit,
    onSkip: () -> Unit,
    onUnskip: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    val habit = status.habit
    val habitColor = habitColorOf(habit.color)
    val isQuantity = habit.goalType == GoalType.QUANTITY
    val currentQty = status.todayCheckin?.quantity ?: 0.0
    val skipped = status.todayCheckin?.status == CheckinStatus.SKIPPED
    val missedLabel: String? = when {
        status.isDoneToday || skipped -> null
        status.todayCheckin != null -> "Não concluído"
        isPast -> "Não feito"
        else -> null
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 15.dp, vertical = 13.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(habitColor.copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    habitIcon(habit.icon),
                    contentDescription = null,
                    tint = habitColor,
                    modifier = Modifier.size(21.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = habit.name,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = if (status.isDoneToday) {
                        scheme.onSurfaceVariant
                    } else {
                        scheme.onSurface
                    },
                    textDecoration = if (status.isDoneToday) {
                        TextDecoration.LineThrough
                    } else {
                        null
                    },
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = sessionLabel(habit.session) + " · " +
                            freqShort(habit, status.weekDone),
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontSize = 12.sp,
                        ),
                        color = scheme.onSurfaceVariant,
                    )
                    if (isQuantity && currentQty > 0.0) {
                        Text(
                            text = " · ${fmtQty(currentQty)} / " +
                                "${fmtQty(habit.targetQuantity)}" +
                                habit.quantityUnit,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                            ),
                            color = scheme.secondary,
                        )
                    }
                    if (missedLabel != null) {
                        Text(
                            text = " · $missedLabel",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                            ),
                            color = extra.red,
                        )
                    }
                }
            }
            if (!skipped) {
                DayCheckCircle(
                    done = status.isDoneToday,
                    onToggle = onToggle,
                    tag = "day_habit_check",
                )
            }
        }
        if (skipped) {
            Column(modifier = Modifier.padding(start = 54.dp, top = 9.dp)) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(999.dp))
                        .background(scheme.surfaceVariant)
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = "Pulado naquele dia — sequência protegida",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontWeight = FontWeight.Bold,
                        ),
                        color = scheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "Desfazer",
                    style = MaterialTheme.typography.labelLarge,
                    color = scheme.primary,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onUnskip)
                        .padding(4.dp),
                )
            }
        } else if (!status.isDoneToday) {
            Row(
                modifier = Modifier.padding(start = 54.dp, top = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Pular o dia",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onSkip)
                        .padding(4.dp),
                )
            }
        }
    }
}

@Composable
private fun DayTaskRow(
    task: TaskItem,
    onToggle: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    val late = task.done && taskLate(task)
    val statusText = when {
        !task.done -> "Não feita"
        late -> "Feita com atraso"
        else -> "Feita"
    }
    val statusColor = when {
        !task.done -> scheme.onSurfaceVariant
        late -> extra.amberStrong
        else -> extra.greenStrong
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 15.dp, vertical = 13.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 14.5.sp,
                        fontWeight = FontWeight.Bold,
                    ),
                    color = if (task.done) scheme.onSurfaceVariant else scheme.onSurface,
                    textDecoration = if (task.done) {
                        TextDecoration.LineThrough
                    } else {
                        null
                    },
                )
                val meta = buildList {
                    task.dueTime?.let { add(it) }
                    add(task.project.label)
                    if (task.done) completedTimeLabel(task)?.let { add(it) }
                }.joinToString(" · ")
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                    ),
                    color = scheme.onSurfaceVariant,
                )
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.sp,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    color = statusColor,
                )
            }
            DayCheckCircle(
                done = task.done,
                onToggle = onToggle,
                tag = "day_task_check",
            )
        }
    }
}

@Composable
private fun DayDiaryCard(
    entryNote: String?,
    mood: Int?,
    energy: Int?,
    sleepHours: Double?,
    hasEntry: Boolean,
    onOpenDiary: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(scheme.surface)
            .border(
                1.dp,
                extra.lineSoft,
                RoundedCornerShape(20.dp),
            )
            .clickable(onClick = onOpenDiary)
            .padding(16.dp),
    ) {
        if (!hasEntry) {
            Text(
                text = "Nada registrado neste dia.",
                style = MaterialTheme.typography.bodyMedium,
                color = scheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(10.dp))
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(999.dp))
                    .background(scheme.primary)
                    .padding(horizontal = 16.dp, vertical = 9.dp)
                    .testTag("day_page_diary_cta"),
            ) {
                Text(
                    text = "Registrar o dia",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Bold,
                    ),
                    color = scheme.onPrimary,
                )
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (mood != null) {
                    MoodFace(
                        mood = mood,
                        size = 38.dp,
                    )
                    Spacer(Modifier.width(10.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    if (!entryNote.isNullOrBlank()) {
                        Text(
                            text = entryNote,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurface,
                        )
                        Spacer(Modifier.height(8.dp))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (mood != null) {
                            DayPill("Humor $mood · ${MOOD_LABELS[mood - 1]}")
                        }
                        if (energy != null && energy > 0) {
                            DayPill("Energia ${ENERGY_LABELS[energy]}")
                        }
                        if (sleepHours != null) {
                            DayPill("${fmtQty(sleepHours)}h de sono")
                        }
                    }
                }
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = "Editar diário",
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Composable
private fun DayPill(text: String) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(scheme.surfaceVariant)
            .padding(horizontal = 10.dp, vertical = 5.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
            ),
            color = scheme.onSurfaceVariant,
        )
    }
}
