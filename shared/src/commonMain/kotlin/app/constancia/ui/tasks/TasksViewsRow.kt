package app.constancia.ui.tasks

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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


internal fun LazyListScope.tasksViewsRowSection(
    counts: TaskCounts,
    savedViewId: String?,
    view: TaskView,
    savedViews: List<SavedView>,
    onViewChange: (TaskView) -> Unit,
    onSavedViewSelect: (String) -> Unit,
    openNewView: () -> Unit,
) {
    item {
        // Uma linha de controle: as quatro visões num segmentado.
        // A7 (2026-12-12): em 320dp a contagem de "Próximos" era
        // cortada — fonte menor, respiro menor e pesos proporcionais
        // ao rótulo só na largura estreita; acima dela, nada muda.
        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
        val compact = maxWidth < 340.dp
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
                onClick = { onViewChange(TaskView.HOJE) },
                compact = compact,
                modifier = Modifier.weight(if (compact) 0.8f else 1f),
            )
            ViewSegment(
                label = "Próximos",
                count = counts.proximos,
                selected = savedViewId == null && view == TaskView.PROXIMOS,
                tag = "view_chip_PROXIMOS",
                onClick = { onViewChange(TaskView.PROXIMOS) },
                compact = compact,
                modifier = Modifier.weight(if (compact) 1.25f else 1f),
            )
            ViewSegment(
                label = "Entrada",
                count = counts.entrada,
                selected = savedViewId == null && view == TaskView.ENTRADA,
                tag = "view_chip_ENTRADA",
                onClick = { onViewChange(TaskView.ENTRADA) },
                compact = compact,
                modifier = Modifier.weight(if (compact) 1.05f else 1f),
            )
            ViewSegment(
                label = "Feitas",
                count = counts.feitas,
                selected = savedViewId == null && view == TaskView.FEITAS,
                tag = "view_chip_FEITAS",
                onClick = { onViewChange(TaskView.FEITAS) },
                compact = compact,
                modifier = Modifier.weight(if (compact) 0.9f else 1f),
            )
        }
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
                            onClick = { onSavedViewSelect(saved.id) },
                        )
                    }
                }
                item {
                    NewViewChip(onClick = openNewView)
                }
            }
        }
    }
}

/** Segmento de visão: selecionado em roxo da marca, com o contador. */
@Composable
internal fun ViewSegment(
    label: String,
    count: Int,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(99.dp))
            .background(if (selected) scheme.primary else Color.Transparent)
            .testTag(tag)
            .clickable(onClick = onClick)
            .padding(horizontal = if (compact) 2.dp else 5.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(
                fontSize = if (compact) 11.sp else 12.5.sp,
                fontWeight = FontWeight.ExtraBold,
            ),
            color = if (selected) scheme.onPrimary else extra.ink2,
            maxLines = 1,
            softWrap = false,
        )
        Spacer(Modifier.width(if (compact) 3.dp else 4.dp))
        Text(
            text = count.toString(),
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = if (compact) 10.sp else 10.5.sp,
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

/** Chip de vista salva (item 10): pílula com o ponto da cor da vista. */
@Composable
internal fun SavedViewChip(view: SavedView, selected: Boolean, onClick: () -> Unit) {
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
internal fun NewViewChip(onClick: () -> Unit) {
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
