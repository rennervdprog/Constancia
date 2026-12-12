package app.constancia.ui.tasks

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.EventBusy
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.List as ListIcon
import androidx.compose.material.icons.filled.Notes
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.constancia.AppDeps
import app.constancia.domain.RepeatBase
import app.constancia.domain.RepeatFreq
import app.constancia.domain.RepeatRule
import app.constancia.domain.WEEKDAYS_ISO_PT
import app.constancia.domain.dueDateLabel
import app.constancia.domain.effectiveRepeatSpec
import app.constancia.domain.encodeRepeatSpec
import app.constancia.domain.normalizedTimeOrNull
import app.constancia.domain.repeatLabel
import app.constancia.domain.resolveReminderSpecs
import app.constancia.domain.sessionForHour
import app.constancia.domain.sessionForTimeText
import app.constancia.model.NewTask
import app.constancia.model.Session
import app.constancia.model.Subtask
import app.constancia.model.TaskItem
import app.constancia.model.TaskProject
import app.constancia.model.isoDayNumberCompat
import app.constancia.theme.constanciaExtra
import app.constancia.model.toLocalDate
import app.constancia.model.todayYmd
import app.constancia.ui.common.ConstanciaDatePickerDialog
import app.constancia.ui.common.CtaButton
import app.constancia.ui.common.SegmentedRow
import app.constancia.ui.common.SheetSectionLabel
import app.constancia.ui.common.TimePickerDialog
import app.constancia.ui.common.TimeTextField
import kotlinx.coroutines.launch
import kotlinx.datetime.Clock
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/**
 * Formulário completo de tarefa na variante Linhas (aprovada pelo
 * Renner em 2026-12-11 a partir da prévia com Antes/Linhas/Etapas):
 * título em foco, essenciais (Quando, Lista, Prioridade) em linhas
 * com o valor atual que expandem no lugar, o resto em "Mais
 * detalhes" recolhido e salvar fixo no rodapé. Sem [existing],
 * cria; com [existing], edita a tarefa (mesma tela, estados
 * preenchidos — auditoria de 2026-10-30: antes não havia edição,
 * só excluir e recriar). Só a apresentação mudou em relação ao
 * formulário expandido anterior: campos, padrões, validações e
 * salvamento são os mesmos.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NewTaskSheet(
    deps: AppDeps,
    onDismiss: () -> Unit,
    existing: TaskItem? = null,
) {
    val scope = rememberCoroutineScope()
    val scheme = MaterialTheme.colorScheme
    val today = remember { todayYmd() }
    val todayDate = remember { today.toLocalDate() }
    val editing = existing != null

    // Datas fora das 3 opções rápidas (edição de tarefa com outra
    // data, ex.: daqui a 5 dias ou atrasada) ficam guardadas à parte
    // e valem enquanto a escolha for a "personalizada" (3 no quando,
    // 5 no prazo).
    val existingDue = remember { existing?.dueDate?.toLocalDate() }
    val existingDeadline = remember { existing?.deadlineDate?.toLocalDate() }
    val existingRule = remember {
        existing?.let {
            effectiveRepeatSpec(
                it.repeatSpec, it.repeatRule, existingDue ?: todayDate,
            )
        }
    }

    var name by remember { mutableStateOf(existing?.title ?: "") }
    var project by remember {
        mutableStateOf(existing?.project ?: TaskProject.ENTRADA)
    }
    // O1 (Lote 3): lista personalizada da tarefa (null = projeto fixo).
    // Escolher uma lista fixa o projeto em Entrada (a lista é a
    // identidade); escolher um projeto fixo limpa a lista.
    val taskLists by deps.tasks.taskListsFlow().collectAsState(initial = emptyList())
    var listId by remember { mutableStateOf(existing?.listId) }
    var priority by remember { mutableStateOf(existing?.priority ?: 2) } // 1 alta, 2 média, 3 baixa
    var customDue by remember {
        mutableStateOf(
            existingDue?.takeIf {
                it != todayDate && it != todayDate.plus(DatePeriod(days = 1))
            },
        )
    }
    var dueChoice by remember {
        // 0 sem data, 1 hoje, 2 amanhã, 3 = data atual (edição)
        mutableStateOf(
            when {
                existingDue == null -> if (editing) 0 else 1
                existingDue == todayDate -> 1
                existingDue == todayDate.plus(DatePeriod(days = 1)) -> 2
                else -> 3
            },
        )
    }
    var session by remember {
        // Padrão = sessão da hora atual (antes o formulário fixava
        // Manhã e a captura rápida caía sempre na Tarde).
        mutableStateOf(
            existing?.session ?: sessionForHour(
                Clock.System.now()
                    .toLocalDateTime(TimeZone.currentSystemDefault()).hour,
            ),
        )
    }
    var timeText by remember { mutableStateOf(existing?.dueTime ?: "") }
    var showTimePicker by remember { mutableStateOf(false) }
    // T2: seletores de data (calendário) do Quando e do Prazo final.
    var showDuePicker by remember { mutableStateOf(false) }
    var showDeadlinePicker by remember { mutableStateOf(false) }
    // Item 7: construtor de recorrência estruturada.
    var repeatOn by remember { mutableStateOf(existingRule != null) }
    var freq by remember {
        mutableStateOf(existingRule?.freq ?: RepeatFreq.DAILY)
    }
    var interval by remember { mutableStateOf(existingRule?.interval ?: 1) }
    var weekdays by remember {
        mutableStateOf(existingRule?.weekdays ?: emptySet())
    }
    var monthlyMode by remember {
        // 0 = no dia, 1 = na Nª semana
        mutableStateOf(if (existingRule?.monthWeek != null) 1 else 0)
    }
    var monthWeek by remember { mutableStateOf(existingRule?.monthWeek ?: 1) }
    var repeatBase by remember {
        mutableStateOf(existingRule?.base ?: RepeatBase.DUE_DATE)
    }
    var endsMonths by remember {
        // null = nunca; na edição, término que não é +1/+3/+6/+12
        // meses da âncora fica como data personalizada.
        mutableStateOf(
            existingRule?.endsOn?.let { ends ->
                val anchor = existingDue ?: todayDate
                listOf(1, 3, 6, 12).firstOrNull {
                    anchor.plus(DatePeriod(months = it)) == ends
                }
            },
        )
    }
    var customEndsOn by remember {
        mutableStateOf(
            existingRule?.endsOn?.takeIf { ends ->
                val anchor = existingDue ?: todayDate
                listOf(1, 3, 6, 12).none {
                    anchor.plus(DatePeriod(months = it)) == ends
                }
            },
        )
    }
    // Itens 8 e 9: prazo final, duração estimada e lembrete.
    var customDeadline by remember {
        mutableStateOf(
            existingDeadline?.takeIf { dl ->
                dl != todayDate &&
                    dl != todayDate.plus(DatePeriod(days = 1)) &&
                    dl != todayDate.plus(DatePeriod(days = 7)) &&
                    dl != todayDate.plus(DatePeriod(days = 30))
            },
        )
    }
    var deadlineChoice by remember {
        // 0 sem, 1 hoje, 2 amanhã, 3 +7d, 4 +30d, 5 = data atual (edição)
        mutableStateOf(
            when (existingDeadline) {
                null -> 0
                todayDate -> 1
                todayDate.plus(DatePeriod(days = 1)) -> 2
                todayDate.plus(DatePeriod(days = 7)) -> 3
                todayDate.plus(DatePeriod(days = 30)) -> 4
                else -> 5
            },
        )
    }
    var duration by remember { mutableStateOf(existing?.durationMinutes) }
    // Fase C (R6.1): o lembrete virou LISTA (relativos + absolutos).
    var reminderSpecs by remember {
        mutableStateOf<List<app.constancia.model.ReminderSpec>>(
            existing?.reminders?.map {
                app.constancia.model.ReminderSpec(
                    it.type, it.minuteOffset, it.atMillis,
                )
            } ?: emptyList(),
        )
    }
    // Fase A (desvio vínculo): hábito vinculado — concluir a tarefa
    // marca o hábito do dia. Até aqui habitId só existia no modelo.
    val habits by deps.habits.habitsFlow()
        .collectAsState(initial = emptyList())
    var habitId by remember { mutableStateOf(existing?.habitId) }
    var note by remember { mutableStateOf(existing?.note ?: "") }
    var subs by remember {
        mutableStateOf<List<Subtask>>(existing?.subtasks ?: emptyList())
    }
    var subText by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    val anchorDate = when (dueChoice) {
        2 -> todayDate.plus(DatePeriod(days = 1))
        3 -> customDue ?: todayDate
        else -> todayDate
    }

    fun currentRule(): RepeatRule? {
        if (!repeatOn) return null
        return RepeatRule(
            freq = freq,
            interval = interval.coerceIn(1, 12),
            weekdays = if (freq == RepeatFreq.WEEKLY) {
                weekdays.ifEmpty { setOf(anchorDate.isoDayNumberCompat()) }
            } else {
                emptySet()
            },
            monthDay = if (freq == RepeatFreq.MONTHLY && monthlyMode == 0) {
                anchorDate.dayOfMonth
            } else {
                null
            },
            monthWeek = if (freq == RepeatFreq.MONTHLY && monthlyMode == 1) {
                monthWeek
            } else {
                null
            },
            monthWeekday = if (freq == RepeatFreq.MONTHLY && monthlyMode == 1) {
                anchorDate.isoDayNumberCompat()
            } else {
                null
            },
            month = if (freq == RepeatFreq.YEARLY) {
                anchorDate.monthNumber
            } else {
                null
            },
            base = repeatBase,
            endsOn = endsMonths?.let {
                anchorDate.plus(DatePeriod(months = it))
            } ?: customEndsOn,
        )
    }

    fun addSub() {
        val v = subText.trim()
        if (v.isEmpty()) return
        subs = subs + Subtask(
            id = "",
            taskId = existing?.id ?: "",
            title = v,
            done = false,
            sortOrder = subs.size,
        )
        subText = ""
    }

    // Linhas (2026-12-11, variante aprovada na prévia): os
    // essenciais viram linhas que expandem no lugar; o resto mora
    // em "Mais detalhes" recolhido. Ao editar uma tarefa que já
    // tem detalhes preenchidos, o grupo abre expandido — nada
    // preenchido fica escondido. Só a apresentação muda: campos,
    // padrões, validações e salvamento são os mesmos de antes.
    var expandedRow by remember { mutableStateOf<String?>(null) }
    var moreOpen by remember {
        mutableStateOf(
            editing && (
                existingRule != null ||
                    !existing?.reminders.isNullOrEmpty() ||
                    existing?.durationMinutes != null ||
                    existing?.deadlineDate != null ||
                    existing?.habitId != null ||
                    !existing?.subtasks.isNullOrEmpty() ||
                    !existing?.note.isNullOrBlank()
                ),
        )
    }
    fun toggleRow(key: String) {
        expandedRow = if (expandedRow == key) null else key
    }
    val nameFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (!editing) runCatching { nameFocus.requestFocus() }
    }

    // Valores exibidos nas linhas (o resumo de cada ajuste).
    val sessionLabel = when (session) {
        Session.MANHA -> "Manhã"
        Session.TARDE -> "Tarde"
        Session.NOITE -> "Noite"
    }
    val quandoValue = buildString {
        append(
            when (dueChoice) {
                0 -> "Sem data"
                1 -> "Hoje"
                2 -> "Amanhã"
                else -> customDue?.let { dueDateLabel(it, todayDate) }
                    ?: "Hoje"
            },
        )
        if (dueChoice != 0) append(" · ").append(sessionLabel)
        if (timeText.isNotBlank()) {
            append(" · ").append(
                normalizedTimeOrNull(timeText.trim()) ?: timeText.trim(),
            )
        }
    }
    val listaValue = listId?.let { id ->
        taskLists.firstOrNull { it.id == id }?.name ?: "Lista"
    } ?: project.label
    val prioridadeValue = when (priority) {
        1 -> "Alta"
        3 -> "Baixa"
        else -> "Média"
    }
    val repetirValue = if (repeatOn) {
        currentRule()?.let { repeatLabel(it) } ?: "Repete"
    } else {
        "Não repete"
    }
    val lembretesValue = when (reminderSpecs.size) {
        0 -> "Sem lembrete"
        1 -> "1 lembrete"
        else -> "${reminderSpecs.size} lembretes"
    }
    val duracaoValue = duration?.let {
        app.constancia.domain.durationLabel(it)
    } ?: "Nenhuma"
    val prazoValue = when (deadlineChoice) {
        1 -> "Hoje"
        2 -> "Amanhã"
        3 -> "+7 dias"
        4 -> "+30 dias"
        5 -> customDeadline?.let { dueDateLabel(it, todayDate) }
            ?: "Sem prazo"
        else -> "Sem prazo"
    }
    val habitoValue = habitId?.let { id ->
        habits.firstOrNull { it.id == id }?.name ?: "Vinculado"
    } ?: "Nenhum"
    val subtarefasValue = when {
        subs.isEmpty() -> "Nenhuma"
        subs.any { it.done } ->
            "${subs.count { it.done }} de ${subs.size} feitas"
        subs.size == 1 -> "1 subtarefa"
        else -> "${subs.size} subtarefas"
    }
    val anotacaoValue = note.trim().ifEmpty { "Nenhuma" }
    // Resumo do grupo recolhido: o que já está preenchido lá dentro.
    val detalhesPreenchidos = listOfNotNull(
        if (repeatOn) "Repetir" else null,
        if (reminderSpecs.isNotEmpty()) "Lembretes" else null,
        if (duration != null) "Duração" else null,
        if (deadlineChoice != 0) "Prazo final" else null,
        if (habitId != null) "Hábito" else null,
        if (subs.isNotEmpty()) "Subtarefas" else null,
        if (note.isNotBlank()) "Anotação" else null,
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = scheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Cabeçalho fixo.
            Column(
                modifier = Modifier.padding(
                    start = 22.dp, top = 12.dp, end = 22.dp,
                ),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (editing) "Editar tarefa" else "Nova tarefa",
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Fechar")
                    }
                }
                Text(
                    text = if (editing) {
                        "Altere o que precisar — o resto fica como está."
                    } else {
                        "Tudo o que a tarefa precisa — o resto é opcional."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant,
                )
            }

            // Conteúdo rolável entre o cabeçalho e o rodapé fixo.
            Column(
                modifier = Modifier
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState())
                    .padding(
                        start = 22.dp, top = 16.dp, end = 22.dp,
                        bottom = 16.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    SheetSectionLabel("O que precisa ser feito?")
                    OutlinedTextField(
                        value = name,
                        // T4: teto de 60 cortava títulos reais; a lista
                        // trunca na exibição, o campo não precisa apertar.
                        onValueChange = { if (it.length <= 200) name = it },
                        placeholder = { Text("Ex.: Ligar para o cliente") },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.fillMaxWidth()
                            .focusRequester(nameFocus)
                            .testTag("task_name_field"),
                        shape = RoundedCornerShape(16.dp),
                    )
                }

                // Essenciais: linhas com o valor atual, expandem no lugar.
                FormCard {
                    FormRow(
                        icon = Icons.Filled.CalendarMonth,
                        label = "Quando",
                        value = quandoValue,
                        valueActive = dueChoice != 0 || timeText.isNotBlank(),
                        expanded = expandedRow == "quando",
                        tag = "form_row_quando",
                        onClick = { toggleRow("quando") },
                    ) {
                        SegmentedRow(
                            options = listOf("Sem data", "Hoje", "Amanhã"),
                            selectedIndex = dueChoice,
                            onSelect = { dueChoice = it },
                            tagPrefix = "task_due",
                        )
                        if (dueChoice == 3 && customDue != null) {
                            // Data fora das opções rápidas (escolhida no
                            // calendário ou vinda da edição): o chip mostra a
                            // data e tocar nele reabre o seletor (T2 — antes o
                            // chip era só exibição e a data não tinha troca).
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                PickChip(dueDateLabel(customDue!!, todayDate), true) {
                                    showDuePicker = true
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "data atual da tarefa",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            // T2: qualquer outra data pelo calendário.
                            Row {
                                PickChip("Escolher data…", false) {
                                    showDuePicker = true
                                }
                            }
                        }
                        SheetSectionLabel("Sessão e horário")
                        SegmentedRow(
                            options = listOf("Manhã", "Tarde", "Noite"),
                            selectedIndex = session.ordinal,
                            onSelect = { idx ->
                                val chosen = Session.entries[idx]
                                session = chosen
                                // T1: sessão escolhida à mão com um horário de
                                // OUTRA faixa no campo — o horário sai. A troca
                                // é visível (o campo esvazia), nunca uma
                                // divergência silenciosa como a de antes.
                                val timeSession = sessionForTimeText(timeText)
                                if (timeSession != null && timeSession != chosen) {
                                    timeText = ""
                                }
                            },
                            tagPrefix = "task_session",
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Horário", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    "Opcional — vazio é “qualquer hora”",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                            TimeTextField(
                                value = timeText,
                                onValueChange = { v ->
                                    timeText = v
                                    // T1: horário válido digitado move a sessão
                                    // junto (15:14 não fica na "Manhã").
                                    sessionForTimeText(v)?.let { session = it }
                                },
                                modifier = Modifier.width(96.dp).testTag("task_time_field"),
                            )
                            IconButton(
                                onClick = { showTimePicker = true },
                                modifier = Modifier.testTag("task_time_pick"),
                            ) {
                                Icon(
                                    Icons.Filled.Schedule,
                                    contentDescription = "Escolher no relógio",
                                    tint = scheme.primary,
                                )
                            }
                        }
                    }
                    FormDivider()
                    FormRow(
                        icon = Icons.Filled.ListIcon,
                        label = "Lista",
                        value = listaValue,
                        valueActive = listId != null ||
                            project != TaskProject.ENTRADA,
                        expanded = expandedRow == "lista",
                        tag = "form_row_lista",
                        onClick = { toggleRow("lista") },
                    ) {
                        // Chips das listas com a cor de cada projeto.
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            TaskProject.entries.chunked(3).forEach { rowProjects ->
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    rowProjects.forEach { p ->
                                        ProjectChip(
                                            project = p,
                                            selected = listId == null && project == p,
                                            onClick = { project = p; listId = null },
                                        )
                                    }
                                }
                            }
                            // O1 (Lote 3): listas personalizadas, na mesma fileira.
                            if (taskLists.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    taskLists.forEach { list ->
                                        CustomListChip(
                                            list = list,
                                            selected = listId == list.id,
                                            onClick = {
                                                listId = list.id
                                                project = TaskProject.ENTRADA
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                    FormDivider()
                    FormRow(
                        icon = Icons.Filled.Flag,
                        label = "Prioridade",
                        value = prioridadeValue,
                        valueActive = priority != 2,
                        expanded = expandedRow == "prioridade",
                        tag = "form_row_prioridade",
                        onClick = { toggleRow("prioridade") },
                    ) {
                        SegmentedRow(
                            options = listOf("Baixa", "Média", "Alta"),
                            selectedIndex = when (priority) {
                                3 -> 0
                                2 -> 1
                                else -> 2
                            },
                            onSelect = { priority = when (it) { 0 -> 3; 1 -> 2; else -> 1 } },
                            tagPrefix = "task_prio",
                        )
                    }
                }

                // O resto, recolhido: cada item é uma linha com valor.
                FormCard {
                    FormRow(
                        icon = Icons.Filled.Tune,
                        label = "Mais detalhes",
                        value = if (moreOpen) {
                            ""
                        } else {
                            detalhesPreenchidos.joinToString(" · ")
                        },
                        valueActive = detalhesPreenchidos.isNotEmpty(),
                        expanded = moreOpen,
                        tag = "form_mais_detalhes",
                        onClick = { moreOpen = !moreOpen },
                    )
                    AnimatedVisibility(visible = moreOpen) {
                        Column {
                            FormDivider()
                            FormRow(
                                icon = Icons.Filled.Repeat,
                                label = "Repetir",
                                value = repetirValue,
                                valueActive = repeatOn,
                                expanded = expandedRow == "repetir",
                                tag = "form_row_repetir",
                                onClick = { toggleRow("repetir") },
                            ) {
                        SegmentedRow(
                            options = listOf("Não repete", "Repete"),
                            selectedIndex = if (repeatOn) 1 else 0,
                            onSelect = { repeatOn = it == 1 },
                            tagPrefix = "task_repeat",
                        )
                        if (repeatOn) {
                            // Atalhos dos padrões mais usados (itens 5 e 7).
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PickChip("Todo dia", freq == RepeatFreq.DAILY && interval == 1) {
                                    freq = RepeatFreq.DAILY; interval = 1
                                }
                                PickChip(
                                    "Seg a Sex",
                                    freq == RepeatFreq.WEEKLY && weekdays == setOf(1, 2, 3, 4, 5),
                                ) {
                                    freq = RepeatFreq.WEEKLY; interval = 1
                                    weekdays = setOf(1, 2, 3, 4, 5)
                                }
                                PickChip("Semanal", freq == RepeatFreq.WEEKLY && interval == 1 && weekdays.size <= 1) {
                                    freq = RepeatFreq.WEEKLY; interval = 1; weekdays = emptySet()
                                }
                                PickChip("A cada 2 semanas", freq == RepeatFreq.WEEKLY && interval == 2) {
                                    freq = RepeatFreq.WEEKLY; interval = 2; weekdays = emptySet()
                                }
                                PickChip("Mensal", freq == RepeatFreq.MONTHLY) {
                                    freq = RepeatFreq.MONTHLY; interval = 1
                                }
                                PickChip("Anual", freq == RepeatFreq.YEARLY) {
                                    freq = RepeatFreq.YEARLY; interval = 1
                                }
                            }
                            SheetSectionLabel("Frequência")
                            SegmentedRow(
                                options = listOf("Diária", "Semanal", "Mensal", "Anual"),
                                selectedIndex = freq.ordinal,
                                onSelect = { freq = RepeatFreq.entries[it] },
                                tagPrefix = "task_freq",
                            )
                            // Intervalo: "a cada N".
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "A cada",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                StepperButton("−", enabled = interval > 1) {
                                    interval = (interval - 1).coerceAtLeast(1)
                                }
                                Text(
                                    text = interval.toString(),
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp),
                                )
                                StepperButton("+", enabled = interval < 12) {
                                    interval = (interval + 1).coerceAtMost(12)
                                }
                                Text(
                                    text = when (freq) {
                                        RepeatFreq.DAILY -> if (interval == 1) "dia" else "dias"
                                        RepeatFreq.WEEKLY -> if (interval == 1) "semana" else "semanas"
                                        RepeatFreq.MONTHLY -> if (interval == 1) "mês" else "meses"
                                        RepeatFreq.YEARLY -> if (interval == 1) "ano" else "anos"
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(start = 10.dp),
                                )
                            }
                            if (freq == RepeatFreq.WEEKLY) {
                                Text(
                                    text = "Nos dias",
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    (1..7).forEach { day ->
                                        val short = WEEKDAYS_ISO_PT[day - 1].take(3)
                                        PickChip(
                                            short,
                                            day in weekdays ||
                                                (weekdays.isEmpty() &&
                                                    day == anchorDate.isoDayNumberCompat()),
                                        ) {
                                            weekdays = if (day in weekdays) {
                                                weekdays - day
                                            } else {
                                                weekdays + day
                                            }
                                        }
                                    }
                                }
                            }
                            if (freq == RepeatFreq.MONTHLY) {
                                SegmentedRow(
                                    options = listOf(
                                        "No dia " + anchorDate.dayOfMonth.toString(),
                                        "Na semana do mês",
                                    ),
                                    selectedIndex = monthlyMode,
                                    onSelect = { monthlyMode = it },
                                    tagPrefix = "task_monthly_mode",
                                )
                                if (monthlyMode == 1) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        listOf(
                                            1 to "1ª", 2 to "2ª", 3 to "3ª",
                                            4 to "4ª", -1 to "Última",
                                        ).forEach { (value, label) ->
                                            PickChip(label, monthWeek == value) {
                                                monthWeek = value
                                            }
                                        }
                                    }
                                    Text(
                                        text = "Na " + when (monthWeek) {
                                            -1 -> "última"
                                            1 -> "1ª"
                                            2 -> "2ª"
                                            3 -> "3ª"
                                            else -> "4ª"
                                        } + " " + WEEKDAYS_ISO_PT[
                                            anchorDate.isoDayNumberCompat() - 1
                                        ].lowercase() + " do mês (o dia da semana " +
                                            "vem da data da tarefa).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = scheme.onSurfaceVariant,
                                    )
                                }
                            }
                            SheetSectionLabel("Contar a próxima a partir de")
                            SegmentedRow(
                                options = listOf("Data marcada", "Ao concluir"),
                                selectedIndex = if (repeatBase == RepeatBase.DUE_DATE) 0 else 1,
                                onSelect = {
                                    repeatBase = if (it == 0) {
                                        RepeatBase.DUE_DATE
                                    } else {
                                        RepeatBase.COMPLETION
                                    }
                                },
                                tagPrefix = "task_repeat_base",
                            )
                            SheetSectionLabel("Termina")
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PickChip(
                                    "Nunca",
                                    endsMonths == null && customEndsOn == null,
                                ) {
                                    endsMonths = null
                                    customEndsOn = null
                                }
                                listOf(1 to "+1 mês", 3 to "+3 meses", 6 to "+6 meses", 12 to "+1 ano")
                                    .forEach { (value, label) ->
                                        PickChip(label, endsMonths == value) {
                                            endsMonths = value
                                            customEndsOn = null
                                        }
                                    }
                                if (customEndsOn != null && endsMonths == null) {
                                    PickChip(
                                        "Em " + dueDateLabel(customEndsOn!!, todayDate),
                                        true,
                                    ) {}
                                }
                            }
                            currentRule()?.let { rule ->
                                Text(
                                    text = repeatLabel(rule),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = scheme.primary,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                            if (dueChoice == 0) {
                                Text(
                                    text = "Sem data escolhida: a série começa hoje.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }
                            }
                            FormDivider()
                            FormRow(
                                icon = Icons.Filled.Notifications,
                                label = "Lembretes",
                                value = lembretesValue,
                                valueActive = reminderSpecs.isNotEmpty(),
                                expanded = expandedRow == "lembretes",
                                tag = "form_row_lembretes",
                                onClick = { toggleRow("lembretes") },
                            ) {
                        if (dueChoice == 0 && !repeatOn &&
                            normalizedTimeOrNull(timeText.trim()) == null
                        ) {
                            // Sem data, sem repetição e sem horário não há
                            // âncora: lembrete nenhum dispararia (auditoria
                            // 2026-10-30). Com horário, o relativo ancora
                            // nele hoje (2026-12-12).
                            Text(
                                text = "Escolha uma data ou um horário acima " +
                                    "(ou ative Repetir) para poder " +
                                    "adicionar lembretes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        } else {
                            ReminderListEditor(
                                specs = reminderSpecs,
                                onChange = { reminderSpecs = it },
                                // Sem data só há âncora absoluta se a série repetir
                                // (a primeira ocorrência ancora em hoje, como no salvar).
                                absoluteDate = anchorDate,
                            )
                            if (repeatOn && reminderSpecs.any {
                                    it.type == app.constancia.model.ReminderType.ABSOLUTE
                                }
                            ) {
                                Text(
                                    text = "O horário fixo vale só para a primeira " +
                                        "ocorrência; os lembretes relativos " +
                                        "acompanham a série.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }
                            }
                            FormDivider()
                            FormRow(
                                icon = Icons.Filled.Timer,
                                label = "Duração estimada",
                                value = duracaoValue,
                                valueActive = duration != null,
                                expanded = expandedRow == "duracao",
                                tag = "form_row_duracao",
                                onClick = { toggleRow("duracao") },
                            ) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            PickChip("Nenhuma", duration == null) { duration = null }
                            listOf(15, 30, 45, 60, 90, 120).forEach { minutes ->
                                PickChip(
                                    app.constancia.domain.durationLabel(minutes),
                                    duration == minutes,
                                ) { duration = minutes }
                            }
                        }
                            }
                            FormDivider()
                            FormRow(
                                icon = Icons.Filled.EventBusy,
                                label = "Prazo final",
                                value = prazoValue,
                                valueActive = deadlineChoice != 0,
                                expanded = expandedRow == "prazo",
                                tag = "form_row_prazo",
                                onClick = { toggleRow("prazo") },
                            ) {
                        SegmentedRow(
                            options = listOf("Sem prazo", "Hoje", "Amanhã", "+7 dias", "+30 dias"),
                            selectedIndex = deadlineChoice,
                            onSelect = { deadlineChoice = it },
                            tagPrefix = "task_deadline",
                            allowWrap = true,
                        )
                        if (deadlineChoice == 5 && customDeadline != null) {
                            // T2: idem ao Quando — tocar no chip reabre o seletor.
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                PickChip(dueDateLabel(customDeadline!!, todayDate), true) {
                                    showDeadlinePicker = true
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "prazo atual da tarefa",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        } else {
                            // T2: prazo em qualquer data, pelo calendário.
                            Row {
                                PickChip("Escolher data…", false) {
                                    showDeadlinePicker = true
                                }
                            }
                        }
                            }
                            FormDivider()
                            FormRow(
                                icon = Icons.Filled.Whatshot,
                                label = "Hábito vinculado",
                                value = habitoValue,
                                valueActive = habitId != null,
                                expanded = expandedRow == "habito",
                                tag = "form_row_habito",
                                onClick = { toggleRow("habito") },
                            ) {
                        if (habits.isEmpty()) {
                            Text(
                                text = "Você ainda não tem hábitos — crie um na aba " +
                                    "Hábitos para poder vincular.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        } else {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                PickChip("Nenhum", habitId == null) { habitId = null }
                                habits.forEach { habit ->
                                    PickChip(habit.name, habitId == habit.id) {
                                        habitId = habit.id
                                    }
                                }
                            }
                            if (habitId != null) {
                                Text(
                                    // Texto = comportamento real (auditoria
                                    // 2026-10-30): o check-in é sempre no dia da
                                    // conclusão, mesmo se a tarefa era de ontem.
                                    text = "Concluir a tarefa marca esse hábito no " +
                                        "dia da conclusão.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.onSurfaceVariant,
                                )
                            }
                        }
                            }
                            FormDivider()
                            FormRow(
                                icon = Icons.Filled.Checklist,
                                label = "Subtarefas",
                                value = subtarefasValue,
                                valueActive = subs.isNotEmpty(),
                                expanded = expandedRow == "subtarefas",
                                tag = "form_row_subtarefas",
                                onClick = { toggleRow("subtarefas") },
                            ) {
                        subs.forEachIndexed { index, sub ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                IconButton(onClick = { subs = subs.filterIndexed { i, _ -> i != index } }) {
                                    Icon(
                                        Icons.Filled.Delete,
                                        contentDescription = "Remover subtarefa",
                                        tint = scheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
                                    )
                                }
                                Text(
                                    text = sub.title,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = if (sub.done) {
                                        scheme.onSurfaceVariant
                                    } else {
                                        scheme.onSurface
                                    },
                                    textDecoration = if (sub.done) {
                                        androidx.compose.ui.text.style.TextDecoration.LineThrough
                                    } else {
                                        null
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = subText,
                                onValueChange = { if (it.length <= 50) subText = it },
                                placeholder = { Text("Adicionar subtarefa…") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { addSub() }),
                                modifier = Modifier.weight(1f).testTag("task_sub_input"),
                                shape = RoundedCornerShape(16.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Box(
                                modifier = Modifier.size(48.dp)
                                    .background(scheme.primary, CircleShape)
                                    .testTag("task_sub_add")
                                    .clickable { addSub() },
                                contentAlignment = Alignment.Center,
                            ) {
                                Icon(
                                    Icons.Filled.Add,
                                    contentDescription = "Adicionar subtarefa",
                                    tint = scheme.onPrimary,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                            }
                            FormDivider()
                            FormRow(
                                icon = Icons.Filled.Notes,
                                label = "Anotação",
                                value = anotacaoValue,
                                valueActive = note.isNotBlank(),
                                expanded = expandedRow == "anotacao",
                                tag = "form_row_anotacao",
                                onClick = { toggleRow("anotacao") },
                            ) {
                        OutlinedTextField(
                            value = note,
                            // T3: 1 linha e 90 caracteres não cabiam uma
                            // descrição de verdade — multilinha, teto de 500.
                            onValueChange = { if (it.length <= 500) note = it },
                            placeholder = { Text("Detalhes, links, contexto… (opcional)") },
                            singleLine = false,
                            minLines = 2,
                            maxLines = 5,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                        )
                            }
                        }
                    }
                }
            }

            // Rodapé fixo: salvar sempre visível, sem rolar até o fim.
            Box(
                modifier = Modifier.fillMaxWidth().height(1.dp)
                    .background(MaterialTheme.constanciaExtra.lineSoft),
            )
            Column(
                modifier = Modifier.fillMaxWidth()
                    .background(scheme.surface)
                    .padding(
                        start = 22.dp, top = 12.dp, end = 22.dp,
                        bottom = 22.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (errorMsg != null) {
                    Text(
                        text = errorMsg ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFFD92D20),
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                CtaButton(
                    text = if (editing) "Salvar alterações" else "Adicionar tarefa",
                    tag = "task_save",
                    onClick = {
                        val title = name.trim()
                        if (title.isEmpty()) {
                            errorMsg = "Dê um nome à tarefa"
                            return@CtaButton
                        }
                        // Horário: valida de verdade (auditoria 2026-10-30).
                        // O campo aceita dígitos fora da faixa de propósito;
                        // aqui, texto que não é um horário válido vira erro
                        // visível — antes "29:61" salvava cru e o lembrete
                        // caía em silêncio para as 09:00.
                        val time: String? = if (timeText.isBlank()) {
                            null
                        } else {
                            val normalized = normalizedTimeOrNull(timeText.trim())
                            if (normalized == null) {
                                errorMsg = "Horário inválido — use HH:mm " +
                                    "(00:00 a 23:59) ou apague o campo."
                                return@CtaButton
                            }
                            normalized
                        }
                        val rule = currentRule()
                        val dueDate = when (dueChoice) {
                            // Repetição sem data: a série ancora em hoje.
                            0 -> if (rule != null) today else null
                            1 -> today
                            2 -> todayDate.plus(DatePeriod(days = 1)).toString()
                            else -> customDue?.toString()
                        }
                        val deadline = when (deadlineChoice) {
                            1 -> today
                            2 -> todayDate.plus(DatePeriod(days = 1)).toString()
                            3 -> todayDate.plus(DatePeriod(days = 7)).toString()
                            4 -> todayDate.plus(DatePeriod(days = 30)).toString()
                            5 -> customDeadline?.toString()
                            else -> null
                        }
                        // Prazo final antes da data da tarefa não faz
                        // sentido (a tarefa já nasceria com o prazo
                        // estourado) — auditoria 2026-10-30.
                        if (deadline != null && dueDate != null && deadline < dueDate) {
                            errorMsg = "O prazo final não pode ser antes " +
                                "da data da tarefa."
                            return@CtaButton
                        }
                        // Recomendação aprovada 2026-12-12: relativo sem
                        // data ancora no horário de hoje; sem data nem
                        // horário (ex.: escolheu lembrete e depois tirou
                        // a data), nada de lembrete morto silencioso —
                        // erro visível e o usuário corrige antes de salvar.
                        val (finalReminderSpecs, reminderDropped) =
                            resolveReminderSpecs(
                                specs = reminderSpecs,
                                dueDate = dueDate,
                                dueTime = time,
                                today = todayDate,
                            )
                        if (reminderDropped) {
                            errorMsg = "O lembrete relativo precisa de " +
                                "uma data ou um horário para disparar."
                            return@CtaButton
                        }
                        errorMsg = null
                        // T1 (trava final): com horário válido, a sessão
                        // salva é SEMPRE a derivada dele — mesmo que um
                        // caminho de UI tenha deixado os dois fora de
                        // sincronia, o banco nunca grava a divergência.
                        val finalSession = sessionForTimeText(time) ?: session
                        val newTask = NewTask(
                            title = title,
                            note = note.trim(),
                            project = project,
                            listId = listId,
                            priority = priority,
                            dueDate = dueDate,
                            session = finalSession,
                            dueTime = time,
                            repeatRule = rule?.let { repeatLabel(it) } ?: "",
                            repeatSpec = rule?.let {
                                encodeRepeatSpec(it)
                            } ?: "",
                            deadlineDate = deadline,
                            durationMinutes = duration,
                            reminderMinutesBefore = finalReminderSpecs
                                .firstOrNull {
                                    it.type ==
                                        app.constancia.model.ReminderType.RELATIVE
                                }?.minuteOffset,
                            reminders = finalReminderSpecs,
                            habitId = habitId,
                            subtaskTitles = if (editing) {
                                emptyList()
                            } else {
                                subs.map { it.title }
                            },
                        )
                        scope.launch {
                            if (editing) {
                                deps.tasks.update(existing!!.id, newTask, subs)
                            } else {
                                deps.tasks.add(newTask)
                            }
                            onDismiss()
                        }
                    },
                )
                Box(
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable(onClick = onDismiss)
                        .padding(vertical = 12.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "Cancelar",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.primary,
                    )
                }
            }
        }
        if (showTimePicker) {
            TimePickerDialog(
                initialText = timeText,
                onDismiss = { showTimePicker = false },
                onConfirm = { picked ->
                    timeText = picked
                    // T1: idem — o relógio também move a sessão.
                    sessionForTimeText(picked)?.let { session = it }
                    showTimePicker = false
                },
            )
        }
        if (showDuePicker) {
            ConstanciaDatePickerDialog(
                initial = customDue ?: todayDate,
                onDismiss = { showDuePicker = false },
                onConfirm = { picked ->
                    customDue = picked
                    dueChoice = 3
                    showDuePicker = false
                },
            )
        }
        if (showDeadlinePicker) {
            ConstanciaDatePickerDialog(
                initial = customDeadline ?: anchorDate,
                onDismiss = { showDeadlinePicker = false },
                onConfirm = { picked ->
                    customDeadline = picked
                    deadlineChoice = 5
                    showDeadlinePicker = false
                },
            )
        }
    }
}

@Composable
private fun ProjectChip(
    project: TaskProject,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) scheme.primaryContainer else scheme.surface)
            .border(
                androidx.compose.foundation.BorderStroke(
                    1.5.dp,
                    if (selected) scheme.primary else scheme.outline,
                ),
                RoundedCornerShape(999.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(8.dp)
                .background(Color(project.colorHex), CircleShape),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = project.label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) scheme.primary else scheme.onSurfaceVariant,
        )
    }
}

/** O1 (Lote 3): chip de lista personalizada (mesmo desenho do projeto). */
@Composable
private fun CustomListChip(
    list: app.constancia.model.TaskList,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(if (selected) scheme.primaryContainer else scheme.surface)
            .border(
                androidx.compose.foundation.BorderStroke(
                    1.5.dp,
                    if (selected) scheme.primary else scheme.outline,
                ),
                RoundedCornerShape(999.dp),
            )
            .testTag("form_list_${list.id}")
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            modifier = Modifier.size(8.dp)
                .background(Color(list.colorHex), CircleShape),
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = list.name,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) scheme.primary else scheme.onSurfaceVariant,
        )
    }
}

/** Botão − / + do stepper de intervalo da recorrência. */
@Composable
private fun StepperButton(text: String, enabled: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Box(
        modifier = Modifier
            .size(34.dp)
            .clip(CircleShape)
            .background(
                if (enabled) scheme.primaryContainer else scheme.surfaceVariant,
            )
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleMedium,
            color = if (enabled) {
                scheme.onPrimaryContainer
            } else {
                scheme.onSurfaceVariant
            },
        )
    }
}

/** Cartão que agrupa as linhas de ajuste do formulário. */
@Composable
private fun FormCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(
                1.dp,
                MaterialTheme.constanciaExtra.lineSoft,
                RoundedCornerShape(18.dp),
            ),
        content = content,
    )
}

@Composable
private fun FormDivider() {
    Box(
        modifier = Modifier.fillMaxWidth()
            .padding(start = 60.dp)
            .height(1.dp)
            .background(MaterialTheme.constanciaExtra.lineSoft),
    )
}

/**
 * Linha de ajuste (variante Linhas): ícone, rótulo, valor atual e
 * chevron. Tocar expande as opções no lugar ([content]); escolher
 * atualiza o valor exibido na linha. Valor preenchido (fora do
 * padrão) ganha destaque em roxo.
 */
@Composable
private fun FormRow(
    icon: ImageVector,
    label: String,
    value: String,
    valueActive: Boolean,
    expanded: Boolean,
    tag: String,
    onClick: () -> Unit,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Column {
        Row(
            modifier = Modifier.fillMaxWidth()
                .testTag(tag)
                .clickable(onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(32.dp)
                    .background(scheme.primaryContainer, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(14.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
            )
            if (value.isEmpty()) {
                Spacer(Modifier.weight(1f))
            } else {
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (valueActive) {
                        FontWeight.SemiBold
                    } else {
                        FontWeight.Normal
                    },
                    color = if (valueActive) {
                        scheme.primary
                    } else {
                        scheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.End,
                    modifier = Modifier.padding(start = 12.dp)
                        .weight(1f),
                )
                Spacer(Modifier.width(4.dp))
            }
            Icon(
                Icons.Filled.ExpandMore,
                contentDescription = if (expanded) {
                    "Recolher $label"
                } else {
                    "Expandir $label"
                },
                tint = scheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
                    .rotate(if (expanded) 180f else 0f),
            )
        }
        if (content != null) {
            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(
                        start = 14.dp, end = 14.dp, bottom = 14.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    content = content,
                )
            }
        }
    }
}
