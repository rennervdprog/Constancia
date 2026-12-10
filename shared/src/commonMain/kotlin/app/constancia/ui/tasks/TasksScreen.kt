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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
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
import app.constancia.domain.QuickAddParse
import app.constancia.domain.TaskGroupBy
import app.constancia.domain.TaskSortMode
import app.constancia.domain.TaskView
import app.constancia.domain.WEEKDAYS_ISO_PT
import app.constancia.domain.applySort
import app.constancia.domain.canCreateTask
import app.constancia.domain.dayProgress
import app.constancia.domain.doneTodayTasks
import app.constancia.domain.dueLabel
import app.constancia.domain.encodeRepeatSpec
import app.constancia.domain.entradaTasks
import app.constancia.domain.feitasTasks
import app.constancia.domain.groupByOf
import app.constancia.domain.groupByValue
import app.constancia.domain.groupTasks
import app.constancia.domain.laterTasks
import app.constancia.domain.nextTask
import app.constancia.domain.overdueTasks
import app.constancia.domain.postponeTarget
import app.constancia.domain.repeatLabel
import app.constancia.domain.savedViewTasks
import app.constancia.domain.sortModeOf
import app.constancia.domain.sortSmart
import app.constancia.domain.taskCounts
import app.constancia.domain.taskMatchesQuery
import app.constancia.domain.todayTasks
import app.constancia.domain.upcomingGroupTitle
import app.constancia.domain.upcomingGroups
import app.constancia.domain.withOccurrenceHistory
import app.constancia.model.CompletionReversal
import app.constancia.model.SavedView
import app.constancia.model.Session
import app.constancia.model.TaskItem
import app.constancia.model.TaskList
import app.constancia.model.TaskProject
import app.constancia.model.isoDayNumberCompat
import app.constancia.model.isoToAppDay
import app.constancia.model.toLocalDate
import app.constancia.model.toYmd
import app.constancia.model.todayYmd
import app.constancia.theme.constanciaExtra
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** Lote 2: chip de data da captura rápida (DEFAULT = padrão da visão). */
private enum class QuickDue { DEFAULT, TODAY, TOMORROW, NODATE }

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
 */
@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
fun TasksScreen(
    deps: AppDeps,
    modifier: Modifier = Modifier,
    onOpenPaywall: () -> Unit = {},
) {
    val today = remember { todayYmd() }
    val todayDate = remember { today.toLocalDate() }
    val scope = rememberCoroutineScope()
    // Lote 4 (faixa de datas nos Próximos): o estado da lista, para
    // rolar até o dia tocado na faixa, e o chip selecionado nela
    // (a data "yyyy-MM-dd" ou "depois"; null = nenhum).
    val listState = rememberLazyListState()
    var proxSelectedKey by remember { mutableStateOf<String?>(null) }
    val tasks by deps.tasks.allTasksFlow().collectAsState(initial = emptyList())
    val habits by deps.habits.habitsFlow().collectAsState(initial = emptyList())
    val habitNames = habits.associate { it.id to it.name }

    var view by remember { mutableStateOf(TaskView.HOJE) }
    var expandedId by remember { mutableStateOf<String?>(null) }
    var quickText by remember { mutableStateOf("") }
    // O2 (auditoria de tarefas): busca global por título/anotação.
    var searchOpen by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    val searching = searchOpen && searchQuery.isNotBlank()
    val searchResults = if (searching) {
        sortSmart(tasks.filter { taskMatchesQuery(it, searchQuery) }, todayDate)
    } else {
        emptyList()
    }
    // Item 4: ordenação/agrupamento das listas. Sem opção persistida,
    // o padrão é agrupar por sessão (TaskViewOptions.groupBy).
    var sortMode by remember { mutableStateOf(TaskSortMode.SMART) }
    var groupBy by remember { mutableStateOf(TaskGroupBy.SESSION) }
    var showFilters by remember { mutableStateOf(false) }
    var doneTodayExpanded by remember { mutableStateOf(false) }
    // Lote 1 (proposta UX tarefas): filtros rápidos visíveis + seções
    // recolhíveis da Hoje.
    var onlyP1 by remember { mutableStateOf(false) }
    var onlyWithDue by remember { mutableStateOf(false) }
    var onlyWithReminder by remember { mutableStateOf(false) }
    var collapsedSessions by remember { mutableStateOf<Set<Session>>(emptySet()) }
    var overdueCollapsed by remember { mutableStateOf(false) }
    // Lote 2 (proposta UX tarefas): chip de data da captura rápida.
    // DEFAULT segue o padrão da visão (Entrada = sem data, Próximos =
    // amanhã, resto = hoje); o chip explícito vira o padrão da
    // captura até trocar de visão. A data digitada no texto manda
    // sobre o chip; o chip manda sobre o padrão da visão.
    var quickDue by remember { mutableStateOf(QuickDue.DEFAULT) }
    LaunchedEffect(view) { quickDue = QuickDue.DEFAULT }
    // Itens 10/11: vistas salvas e modelos.
    var savedViewId by remember { mutableStateOf<String?>(null) }
    var showNewView by remember { mutableStateOf(false) }
    var showTemplates by remember { mutableStateOf(false) }
    val savedViews by deps.tasks.savedViewsFlow().collectAsState(initial = emptyList())
    val templates by deps.tasks.templatesFlow().collectAsState(initial = emptyList())
    val activeView = savedViews.firstOrNull { it.id == savedViewId }
    // O1 (Lote 3): listas personalizadas. A chave do filtro ativo é
    // null = Todas, "p:<PROJETO>" = projeto fixo, "l:<id>" = lista
    // personalizada. O filtro afunila a visão atual (Hoje, Próximos,
    // Entrada, Feitas ou vista salva) — não substitui a visão.
    val taskLists by deps.tasks.taskListsFlow().collectAsState(initial = emptyList())
    var activeListKey by remember { mutableStateOf<String?>(null) }
    var showNewList by remember { mutableStateOf(false) }
    var newListName by remember { mutableStateOf("") }
    var showListSheet by remember { mutableStateOf(false) }
    // Reorganização (preview aprovado 2026-12-09): quantos filtros
    // rápidos estão ativos — vira o selo no botão de filtro do topo.
    val activeQuickFilters = (if (onlyP1) 1 else 0) +
        (if (onlyWithDue) 1 else 0) +
        (if (onlyWithReminder) 1 else 0)

    // Fase B (R1.1): histórico de ocorrências concluídas das séries —
    // completa a visão Feitas e o contador dela.
    val history by deps.tasks.occurrenceHistoryFlow()
        .collectAsState(initial = emptyList())

    // Fase B (R8.1): opções de vista persistidas POR VISÃO. A chave é a
    // visão ativa; o que está gravado volta aos chips ao abrir a tela,
    // ao girar o celular e ao trocar de aba (antes era só remember).
    val viewKey = if (activeView != null) {
        "saved:" + activeView.id
    } else {
        "view:" + view.name
    }
    val storedOptions by deps.tasks.viewOptionsFlow(viewKey)
        .collectAsState(initial = null)
    LaunchedEffect(viewKey, storedOptions) {
        val stored = storedOptions ?: return@LaunchedEffect
        if (stored.viewKey != viewKey) return@LaunchedEffect
        sortMode = sortModeOf(stored.sortMode)
        // Vista salva agrupa pela própria definição; as demais, pelo chip.
        if (activeView == null) groupBy = groupByOf(stored.groupBy)
    }

    fun persistViewOptions(
        newSortMode: TaskSortMode = sortMode,
        newGroupBy: TaskGroupBy = groupBy,
    ) {
        scope.launch {
            deps.tasks.setViewOptions(
                viewKey, groupByValue(newGroupBy), newSortMode.name,
            )
        }
    }

    // Fase B (R2.2): desfazer conclusão — snackbar com ação (~8s) e o
    // botão "Desfazer conclusão" na visão Feitas enquanto houver pacote.
    val snackbarHostState = remember { SnackbarHostState() }
    var lastReversal by remember { mutableStateOf<CompletionReversal?>(null) }

    fun onTaskCompleted(reversal: CompletionReversal?) {
        if (reversal == null) return
        lastReversal = reversal
        scope.launch {
            val result = snackbarHostState.showSnackbar(
                message = "Tarefa concluída",
                actionLabel = "Desfazer",
                withDismissAction = true,
                duration = SnackbarDuration.Long,
            )
            if (result == SnackbarResult.ActionPerformed) {
                deps.tasks.undoCompletion(reversal)
                if (lastReversal == reversal) lastReversal = null
            }
        }
    }

    fun undoLastCompletion() {
        val reversal = lastReversal ?: return
        lastReversal = null
        scope.launch {
            deps.tasks.undoCompletion(reversal)
            snackbarHostState.currentSnackbarData?.dismiss()
        }
    }

    val counts = taskCounts(withOccurrenceHistory(tasks, history), todayDate)
    val overdue = overdueTasks(tasks, todayDate)
    val dueTodayCount = tasks.count {
        !it.done && it.dueDate == today
    }

    // Lote 1: filtros rápidos (Só P1 / Com prazo / Com lembrete) — valem
    // para as listas da tela; contadores, subtítulo e progresso do dia
    // continuam globais (são os fatos do dia, não da filtragem).
    fun passesQuickFilters(task: TaskItem): Boolean {
        if (onlyP1 && task.priority != 1) return false
        if (onlyWithDue && task.dueDate == null) return false
        if (onlyWithReminder && task.reminders.isEmpty()) return false
        return true
    }
    // O1 (Lote 3): a lista da tarefa é a personalizada (listId) ou o
    // projeto fixo. A tarefa só passa se estiver na lista filtrada.
    fun passesListFilter(task: TaskItem): Boolean {
        val key = activeListKey ?: return true
        return if (key.startsWith("l:")) {
            task.listId == key.removePrefix("l:")
        } else {
            task.listId == null && task.project.name == key.removePrefix("p:")
        }
    }
    // Contagem de tarefas abertas por lista (para a linha de listas).
    fun listOpenCount(key: String): Int = tasks.count { task ->
        !task.done && if (key.startsWith("l:")) {
            task.listId == key.removePrefix("l:")
        } else {
            task.listId == null && task.project.name == key.removePrefix("p:")
        }
    }
    // Nome e contagem da lista atual, para o seletor de lista.
    val activeListName = when (val key = activeListKey) {
        null -> "Todas"
        else -> if (key.startsWith("p:")) {
            TaskProject.entries.firstOrNull { it.name == key.removePrefix("p:") }?.label ?: "Lista"
        } else {
            taskLists.firstOrNull { "l:${it.id}" == key }?.name ?: "Lista"
        }
    }
    val activeListCount = activeListKey?.let { listOpenCount(it) } ?: tasks.count { !it.done }
    val listedTasks = tasks.filter { passesQuickFilters(it) && passesListFilter(it) }
    val overdueListed = overdueTasks(listedTasks, todayDate)

    // Teto do grátis (2026-11-01): vale para captura rápida e modelos.
    // No teto, o paywall abre como convite e o texto digitado FICA —
    // nada se perde nem trava.
    val isPro by deps.entitlement.isProFlow.collectAsState(initial = false)
    fun taskCapReached(): Boolean =
        !canCreateTask(tasks.count { !it.done }, isPro)

    /** Captura rápida com o parser de linguagem natural (item 6): o que o parser
     *  reconheceu vira campo da tarefa; o resto segue o padrão da visão. */
    fun quickAddParsed(parse: QuickAddParse) {
        val title = parse.title.trim()
        if (title.isEmpty()) return
        if (taskCapReached()) {
            onOpenPaywall()
            return
        }
        quickText = ""
        // Lote 2: o chip de data da captura vira o padrão; a data
        // digitada no texto (parse.dueDate) manda sobre ele, e o chip
        // manda sobre o padrão da visão.
        val defaultDue = when (quickDue) {
            QuickDue.TODAY -> today
            QuickDue.TOMORROW -> todayDate.plus(DatePeriod(days = 1)).toString()
            QuickDue.NODATE -> null
            QuickDue.DEFAULT -> when (view) {
                TaskView.ENTRADA -> null
                TaskView.PROXIMOS -> todayDate.plus(DatePeriod(days = 1)).toString()
                else -> today
            }
        }
        // O1 (Lote 3): a lista da captura vem do #Nome digitado; sem
        // ele, vale a lista filtrada na tela (se houver) — capturar com
        // a "Faculdade" selecionada cria a tarefa na Faculdade.
        val defaultListKey = parse.listId?.let { "l:$it" }
            ?: parse.project?.let { "p:${it.name}" }
            ?: activeListKey
        val newListId = defaultListKey?.takeIf { it.startsWith("l:") }
            ?.removePrefix("l:")
        val newProject = defaultListKey?.takeIf { it.startsWith("p:") }
            ?.removePrefix("p:")?.let { runCatching { TaskProject.valueOf(it) }.getOrNull() }
            ?: TaskProject.ENTRADA
        scope.launch {
            deps.tasks.add(
                app.constancia.model.NewTask(
                    title = title,
                    project = newProject,
                    listId = newListId,
                    priority = parse.priority ?: 2,
                    // Sessão (T1/T5, auditoria de tarefas): o
                    // horário reconhecido manda; sem horário, a
                    // parte do dia do texto; sem nada, a hora atual.
                    // (Antes era sempre a hora atual — "amanhã às
                    // 15h" digitado de manhã caía na Manhã.)
                    session = app.constancia.domain.resolveQuickSession(
                        dueTime = parse.dueTime,
                        daypart = parse.session,
                        nowHour = kotlinx.datetime.Clock.System.now()
                            .toLocalDateTime(
                                kotlinx.datetime.TimeZone.currentSystemDefault(),
                            ).hour,
                    ),
                    dueDate = parse.dueDate?.toYmd() ?: defaultDue,
                    dueTime = parse.dueTime,
                    repeatRule = parse.repeat?.let { repeatLabel(it) } ?: "",
                    repeatSpec = parse.repeat?.let { encodeRepeatSpec(it) } ?: "",
                    // R3.3 (Fase C): "!30m" vira lembrete; "por 30min"
                    // vira a duração estimada da tarefa criada.
                    reminderMinutesBefore = parse.reminderMinutes,
                    durationMinutes = parse.durationMinutes,
                ),
            )
        }
    }

    @Composable
    fun rowFor(task: TaskItem) {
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
                onCyclePriority = {},
                onDelete = {},
                onReschedule = {},
                actionsEnabled = false,
            )
            return
        }
        TodoRowWithActions(
            task = task,
            today = todayDate,
            habitName = task.habitId?.let { habitNames[it] },
            expanded = expandedId == task.id,
            onToggleExpand = {
                expandedId = if (expandedId == task.id) null else task.id
            },
            deps = deps,
            scope = scope,
            onCompleted = ::onTaskCompleted,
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
                        contentDescription = if (searchOpen) {
                            "Fechar busca"
                        } else {
                            "Buscar tarefas"
                        },
                        tag = "tasks_search_btn",
                        active = searchOpen,
                        onClick = {
                            searchOpen = !searchOpen
                            if (!searchOpen) searchQuery = ""
                        },
                    )
                    Spacer(Modifier.width(8.dp))
                    HeaderIconButton(
                        icon = Icons.Filled.Tune,
                        contentDescription = "Ajustes da lista",
                        tag = "tasks_filters_btn",
                        active = showFilters,
                        onClick = { showFilters = true },
                        badgeCount = activeQuickFilters,
                    )
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    text = buildAnnotatedString {
                        append(dueTodayCount.toString())
                        append(" para hoje · ")
                        withStyle(
                            SpanStyle(
                                color = if (overdue.isNotEmpty()) {
                                    MaterialTheme.constanciaExtra.red
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                fontWeight = if (overdue.isNotEmpty()) {
                                    FontWeight.ExtraBold
                                } else {
                                    FontWeight.SemiBold
                                },
                            ),
                        ) {
                            append(overdue.size.toString())
                            append(
                                if (overdue.size == 1) " atrasada" else " atrasadas",
                            )
                        }
                    },
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                // Lote 1: barra de progresso do dia (só na Hoje, sem
                // vista salva — é o fato do dia, não da filtragem).
                if (view == TaskView.HOJE && activeView == null) {
                    val progress = dayProgress(tasks, todayDate)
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
                    text = quickText,
                    // A1 (auditoria 2026-12-09): mesmo teto do formulário
                    // (T4, 200) — o teto de 80 cortava títulos reais em
                    // silêncio na captura rápida.
                    onTextChange = { if (it.length <= 200) quickText = it },
                    onAdd = { quickAddParsed(it) },
                    today = todayDate,
                    inputTag = "tasks_quick_input",
                    addTag = "tasks_quick_add",
                    placeholder = "Capturar uma tarefa…",
                    customLists = taskLists,
                )
            }
        }

        item {
            // Lote 2: chips de data da captura rápida. O selecionado
            // é o que vale para a próxima captura (no DEFAULT, o que
            // vale é o padrão da visão — Hoje, Amanhã ou Sem data).
            val chipToday = quickDue == QuickDue.TODAY ||
                (quickDue == QuickDue.DEFAULT && view != TaskView.ENTRADA && view != TaskView.PROXIMOS)
            val chipTomorrow = quickDue == QuickDue.TOMORROW ||
                (quickDue == QuickDue.DEFAULT && view == TaskView.PROXIMOS)
            val chipNoDate = quickDue == QuickDue.NODATE ||
                (quickDue == QuickDue.DEFAULT && view == TaskView.ENTRADA)
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FilterOptionChip(
                    label = "Hoje",
                    selected = chipToday,
                    tag = "quick_chip_today",
                    onClick = { quickDue = QuickDue.TODAY },
                )
                FilterOptionChip(
                    label = "Amanhã",
                    selected = chipTomorrow,
                    tag = "quick_chip_tomorrow",
                    onClick = { quickDue = QuickDue.TOMORROW },
                )
                FilterOptionChip(
                    label = "Sem data",
                    selected = chipNoDate,
                    tag = "quick_chip_nodate",
                    onClick = { quickDue = QuickDue.NODATE },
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
                    label = if (activeListCount > 0) {
                        "$activeListName $activeListCount"
                    } else {
                        activeListName
                    },
                    onClick = { showListSheet = true },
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
                    count = counts.hoje,
                    selected = savedViewId == null && view == TaskView.HOJE,
                    tag = "view_chip_HOJE",
                    onClick = { savedViewId = null; view = TaskView.HOJE },
                    modifier = Modifier.weight(1f),
                )
                ViewSegment(
                    label = "Próximos",
                    count = counts.proximos,
                    selected = savedViewId == null && view == TaskView.PROXIMOS,
                    tag = "view_chip_PROXIMOS",
                    onClick = { savedViewId = null; view = TaskView.PROXIMOS },
                    modifier = Modifier.weight(1f),
                )
                ViewSegment(
                    label = "Entrada",
                    count = counts.entrada,
                    selected = savedViewId == null && view == TaskView.ENTRADA,
                    tag = "view_chip_ENTRADA",
                    onClick = { savedViewId = null; view = TaskView.ENTRADA },
                    modifier = Modifier.weight(1f),
                )
                ViewSegment(
                    label = "Feitas",
                    count = counts.feitas,
                    selected = savedViewId == null && view == TaskView.FEITAS,
                    tag = "view_chip_FEITAS",
                    onClick = { savedViewId = null; view = TaskView.FEITAS },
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
        if (savedViews.isNotEmpty()) {
            item {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    savedViews.forEach { saved ->
                        item(key = "saved_chip_" + saved.id) {
                            SavedViewChip(
                                view = saved,
                                selected = savedViewId == saved.id,
                                onClick = { savedViewId = saved.id },
                            )
                        }
                    }
                    item {
                        NewViewChip(onClick = { showNewView = true })
                    }
                }
            }
        }

        // O2: campo de busca (resultados substituem a visão atual
        // enquanto houver texto — a busca é global, todas as listas).
        if (searchOpen) {
            item {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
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

        if (searching) {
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
                            rowFor(task)
                        }
                    }
                }
            }
        } else if (activeView != null) {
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
                            .clickable {
                                scope.launch {
                                    deps.tasks.deleteSavedView(activeView.id)
                                }
                                savedViewId = null
                            }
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
        } else when (view) {
            TaskView.ENTRADA -> {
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
                                rowFor(task)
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
                                    rowFor(task)
                                }
                            }
                        }
                    }
                }
            }

            TaskView.HOJE -> {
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
                            onComplete = {
                                scope.launch {
                                    val reversal = deps.tasks.setDone(next.id, true)
                                    onTaskCompleted(reversal)
                                }
                            },
                            onPostpone = {
                                val target = postponeTarget(next.dueDate, todayDate)
                                scope.launch {
                                    deps.tasks.setDueDate(next.id, target.toString())
                                }
                            },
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
                                .clickable { overdueCollapsed = !overdueCollapsed }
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
                                    .clickable {
                                        scope.launch {
                                            deps.tasks.rescheduleAllOverdue(
                                                today, today,
                                            )
                                        }
                                    }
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
                                rowFor(task)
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
                                        {
                                            collapsedSessions =
                                                if (groupSession in collapsedSessions) {
                                                    collapsedSessions - groupSession
                                                } else {
                                                    collapsedSessions + groupSession
                                                }
                                        }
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
                                    .clickable {
                                        doneTodayExpanded = !doneTodayExpanded
                                    }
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
                                        rowFor(task)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            TaskView.PROXIMOS -> {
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
                                            proxSelectedKey = day.toString()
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
                                            proxSelectedKey = "depois"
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
                                applySort(later, sortMode, todayDate)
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
                                rowFor(task)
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
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 20.dp, end = 20.dp, bottom = 118.dp),
        )
    }

    if (showNewView) {
        NewSavedViewSheet(
            onDismiss = { showNewView = false },
            onSave = { saved ->
                scope.launch { deps.tasks.addSavedView(saved) }
                savedViewId = saved.id
                showNewView = false
            },
        )
    }
    // O1 (Lote 3): criar lista personalizada. O nome vira o #Nome da
    // captura rápida (sem espaços: "Prova final" = #provafinal).
    if (showNewList) {
        AlertDialog(
            onDismissRequest = { showNewList = false },
            title = { Text("Nova lista") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = newListName,
                        onValueChange = { if (it.length <= 40) newListName = it },
                        placeholder = { Text("Ex.: Faculdade") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("list_name_field"),
                    )
                    Text(
                        text = "Na captura rápida, use #${newListName.trim().ifBlank { "nome" }} para mandar a tarefa para cá.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = newListName.isNotBlank(),
                    onClick = {
                        scope.launch {
                            val id = deps.tasks.addTaskList(newListName.trim())
                            activeListKey = "l:$id"
                        }
                        showNewList = false
                    },
                    modifier = Modifier.testTag("list_create_confirm"),
                ) { Text("Criar") }
            },
            dismissButton = {
                TextButton(onClick = { showNewList = false }) { Text("Cancelar") }
            },
        )
    }
    if (showTemplates) {
        TemplatesSheet(
            templates = templates,
            tasks = tasks,
            onDismiss = { showTemplates = false },
            onInstantiate = { templateId ->
                if (taskCapReached()) {
                    showTemplates = false
                    onOpenPaywall()
                } else {
                    scope.launch { deps.tasks.instantiateTemplate(templateId, today) }
                    showTemplates = false
                }
            },
            onSaveFromProject = { name, items ->
                scope.launch { deps.tasks.saveTemplate(name, items) }
            },
            onDelete = { templateId ->
                scope.launch { deps.tasks.deleteTemplate(templateId) }
            },
        )
    }
    if (showListSheet) {
        ListPickerSheet(
            taskLists = taskLists,
            activeListKey = activeListKey,
            totalOpen = tasks.count { !it.done },
            openCount = { key -> listOpenCount(key) },
            onDismiss = { showListSheet = false },
            onSelect = { key ->
                activeListKey = key
                showListSheet = false
            },
            onNewList = {
                showListSheet = false
                showNewList = true
                newListName = ""
            },
        )
    }
    if (showFilters) {
        TasksFilterSheet(
            sortMode = sortMode,
            groupBy = groupBy,
            onDismiss = { showFilters = false },
            onSortModeChange = { mode ->
                sortMode = mode
                persistViewOptions(newSortMode = mode)
                showFilters = false
            },
            onGroupByChange = { newGroup ->
                groupBy = newGroup
                persistViewOptions(newGroupBy = newGroup)
                showFilters = false
            },
            onShowTemplates = {
                showFilters = false
                showTemplates = true
            },
            onNewView = {
                showFilters = false
                showNewView = true
            },
            onlyP1 = onlyP1,
            onlyWithDue = onlyWithDue,
            onlyWithReminder = onlyWithReminder,
            onOnlyP1Change = { onlyP1 = it },
            onOnlyWithDueChange = { onlyWithDue = it },
            onOnlyWithReminderChange = { onlyWithReminder = it },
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
