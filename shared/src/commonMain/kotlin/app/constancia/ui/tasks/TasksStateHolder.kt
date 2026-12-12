package app.constancia.ui.tasks

import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import app.constancia.AppDeps
import app.constancia.domain.QuickAddParse
import app.constancia.domain.TaskCounts
import app.constancia.domain.TaskGroupBy
import app.constancia.domain.TaskSortMode
import app.constancia.domain.TaskView
import app.constancia.domain.canCreateTask
import app.constancia.domain.encodeRepeatSpec
import app.constancia.domain.groupByOf
import app.constancia.domain.groupByValue
import app.constancia.domain.overdueTasks
import app.constancia.domain.postponeTarget
import app.constancia.domain.repeatLabel
import app.constancia.domain.resolveReminderSpecs
import app.constancia.domain.sortModeOf
import app.constancia.domain.sortSmart
import app.constancia.domain.taskCounts
import app.constancia.domain.taskMatchesQuery
import app.constancia.domain.withOccurrenceHistory
import app.constancia.model.CompletionReversal
import app.constancia.model.Habit
import app.constancia.model.NewTask
import app.constancia.model.ReminderSpec
import app.constancia.model.ReminderType
import app.constancia.model.SavedView
import app.constancia.model.Session
import app.constancia.model.TaskItem
import app.constancia.model.TaskDeletion
import app.constancia.model.TaskList
import app.constancia.model.TaskOccurrence
import app.constancia.model.TaskProject
import app.constancia.model.TaskTemplate
import app.constancia.model.TaskViewOptions
import app.constancia.model.toLocalDate
import app.constancia.model.toYmd
import app.constancia.model.todayYmd
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** Lote 2: chip de data da captura rápida (DEFAULT = padrão da visão). */
internal enum class QuickDue { DEFAULT, TODAY, TOMORROW, NODATE }

/**
 * Estado da aba Tarefas (refatoração de organização, 2026-12-11): o
 * que antes vivia em 24 `remember` + 8 flows + derivados + funções
 * locais dentro de `TasksScreen()` mora aqui, sem mudar nenhum
 * comportamento. Os campos são estado Compose (`mutableStateOf`),
 * então a recomposição continua granular como antes; os derivados
 * são propriedades calculadas que leem os campos. A tela cria o
 * holder com `remember` e passa o escopo da composição — a coleta
 * dos flows vive e morre com a tela, igual ao `collectAsState`.
 * A lógica pura continua em TaskLogic.kt, intocada.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class TasksStateHolder(
    private val deps: AppDeps,
    private val scope: CoroutineScope,
    private val onOpenPaywall: () -> Unit,
) {
    // Fixos na criação do holder (antes: remember na tela) — o valor
    // não muda entre recomposições.
    val today: String = todayYmd()
    val todayDate: LocalDate = today.toLocalDate()

    // Fase B (R2.2): snackbar do desfazer conclusão; a tela hospeda o
    // SnackbarHost com este estado.
    val snackbarHostState: SnackbarHostState get() = deps.snackbarHostState

    // Flows coletados (antes: collectAsState com os mesmos iniciais).
    var tasks by mutableStateOf<List<TaskItem>>(emptyList())
        private set
    var habits by mutableStateOf<List<Habit>>(emptyList())
        private set
    var savedViews by mutableStateOf<List<SavedView>>(emptyList())
        private set
    var templates by mutableStateOf<List<TaskTemplate>>(emptyList())
        private set
    var taskLists by mutableStateOf<List<TaskList>>(emptyList())
        private set

    // Fase B (R1.1): histórico de ocorrências concluídas das séries —
    // completa a visão Feitas e o contador dela.
    var history by mutableStateOf<List<TaskOccurrence>>(emptyList())
        private set
    var isPro by mutableStateOf(false)
        private set

    // Opções persistidas da visão ativa (Fase B, R8.1); null até a
    // primeira emissão, como no collectAsState(initial = null).
    private var storedOptions by mutableStateOf<TaskViewOptions?>(null)

    // Estados da tela (antes: remember na TasksScreen).
    // Lote 4 (faixa de datas nos Próximos): o chip selecionado nela
    // (a data "yyyy-MM-dd" ou "depois"; null = nenhum). O estado da
    // lista (LazyListState) fica no composable — é estado de UI.
    var proxSelectedKey by mutableStateOf<String?>(null)
        private set
    var view by mutableStateOf(TaskView.HOJE)
        private set
    var expandedId by mutableStateOf<String?>(null)
        private set
    var quickText by mutableStateOf("")
        private set

    // O2 (auditoria de tarefas): busca global por título/anotação.
    var searchOpen by mutableStateOf(false)
        private set
    var searchQuery by mutableStateOf("")
        private set

    // Item 4: ordenação/agrupamento das listas. Sem opção persistida,
    // o padrão é agrupar por sessão (TaskViewOptions.groupBy).
    var sortMode by mutableStateOf(TaskSortMode.SMART)
        private set
    var groupBy by mutableStateOf(TaskGroupBy.SESSION)
        private set
    var showFilters by mutableStateOf(false)
        private set
    var doneTodayExpanded by mutableStateOf(false)
        private set

    // Lote 1 (proposta UX tarefas): filtros rápidos visíveis + seções
    // recolhíveis da Hoje.
    var onlyP1 by mutableStateOf(false)
        private set
    var onlyWithDue by mutableStateOf(false)
        private set
    var onlyWithReminder by mutableStateOf(false)
        private set
    var collapsedSessions by mutableStateOf<Set<Session>>(emptySet())
        private set
    var overdueCollapsed by mutableStateOf(false)
        private set

    // Lote 2 (proposta UX tarefas): chip de data da captura rápida.
    // DEFAULT segue o padrão da visão (Entrada = sem data, Próximos =
    // amanhã, resto = hoje); o chip explícito vira o padrão da
    // captura até trocar de visão. A data digitada no texto manda
    // sobre o chip; o chip manda sobre o padrão da visão.
    var quickDue by mutableStateOf(QuickDue.DEFAULT)
        private set

    // Itens 10/11: vistas salvas e modelos.
    var savedViewId by mutableStateOf<String?>(null)
        private set
    var showNewView by mutableStateOf(false)
        private set
    var showTemplates by mutableStateOf(false)
        private set

    // O1 (Lote 3): listas personalizadas. A chave do filtro ativo é
    // null = Todas, "p:<PROJETO>" = projeto fixo, "l:<id>" = lista
    // personalizada. O filtro afunila a visão atual (Hoje, Próximos,
    // Entrada, Feitas ou vista salva) — não substitui a visão.
    var activeListKey by mutableStateOf<String?>(null)
        private set
    var showNewList by mutableStateOf(false)
        private set
    var newListName by mutableStateOf("")
        private set
    var showListSheet by mutableStateOf(false)
        private set
    // Item 7 (2026-12-12): renomear lista personalizada.
    var renamingList by mutableStateOf<TaskList?>(null)
        private set
    var renameListName by mutableStateOf("")
        private set
    var renameListError by mutableStateOf<String?>(null)
        private set

    // Fase B (R2.2): pacote de reversão da última conclusão — o botão
    // "Desfazer conclusão" na visão Feitas vive enquanto ele existir.
    var lastReversal by mutableStateOf<CompletionReversal?>(null)
        private set

    init {
        scope.launch { deps.tasks.allTasksFlow().collect { tasks = it } }
        scope.launch { deps.habits.habitsFlow().collect { habits = it } }
        scope.launch { deps.tasks.savedViewsFlow().collect { savedViews = it } }
        scope.launch { deps.tasks.templatesFlow().collect { templates = it } }
        scope.launch { deps.tasks.taskListsFlow().collect { taskLists = it } }
        scope.launch {
            deps.tasks.occurrenceHistoryFlow().collect { history = it }
        }
        scope.launch { deps.entitlement.isProFlow.collect { isPro = it } }
        // Fase B (R8.1): opções de vista persistidas POR VISÃO. A chave
        // é a visão ativa; o que está gravado volta aos chips ao abrir
        // a tela, ao girar o celular e ao trocar de aba (antes era só
        // remember). A guarda de viewKey é a mesma de antes: emissão
        // da visão anterior não pode sobrescrever a atual. Vista salva
        // agrupa pela própria definição; as demais, pelo chip.
        scope.launch {
            snapshotFlow { viewKey }
                .distinctUntilChanged()
                .flatMapLatest { key -> deps.tasks.viewOptionsFlow(key) }
                .collect { stored ->
                    storedOptions = stored
                    if (stored.viewKey != viewKey) return@collect
                    sortMode = sortModeOf(stored.sortMode)
                    if (activeView == null) groupBy = groupByOf(stored.groupBy)
                }
        }
    }

    // Derivados (propriedades calculadas sobre os campos).
    val habitNames: Map<String, String>
        get() = habits.associate { it.id to it.name }
    val searching: Boolean
        get() = searchOpen && searchQuery.isNotBlank()
    val searchResults: List<TaskItem>
        get() = if (searching) {
            sortSmart(tasks.filter { taskMatchesQuery(it, searchQuery) }, todayDate)
        } else {
            emptyList()
        }
    val activeView: SavedView?
        get() = savedViews.firstOrNull { it.id == savedViewId }

    // Reorganização (preview aprovado 2026-12-09): quantos filtros
    // rápidos estão ativos — vira o selo no botão de filtro do topo.
    val activeQuickFilters: Int
        get() = (if (onlyP1) 1 else 0) +
            (if (onlyWithDue) 1 else 0) +
            (if (onlyWithReminder) 1 else 0)
    val viewKey: String
        get() = activeView?.let { "saved:" + it.id } ?: ("view:" + view.name)
    val counts: TaskCounts
        get() = taskCounts(withOccurrenceHistory(tasks, history), todayDate)
    val overdue: List<TaskItem>
        get() = overdueTasks(tasks, todayDate)
    val dueTodayCount: Int
        get() = tasks.count {
            !it.done && it.dueDate == today
        }

    // Nome e contagem da lista atual, para o seletor de lista.
    val activeListName: String
        get() = when (val key = activeListKey) {
            null -> "Todas"
            else -> if (key.startsWith("p:")) {
                TaskProject.entries.firstOrNull { it.name == key.removePrefix("p:") }?.label ?: "Lista"
            } else {
                taskLists.firstOrNull { "l:${it.id}" == key }?.name ?: "Lista"
            }
        }
    val activeListCount: Int
        get() = activeListKey?.let { listOpenCount(it) } ?: tasks.count { !it.done }
    val listedTasks: List<TaskItem>
        get() = tasks.filter { passesQuickFilters(it) && passesListFilter(it) }
    val overdueListed: List<TaskItem>
        get() = overdueTasks(listedTasks, todayDate)

    // Ações.

    /**
     * Troca de visão pelo segmentado: sai da vista salva e, se a
     * visão mudou de verdade, o chip de data da captura volta ao
     * padrão (antes: LaunchedEffect(view) — re-tocar a visão atual
     * não resetava o chip, e continua não resetando).
     */
    fun onViewChange(newView: TaskView) {
        savedViewId = null
        if (view != newView) {
            view = newView
            quickDue = QuickDue.DEFAULT
        }
    }

    fun onSavedViewSelect(id: String) {
        savedViewId = id
    }

    fun onSavedViewCreated(saved: SavedView) {
        scope.launch { deps.tasks.addSavedView(saved) }
        savedViewId = saved.id
        showNewView = false
    }

    fun deleteSavedView(id: String) {
        scope.launch {
            deps.tasks.deleteSavedView(id)
        }
        savedViewId = null
    }

    fun toggleSearch() {
        searchOpen = !searchOpen
        if (!searchOpen) searchQuery = ""
    }

    fun onSearchQueryChange(query: String) {
        searchQuery = query
    }

    fun onQuickTextChange(text: String) {
        // A1 (auditoria 2026-12-09): mesmo teto do formulário
        // (T4, 200) — o teto de 80 cortava títulos reais em
        // silêncio na captura rápida.
        if (text.length <= 200) quickText = text
    }

    fun onQuickDueChange(due: QuickDue) {
        quickDue = due
    }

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
        // Recomendação aprovada 2026-12-12: "!30m" sem data ancora
        // no horário (hoje) ou é descartado COM aviso — nunca vira
        // lembrete morto silencioso.
        val effectiveDue = parse.dueDate?.toYmd() ?: defaultDue
            ?: if (parse.repeat != null) today else null
        val (reminderSpecs, reminderDropped) = resolveReminderSpecs(
            specs = parse.reminderMinutes?.let {
                listOf(ReminderSpec(ReminderType.RELATIVE, minuteOffset = it))
            } ?: emptyList(),
            dueDate = effectiveDue,
            dueTime = parse.dueTime,
            today = todayDate,
        )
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
                    // Auditoria 2026-12-11: repetição sem data nunca
                    // repetia (a próxima ocorrência exige prazo). Como
                    // no formulário, a série sem data começa hoje.
                    dueDate = effectiveDue,
                    dueTime = parse.dueTime,
                    repeatRule = parse.repeat?.let { repeatLabel(it) } ?: "",
                    repeatSpec = parse.repeat?.let { encodeRepeatSpec(it) } ?: "",
                    // R3.3 (Fase C): "!30m" vira lembrete (resolvido
                    // acima); "por 30min" vira a duração estimada.
                    reminderMinutesBefore = reminderSpecs
                        .firstOrNull { it.type == ReminderType.RELATIVE }
                        ?.minuteOffset,
                    reminders = reminderSpecs,
                    durationMinutes = parse.durationMinutes,
                ),
            )
            if (reminderDropped) {
                snackbarHostState.showSnackbar(
                    message = "Tarefa criada sem o lembrete: " +
                        "lembrete relativo precisa de data ou horário.",
                    withDismissAction = true,
                    duration = SnackbarDuration.Long,
                )
            }
        }
    }

    fun openFilters() {
        showFilters = true
    }

    fun closeFilters() {
        showFilters = false
    }

    fun onSortModeChange(mode: TaskSortMode) {
        sortMode = mode
        persistViewOptions(newSortMode = mode)
        showFilters = false
    }

    fun onGroupByChange(newGroup: TaskGroupBy) {
        groupBy = newGroup
        persistViewOptions(newGroupBy = newGroup)
        showFilters = false
    }

    fun onOnlyP1Change(value: Boolean) {
        onlyP1 = value
    }

    fun onOnlyWithDueChange(value: Boolean) {
        onlyWithDue = value
    }

    fun onOnlyWithReminderChange(value: Boolean) {
        onlyWithReminder = value
    }

    fun openTemplates() {
        showFilters = false
        showTemplates = true
    }

    fun closeTemplates() {
        showTemplates = false
    }

    fun instantiateTemplate(templateId: String) {
        if (taskCapReached()) {
            showTemplates = false
            onOpenPaywall()
        } else {
            scope.launch { deps.tasks.instantiateTemplate(templateId, today) }
            showTemplates = false
        }
    }

    fun saveTemplate(name: String, items: List<NewTask>) {
        scope.launch { deps.tasks.saveTemplate(name, items) }
    }

    fun deleteTemplate(templateId: String) {
        scope.launch { deps.tasks.deleteTemplate(templateId) }
    }

    fun openNewView() {
        showNewView = true
    }

    fun openNewViewFromFilters() {
        showFilters = false
        showNewView = true
    }

    fun closeNewView() {
        showNewView = false
    }

    fun openListSheet() {
        showListSheet = true
    }

    fun closeListSheet() {
        showListSheet = false
    }

    fun onListSelect(key: String?) {
        activeListKey = key
        showListSheet = false
    }

    fun openNewList() {
        showListSheet = false
        showNewList = true
        newListName = ""
    }

    fun closeNewList() {
        showNewList = false
    }

    fun onNewListNameChange(text: String) {
        if (text.length <= 40) newListName = text
    }

    fun createList() {
        scope.launch {
            val id = deps.tasks.addTaskList(newListName.trim())
            activeListKey = "l:$id"
        }
        showNewList = false
    }

    /** Excluir tarefa com desfazer (2026-12-12): snackbar global. */
    fun onTaskDeleted(deletion: TaskDeletion?) {
        if (deletion == null) return
        scope.launch {
            if (deps.showUndoSnackbar("Tarefa excluída")) {
                deps.tasks.undoDelete(deletion)
            }
        }
    }

    fun openRenameList(list: TaskList) {
        showListSheet = false
        renamingList = list
        renameListName = list.name
        renameListError = null
    }

    fun closeRenameList() {
        renamingList = null
        renameListError = null
    }

    fun onRenameListNameChange(text: String) {
        if (text.length <= 40) {
            renameListName = text
            renameListError = null
        }
    }

    fun confirmRenameList() {
        val list = renamingList ?: return
        val name = renameListName.trim()
        // Mesma validação de criar (não vazio, até 40) + duplicado:
        // nome igual ao de outra lista ou projeto fixo confundiria o
        // #Nome da captura rápida.
        val normalized = name.lowercase()
        val duplicate = taskLists.any {
            it.id != list.id && it.name.trim().lowercase() == normalized
        } || TaskProject.entries.any {
            it.label.lowercase() == normalized
        }
        if (name.isEmpty()) {
            renameListError = "Dê um nome à lista"
            return
        }
        if (duplicate) {
            renameListError = "Já existe uma lista com esse nome"
            return
        }
        scope.launch { deps.tasks.renameTaskList(list.id, name) }
        renamingList = null
        renameListError = null
    }

    /** Excluir lista com desfazer: tarefas voltam p/ Entrada já. */
    fun deleteList(list: TaskList) {
        showListSheet = false
        if (activeListKey == "l:${list.id}") activeListKey = null
        scope.launch {
            val deletion = deps.tasks.deleteTaskListWithUndo(list.id)
                ?: return@launch
            if (deps.showUndoSnackbar("Lista excluída")) {
                deps.tasks.undoDeleteTaskList(deletion)
            }
        }
    }

    fun toggleExpand(taskId: String) {
        expandedId = if (expandedId == taskId) null else taskId
    }

    fun toggleOverdueCollapsed() {
        overdueCollapsed = !overdueCollapsed
    }

    fun toggleDoneTodayExpanded() {
        doneTodayExpanded = !doneTodayExpanded
    }

    fun toggleSession(session: Session) {
        collapsedSessions =
            if (session in collapsedSessions) {
                collapsedSessions - session
            } else {
                collapsedSessions + session
            }
    }

    fun onProxDaySelect(key: String) {
        proxSelectedKey = key
    }

    /** Concluir pelo cartão "Próxima" (Lote 1). */
    fun completeTask(task: TaskItem) {
        scope.launch {
            val reversal = deps.tasks.setDone(task.id, true)
            onTaskCompleted(reversal)
        }
    }

    /** Adiar pelo cartão "Próxima" (Lote 1). */
    fun postponeTask(task: TaskItem) {
        val target = postponeTarget(task.dueDate, todayDate)
        scope.launch {
            deps.tasks.setDueDate(task.id, target.toString())
        }
    }

    /** "Reagendar" do "Ficou para trás": empurra todas para hoje (item 1). */
    fun rescheduleAllOverdue() {
        scope.launch {
            deps.tasks.rescheduleAllOverdue(
                today, today,
            )
        }
    }

    // Fase B (R2.2): desfazer conclusão — snackbar com ação (~8s) e o
    // botão "Desfazer conclusão" na visão Feitas enquanto houver pacote.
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

    // Helpers (antes: funções locais da TasksScreen).

    private fun persistViewOptions(
        newSortMode: TaskSortMode = sortMode,
        newGroupBy: TaskGroupBy = groupBy,
    ) {
        // A chave é capturada na chamada, como no closure original.
        val key = viewKey
        scope.launch {
            deps.tasks.setViewOptions(
                key, groupByValue(newGroupBy), newSortMode.name,
            )
        }
    }

    // Lote 1: filtros rápidos (Só P1 / Com prazo / Com lembrete) — valem
    // para as listas da tela; contadores, subtítulo e progresso do dia
    // continuam globais (são os fatos do dia, não da filtragem).
    // Público porque a visão Feitas filtra com ele na tela.
    fun passesQuickFilters(task: TaskItem): Boolean {
        if (onlyP1 && task.priority != 1) return false
        if (onlyWithDue && task.dueDate == null) return false
        if (onlyWithReminder && task.reminders.isEmpty()) return false
        return true
    }

    // O1 (Lote 3): a lista da tarefa é a personalizada (listId) ou o
    // projeto fixo. A tarefa só passa se estiver na lista filtrada.
    private fun passesListFilter(task: TaskItem): Boolean {
        val key = activeListKey ?: return true
        return if (key.startsWith("l:")) {
            task.listId == key.removePrefix("l:")
        } else {
            task.listId == null && task.project.name == key.removePrefix("p:")
        }
    }

    // Contagem de tarefas abertas por lista (para a folha de listas).
    fun listOpenCount(key: String): Int = tasks.count { task ->
        !task.done && if (key.startsWith("l:")) {
            task.listId == key.removePrefix("l:")
        } else {
            task.listId == null && task.project.name == key.removePrefix("p:")
        }
    }

    // Teto do grátis (2026-11-01): vale para captura rápida e modelos.
    // No teto, o paywall abre como convite e o texto digitado FICA —
    // nada se perde nem trava.
    private fun taskCapReached(): Boolean =
        !canCreateTask(tasks.count { !it.done }, isPro)
}
