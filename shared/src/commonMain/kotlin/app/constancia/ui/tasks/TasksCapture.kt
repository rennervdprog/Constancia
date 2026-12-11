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


internal fun LazyListScope.tasksCaptureSection(
    quickText: String,
    onQuickTextChange: (String) -> Unit,
    quickAddParsed: (QuickAddParse) -> Unit,
    todayDate: LocalDate,
    taskLists: List<TaskList>,
) {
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
                onTextChange = onQuickTextChange,
                onAdd = quickAddParsed,
                today = todayDate,
                inputTag = "tasks_quick_input",
                addTag = "tasks_quick_add",
                placeholder = "Capturar uma tarefa…",
                customLists = taskLists,
            )
        }
    }
}

internal fun LazyListScope.tasksDateChipsSection(
    quickDue: QuickDue,
    view: TaskView,
    onQuickDueChange: (QuickDue) -> Unit,
) {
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
                onClick = { onQuickDueChange(QuickDue.TODAY) },
            )
            FilterOptionChip(
                label = "Amanhã",
                selected = chipTomorrow,
                tag = "quick_chip_tomorrow",
                onClick = { onQuickDueChange(QuickDue.TOMORROW) },
            )
            FilterOptionChip(
                label = "Sem data",
                selected = chipNoDate,
                tag = "quick_chip_nodate",
                onClick = { onQuickDueChange(QuickDue.NODATE) },
            )
        }
    }
}

