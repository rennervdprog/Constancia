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

/** "terça" a partir da data (nome do dia sem o "-feira"). */
private fun weekdayShortPt(date: LocalDate): String =
    WEEKDAYS_ISO_PT[date.isoDayNumberCompat() - 1].substringBefore("-")

/** Lote 4: data pequena do chip da faixa — "qui, 10 de dez" no
 *  amanhã, só "11 de dez" nos demais dias. */
private fun proxDayDateText(day: LocalDate, isTomorrow: Boolean): String {
    val monthPart = "${day.dayOfMonth} de ${MONTHS[day.monthNumber - 1]}"
    if (!isTomorrow) return monthPart
    val dow = DOW_SHORT[isoToAppDay(day.isoDayNumberCompat()) - 1].lowercase()
    return "$dow, $monthPart"
}

/** Rótulo do grupo de hoje: "Hoje · terça, 20 de out". */
private fun todayGroupLabel(today: LocalDate): String =
    "Hoje · " + weekdayShortPt(today) + ", " + today.dayOfMonth +
        " de " + MONTHS[today.monthNumber - 1]

/**
 * Aba Tarefas (redesenho aprovado): cabeçalho enxuto com busca e
 * ajustes, resumo dinâmico, captura rápida fina e um controle
 * segmentado para as visões. Ordenar, agrupar, modelos, nova vista e a
 * legenda de cores vivem na folha "Ajustes da lista". A visão Hoje
 * destaca as atrasadas numa faixa própria, agrupa as pendências (por
 * sessão, no padrão) e recolhe as Feitas hoje no fim.
 *
 * Estado e ações vivem em [TasksStateHolder] (refatoração de
 * organização, 2026-12-11); aqui fica só o layout.
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun TasksScreen(
    deps: AppDeps,
    modifier: Modifier = Modifier,
    onOpenPaywall: () -> Unit = {},
) {
    val scope = rememberCoroutineScope()
    val currentOnOpenPaywall by rememberUpdatedState(onOpenPaywall)
    val holder = remember {
        TasksStateHolder(deps, scope) { currentOnOpenPaywall() }
    }
    // Lote 4 (faixa de datas nos Próximos): o estado da lista, para
    // rolar até o dia tocado na faixa. É estado de UI e fica aqui; o
    // chip selecionado mora no holder.
    val listState = rememberLazyListState()

    @Composable
    fun rowFor(task: TaskItem) {
        if (task.id.startsWith("hist:")) {
            // R1.1: ocorrência do histórico sem linha viva — registro
            // consolidado, somente leitura (sem ações nem expansão).
            TodoRow(
                task = task,
                today = holder.todayDate,
                habitName = null,
                expanded = false,
                onToggleExpand = {},
                onToggleDone = {},
                onSubtaskToggle = { _, _ -> },
                onMoveToday = {},
                onPostpone = {},
                onCyclePriority = {},
                onDelete = {},
                onReschedule = {},
                actionsEnabled = false,
            )
            return
        }
        TodoRowWithActions(
            task = task,
            today = holder.todayDate,
            habitName = task.habitId?.let { holder.habitNames[it] },
            expanded = holder.expandedId == task.id,
            onToggleExpand = { holder.toggleExpand(task.id) },
            deps = deps,
            scope = scope,
            onCompleted = holder::onTaskCompleted,
        )
    }

    Box(modifier = modifier.fillMaxSize()) {
    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize().testTag("tasks_list"),
        contentPadding = PaddingValues(
            start = 20.dp, top = 10.dp, end = 20.dp, bottom = 118.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(0.dp),
    ) {
        item {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Tarefas",
                        style = MaterialTheme.typography.headlineSmall.copy(
                            fontSize = 24.sp,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    HeaderIconButton(
                        icon = Icons.Filled.Search,
                        contentDescription = if (holder.searchOpen) {
                            "Fechar busca"
                        } else {
                            "Buscar tarefas"
                        },
                        tag = "tasks_search_btn",
                        active = holder.searchOpen,
                        onClick = holder::toggleSearch,
                    )
                    Spacer(Modifier.width(8.dp))
                    HeaderIconButton(
                        icon = Icons.Filled.Tune,
                        contentDescription = "Ajustes da lista",
                        tag = "tasks_filters_btn",
                        active = holder.showFilters,
                        onClick = holder::openFilters,
                        badgeCount = holder.activeQuickFilters,
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = buildAnnotatedString {
                        append(holder.dueTodayCount.toString())
                        append(" para hoje · ")
                        withStyle(
                            SpanStyle(
                                color = if (holder.overdue.isNotEmpty()) {
                                    MaterialTheme.constanciaExtra.red
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontWeight = if (holder.overdue.isNotEmpty()) {
                                    FontWeight.ExtraBold
                                } else {
                                    FontWeight.SemiBold
                                },
                            ),
                        ) {
                            append(holder.overdue.size.toString())
                            append(
                                if (holder.overdue.size == 1) " atrasada" else " atrasadas",
                            )
                        }
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Lote 1: barra de progresso do dia (só na Hoje, sem
                // vista salva — é o fato do dia, não da filtragem).
                if (holder.view == TaskView.HOJE && holder.activeView == null) {
                    val progress = dayProgress(holder.tasks, holder.todayDate)
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = progress.done.toString() + " de " +
                                progress.total.toString() + " feitas hoje",
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        if (progress.total > 0) {
                            Text(
                                text = ((progress.done * 100) / progress.total)
                                    .toString() + "%",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                ),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    Spacer(Modifier.height(5.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(99.dp))
                            .background(MaterialTheme.constanciaExtra.pageChip)
                            .testTag("day_progress"),
                    ) {
                        if (progress.total > 0) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(
                                        progress.done.toFloat() /
                                            progress.total.toFloat(),
                                    )
                                    .fillMaxHeight()
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(13.dp))
            }
        }

        item {
            // Captura rápida em pílula (item 6: com destaque dos
            // trechos reconhecidos e chips de desfazer).
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(
                        1.5.dp,
                        MaterialTheme.colorScheme.outline,
                        RoundedCornerShape(16.dp),
                    )
                    .padding(start = 14.dp, top = 8.dp, end = 8.dp, bottom = 8.dp),
            ) {
                QuickAddField(
                    text = holder.quickText,
                    onTextChange = holder::onQuickTextChange,
                    onAdd = holder::quickAddParsed,
                    today = holder.todayDate,
                    inputTag = "tasks_quick_input",
                    addTag = "tasks_quick_add",
                    placeholder = "Capturar uma tarefa…",
                    customLists = holder.taskLists,
                )
            }
        }

        item {
            // Lote 2: chips de data da captura rápida. O selecionado
            // é o que vale para a próxima captura (no DEFAULT, o que
            // vale é o padrão da visão — Hoje, Amanhã ou Sem data).
            val chipToday = holder.quickDue == QuickDue.TODAY ||
                (holder.quickDue == QuickDue.DEFAULT && holder.view != TaskView.ENTRADA && holder.view != TaskView.PROXIMOS)
            val chipTomorrow = holder.quickDue == QuickDue.TOMORROW ||
                (holder.quickDue == QuickDue.DEFAULT && holder.view == TaskView.PROXIMOS)
            val chipNoDate = holder.quickDue == QuickDue.NODATE ||
                (holder.quickDue == QuickDue.DEFAULT && holder.view == TaskView.ENTRADA)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterOptionChip(
                    label = "Hoje",
                    selected = chipToday,
                    tag = "quick_chip_today",
                    onClick = { holder.onQuickDueChange(QuickDue.TODAY) },
                )
                FilterOptionChip(
                    label = "Amanhã",
                    selected = chipTomorrow,
                    tag = "quick_chip_tomorrow",
                    onClick = { holder.onQuickDueChange(QuickDue.TOMORROW) },
                )
                FilterOptionChip(
                    label = "Sem data",
                    selected = chipNoDate,
                    tag = "quick_chip_nodate",
                    onClick = { holder.onQuickDueChange(QuickDue.NODATE) },
                )
            }
        }

        item {
            // Reorganização (preview aprovado 2026-12-09): a linha
            // rolável de listas virou um seletor só — o nome da lista
            // atual com a contagem; tocar abre a folha com todas as
            // listas e "+ Nova lista".
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp),
                horizontalArrangement = Arrangement.Start,
            ) {
                ListPickerChip(
                    label = if (holder.activeListCount > 0) {
                        "${holder.activeListName} ${holder.activeListCount}"
                    } else {
                        holder.activeListName
                    },
                    onClick = holder::openListSheet,
                )
            }
        }

        item {
            // Uma linha de controle: as quatro visões num segmentado.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 13.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(MaterialTheme.constanciaExtra.pageChip)
                    .padding(4.dp)
                    .testTag("view_chips_row"),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                ViewSegment(
                    label = "Hoje",
                    count = holder.counts.hoje,
                    selected = holder.savedViewId == null && holder.view == TaskView.HOJE,
                    tag = "view_chip_HOJE",
                    onClick = { holder.onViewChange(TaskView.HOJE) },
                    modifier = Modifier.weight(1f),
                )
                ViewSegment(
                    label = "Próximos",
                    count = holder.counts.proximos,
                    selected = holder.savedViewId == null && holder.view == TaskView.PROXIMOS,
                    tag = "view_chip_PROXIMOS",
                    onClick = { holder.onViewChange(TaskView.PROXIMOS) },
                    modifier = Modifier.weight(1f),
                )
                ViewSegment(
                    label = "Entrada",
                    count = holder.counts.entrada,
                    selected = holder.savedViewId == null && holder.view == TaskView.ENTRADA,
                    tag = "view_chip_ENTRADA",
                    onClick = { holder.onViewChange(TaskView.ENTRADA) },
                    modifier = Modifier.weight(1f),
                )
                ViewSegment(
                    label = "Feitas",
                    count = holder.counts.feitas,
                    selected = holder.savedViewId == null && holder.view == TaskView.FEITAS,
                    tag = "view_chip_FEITAS",
                    onClick = { holder.onViewChange(TaskView.FEITAS) },
                    modifier = Modifier.weight(1f),
                )
            }
        }

        // Reorganização (preview aprovado 2026-12-09): os filtros
        // rápidos (Só P1, Com prazo, Com lembrete) saíram desta fileira
        // e foram para a folha de ajustes (TasksFilterSheet), com o selo
        // no botão de filtro do topo quando algum está ativo.

        // Vistas salvas só ocupam a tela de quem as criou; criar uma
        // nova vive na folha de ajustes.
        if (holder.savedViews.isNotEmpty()) {
            item {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    holder.savedViews.forEach { saved ->
                        item(key = "saved_chip_" + saved.id) {
                            SavedViewChip(
                                view = saved,
                                selected = holder.savedViewId == saved.id,
                                onClick = { holder.onSavedViewSelect(saved.id) },
                            )
                        }
                    }
                    item {
                        NewViewChip(onClick = holder::openNewView)
                    }
                }
            }
        }

        // O2: campo de busca (resultados substituem a visão atual
        // enquanto houver texto — a busca é global, todas as listas).
        if (holder.searchOpen) {
            item {
                OutlinedTextField(
                    value = holder.searchQuery,
                    onValueChange = holder::onSearchQueryChange,
                    placeholder = { Text("Buscar por título ou anotação…") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp)
                        .testTag("task_search_field"),
                    shape = RoundedCornerShape(16.dp),
                )
            }
        }

        val activeView = holder.activeView
        if (holder.searching) {
            item {
                GroupLabel(
                    label = "Resultados da busca",
                    count = holder.searchResults.size,
                )
            }
            if (holder.searchResults.isEmpty()) {
                item {
                    EmptyNote("Nenhuma tarefa encontrada para a busca.")
                }
            } else {
                item {
                    RowsCard {
                        holder.searchResults.forEachIndexed { index, task ->
                            if (index > 0) RowDivider()
                            rowFor(task)
                        }
                    }
                }
            }
        } else if (activeView != null) {
            val viewTasks = applySort(
                savedViewTasks(holder.tasks, activeView, holder.todayDate), holder.sortMode, holder.todayDate,
            )
            val viewGroups = groupTasks(
                viewTasks, groupByOf(activeView.groupBy), holder.todayDate,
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
                            .clickable { holder.deleteSavedView(activeView.id) }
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
                                rowFor(task)
                            }
                        }
                    }
                }
            }
        } else when (holder.view) {
            TaskView.ENTRADA -> {
                val list = applySort(entradaTasks(holder.listedTasks), holder.sortMode, holder.todayDate)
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
                } else if (holder.groupBy == TaskGroupBy.NONE) {
                    item {
                        RowsCard {
                            list.forEachIndexed { index, task ->
                                if (index > 0) RowDivider()
                                rowFor(task)
                            }
                        }
                    }
                } else {
                    groupTasks(list, holder.groupBy, holder.todayDate).forEach { group ->
                        item(key = "ent-head-" + group.title) {
                            GroupLabel(label = group.title, count = group.tasks.size)
                        }
                        item(key = "ent-" + group.title) {
                            RowsCard {
                                group.tasks.forEachIndexed { index, task ->
                                    if (index > 0) RowDivider()
                                    rowFor(task)
                                }
                            }
                        }
                    }
                }
            }

            TaskView.HOJE -> {
                val tod = applySort(
                    todayTasks(holder.listedTasks, holder.todayDate), holder.sortMode, holder.todayDate,
                )
                val doneT = doneTodayTasks(holder.tasks, holder.todayDate)
                val overdueSorted = applySort(holder.overdueListed, holder.sortMode, holder.todayDate)
                // Lote 1: cartão "Próxima" — a tarefa mais urgente, com
                // Concluir + Adiar sem abrir nada.
                val next = nextTask(holder.tasks, holder.todayDate)
                if (next != null) {
                    item(key = "next-task") {
                        NextTaskCard(
                            task = next,
                            today = holder.todayDate,
                            onComplete = { holder.completeTask(next) },
                            onPostpone = { holder.postponeTask(next) },
                        )
                    }
                }
                if (holder.overdueListed.isNotEmpty()) {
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
                                .clickable { holder.toggleOverdueCollapsed() }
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
                                    text = holder.overdueListed.size.toString(),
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
                                    .clickable { holder.rescheduleAllOverdue() }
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
                                if (holder.overdueCollapsed) Icons.Filled.ExpandMore
                                else Icons.Filled.ExpandLess,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                    if (!holder.overdueCollapsed) {
                        item(key = "overdue-rows") {
                            Box(modifier = Modifier.padding(top = 8.dp)) {
                                RowsCard {
                                    overdueSorted.forEachIndexed { index, task ->
                                        if (index > 0) RowDivider()
                                        rowFor(task)
                                    }
                                }
                            }
                        }
                    }
                }
                if (tod.isEmpty()) {
                    item {
                        GroupLabel(
                            label = todayGroupLabel(holder.todayDate),
                            count = 0,
                        )
                    }
                    item {
                        EmptyNote("Nada para hoje. Aproveite o respiro — ou adiante algo de amanhã.")
                    }
                } else if (holder.groupBy == TaskGroupBy.NONE) {
                    item {
                        GroupLabel(
                            label = todayGroupLabel(holder.todayDate),
                            count = tod.size,
                        )
                    }
                    item {
                        RowsCard {
                            tod.forEachIndexed { index, task ->
                                if (index > 0) RowDivider()
                                rowFor(task)
                            }
                        }
                    }
                } else {
                    groupTasks(tod, holder.groupBy, holder.todayDate).forEach { group ->
                        // Lote 1: sessões recolhem no toque (só no
                        // agrupamento por sessão).
                        val groupSession =
                            if (holder.groupBy == TaskGroupBy.SESSION) {
                                group.tasks.firstOrNull()?.session
                            } else {
                                null
                            }
                        val sessionCollapsed = groupSession != null &&
                            groupSession in holder.collapsedSessions
                        item(key = "today-head-" + group.title) {
                            if (holder.groupBy == TaskGroupBy.SESSION) {
                                val doneInSession = if (groupSession == null) {
                                    0
                                } else {
                                    holder.tasks.count {
                                        it.done && it.dueDate == holder.today &&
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
                                        { holder.toggleSession(groupSession) }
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
                                        rowFor(task)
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
                                    .clickable { holder.toggleDoneTodayExpanded() }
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
                                if (!holder.doneTodayExpanded) {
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
                                    if (holder.doneTodayExpanded) {
                                        Icons.Filled.ExpandLess
                                    } else {
                                        Icons.Filled.ExpandMore
                                    },
                                    contentDescription = if (holder.doneTodayExpanded) {
                                        "Recolher feitas de hoje"
                                    } else {
                                        "Expandir feitas de hoje"
                                    },
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(19.dp),
                                )
                            }
                            if (holder.doneTodayExpanded) {
                                Spacer(Modifier.height(8.dp))
                                RowsCard {
                                    doneT.forEachIndexed { index, task ->
                                        if (index > 0) RowDivider()
                                        rowFor(task)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            TaskView.PROXIMOS -> {
                val groups = upcomingGroups(holder.listedTasks, holder.todayDate)
                // A2 (auditoria 2026-12-09): o que vence além da janela
                // de 7 dias ganha o grupo "Depois" — antes sumia das
                // quatro visões e só aparecia pela busca.
                val later = laterTasks(holder.listedTasks, holder.todayDate)
                // Lote 4 (faixa de datas): a faixa é o 1º item desta
                // visão na LazyColumn — 5 itens fixos antes dela
                // (cabeçalho, captura, chips de data, seletor de
                // lista, visões) + a linha de vistas salvas e o campo
                // de busca, quando abertos. O cabeçalho de cada dia
                // fica 1 item depois da faixa + 2 itens por grupo
                // anterior (cabeçalho + cartão).
                val proxBaseIndex = 5 +
                    (if (holder.savedViews.isNotEmpty()) 1 else 0) +
                    (if (holder.searchOpen) 1 else 0)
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
                                val day = holder.todayDate.plus(DatePeriod(days = offset))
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
                                        selected = holder.proxSelectedKey == day.toString(),
                                        enabled = hasTasks,
                                        tag = "prox_day_" + day.toString(),
                                        onClick = {
                                            holder.onProxDaySelect(day.toString())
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
                                        selected = holder.proxSelectedKey == "depois",
                                        enabled = true,
                                        tag = "prox_day_depois",
                                        onClick = {
                                            holder.onProxDaySelect("depois")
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
                                label = upcomingGroupTitle(day, holder.todayDate),
                                count = dayTasks.size,
                            )
                        }
                        item(key = "prox-" + day.toString()) {
                            RowsCard {
                                applySort(dayTasks, holder.sortMode, holder.todayDate)
                                    .forEachIndexed { index, task ->
                                        if (index > 0) RowDivider()
                                        rowFor(task)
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
                                applySort(later, holder.sortMode, holder.todayDate)
                                    .forEachIndexed { index, task ->
                                        if (index > 0) RowDivider()
                                        rowFor(task)
                                    }
                            }
                        }
                    }
                }
            }

            TaskView.FEITAS -> {
                // R1.1: feitas vivas + ocorrências órfãs do histórico.
                val list = applySort(
                    feitasTasks(holder.tasks, holder.history)
                        .filter { holder.passesQuickFilters(it) },
                    holder.sortMode, holder.todayDate,
                )
                item {
                    GroupLabel(label = "Feitas", count = list.size)
                }
                // R2.2: desfazer a última conclusão, direto da Feitas.
                if (holder.lastReversal != null) {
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
                                .clickable { holder.undoLastCompletion() }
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
                } else if (holder.groupBy == TaskGroupBy.NONE) {
                    item {
                        RowsCard {
                            list.forEachIndexed { index, task ->
                                if (index > 0) RowDivider()
                                rowFor(task)
                            }
                        }
                    }
                } else {
                    groupTasks(list, holder.groupBy, holder.todayDate).forEach { group ->
                        item(key = "done-head-" + group.title) {
                            GroupLabel(label = group.title, count = group.tasks.size)
                        }
                        item(key = "done-" + group.title) {
                            RowsCard {
                                group.tasks.forEachIndexed { index, task ->
                                    if (index > 0) RowDivider()
                                    rowFor(task)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

        // R2.2: snackbar do desfazer, flutuando acima da barra inferior.
        SnackbarHost(
            hostState = holder.snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 20.dp, end = 20.dp, bottom = 118.dp),
        )
    }

    if (holder.showNewView) {
        NewSavedViewSheet(
            onDismiss = holder::closeNewView,
            onSave = holder::onSavedViewCreated,
        )
    }
    // O1 (Lote 3): criar lista personalizada. O nome vira o #Nome da
    // captura rápida (sem espaços: "Prova final" = #provafinal).
    if (holder.showNewList) {
        AlertDialog(
            onDismissRequest = holder::closeNewList,
            title = { Text("Nova lista") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = holder.newListName,
                        onValueChange = holder::onNewListNameChange,
                        placeholder = { Text("Ex.: Faculdade") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("list_name_field"),
                    )
                    Text(
                        text = "Na captura rápida, use #${holder.newListName.trim().ifBlank { "nome" }} para mandar a tarefa para cá.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = holder.newListName.isNotBlank(),
                    onClick = holder::createList,
                    modifier = Modifier.testTag("list_create_confirm"),
                ) { Text("Criar") }
            },
            dismissButton = {
                TextButton(onClick = holder::closeNewList) { Text("Cancelar") }
            },
        )
    }
    if (holder.showTemplates) {
        TemplatesSheet(
            templates = holder.templates,
            tasks = holder.tasks,
            onDismiss = holder::closeTemplates,
            onInstantiate = holder::instantiateTemplate,
            onSaveFromProject = holder::saveTemplate,
            onDelete = holder::deleteTemplate,
        )
    }
    if (holder.showListSheet) {
        ListPickerSheet(
            taskLists = holder.taskLists,
            activeListKey = holder.activeListKey,
            totalOpen = holder.tasks.count { !it.done },
            openCount = { key -> holder.listOpenCount(key) },
            onDismiss = holder::closeListSheet,
            onSelect = holder::onListSelect,
            onNewList = holder::openNewList,
        )
    }
    if (holder.showFilters) {
        TasksFilterSheet(
            sortMode = holder.sortMode,
            groupBy = holder.groupBy,
            onDismiss = holder::closeFilters,
            onSortModeChange = holder::onSortModeChange,
            onGroupByChange = holder::onGroupByChange,
            onShowTemplates = holder::openTemplates,
            onNewView = holder::openNewViewFromFilters,
            onlyP1 = holder.onlyP1,
            onlyWithDue = holder.onlyWithDue,
            onlyWithReminder = holder.onlyWithReminder,
            onOnlyP1Change = holder::onOnlyP1Change,
            onOnlyWithDueChange = holder::onOnlyWithDueChange,
            onOnlyWithReminderChange = holder::onOnlyWithReminderChange,
        )
    }
}

/** Lote 1: cartão "Próxima" — a tarefa mais urgente, com Concluir + Adiar. */
@Composable
private fun NextTaskCard(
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

/** Botão circular do cabeçalho (busca / ajustes da lista). */
@Composable
private fun HeaderIconButton(
    icon: ImageVector,
    contentDescription: String,
    tag: String,
    active: Boolean,
    onClick: () -> Unit,
    badgeCount: Int = 0,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    // O selo é irmão do botão clicável (não filho): filho de um Box
    // clicável some da árvore de semântica e o teste não o encontra.
    Box(
        modifier = Modifier.size(38.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .background(if (active) scheme.primaryContainer else scheme.surface)
                .border(1.dp, extra.lineSoft, CircleShape)
                .testTag(tag)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = contentDescription,
                tint = if (active) scheme.primary else extra.ink2,
                modifier = Modifier.size(19.dp),
            )
        }
        // Reorganização (preview aprovado 2026-12-09): selo com a
        // quantidade de filtros rápidos ativos.
        if (badgeCount > 0) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(16.dp)
                    .clip(CircleShape)
                    .background(scheme.primary)
                    .testTag("filter_badge"),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = badgeCount.toString(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    color = Color.White,
                )
            }
        }
    }
}

/** Segmento de visão: selecionado em roxo da marca, com o contador. */
@Composable
private fun ViewSegment(
    label: String,
    count: Int,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(99.dp))
            .background(if (selected) scheme.primary else Color.Transparent)
            .testTag(tag)
            .clickable(onClick = onClick)
            .padding(horizontal = 5.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = 12.5.sp,
                fontWeight = FontWeight.ExtraBold,
            ),
            color = if (selected) scheme.onPrimary else extra.ink2,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.width(4.dp))
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                fontWeight = FontWeight.ExtraBold,
            ),
            color = if (selected) {
                scheme.onPrimary.copy(alpha = 0.72f)
            } else {
                scheme.onSurfaceVariant
            },
            maxLines = 1,
            softWrap = false,
        )
    }
}

/** Cabeçalho de sessão da visão Hoje (mesmas cores/ícones da aba Hoje). */
@Composable
private fun SessionGroupHeader(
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

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun TasksFilterSheet(
    sortMode: TaskSortMode,
    groupBy: TaskGroupBy,
    onDismiss: () -> Unit,
    onSortModeChange: (TaskSortMode) -> Unit,
    onGroupByChange: (TaskGroupBy) -> Unit,
    onShowTemplates: () -> Unit,
    onNewView: () -> Unit,
    onlyP1: Boolean,
    onlyWithDue: Boolean,
    onlyWithReminder: Boolean,
    onOnlyP1Change: (Boolean) -> Unit,
    onOnlyWithDueChange: (Boolean) -> Unit,
    onOnlyWithReminderChange: (Boolean) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = scheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 30.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Ajustes da lista",
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp),
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(scheme.surfaceVariant)
                        .testTag("filters_close")
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Fechar ajustes",
                        tint = extra.ink2,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }

            FilterSectionLabel("MOSTRAR SÓ")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterOptionChip(
                    label = "Só P1",
                    selected = onlyP1,
                    tag = "filter_p1",
                    onClick = { onOnlyP1Change(!onlyP1) },
                )
                FilterOptionChip(
                    label = "Com prazo",
                    selected = onlyWithDue,
                    tag = "filter_due",
                    onClick = { onOnlyWithDueChange(!onlyWithDue) },
                )
                FilterOptionChip(
                    label = "Com lembrete",
                    selected = onlyWithReminder,
                    tag = "filter_reminder",
                    onClick = { onOnlyWithReminderChange(!onlyWithReminder) },
                )
            }

            FilterSectionLabel("ORDENAR POR")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterOptionChip(
                    label = "Inteligente",
                    selected = sortMode == TaskSortMode.SMART,
                    tag = "sort_SMART",
                    onClick = { onSortModeChange(TaskSortMode.SMART) },
                )
                FilterOptionChip(
                    label = "Prioridade",
                    selected = sortMode == TaskSortMode.PRIORITY,
                    tag = "sort_PRIORITY",
                    onClick = { onSortModeChange(TaskSortMode.PRIORITY) },
                )
                FilterOptionChip(
                    label = "Prazo",
                    selected = sortMode == TaskSortMode.DUE,
                    tag = "sort_DUE",
                    onClick = { onSortModeChange(TaskSortMode.DUE) },
                )
            }

            FilterSectionLabel("AGRUPAR POR")
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilterOptionChip(
                    label = "Sessão",
                    selected = groupBy == TaskGroupBy.SESSION,
                    tag = "group_SESSION",
                    onClick = { onGroupByChange(TaskGroupBy.SESSION) },
                )
                FilterOptionChip(
                    label = "Projeto",
                    selected = groupBy == TaskGroupBy.PROJECT,
                    tag = "group_PROJECT",
                    onClick = { onGroupByChange(TaskGroupBy.PROJECT) },
                )
                FilterOptionChip(
                    label = "Prioridade",
                    selected = groupBy == TaskGroupBy.PRIORITY,
                    tag = "group_PRIORITY",
                    onClick = { onGroupByChange(TaskGroupBy.PRIORITY) },
                )
                FilterOptionChip(
                    label = "Data",
                    selected = groupBy == TaskGroupBy.DATE,
                    tag = "group_DATE",
                    onClick = { onGroupByChange(TaskGroupBy.DATE) },
                )
                FilterOptionChip(
                    label = "Nenhum",
                    selected = groupBy == TaskGroupBy.NONE,
                    tag = "group_NONE",
                    onClick = { onGroupByChange(TaskGroupBy.NONE) },
                )
            }

            Spacer(Modifier.height(18.dp))
            FilterLinkRow(
                text = "Modelos de lista",
                tag = "filters_templates",
                onClick = onShowTemplates,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(extra.lineSoft),
            )
            FilterLinkRow(
                text = "Nova vista salva",
                tag = "filters_new_view",
                onClick = onNewView,
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(extra.lineSoft),
            )

            FilterSectionLabel("CORES")
            Legend(includeTopPadding = false)
        }
    }
}

/** Reorganização (preview aprovado 2026-12-09): folha de listas — Todas, os projetos fixos, as listas personalizadas (cada um com a contagem de abertas) e "+ Nova lista". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ListPickerSheet(
    taskLists: List<TaskList>,
    activeListKey: String?,
    totalOpen: Int,
    openCount: (String) -> Int,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit,
    onNewList: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = scheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 30.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Listas",
                    style = MaterialTheme.typography.titleLarge.copy(fontSize = 17.sp),
                    modifier = Modifier.weight(1f),
                )
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(scheme.surfaceVariant)
                        .testTag("list_sheet_close")
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Close,
                        contentDescription = "Fechar listas",
                        tint = extra.ink2,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }

            ListSheetRow(
                label = "Todas",
                count = totalOpen,
                selected = activeListKey == null,
                tag = "list_sheet_all",
                onClick = { onSelect(null) },
            )
            TaskProject.entries.forEach { p ->
                val key = "p:${p.name}"
                ListSheetRow(
                    label = p.label,
                    count = openCount(key),
                    selected = activeListKey == key,
                    tag = "list_sheet_p_${p.name}",
                    onClick = { onSelect(key) },
                )
            }
            taskLists.forEach { list ->
                val key = "l:${list.id}"
                ListSheetRow(
                    label = list.name,
                    count = openCount(key),
                    selected = activeListKey == key,
                    tag = "list_sheet_l_${list.id}",
                    onClick = { onSelect(key) },
                )
            }
            ListSheetRow(
                label = "+ Nova lista",
                count = null,
                selected = false,
                tag = "list_sheet_new",
                onClick = onNewList,
            )
        }
    }
}

@Composable
private fun ListSheetRow(
    label: String,
    count: Int?,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = FontWeight.SemiBold,
            ),
            color = if (selected) scheme.primary else extra.ink2,
            modifier = Modifier.weight(1f),
        )
        if (count != null && count > 0) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(8.dp))
        }
        if (selected) {
            Icon(
                Icons.Filled.Check,
                contentDescription = "Lista atual",
                tint = scheme.primary,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun ListPickerChip(
    label: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(scheme.surface)
            .border(1.5.dp, scheme.outline, RoundedCornerShape(99.dp))
            .testTag("list_picker")
            .clickable(onClick = onClick)
            .padding(start = 13.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                ),
                color = extra.ink2,
            )
            Icon(
                Icons.Filled.ArrowDropDown,
                contentDescription = "Trocar lista",
                tint = extra.ink2,
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
private fun FilterSectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall.copy(
            fontSize = 11.sp,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = 0.8.sp,
        ),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 18.dp, bottom = 8.dp),
    )
}

@Composable
private fun FilterOptionChip(
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(if (selected) scheme.primaryContainer else scheme.surface)
            .border(
                1.5.dp,
                if (selected) scheme.primary else MaterialTheme.colorScheme.outline,
                RoundedCornerShape(99.dp),
            )
            .testTag(tag)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = 12.5.sp,
                fontWeight = FontWeight.ExtraBold,
            ),
            color = if (selected) scheme.primary else extra.ink2,
        )
    }
}

/**
 * Lote 4: chip de um dia na faixa dos Próximos — nome em destaque e
 * data pequena, como no mock aprovado. Selecionado = primário; dia
 * sem tarefas = acinzentado e sem ação (não há seção para rolar).
 */
@Composable
private fun ProxDayChip(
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

@Composable
private fun FilterLinkRow(text: String, tag: String, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .testTag(tag)
            .clickable(onClick = onClick)
            .padding(vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge.copy(
                fontWeight = FontWeight.SemiBold,
            ),
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = scheme.onSurfaceVariant,
            modifier = Modifier.size(19.dp),
        )
    }
}

/** Legenda das cores: pontinhos de prioridade e de projeto, numa
 *  linha só (quebra se faltar espaço). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend(includeTopPadding: Boolean = true) {
    FlowRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(
                start = 2.dp,
                top = if (includeTopPadding) 14.dp else 0.dp,
                end = 2.dp,
            ),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        LegendDot(color = Color(0xFFD92D20), label = "P1 alta")
        LegendDot(color = Color(0xFFE86A17), label = "P2 média")
        LegendDot(color = Color(0xFF2563EB), label = "P3 baixa")
        TaskProject.entries.filter { it != TaskProject.ENTRADA }.forEach { project ->
            LegendDot(color = Color(project.colorHex), label = project.label)
        }
    }
}

@Composable
private fun LegendDot(color: Color, label: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color),
        )
        Spacer(Modifier.width(5.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * Rótulo de grupo do protótipo: Sora 13/700, contador discreto à
 * direita; variante de perigo com relógio e texto vermelho (Atrasadas).
 */
@Composable
private fun GroupLabel(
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
private fun RowsCard(content: @Composable ColumnScope.() -> Unit) {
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
private fun RowDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.constanciaExtra.lineSoft),
    )
}

@Composable
private fun EmptyNote(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 2.dp, top = 2.dp, end = 2.dp),
    )
}

/** Chip de vista salva (item 10): pílula com o ponto da cor da vista. */
@Composable
private fun SavedViewChip(view: SavedView, selected: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(if (selected) extra.chipInk else scheme.surface)
            .border(
                1.5.dp,
                if (selected) extra.chipInk else scheme.outline,
                RoundedCornerShape(99.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(Color(view.colorHex)),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = view.name,
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
            color = if (selected) scheme.surface else scheme.onSurface,
        )
    }
}

/** Chip "+ Vista" (item 10): contorno tracejado pelo fundo suave. */
@Composable
private fun NewViewChip(onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(99.dp))
            .background(scheme.primaryContainer)
            .clickable(onClick = onClick)
            .padding(horizontal = 13.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "+ Vista",
            style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
            color = scheme.onPrimaryContainer,
        )
    }
}
