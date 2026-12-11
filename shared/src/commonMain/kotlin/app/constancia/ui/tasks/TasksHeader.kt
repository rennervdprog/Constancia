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


internal fun LazyListScope.tasksHeaderSection(
    view: TaskView,
    activeView: SavedView?,
    tasks: List<TaskItem>,
    todayDate: LocalDate,
    dueTodayCount: Int,
    overdue: List<TaskItem>,
    searchOpen: Boolean,
    showFilters: Boolean,
    activeQuickFilters: Int,
    toggleSearch: () -> Unit,
    openFilters: () -> Unit,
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
                    onClick = toggleSearch,
                )
                Spacer(Modifier.width(8.dp))
                HeaderIconButton(
                    icon = Icons.Filled.Tune,
                    contentDescription = "Ajustes da lista",
                    tag = "tasks_filters_btn",
                    active = showFilters,
                    onClick = openFilters,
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
}

internal fun LazyListScope.tasksSearchFieldSection(
    searchOpen: Boolean,
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
) {
    // O2: campo de busca (resultados substituem a visão atual
    // enquanto houver texto — a busca é global, todas as listas).
    if (searchOpen) {
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = onSearchQueryChange,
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
}

/** Botão circular do cabeçalho (busca / ajustes da lista). */
@Composable
internal fun HeaderIconButton(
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
