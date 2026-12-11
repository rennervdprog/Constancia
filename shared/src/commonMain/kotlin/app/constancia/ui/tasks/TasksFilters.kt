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


@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
internal fun TasksFilterSheet(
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

@Composable
internal fun FilterSectionLabel(text: String) {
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
internal fun FilterOptionChip(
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

@Composable
internal fun FilterLinkRow(text: String, tag: String, onClick: () -> Unit) {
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
internal fun Legend(includeTopPadding: Boolean = true) {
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
internal fun LegendDot(color: Color, label: String) {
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

