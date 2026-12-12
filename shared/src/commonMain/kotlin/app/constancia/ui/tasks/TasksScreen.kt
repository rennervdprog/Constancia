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

/**
 * Aba Tarefas (redesenho aprovado): cabeçalho enxuto com busca e
 * ajustes, resumo dinâmico, captura rápida fina e um controle
 * segmentado para as visões. Ordenar, agrupar, modelos, nova vista e a
 * legenda de cores vivem na folha "Ajustes da lista". A visão Hoje
 * destaca as atrasadas numa faixa própria, agrupa as pendências (por
 * sessão, no padrão) e recolhe as Feitas hoje no fim.
 *
 * Refatoração de organização (2026-12-11, sem mudança de
 * comportamento): estado e ações vivem em [TasksStateHolder]; o
 * layout é montado a partir das seções em TasksHeader.kt,
 * TasksCapture.kt, TasksViewsRow.kt, TasksSections.kt,
 * TasksFilters.kt e TaskLists.kt. Aqui ficam só a criação do holder,
 * a sequência de itens da lista (a mesma de antes, item a item) e as
 * folhas/diálogos hospedados sobre a tela.
 */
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

    // Linha de tarefa (TaskRowItem) com o estado da tela ligado; as
    // seções só recebem esta função e a chamam por tarefa.
    val rowContent: @Composable (TaskItem) -> Unit = { task ->
        TaskRowItem(
            task = task,
            todayDate = holder.todayDate,
            habitName = task.habitId?.let { holder.habitNames[it] },
            expanded = holder.expandedId == task.id,
            onToggleExpand = { holder.toggleExpand(task.id) },
            deps = deps,
            scope = scope,
            onCompleted = holder::onTaskCompleted,
            onDeleted = holder::onTaskDeleted,
            listName = task.listId?.let { id ->
                holder.taskLists.firstOrNull { it.id == id }?.name
            },
            listColorHex = task.listId?.let { id ->
                holder.taskLists.firstOrNull { it.id == id }?.colorHex
            },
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
            tasksHeaderSection(
                view = holder.view,
                activeView = holder.activeView,
                tasks = holder.tasks,
                todayDate = holder.todayDate,
                dueTodayCount = holder.dueTodayCount,
                overdue = holder.overdue,
                searchOpen = holder.searchOpen,
                showFilters = holder.showFilters,
                activeQuickFilters = holder.activeQuickFilters,
                toggleSearch = holder::toggleSearch,
                openFilters = holder::openFilters,
            )
            tasksCaptureSection(
                quickText = holder.quickText,
                onQuickTextChange = holder::onQuickTextChange,
                quickAddParsed = holder::quickAddParsed,
                todayDate = holder.todayDate,
                taskLists = holder.taskLists,
            )
            tasksDateChipsSection(
                quickDue = holder.quickDue,
                view = holder.view,
                onQuickDueChange = holder::onQuickDueChange,
            )
            tasksListPickerSection(
                activeListName = holder.activeListName,
                activeListCount = holder.activeListCount,
                openListSheet = holder::openListSheet,
            )
            tasksViewsRowSection(
                counts = holder.counts,
                savedViewId = holder.savedViewId,
                view = holder.view,
                savedViews = holder.savedViews,
                onViewChange = holder::onViewChange,
                onSavedViewSelect = holder::onSavedViewSelect,
                openNewView = holder::openNewView,
            )
            tasksSearchFieldSection(
                searchOpen = holder.searchOpen,
                searchQuery = holder.searchQuery,
                onSearchQueryChange = holder::onSearchQueryChange,
            )
            val activeView = holder.activeView
            if (holder.searching) {
                tasksSearchResultsSection(
                    searchResults = holder.searchResults,
                    rowContent = rowContent,
                )
            } else if (activeView != null) {
                tasksSavedViewSection(
                    activeView = activeView,
                    tasks = holder.tasks,
                    sortMode = holder.sortMode,
                    todayDate = holder.todayDate,
                    deleteSavedView = holder::deleteSavedView,
                    rowContent = rowContent,
                )
            } else when (holder.view) {
                TaskView.ENTRADA -> tasksEntradaSection(
                    listedTasks = holder.listedTasks,
                    sortMode = holder.sortMode,
                    groupBy = holder.groupBy,
                    todayDate = holder.todayDate,
                    rowContent = rowContent,
                )
                TaskView.HOJE -> tasksHojeSection(
                    listedTasks = holder.listedTasks,
                    tasks = holder.tasks,
                    overdueListed = holder.overdueListed,
                    sortMode = holder.sortMode,
                    groupBy = holder.groupBy,
                    today = holder.today,
                    todayDate = holder.todayDate,
                    collapsedSessions = holder.collapsedSessions,
                    overdueCollapsed = holder.overdueCollapsed,
                    doneTodayExpanded = holder.doneTodayExpanded,
                    completeTask = holder::completeTask,
                    postponeTask = holder::postponeTask,
                    rescheduleAllOverdue = holder::rescheduleAllOverdue,
                    toggleOverdueCollapsed = holder::toggleOverdueCollapsed,
                    toggleDoneTodayExpanded = holder::toggleDoneTodayExpanded,
                    toggleSession = holder::toggleSession,
                    rowContent = rowContent,
                )
                TaskView.PROXIMOS -> tasksProximosSection(
                    listedTasks = holder.listedTasks,
                    sortMode = holder.sortMode,
                    todayDate = holder.todayDate,
                    savedViews = holder.savedViews,
                    searchOpen = holder.searchOpen,
                    proxSelectedKey = holder.proxSelectedKey,
                    onProxDaySelect = holder::onProxDaySelect,
                    listState = listState,
                    scope = scope,
                    rowContent = rowContent,
                )
                TaskView.FEITAS -> tasksFeitasSection(
                    tasks = holder.tasks,
                    history = holder.history,
                    sortMode = holder.sortMode,
                    groupBy = holder.groupBy,
                    todayDate = holder.todayDate,
                    lastReversal = holder.lastReversal,
                    passesQuickFilters = holder::passesQuickFilters,
                    undoLastCompletion = holder::undoLastCompletion,
                    rowContent = rowContent,
                )
            }
        }

        // Snackbar: host global no App (2026-12-12).
    }

    if (holder.showNewView) {
        NewSavedViewSheet(
            onDismiss = holder::closeNewView,
            onSave = holder::onSavedViewCreated,
        )
    }
    if (holder.showNewList) {
        NewTaskListDialog(
            name = holder.newListName,
            onNameChange = holder::onNewListNameChange,
            onDismiss = holder::closeNewList,
            onCreate = holder::createList,
        )
    }
    holder.renamingList?.let {
        RenameTaskListDialog(
            name = holder.renameListName,
            error = holder.renameListError,
            onNameChange = holder::onRenameListNameChange,
            onDismiss = holder::closeRenameList,
            onConfirm = holder::confirmRenameList,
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
            onRenameList = holder::openRenameList,
            onDeleteList = holder::deleteList,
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
