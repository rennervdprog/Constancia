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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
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


internal fun LazyListScope.tasksListPickerSection(
    activeListName: String,
    activeListCount: Int,
    openListSheet: () -> Unit,
) {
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
                    "${activeListName} ${activeListCount}"
                } else {
                    activeListName
                },
                onClick = openListSheet,
            )
        }
    }
}

/** Reorganização (preview aprovado 2026-12-09): folha de listas — Todas, os projetos fixos, as listas personalizadas (cada um com a contagem de abertas) e "+ Nova lista". */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun ListPickerSheet(
    taskLists: List<TaskList>,
    activeListKey: String?,
    totalOpen: Int,
    openCount: (String) -> Int,
    onDismiss: () -> Unit,
    onSelect: (String?) -> Unit,
    onNewList: () -> Unit,
    // Item 7 (2026-12-12): renomear/excluir lista personalizada.
    onRenameList: (TaskList) -> Unit = {},
    onDeleteList: (TaskList) -> Unit = {},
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
                    onRename = { onRenameList(list) },
                    onDelete = { onDeleteList(list) },
                    renameTag = "list_rename_${list.id}",
                    deleteTag = "list_delete_${list.id}",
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
internal fun ListSheetRow(
    label: String,
    count: Int?,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit,
    onRename: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null,
    renameTag: String? = null,
    deleteTag: String? = null,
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
        if (onRename != null) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .then(
                        if (renameTag != null) {
                            Modifier.testTag(renameTag)
                        } else {
                            Modifier
                        },
                    )
                    .clickable(onClick = onRename),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = "Renomear lista $label",
                    tint = extra.ink2,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
        if (onDelete != null) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .then(
                        if (deleteTag != null) {
                            Modifier.testTag(deleteTag)
                        } else {
                            Modifier
                        },
                    )
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    Icons.Filled.Delete,
                    contentDescription = "Excluir lista $label",
                    tint = scheme.error,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

/** Item 7 (2026-12-12): renomear lista, com erro de validação visível. */
@Composable
internal fun RenameTaskListDialog(
    name: String,
    error: String?,
    onNameChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Renomear lista") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = onNameChange,
                    placeholder = { Text("Ex.: Faculdade") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                        .testTag("list_rename_field"),
                )
                if (error != null) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier.testTag("list_rename_error"),
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = onConfirm,
                modifier = Modifier.testTag("list_rename_confirm"),
            ) { Text("Salvar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}

@Composable
internal fun ListPickerChip(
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
internal fun NewTaskListDialog(
    name: String,
    onNameChange: (String) -> Unit,
    onDismiss: () -> Unit,
    onCreate: () -> Unit,
) {
    // O1 (Lote 3): criar lista personalizada. O nome vira o #Nome da
    // captura rápida (sem espaços: "Prova final" = #provafinal).
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Nova lista") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = onNameChange,
                    placeholder = { Text("Ex.: Faculdade") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("list_name_field"),
                )
                Text(
                    text = "Na captura rápida, use #${name.trim().ifBlank { "nome" }} para mandar a tarefa para cá.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = name.isNotBlank(),
                onClick = onCreate,
                modifier = Modifier.testTag("list_create_confirm"),
            ) { Text("Criar") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancelar") }
        },
    )
}
