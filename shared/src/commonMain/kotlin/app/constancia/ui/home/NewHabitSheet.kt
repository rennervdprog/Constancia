package app.constancia.ui.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import app.constancia.AppDeps
import app.constancia.model.FrequencyType
import app.constancia.model.GoalType
import app.constancia.model.Habit
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.flow.first
import app.constancia.model.Session
import app.constancia.model.newId
import app.constancia.domain.DOW_SHORT
import app.constancia.theme.HabitPalette
import app.constancia.theme.constanciaExtra
import app.constancia.ui.common.HABIT_ICON_KEYS
import app.constancia.ui.common.SegmentedRow
import app.constancia.ui.common.SheetSectionLabel
import app.constancia.ui.common.TimeTextField
import app.constancia.ui.common.argbLongOf
import app.constancia.ui.common.habitColorOf
import app.constancia.ui.common.habitIcon
import kotlinx.coroutines.launch

// Nomes dos dias na ordem do app: 1=domingo .. 7=sábado.
private val DAY_LETTERS = listOf("D", "S", "T", "Q", "Q", "S", "S")

// Letras na ordem ISO (1=segunda .. 7=domingo), para os dias de descanso.
private val ISO_DAY_LETTERS = listOf("S", "T", "Q", "Q", "S", "S", "D")

/** Quantidade como texto de formulário: inteiro sem o ".0" ("2", "0,5"→"0.5"). */
/** Entrada decimal amigável: dígitos + no máximo um separador (',' ou '.'). */
private fun decimalInput(raw: String): String {
    val cleaned = raw.filter { it.isDigit() || it == ',' || it == '.' }
    val sep = cleaned.indexOfFirst { it == ',' || it == '.' }
    val out = if (sep < 0) {
        cleaned
    } else {
        cleaned.substring(0, sep + 1) +
            cleaned.substring(sep + 1).filter { it.isDigit() }
    }
    return out.take(7)
}

private fun fmtQty(v: Double): String =
    if (v == v.toLong().toDouble()) v.toLong().toString() else v.toString()

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NewHabitSheet(
    deps: AppDeps,
    onDismiss: () -> Unit,
    // Reteste 2026-10-21 (bug nº 4): editar hábito não existia. Com
    // [editing] preenchido, a folha abre com os valores do hábito e
    // salvar faz UPDATE no mesmo id (check-ins, sequência, ciclos e
    // histórico ficam intactos — o update do repositório nem toca
    // paused/archived/created_at).
    editing: Habit? = null,
) {
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(editing?.name ?: "") }
    var goalType by remember { mutableStateOf(editing?.goalType ?: GoalType.BINARY) }
    var targetText by remember {
        mutableStateOf(editing?.let { fmtQty(it.targetQuantity) } ?: "8")
    }
    var stepText by remember {
        mutableStateOf(editing?.let { fmtQty(it.quantityStep) } ?: "1")
    }
    var unit by remember { mutableStateOf(editing?.quantityUnit ?: "copos") }
    var showInToday by remember { mutableStateOf(editing?.showInToday ?: false) }
    var showInCalendar by remember { mutableStateOf(editing?.showInCalendar ?: false) }
    // Fase C: VÁRIOS horários de lembrete por hábito ("HH:mm").
    var reminderTimes by remember { mutableStateOf<List<String>>(emptyList()) }
    var reminderTimeText by remember { mutableStateOf("") }
    // M9 (varredura): na edição, os lembretes chegam de forma
    // assíncrona — salvar antes de carregar apagava todos. O salvar
    // espera esta carga.
    var remindersLoaded by remember { mutableStateOf(editing == null) }
    // M11 (varredura): hora inválida no "Adicionar horário" ganha erro
    // visível (antes o toque morria em silêncio).
    var reminderTimeError by remember { mutableStateOf<String?>(null) }
    val habitId = remember { editing?.id ?: newId() }
    var iconKey by remember {
        mutableStateOf(
            editing?.icon?.takeIf { it in HABIT_ICON_KEYS } ?: HABIT_ICON_KEYS[0],
        )
    }
    var colorValue by remember {
        mutableStateOf(editing?.color ?: argbLongOf(HabitPalette[0]))
    }
    var freqType by remember {
        mutableStateOf(editing?.frequencyType ?: FrequencyType.DAILY)
    }
    var weeklyTarget by remember { mutableStateOf(editing?.weeklyTarget ?: 3) }
    var days by remember {
        mutableStateOf(
            editing?.daysOfWeek?.ifEmpty { (1..7).toList() }?.toSet() ?: (1..7).toSet(),
        )
    }
    // Fase D (R13.1): dias de descanso planejados, ISO (1=seg..7=dom).
    var ignoreDays by remember {
        mutableStateOf(editing?.ignoreWeekdays ?: emptySet())
    }
    var session by remember { mutableStateOf(editing?.session ?: Session.MANHA) }
    var saving by remember { mutableStateOf(false) }
    // Linhas (2026-12-13, variante aprovada na prévia): essenciais
    // expandem no lugar e o resto mora em "Mais detalhes" recolhido.
    // Ao editar um hábito com detalhe preenchido, o grupo já abre
    // expandido — nada preenchido fica escondido. Só a apresentação
    // muda: campos, padrões, validações e salvamento são os mesmos.
    val defaultIconKey = HABIT_ICON_KEYS[0]
    val defaultColorValue = argbLongOf(HabitPalette[0])
    var expandedRow by remember { mutableStateOf<String?>(null) }
    var moreOpen by remember {
        mutableStateOf(
            editing != null && (
                iconKey != defaultIconKey ||
                    colorValue != defaultColorValue ||
                    ignoreDays.isNotEmpty() ||
                    showInToday ||
                    showInCalendar ||
                    editing.reminderEnabled ||
                    editing.reminderTime.isNotBlank()
                ),
        )
    }
    fun toggleRow(key: String) {
        expandedRow = if (expandedRow == key) null else key
    }
    val nameFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        if (editing == null) runCatching { nameFocus.requestFocus() }
    }

    // Edição: semeia a lista de lembretes com os horários gravados.
    LaunchedEffect(habitId) {
        if (editing != null) {
            reminderTimes = deps.habits.habitRemindersFlow(habitId)
                .first().map { it.time }
            if (reminderTimes.isNotEmpty()) moreOpen = true
            remindersLoaded = true
        }
    }

    val scheme = MaterialTheme.colorScheme
    // Coerência da quantidade: passo maior que a meta faz um
    // toque passar do ponto (o caso real: meta 8 copos com
    // passo 250 ml virou "250/8" na Hoje — relato do Renner
    // em 2026-11-01). Erro visível + salvar bloqueado.
    val qtyTarget = targetText.replace(',', '.').toDoubleOrNull()
    val qtyStep = stepText.replace(',', '.').toDoubleOrNull()
    val quantityError = if (goalType == GoalType.QUANTITY) {
        when {
            // B11: campo vazio/inválido mostra o erro em vez de
            // salvar 1,0 em silêncio.
            qtyTarget == null ->
                "Informe a meta — pode ser decimal, ex.: 8 ou 2,5."
            qtyTarget <= 0.0 ->
                "A meta precisa ser maior que zero."
            // Auditoria 2026-12-11: passo vazio/inválido (ex.:
            // "1.2.3") salvava 1 em silêncio — o mesmo silêncio
            // que o B11 tirou da meta.
            qtyStep == null ->
                "Informe o passo — pode ser decimal, ex.: 1 ou 0,5."
            qtyStep <= 0.0 ->
                "O passo precisa ser maior que zero."
            qtyTarget != null && qtyStep != null && qtyStep > qtyTarget ->
                "O passo não pode ser maior que a meta — um " +
                    "toque passaria do ponto. Ex.: meta 2000 ml " +
                    "com passo 250 ml, ou meta 8 com passo 1."
            else -> null
        }
    } else {
        null
    }

    val ctaEnabled = name.isNotBlank() && !saving && remindersLoaded &&
        quantityError == null &&
        !(freqType == FrequencyType.DAYS_OF_WEEK && days.isEmpty())

    // Valores exibidos nas linhas (o resumo de cada ajuste).
    val goalValue = if (goalType == GoalType.BINARY) {
        "Marcar feito"
    } else {
        listOf(targetText.trim().replace('.', ','), unit.trim().ifEmpty { "vezes" })
            .filter { it.isNotEmpty() }
            .joinToString(" ")
    }
    val frequencyValue = when (freqType) {
        FrequencyType.DAILY -> "Todo dia"
        FrequencyType.WEEKLY_X -> weeklyTarget.toString() + "x por semana"
        FrequencyType.DAYS_OF_WEEK -> if (days.size == 7) {
            "Todos os dias"
        } else {
            days.sorted()
            .mapNotNull { DOW_SHORT.getOrNull(it - 1)?.lowercase() }
            .joinToString(", ")
            .replaceFirstChar { it.uppercase() }
            .ifEmpty { "Nenhum dia" }
        }
    }
    val sessionValue = when (session) {
        Session.MANHA -> "Manhã"
        Session.TARDE -> "Tarde"
        Session.NOITE -> "Noite"
    }
    val iconColorValue = habitIconLabel(iconKey)
    val restValue = if (ignoreDays.isEmpty()) {
        "Nenhum"
    } else {
        ignoreDays.sorted()
            .joinToString(", ") { iso ->
                listOf("seg", "ter", "qua", "qui", "sex", "sáb", "dom")[iso - 1]
            }
            .replaceFirstChar { it.uppercase() }
    }
    val integrationValue = when {
        showInToday && showInCalendar -> "Hoje e calendário"
        showInToday -> "Hoje"
        showInCalendar -> "Calendário"
        else -> "Desligada"
    }
    val remindersValue = if (reminderTimes.isEmpty()) {
        "Sem lembrete"
    } else {
        reminderTimes.sorted().joinToString(" · ")
    }
    val detailsFilled = listOfNotNull(
        if (iconKey != defaultIconKey || colorValue != defaultColorValue) {
            "Ícone e cor"
        } else {
            null
        },
        if (freqType != FrequencyType.WEEKLY_X && ignoreDays.isNotEmpty()) {
            "Descanso"
        } else {
            null
        },
        if (showInToday || showInCalendar) "Integração" else null,
        if (reminderTimes.isNotEmpty()) "Lembretes" else null,
    )
    // Erro que bloqueia o salvar continua visível no rodapé quando a
    // linha dona dele está recolhida.
    val footerError = when {
        quantityError != null && expandedRow != "tipo_meta" -> quantityError
        freqType == FrequencyType.DAYS_OF_WEEK && days.isEmpty() &&
            expandedRow != "frequencia" ->
            "Escolha pelo menos um dia — sem nenhum dia marcado, " +
                "o hábito viraria diário."
        else -> null
    }

    // Sheet: surface, raio 28dp só no topo. Cabeçalho e rodapé fixos;
    // só o meio rola (mesma solução do formulário de tarefa Linhas).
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
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (editing != null) "Editar hábito" else "Novo hábito",
                        style = MaterialTheme.typography.headlineSmall,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Filled.Close, contentDescription = "Fechar")
                    }
                }
                Text(
                    text = "Comece pequeno: um hábito que caiba no seu pior dia.",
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
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 60) name = it },
                    label = { Text("Nome do hábito") },
                    placeholder = { Text("Ex.: Beber água") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.fillMaxWidth()
                    .focusRequester(nameFocus)
                    .testTag("habit_name_field"),
                    shape = RoundedCornerShape(16.dp),
                )

                // Essenciais: linhas com o valor atual, expandem no lugar.
                HabitFormCard {
                    HabitFormRow(
                        icon = Icons.Filled.Flag,
                        label = "Tipo de meta",
                        value = goalValue,
                        valueActive = goalType == GoalType.QUANTITY,
                        expanded = expandedRow == "tipo_meta",
                        tag = "habit_form_row_tipo_meta",
                        onClick = { toggleRow("tipo_meta") },
                    ) {
                    SegmentedRow(
                        options = listOf("Marcar feito", "Quantidade"),
                        selectedIndex = if (goalType == GoalType.BINARY) 0 else 1,
                        onSelect = { goalType = if (it == 0) GoalType.BINARY else GoalType.QUANTITY },
                    )
                    if (goalType == GoalType.QUANTITY) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            OutlinedTextField(
                                value = targetText,
                                // B11: a meta aceita decimal (2,5 km) — o
                                // domínio sempre foi Double; quem travava era
                                // o filtro de digitação.
                                onValueChange = { targetText = decimalInput(it) },
                                label = { Text("Meta") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal,
                                ),
                                modifier = Modifier.weight(1f).testTag("habit_target_field"),
                                shape = RoundedCornerShape(16.dp),
                            )
                            OutlinedTextField(
                                value = unit,
                                onValueChange = { if (it.length <= 16) unit = it },
                                label = { Text("Unidade") },
                                placeholder = { Text("copos") },
                                singleLine = true,
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(16.dp),
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedTextField(
                                value = stepText,
                                onValueChange = { raw ->
                                    stepText = raw.filter { c -> c.isDigit() || c == '.' || c == ',' }
                                        .take(5)
                                },
                                label = { Text("Passo") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Decimal,
                                ),
                                modifier = Modifier.weight(1f),
                                shape = RoundedCornerShape(16.dp),
                            )
                            Text(
                                text = "Cada toque no + soma um passo (ex.: 1 copo, 250 ml, 0,5 km).",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }

                    if (quantityError != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = quantityError,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.error,
                        )
                    }
                    }
                    HabitFormDivider()
                    HabitFormRow(
                        icon = Icons.Filled.CalendarMonth,
                        label = "Frequência",
                        value = frequencyValue,
                        valueActive = freqType != FrequencyType.DAILY,
                        expanded = expandedRow == "frequencia",
                        tag = "habit_form_row_frequencia",
                        onClick = { toggleRow("frequencia") },
                    ) {
                    SegmentedRow(
                        options = listOf("Todo dia", "X por semana", "Dias da semana"),
                        selectedIndex = when (freqType) {
                            FrequencyType.DAILY -> 0
                            FrequencyType.WEEKLY_X -> 1
                            FrequencyType.DAYS_OF_WEEK -> 2
                        },
                        onSelect = {
                            freqType = when (it) {
                                1 -> FrequencyType.WEEKLY_X
                                2 -> FrequencyType.DAYS_OF_WEEK
                                else -> FrequencyType.DAILY
                            }
                        },
                    )
                    when (freqType) {
                        FrequencyType.WEEKLY_X -> {
                            Text(
                                text = "Vale em qualquer dia da semana.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                            // Stepper: fundo surface, borda 1.5dp line, raio pill, padding 3dp.
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.Center,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .background(scheme.surface, RoundedCornerShape(999.dp))
                                        .border(
                                            BorderStroke(1.5.dp, scheme.outline),
                                            RoundedCornerShape(999.dp),
                                        )
                                        .padding(3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .clickable(
                                                enabled = weeklyTarget > 1,
                                                onClick = { if (weeklyTarget > 1) weeklyTarget-- },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "−",
                                            style = MaterialTheme.typography.headlineSmall,
                                            color = if (weeklyTarget > 1) scheme.onSurface
                                            else scheme.outline,
                                        )
                                    }
                                    Text(
                                        text = weeklyTarget.toString() + "x",
                                        style = MaterialTheme.typography.titleLarge,
                                        modifier = Modifier.padding(horizontal = 16.dp),
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(scheme.primary)
                                            .clickable(
                                                enabled = weeklyTarget < 7,
                                                onClick = { if (weeklyTarget < 7) weeklyTarget++ },
                                            ),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = "+",
                                            style = MaterialTheme.typography.headlineSmall,
                                            color = scheme.onPrimary,
                                        )
                                    }
                                }
                            }
                        }
                        FrequencyType.DAYS_OF_WEEK -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                (1..7).forEach { day ->
                                    val selected = day in days
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .background(
                                                if (selected) scheme.primary else scheme.surface,
                                                CircleShape,
                                            )
                                            .then(
                                                if (selected) Modifier
                                                else Modifier.border(
                                                    BorderStroke(1.5.dp, scheme.outline),
                                                    CircleShape,
                                                ),
                                            )
                                            .clickable {
                                                days = if (selected) days - day else days + day
                                            },
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = DAY_LETTERS[day - 1],
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (selected) scheme.onPrimary
                                            else scheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                            if (days.isEmpty()) {
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = "Escolha pelo menos um dia — sem nenhum " +
                                        "dia marcado, o hábito viraria diário.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = scheme.error,
                                )
                            }
                        }
                        FrequencyType.DAILY -> Unit
                    }
                    }
                    HabitFormDivider()
                    HabitFormRow(
                        icon = Icons.Filled.WbSunny,
                        label = "Sessão do dia",
                        value = sessionValue,
                        valueActive = session != Session.MANHA,
                        expanded = expandedRow == "sessao",
                        tag = "habit_form_row_sessao",
                        onClick = { toggleRow("sessao") },
                    ) {
                    SegmentedRow(
                        options = listOf("Manhã", "Tarde", "Noite"),
                        selectedIndex = session.ordinal,
                        onSelect = { session = Session.entries[it] },
                        tagPrefix = "session_opt",
                    )
                    }
                }

                // O resto, recolhido: cada item é uma linha com valor.
                HabitFormCard {
                    HabitFormRow(
                        icon = Icons.Filled.Tune,
                        label = "Mais detalhes",
                        value = if (moreOpen) {
                            ""
                        } else {
                            detailsFilled.joinToString(" · ")
                        },
                        valueActive = detailsFilled.isNotEmpty(),
                        expanded = moreOpen,
                        tag = "habit_form_mais_detalhes",
                        onClick = { moreOpen = !moreOpen },
                    )
                    AnimatedVisibility(visible = moreOpen) {
                        Column {
                            HabitFormDivider()
                            HabitFormRow(
                                icon = habitIcon(iconKey),
                                label = "Ícone e cor",
                                value = iconColorValue,
                                valueActive = iconKey != defaultIconKey ||
                                    colorValue != defaultColorValue,
                                expanded = expandedRow == "icone_cor",
                                tag = "habit_form_row_icone_cor",
                                onClick = { toggleRow("icone_cor") },
                                iconTint = habitColorOf(colorValue),
                                iconBackground = habitColorOf(colorValue)
                                    .copy(alpha = 0.15f),
                            ) {
                    SheetSectionLabel("Ícone")
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                      val iconColumns = if (maxWidth < 288.dp) 4 else 6
                      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HABIT_ICON_KEYS
                            .chunked(iconColumns)
                            .forEach { rowKeys ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                rowKeys.forEach { key ->
                                    val selected = key == iconKey
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .background(
                                                if (selected) scheme.primaryContainer
                                                else scheme.surface,
                                                RoundedCornerShape(14.dp),
                                            )
                                            .border(
                                                BorderStroke(
                                                    1.5.dp,
                                                    if (selected) scheme.primary else scheme.outline,
                                                ),
                                                RoundedCornerShape(14.dp),
                                            )
                                            .clickable { iconKey = key }
                                            .padding(12.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            habitIcon(key),
                                            contentDescription = key,
                                            tint = if (selected) scheme.primary
                                            else scheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }
                        }
                      }
                    }

                    SheetSectionLabel("Cor")
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                      val colorColumns = if (maxWidth < 320.dp) 4 else 8
                      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        HabitPalette.withIndex()
                            .chunked(colorColumns)
                            .forEach { rowColors ->
                              Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                              ) {
                                rowColors.forEach { (index, color) ->
                            val selected = argbLongOf(color) == colorValue
                            Box(
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(CircleShape)
                                    .background(color)
                                    .then(
                                        if (selected) Modifier.border(3.dp, scheme.primary, CircleShape)
                                        else Modifier,
                                    )
                                    .clickable { colorValue = argbLongOf(color) }
                                    .testTag("habit_color_" + index),
                            )
                                }
                              }
                            }
                      }
                    }
                            }
                            if (freqType != FrequencyType.WEEKLY_X) {
                                HabitFormDivider()
                                HabitFormRow(
                                    icon = Icons.Filled.Bedtime,
                                    label = "Dias de descanso",
                                    value = restValue,
                                    valueActive = ignoreDays.isNotEmpty(),
                                    expanded = expandedRow == "descanso",
                                    tag = "habit_form_row_descanso",
                                    onClick = { toggleRow("descanso") },
                                ) {
                                    // R13.1 (Fase D): descanso planejado — o
                                    // hábito não é devido nesses dias e a
                                    // sequência fica protegida. A meta
                                    // semanal não usa: ela já é flexível.
                        Text(
                            text = "Nesses dias o hábito não é devido — " +
                                "e a sequência fica protegida.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                        ) {
                            (1..7).forEach { isoDay ->
                                val selected = isoDay in ignoreDays
                                Box(
                                    modifier = Modifier
                                        .size(40.dp)
                                        .background(
                                            if (selected) scheme.primary
                                            else scheme.surface,
                                            CircleShape,
                                        )
                                        .then(
                                            if (selected) Modifier
                                            else Modifier.border(
                                                BorderStroke(1.5.dp, scheme.outline),
                                                CircleShape,
                                            ),
                                        )
                                        .clickable {
                                            ignoreDays = if (selected) {
                                                ignoreDays - isoDay
                                            } else {
                                                ignoreDays + isoDay
                                            }
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Text(
                                        text = ISO_DAY_LETTERS[isoDay - 1],
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) scheme.onPrimary
                                        else scheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                                }
                            }
                            HabitFormDivider()
                            HabitFormRow(
                                icon = Icons.Filled.Sync,
                                label = "Integração",
                                value = integrationValue,
                                valueActive = showInToday || showInCalendar,
                                expanded = expandedRow == "integracao",
                                tag = "habit_form_row_integracao",
                                onClick = { toggleRow("integracao") },
                            ) {
                                // Integração opt-in (item 4): desligado
                                // por padrão.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Sempre mostrar no Hoje",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "Aparece no seu dia mesmo fora dos dias programados.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = showInToday, onCheckedChange = { showInToday = it })
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Marcar no calendário do diário",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                text = "Os dias feitos viram marquinhas coloridas no calendário.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        Switch(checked = showInCalendar, onCheckedChange = { showInCalendar = it })
                    }
                            }
                            HabitFormDivider()
                            HabitFormRow(
                                icon = Icons.Filled.Notifications,
                                label = "Lembretes",
                                value = remindersValue,
                                valueActive = reminderTimes.isNotEmpty(),
                                expanded = expandedRow == "lembretes",
                                tag = "habit_form_row_lembretes",
                                onClick = { toggleRow("lembretes") },
                            ) {
                    Text(
                        text = "Um toque em cada horário, todo dia. " +
                            "Pode adicionar quantos quiser.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    if (reminderTimes.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            reminderTimes.sorted().forEach { time ->
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(99.dp))
                                        .background(scheme.primaryContainer)
                                        .clickable {
                                            reminderTimes = reminderTimes - time
                                        }
                                        .padding(horizontal = 12.dp, vertical = 7.dp),
                                ) {
                                    Text(
                                        text = "$time ×",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = scheme.onPrimaryContainer,
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TimeTextField(
                            value = reminderTimeText,
                            onValueChange = { value ->
                                reminderTimeText = value
                                reminderTimeError = null
                            },
                            modifier = Modifier.width(110.dp)
                                .testTag("habit_reminder_time_field"),
                        )
                        Spacer(Modifier.width(8.dp))
                        Box(
                            modifier = Modifier
                                .testTag("habit_reminder_add")
                                .clip(RoundedCornerShape(99.dp))
                                .background(scheme.surfaceVariant)
                                .border(
                                    1.dp, scheme.outline, RoundedCornerShape(99.dp),
                                )
                                .clickable {
                                    val parsed = app.constancia.domain
                                        .parseTimeOrNull(reminderTimeText)
                                    if (parsed != null) {
                                        val hhmm = parsed.hour.toString()
                                            .padStart(2, '0') + ":" +
                                            parsed.minute.toString().padStart(2, '0')
                                        if (hhmm !in reminderTimes) {
                                            reminderTimes = reminderTimes + hhmm
                                        }
                                        reminderTimeText = ""
                                        reminderTimeError = null
                                    } else {
                                        // M11: antes o toque morria em silêncio.
                                        reminderTimeError =
                                            "Hora inválida — use HH:mm (ex.: 07:30)."
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = "Adicionar horário",
                                style = MaterialTheme.typography.labelLarge,
                                color = scheme.onSurface,
                            )
                        }
                    }
                    reminderTimeError?.let { error ->
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.error,
                        )
                    }
                            }
                        }
                    }
                }
            }

            // Rodapé fixo: salvar sempre visível, sem rolar até o fim
            // e com o teclado aberto.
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
                if (footerError != null) {
                    Text(
                        text = footerError,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.error,
                        modifier = Modifier.padding(bottom = 6.dp),
                    )
                }
                // CTA: largura total, raio 18dp, padding vertical 16dp,
                // fundo primary, texto onPrimary Sora 16/700 (titleLarge).
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(scheme.primary, RoundedCornerShape(18.dp))
                            .testTag("habit_save")
                            .clickable(enabled = ctaEnabled) {
                                if (saving || name.isBlank()) return@clickable
                                saving = true
                                scope.launch {
                                    deps.habits.save(
                                        Habit(
                                            id = habitId,
                                            name = name.trim(),
                                            icon = iconKey,
                                            color = colorValue,
                                            goalType = goalType,
                                            targetQuantity = targetText.replace(',', '.')
                                                .toDoubleOrNull() ?: 1.0,
                                            quantityUnit = unit.trim().ifEmpty { "vezes" },
                                            quantityStep = stepText.replace(',', '.')
                                                .toDoubleOrNull()
                                                ?.takeIf { it > 0.0 } ?: 1.0,
                                            showInToday = showInToday,
                                            showInCalendar = showInCalendar,
                                            frequencyType = freqType,
                                            daysOfWeek = if (freqType == FrequencyType.DAYS_OF_WEEK) {
                                                days.sorted()
                                            } else {
                                                emptyList()
                                            },
                                            ignoreWeekdays = if (
                                                freqType == FrequencyType.WEEKLY_X
                                            ) {
                                                emptySet()
                                            } else {
                                                ignoreDays
                                            },
                                            weeklyTarget = weeklyTarget,
                                            session = session,
                                            reminderEnabled = reminderTimes.isNotEmpty(),
                                            reminderTime = reminderTimes.minOrNull() ?: "",
                                            paused = editing?.paused ?: false,
                                            createdAt = editing?.createdAt ?: "",
                                            sortOrder = editing?.sortOrder ?: 0,
                                        ),
                                    )
                                    // Fase C: grava a LISTA de horários e agenda
                                    // os alarmes diários (um por horário). Na
                                    // edição sincroniza SEMPRE (lista vazia limpa
                                    // os lembretes); na criação, só quando há
                                    // horários.
                                    if (editing != null || reminderTimes.isNotEmpty()) {
                                        deps.habits.setHabitReminders(
                                            habitId, reminderTimes,
                                        )
                                    }
                                    onDismiss()
                                }
                            }
                            .padding(vertical = 16.dp)
                            .then(if (ctaEnabled) Modifier else Modifier.alpha(0.5f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = if (editing != null) "Salvar alterações" else "Criar hábito",
                            style = MaterialTheme.typography.titleLarge,
                            color = scheme.onPrimary,
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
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
    }
}

/** Nome legível do ícone escolhido, p/ o valor da linha Ícone e cor. */
private fun habitIconLabel(key: String): String = when (key) {
    "water" -> "Água"
    "run" -> "Corrida"
    "book" -> "Leitura"
    "meditate" -> "Meditação"
    "sleep" -> "Sono"
    "gym" -> "Treino"
    "heart" -> "Saúde"
    "study" -> "Estudo"
    "work" -> "Trabalho"
    "food" -> "Alimentação"
    "music" -> "Música"
    else -> "Feito"
}

/** Cartão que agrupa as linhas de ajuste da folha de hábito. */
@Composable
private fun HabitFormCard(content: @Composable ColumnScope.() -> Unit) {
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
private fun HabitFormDivider() {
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
private fun HabitFormRow(
    icon: ImageVector,
    label: String,
    value: String,
    valueActive: Boolean,
    expanded: Boolean,
    tag: String,
    onClick: () -> Unit,
    iconTint: Color? = null,
    iconBackground: Color? = null,
    content: (@Composable ColumnScope.() -> Unit)? = null,
) {
    val scheme = MaterialTheme.colorScheme
    Column {
        Row(
            modifier = Modifier.fillMaxWidth()
                .testTag(tag)
                .clickable(onClick = onClick)
                .padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier.size(28.dp)
                    .background(
                        iconBackground ?: scheme.primaryContainer,
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = iconTint ?: scheme.primary,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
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
                    modifier = Modifier.padding(start = 8.dp)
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
                modifier = Modifier.size(18.dp)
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
