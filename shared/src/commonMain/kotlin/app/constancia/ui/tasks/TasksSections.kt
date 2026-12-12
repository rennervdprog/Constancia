package app.constancia.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.constancia.AppDeps
import app.constancia.domain.DOW_SHORT
import app.constancia.domain.MONTHS
import app.constancia.domain.TaskGroupBy
import app.constancia.domain.TaskSortMode
import app.constancia.domain.TaskView
import app.constancia.domain.WEEKDAYS_ISO_PT
import app.constancia.domain.applySort
import app.constancia.domain.dayProgress
import app.constancia.domain.doneTodayTasks
import app.constancia.domain.dueLabel
import app.constancia.domain.entradaTasks
import app.constancia.domain.feitasTasks
import app.constancia.domain.groupByOf
import app.constancia.domain.groupTasks
import app.constancia.domain.laterTasks
import app.constancia.domain.nextTask
import app.constancia.domain.savedViewTasks
import app.constancia.domain.todayTasks
import app.constancia.domain.upcomingGroupTitle
import app.constancia.domain.upcomingGroups
import app.constancia.model.SavedView
import app.constancia.model.Session
import app.constancia.model.TaskItem
import app.constancia.model.TaskList
import app.constancia.model.TaskProject
import app.constancia.model.isoDayNumberCompat
import app.constancia.model.isoToAppDay
import app.constancia.theme.constanciaExtra
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import app.constancia.domain.QuickAddParse
import app.constancia.domain.TaskCounts
import app.constancia.model.CompletionReversal
import app.constancia.model.TaskOccurrence
import kotlinx.coroutines.CoroutineScope


/** "terça" a partir da data (nome do dia sem o "-feira"). */
internal fun weekdayShortPt(date: LocalDate): String =
    WEEKDAYS_ISO_PT[date.isoDayNumberCompat() - 1].substringBefore("-")

/** Lote 4: data pequena do chip da faixa — "qui, 10 de dez" no
 *  amanhã, só "11 de dez" nos demais dias. */
internal fun proxDayDateText(day: LocalDate, isTomorrow: Boolean): String {
    val monthPart = "${day.dayOfMonth} de ${MONTHS[day.monthNumber - 1]}"
    if (!isTomorrow) return monthPart
    val dow = DOW_SHORT[isoToAppDay(day.isoDayNumberCompat()) - 1].lowercase()
    return "$dow, $monthPart"
}

/** Rótulo do grupo de hoje: "Hoje · terça, 20 de out". */
internal fun todayGroupLabel(today: LocalDate): String =
    "Hoje · " + weekdayShortPt(today) + ", " + today.dayOfMonth +
        " de " + MONTHS[today.monthNumber - 1]


@Composable
internal fun TaskRowItem(
    task: TaskItem,
    todayDate: LocalDate,
    habitName: String?,
    expanded: Boolean,
    onToggleExpand: () -> Unit,
    deps: AppDeps,
    scope: CoroutineScope,
    onCompleted: (CompletionReversal?) -> Unit,
    onDeleted: (app.constancia.model.TaskDeletion?) -> Unit = {},
    listName: String? = null,
    listColorHex: Long? = null,
) {
    if (task.id.startsWith("hist:")) {
        // R1.1: ocorrência do histórico sem linha viva — registro
        // consolidado, somente leitura (sem ações nem expansão).
        TodoRow(
            task = task,
            today = todayDate,
            habitName = null,
            expanded = false,
            onToggleExpand = {},
            onToggleDone = {},
            onSubtaskToggle = { _, _ -> },
            onMoveToday = {},
            onPostpone = {},
            onDelete = {},
            onReschedule = {},
            actionsEnabled = false,
            listName = listName,
            listColorHex = listColorHex,
        )
        return
    }
    TodoRowWithActions(
        task = task,
        today = todayDate,
        habitName = habitName,
        expanded = expanded,
        onToggleExpand = onToggleExpand,
        deps = deps,
        scope = scope,
        onCompleted = onCompleted,
        onDeleted = onDeleted,
        listName = listName,
        listColorHex = listColorHex,
    )
}

internal fun LazyListScope.tasksSearchResultsSection(
    searchResults: List<TaskItem>,
    rowContent: @Composable (TaskItem) -> Unit,
) {
    item {
        GroupLabel(
            label = "Resultados da busca",
            count = searchResults.size,
        )
    }
    if (searchResults.isEmpty()) {
        item {
            EmptyNote("Nenhuma tarefa encontrada para a busca.")
        }
    } else {
        item {
            RowsCard {
                searchResults.forEachIndexed { index, task ->
                    if (index > 0) RowDivider()
                    rowContent(task)
                }
            }
        }
    }
}

internal fun LazyListScope.tasksSavedViewSection(
    activeView: SavedView,
    tasks: List<TaskItem>,
    sortMode: TaskSortMode,
    todayDate: LocalDate,
    deleteSavedView: (String) -> Unit,
    rowContent: @Composable (TaskItem) -> Unit,
) {
    val viewTasks = applySort(
        savedViewTasks(tasks, activeView, todayDate), sortMode, todayDate,
    )
    val viewGroups = groupTasks(
        viewTasks, groupByOf(activeView.groupBy), todayDate,
    )
    item {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 2.dp, top = 20.dp, end = 2.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(Color(activeView.colorHex)),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = activeView.name,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontSize = 15.sp,
                ),
                modifier = Modifier.weight(1f),
            )
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .clickable { deleteSavedView(activeView.id) }
                    .padding(horizontal = 10.dp, vertical = 5.dp),
            ) {
                Text(
                    text = "Excluir vista",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.constanciaExtra.red,
                )
            }
        }
    }
    if (viewTasks.isEmpty()) {
        item {
            EmptyNote("Nada nesta vista com os filtros atuais.")
        }
    } else {
        viewGroups.forEach { group ->
            if (group.title.isNotBlank()) {
                item(key = "sv-head-" + group.title) {
                    GroupLabel(label = group.title, count = group.tasks.size)
                }
            }
            item(key = "sv-" + group.title + "-" + group.tasks.size) {
                RowsCard {
                    group.tasks.forEachIndexed { index, task ->
                        if (index > 0) RowDivider()
                        rowContent(task)
                    }
                }
            }
        }
    }
}

internal fun LazyListScope.tasksEntradaSection(
    listedTasks: List<TaskItem>,
    sortMode: TaskSortMode,
    groupBy: TaskGroupBy,
    todayDate: LocalDate,
    rowContent: @Composable (TaskItem) -> Unit,
) {
    val list = applySort(entradaTasks(listedTasks), sortMode, todayDate)
    item {
        GroupLabel(
            label = "Caixa de entrada",
            rightText = "captura rápida, organize depois",
        )
    }
    if (list.isEmpty()) {
        item {
            EmptyNote(
                "Caixa vazia: o que você capturar sem data cai aqui, " +
                    "sem pressa.",
            )
        }
    } else if (groupBy == TaskGroupBy.NONE) {
        item {
            RowsCard {
                list.forEachIndexed { index, task ->
                    if (index > 0) RowDivider()
                    rowContent(task)
                }
            }
        }
    } else {
        groupTasks(list, groupBy, todayDate).forEach { group ->
            item(key = "ent-head-" + group.title) {
                GroupLabel(label = group.title, count = group.tasks.size)
            }
            item(key = "ent-" + group.title) {
                RowsCard {
                    group.tasks.forEachIndexed { index, task ->
                        if (index > 0) RowDivider()
                        rowContent(task)
                    }
                }
            }
        }
    }
}

internal fun LazyListScope.tasksHojeSection(
    listedTasks: List<TaskItem>,
    tasks: List<TaskItem>,
    overdueListed: List<TaskItem>,
    sortMode: TaskSortMode,
    groupBy: TaskGroupBy,
    today: String,
    todayDate: LocalDate,
    collapsedSessions: Set<Session>,
    overdueCollapsed: Boolean,
    doneTodayExpanded: Boolean,
    completeTask: (TaskItem) -> Unit,
    postponeTask: (TaskItem) -> Unit,
    rescheduleAllOverdue: () -> Unit,
    toggleOverdueCollapsed: () -> Unit,
    toggleDoneTodayExpanded: () -> Unit,
    toggleSession: (Session) -> Unit,
    rowContent: @Composable (TaskItem) -> Unit,
) {
    val tod = applySort(
        todayTasks(listedTasks, todayDate), sortMode, todayDate,
    )
    val doneT = doneTodayTasks(tasks, todayDate)
    val overdueSorted = applySort(overdueListed, sortMode, todayDate)
    // Lote 1: cartão "Próxima" — a tarefa mais urgente, com
    // Concluir + Adiar sem abrir nada.
    val next = nextTask(tasks, todayDate)
    if (next != null) {
        item(key = "next-task") {
            NextTaskCard(
                task = next,
                today = todayDate,
                onComplete = { completeTask(next) },
                onPostpone = { postponeTask(next) },
            )
        }
    }
    if (overdueListed.isNotEmpty()) {
        // Lote 1: "Ficou para trás" recolhível (sem o banho
        // vermelho da faixa antiga); o botão "Reagendar"
        // empurra todas para hoje (item 1).
        item(key = "overdue-head") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        1.dp,
                        MaterialTheme.constanciaExtra.lineSoft,
                        RoundedCornerShape(16.dp),
                    )
                    .testTag("overdue_section_toggle")
                    .clickable { toggleOverdueCollapsed() }
                    .padding(horizontal = 12.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.constanciaExtra.red,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    text = "Ficou para trás",
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(
                            MaterialTheme.constanciaExtra.redSoft,
                        )
                        .padding(horizontal = 8.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = overdueListed.size.toString(),
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                        ),
                        color = MaterialTheme.constanciaExtra.red,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(99.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(
                            1.dp,
                            MaterialTheme.constanciaExtra.red
                                .copy(alpha = 0.25f),
                            RoundedCornerShape(99.dp),
                        )
                        .testTag("reschedule_overdue")
                        .clickable { rescheduleAllOverdue() }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = "Reagendar",
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                        ),
                        color = MaterialTheme.constanciaExtra.red,
                    )
                }
                Icon(
                    if (overdueCollapsed) Icons.Filled.ExpandMore
                    else Icons.Filled.ExpandLess,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
        if (!overdueCollapsed) {
            item(key = "overdue-rows") {
                Box(modifier = Modifier.padding(top = 8.dp)) {
                    RowsCard {
                        overdueSorted.forEachIndexed { index, task ->
                            if (index > 0) RowDivider()
                            rowContent(task)
                        }
                    }
                }
            }
        }
    }
    if (tod.isEmpty()) {
        item {
            GroupLabel(
                label = todayGroupLabel(todayDate),
                count = 0,
            )
        }
        item {
            EmptyNote("Nada para hoje. Aproveite o respiro — ou adiante algo de amanhã.")
        }
    } else if (groupBy == TaskGroupBy.NONE) {
        item {
            GroupLabel(
                label = todayGroupLabel(todayDate),
                count = tod.size,
            )
        }
        item {
            RowsCard {
                tod.forEachIndexed { index, task ->
                    if (index > 0) RowDivider()
                    rowContent(task)
                }
            }
        }
    } else {
        groupTasks(tod, groupBy, todayDate).forEach { group ->
            // Lote 1: sessões recolhem no toque (só no
            // agrupamento por sessão).
            val groupSession =
                if (groupBy == TaskGroupBy.SESSION) {
                    group.tasks.firstOrNull()?.session
                } else {
                    null
                }
            val sessionCollapsed = groupSession != null &&
                groupSession in collapsedSessions
            item(key = "today-head-" + group.title) {
                if (groupBy == TaskGroupBy.SESSION) {
                    val doneInSession = if (groupSession == null) {
                        0
                    } else {
                        tasks.count {
                            it.done && it.dueDate == today &&
                                it.session == groupSession
                        }
                    }
                    SessionGroupHeader(
                        label = group.title,
                        session = groupSession,
                        doneCount = doneInSession,
                        totalCount = doneInSession + group.tasks.size,
                        collapsed = sessionCollapsed,
                        onToggle = if (groupSession == null) {
                            null
                        } else {
                            { toggleSession(groupSession) }
                        },
                    )
                } else {
                    GroupLabel(
                        label = group.title,
                        count = group.tasks.size,
                    )
                }
            }
            if (!sessionCollapsed) {
                item(key = "today-" + group.title + "-" + group.tasks.size) {
                    RowsCard {
                        group.tasks.forEachIndexed { index, task ->
                            if (index > 0) RowDivider()
                            rowContent(task)
                        }
                    }
                }
            }
        }
    }
    if (doneT.isNotEmpty()) {
        // Feitas hoje recolhidas: a linha resume e expande
        // no toque (redesenho, item 5 do protótipo).
        item {
            Column {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 15.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(MaterialTheme.colorScheme.surface)
                        .border(
                            1.dp,
                            MaterialTheme.constanciaExtra.lineSoft,
                            RoundedCornerShape(16.dp),
                        )
                        .testTag("done_today_toggle")
                        .clickable { toggleDoneTodayExpanded() }
                        .padding(horizontal = 13.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Feitas hoje",
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontSize = 13.5.sp,
                        ),
                    )
                    Spacer(Modifier.width(8.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(
                                MaterialTheme.colorScheme.primaryContainer,
                            )
                            .padding(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text(
                            text = doneT.size.toString(),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                            ),
                            color = MaterialTheme.colorScheme
                                .onPrimaryContainer,
                        )
                    }
                    if (!doneTodayExpanded) {
                        Spacer(Modifier.width(9.dp))
                        Text(
                            text = doneT.first().title,
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.sp,
                            ),
                            color = MaterialTheme.colorScheme
                                .onSurfaceVariant,
                            textDecoration = TextDecoration.LineThrough,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Box(modifier = Modifier.weight(1f))
                    }
                    Icon(
                        if (doneTodayExpanded) {
                            Icons.Filled.ExpandLess
                        } else {
                            Icons.Filled.ExpandMore
                        },
                        contentDescription = if (doneTodayExpanded) {
                            "Recolher feitas de hoje"
                        } else {
                            "Expandir feitas de hoje"
                        },
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp),
                    )
                }
                if (doneTodayExpanded) {
                    Spacer(Modifier.height(8.dp))
                    RowsCard {
                        doneT.forEachIndexed { index, task ->
                            if (index > 0) RowDivider()
                            rowContent(task)
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
internal fun LazyListScope.tasksProximosSection(
    listedTasks: List<TaskItem>,
    sortMode: TaskSortMode,
    todayDate: LocalDate,
    savedViews: List<SavedView>,
    searchOpen: Boolean,
    proxSelectedKey: String?,
    onProxDaySelect: (String) -> Unit,
    listState: LazyListState,
    scope: CoroutineScope,
    rowContent: @Composable (TaskItem) -> Unit,
) {
    val groups = upcomingGroups(listedTasks, todayDate)
    // A2 (auditoria 2026-12-09): o que vence além da janela
    // de 7 dias ganha o grupo "Depois" — antes sumia das
    // quatro visões e só aparecia pela busca.
    val later = laterTasks(listedTasks, todayDate)
    // Lote 4 (faixa de datas): a faixa é o 1º item desta
    // visão na LazyColumn — 5 itens fixos antes dela
    // (cabeçalho, captura, chips de data, seletor de
    // lista, visões) + a linha de vistas salvas e o campo
    // de busca, quando abertos. O cabeçalho de cada dia
    // fica 1 item depois da faixa + 2 itens por grupo
    // anterior (cabeçalho + cartão).
    val proxBaseIndex = 5 +
        (if (savedViews.isNotEmpty()) 1 else 0) +
        (if (searchOpen) 1 else 0)
    fun proxHeadIndex(groupPosition: Int): Int =
        proxBaseIndex + 1 + groupPosition * 2
    val daysWithTasks = groups.map { it.first }.toSet()
    // A faixa fica presa no topo enquanto a lista rola —
    // é ela que leva de um dia ao outro sem voltar ao topo.
    stickyHeader(key = "prox-strip") {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.background)
                .padding(top = 14.dp, bottom = 2.dp),
        ) {
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("prox_strip"),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (offset in 1..6) {
                    val day = todayDate.plus(DatePeriod(days = offset))
                    val hasTasks = day in daysWithTasks
                    item(key = "prox-chip-" + day.toString()) {
                        ProxDayChip(
                            name = if (offset == 1) {
                                "Amanhã"
                            } else {
                                weekdayShortPt(day).replaceFirstChar {
                                    it.uppercase()
                                }
                            },
                            date = proxDayDateText(day, offset == 1),
                            selected = proxSelectedKey == day.toString(),
                            enabled = hasTasks,
                            tag = "prox_day_" + day.toString(),
                            onClick = {
                                onProxDaySelect(day.toString())
                                val groupIndex = groups.indexOfFirst {
                                    it.first == day
                                }
                                if (groupIndex >= 0) {
                                    scope.launch {
                                        listState.scrollToItem(
                                            proxHeadIndex(groupIndex),
                                        )
                                    }
                                }
                            },
                        )
                    }
                }
                if (later.isNotEmpty()) {
                    item(key = "prox-chip-depois") {
                        ProxDayChip(
                            name = "Depois",
                            date = if (later.size == 1) {
                                "1 tarefa"
                            } else {
                                "${later.size} tarefas"
                            },
                            selected = proxSelectedKey == "depois",
                            enabled = true,
                            tag = "prox_day_depois",
                            onClick = {
                                onProxDaySelect("depois")
                                scope.launch {
                                    listState.scrollToItem(
                                        proxHeadIndex(groups.size),
                                    )
                                }
                            },
                        )
                    }
                }
            }
        }
    }
    if (groups.isEmpty() && later.isEmpty()) {
        item {
            GroupLabel(label = "Próximos dias", count = 0)
        }
        item {
            EmptyNote("Sem tarefas nos próximos 7 dias. Planeje a semana na captura acima.")
        }
    } else {
        groups.forEach { (day, dayTasks) ->
            item(key = "prox-head-" + day.toString()) {
                GroupLabel(
                    label = upcomingGroupTitle(day, todayDate),
                    count = dayTasks.size,
                )
            }
            item(key = "prox-" + day.toString()) {
                RowsCard {
                    applySort(dayTasks, sortMode, todayDate)
                        .forEachIndexed { index, task ->
                            if (index > 0) RowDivider()
                            rowContent(task)
                        }
                }
            }
        }
        if (later.isNotEmpty()) {
            item(key = "prox-head-depois") {
                GroupLabel(label = "Depois", count = later.size)
            }
            item(key = "prox-depois") {
                RowsCard {
                    applySort(later, sortMode, todayDate)
                        .forEachIndexed { index, task ->
                            if (index > 0) RowDivider()
                            rowContent(task)
                        }
                }
            }
        }
    }
}

internal fun LazyListScope.tasksFeitasSection(
    tasks: List<TaskItem>,
    history: List<TaskOccurrence>,
    sortMode: TaskSortMode,
    groupBy: TaskGroupBy,
    todayDate: LocalDate,
    lastReversal: CompletionReversal?,
    passesQuickFilters: (TaskItem) -> Boolean,
    undoLastCompletion: () -> Unit,
    rowContent: @Composable (TaskItem) -> Unit,
) {
    // R1.1: feitas vivas + ocorrências órfãs do histórico.
    val list = applySort(
        feitasTasks(tasks, history)
            .filter { passesQuickFilters(it) },
        sortMode, todayDate,
    )
    item {
        GroupLabel(label = "Feitas", count = list.size)
    }
    // R2.2: desfazer a última conclusão, direto da Feitas.
    if (lastReversal != null) {
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(
                        MaterialTheme.colorScheme.primaryContainer,
                    )
                    .testTag("undo_completion")
                    .clickable { undoLastCompletion() }
                    .padding(vertical = 11.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Desfazer conclusão",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme
                        .onPrimaryContainer,
                )
            }
        }
    }
    if (list.isEmpty()) {
        item {
            EmptyNote("Ainda nada por aqui — conclua a primeira tarefa do dia.")
        }
    } else if (groupBy == TaskGroupBy.NONE) {
        item {
            RowsCard {
                list.forEachIndexed { index, task ->
                    if (index > 0) RowDivider()
                    rowContent(task)
                }
            }
        }
    } else {
        groupTasks(list, groupBy, todayDate).forEach { group ->
            item(key = "done-head-" + group.title) {
                GroupLabel(label = group.title, count = group.tasks.size)
            }
            item(key = "done-" + group.title) {
                RowsCard {
                    group.tasks.forEachIndexed { index, task ->
                        if (index > 0) RowDivider()
                        rowContent(task)
                    }
                }
            }
        }
    }
}

/** Lote 1: cartão "Próxima" — a tarefa mais urgente, com Concluir + Adiar. */
@Composable
internal fun NextTaskCard(
    task: TaskItem,
    today: LocalDate,
    onComplete: () -> Unit,
    onPostpone: () -> Unit,
) {
    val reason = when {
        task.dueDate != null && task.dueDate < today.toString() -> "ficou para trás"
        task.dueDate == today.toString() -> "para hoje"
        else -> dueLabel(task, today) ?: ""
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 14.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF4B1D96),
                        Color(0xFF38106E),
                        Color(0xFF1E0740),
                    ),
                ),
            )
            .testTag("next_task_card")
            .padding(horizontal = 16.dp, vertical = 14.dp),
    ) {
        Text(
            text = "Próxima",
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.5.sp,
            ),
            color = Color.White.copy(alpha = 0.75f),
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = task.title,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 18.sp,
                fontWeight = FontWeight.ExtraBold,
            ),
            color = Color.White,
            modifier = Modifier.testTag("next_task_title"),
        )
        val meta = listOfNotNull(
            reason.takeIf { it.isNotBlank() },
            task.dueTime,
            task.project.label,
        ).joinToString(" · ")
        if (meta.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = meta,
                style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.5.sp),
                color = Color.White.copy(alpha = 0.8f),
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.White)
                    .testTag("next_complete")
                    .clickable(onClick = onComplete)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "Concluir",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    color = Color(0xFF4B1D96),
                )
            }
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(99.dp))
                    .background(Color.White.copy(alpha = 0.16f))
                    .border(
                        1.dp,
                        Color.White.copy(alpha = 0.45f),
                        RoundedCornerShape(99.dp),
                    )
                    .testTag("next_postpone")
                    .clickable(onClick = onPostpone)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            ) {
                Text(
                    text = "Adiar p/ amanhã",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    color = Color.White,
                )
            }
        }
    }
}

/** Cabeçalho de sessão da visão Hoje (mesmas cores/ícones da aba Hoje). */
@Composable
internal fun SessionGroupHeader(
    label: String,
    session: Session?,
    doneCount: Int,
    totalCount: Int,
    collapsed: Boolean = false,
    onToggle: (() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    val (tile, tint, icon) = when (session) {
        Session.MANHA -> Triple(extra.tintAmber, extra.amberStrong, Icons.Filled.WbSunny)
        Session.TARDE -> Triple(extra.tintFlame, scheme.secondary, Icons.Filled.WbSunny)
        Session.NOITE -> Triple(extra.tintSun, scheme.primary, Icons.Filled.NightsStay)
        null -> Triple(extra.pageChip, extra.ink3, Icons.Filled.Schedule)
    }
    val range = when (session) {
        Session.MANHA -> "até 12h"
        Session.TARDE -> "12h – 18h"
        Session.NOITE -> "depois das 18h"
        null -> ""
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(
                if (onToggle != null) {
                    Modifier
                        .testTag(
                            "session_toggle_" + (session?.name ?: "NONE"),
                        )
                        .clickable(onClick = onToggle)
                } else {
                    Modifier
                },
            )
            .padding(start = 2.dp, top = 20.dp, end = 2.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(28.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(tile),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(15.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge.copy(fontSize = 15.sp),
        )
        if (range.isNotBlank()) {
            Spacer(Modifier.width(6.dp))
            Text(
                text = range,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Box(modifier = Modifier.weight(1f))
        Text(
            text = doneCount.toString() + " de " + totalCount.toString(),
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
            ),
            color = scheme.primary,
        )
        if (onToggle != null) {
            Spacer(Modifier.width(4.dp))
            Icon(
                if (collapsed) Icons.Filled.ExpandMore
                else Icons.Filled.ExpandLess,
                contentDescription = null,
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

/**
 * Lote 4: chip de um dia na faixa dos Próximos — nome em destaque e
 * data pequena, como no mock aprovado. Selecionado = primário; dia
 * sem tarefas = acinzentado e sem ação (não há seção para rolar).
 */
@Composable
internal fun ProxDayChip(
    name: String,
    date: String,
    selected: Boolean,
    enabled: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) {
                    scheme.primary
                } else if (enabled) {
                    scheme.surface
                } else {
                    scheme.surfaceVariant
                },
            )
            .border(
                1.dp,
                if (selected) scheme.primary else scheme.outline,
                RoundedCornerShape(12.dp),
            )
            .alpha(if (enabled) 1f else 0.45f)
            .testTag(tag)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Column {
            Text(
                text = name,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                ),
                color = if (selected) scheme.onPrimary else scheme.onSurface,
            )
            Text(
                text = date,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                ),
                color = if (selected) {
                    scheme.onPrimary.copy(alpha = 0.8f)
                } else {
                    scheme.onSurfaceVariant
                },
            )
        }
    }
}

/**
 * Rótulo de grupo do protótipo: Sora 13/700, contador discreto à
 * direita; variante de perigo com relógio e texto vermelho (Atrasadas).
 */
@Composable
internal fun GroupLabel(
    label: String,
    count: Int? = null,
    danger: Boolean = false,
    rightText: String? = null,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 2.dp, top = 20.dp, end = 2.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (danger) {
            Icon(
                Icons.Filled.Schedule,
                contentDescription = null,
                tint = extra.red,
                modifier = Modifier.size(15.dp),
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.titleLarge.copy(
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
            ),
            color = if (danger) extra.red else scheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        if (rightText != null) {
            Text(
                text = rightText,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
            )
        } else if (count != null) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                ),
                color = scheme.onSurfaceVariant,
            )
        }
    }
}

/** Cartão que agrupa as linhas de uma seção (.rows do protótipo). */
@Composable
internal fun RowsCard(content: @Composable ColumnScope.() -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .shadow(
                elevation = 5.dp,
                shape = RoundedCornerShape(24.dp),
                spotColor = Color(0xFF26104A).copy(alpha = 0.16f),
                ambientColor = Color(0xFF26104A).copy(alpha = 0.16f),
            )
            .clip(RoundedCornerShape(24.dp))
            .background(scheme.surface)
            .border(1.dp, extra.lineSoft, RoundedCornerShape(24.dp)),
        content = content,
    )
}

@Composable
internal fun RowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.constanciaExtra.lineSoft),
    )
}

@Composable
internal fun EmptyNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 2.dp, top = 2.dp, end = 2.dp),
    )
}

