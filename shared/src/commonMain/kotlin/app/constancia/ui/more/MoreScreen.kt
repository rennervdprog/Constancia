package app.constancia.ui.more

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.MenuBook
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import app.constancia.AppDeps
import app.constancia.data.SyncState
import app.constancia.domain.buildExportCsv
import app.constancia.domain.goalForgivenDates
import app.constancia.domain.parseTimeOrNull
import app.constancia.notify.NotificationScheduler
import app.constancia.notify.batteryOptimizationExempt
import app.constancia.notify.exactAlarmsGranted
import app.constancia.notify.notificationsGranted
import app.constancia.notify.openBatteryOptimizationSettings
import app.constancia.notify.openExactAlarmSettings
import app.constancia.notify.openNotificationSettings
import app.constancia.notify.postTestNotification
import app.constancia.domain.buildExportJson
import app.constancia.export.shareTextFile
import app.constancia.model.todayYmd
import app.constancia.theme.constanciaExtra
import app.constancia.ui.common.TimeTextField
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Aba Mais (variante "Agrupado" aprovada 2026-12-11): perfil e Pro
 * compactos, destinos agrupados em "Seu dia" e "Progresso" e Ajustes
 * no padrão Linhas — cada ajuste é uma linha com o valor atual que
 * expande no lugar. Telas iniciais e Sincronização ficam no fim.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MoreScreen(
    deps: AppDeps,
    modifier: Modifier = Modifier,
    onOpenPaywall: () -> Unit = {},
    onOpenSection: (app.constancia.ui.navigation.MaisSection) -> Unit = {},
    onOpenOnboarding: () -> Unit = {},
) {
    val today = remember { todayYmd() }
    val scope = rememberCoroutineScope()
    val extra = MaterialTheme.constanciaExtra
    val scheme = MaterialTheme.colorScheme
    val darkTheme by deps.prefs.darkThemeFlow().collectAsState(initial = false)
    // Fase F: entitlement da fonte única (EntitlementManager via loja).
    val isPro by deps.entitlement.isProFlow.collectAsState(initial = false)
    // Fase F: o preço exibido vem do ProductDetails da loja — sem
    // produto carregado, o cartão simplesmente não mostra preço.
    // Multi-planos: o preço de chamada é o do plano de entrada (o
    // mensal, com sufixo "/mês"); sem mensal, o do plano em destaque.
    var proPrice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(Unit) {
        proPrice = deps.billing.queryProduct()?.headlinePlan()
            ?.priceWithSuffix()
            ?.takeIf { it.isNotBlank() }
    }
    val syncStatus by deps.sync.statusFlow().collectAsState(initial = null)
    val statuses by deps.habits.todayStatusFlow().collectAsState(initial = emptyList())
    var syncMsg by remember { mutableStateOf<String?>(null) }
    var exportMsg by remember { mutableStateOf<String?>(null) }
    // Agrupado: uma linha de ajuste aberta por vez (null = todas
    // recolhidas) — o valor de cada uma fica visível na linha.
    var expandedSetting by remember { mutableStateOf<String?>(null) }
    // Saúde dos alertas: estado içado p/ a linha mostrar
    // "Ativadas"/"Desativadas" mesmo recolhida.
    var notifTick by remember { mutableStateOf(0) }
    var testSent by remember { mutableStateOf(false) }
    val notifGranted = remember(notifTick) { notificationsGranted() }
    val exactGranted = remember(notifTick) { exactAlarmsGranted() }
    val batteryExempt = remember(notifTick) {
        batteryOptimizationExempt()
    }
    // Itens 2 e 3: metas de tarefas e Daily Review.
    val dailyGoal by deps.prefs.taskDailyGoalFlow().collectAsState(initial = 0)
    val weeklyGoal by deps.prefs.taskWeeklyGoalFlow().collectAsState(initial = 0)
    val goalPauses by deps.tasks.goalPausesFlow()
        .collectAsState(initial = emptyList())
    val goalPausedToday = goalForgivenDates(goalPauses, today).contains(today)
    val reviewEnabled by deps.prefs.dailyReviewEnabledFlow()
        .collectAsState(initial = false)
    val reviewTime by deps.prefs.dailyReviewTimeFlow()
        .collectAsState(initial = "08:00")
    // Fase C (R6.2): lembrete automático das tarefas com horário.
    val autoReminderMinutes by deps.prefs.autoReminderMinutesFlow()
        .collectAsState(initial = -1)
    // Fase D: dias de descanso fixos da meta (R10.1) e modo férias (R13.4).
    val goalIgnoreWeekdays by deps.prefs.goalIgnoreWeekdaysFlow()
        .collectAsState(initial = emptySet())
    val vacationMode by deps.prefs.vacationModeFlow()
        .collectAsState(initial = false)
    var reviewTimeText by remember { mutableStateOf<String?>(null) }

    val bestStreak = statuses.maxOfOrNull { it.currentStreak } ?: 0
    val syncSubtitle = if (syncStatus?.state == SyncState.CLOUD_SOON) {
        "em breve"
    } else {
        syncStatus?.lastSyncLabel ?: "em breve"
    }

    LazyColumn(
        modifier = modifier.fillMaxSize().testTag("mais_list"),
        contentPadding = PaddingValues(
            start = 20.dp, top = 10.dp, end = 20.dp, bottom = 118.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(11.dp),
    ) {
        item {
            Column {
                Text("Mais", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(4.dp))
                Text(
                    "Tudo o resto do Constância",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.5.sp),
                    color = scheme.onSurfaceVariant,
                )
                Spacer(Modifier.height(5.dp))
            }
        }

        // Cartão de perfil do protótipo.
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(20.dp))
                    .background(scheme.surface)
                    .border(1.dp, extra.lineSoft, RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    extra.brandStrong,
                                    scheme.primary,
                                ),
                            ),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        Icons.Filled.Person,
                        contentDescription = null,
                        tint = scheme.onPrimary,
                        modifier = Modifier.size(23.dp),
                    )
                }
                Spacer(Modifier.width(13.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Conta Constância",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        if (isPro) "Plano Pro" else "Plano gratuito",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
                if (bestStreak > 0) {
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(99.dp))
                            .background(extra.tintFlame)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.Whatshot,
                            contentDescription = null,
                            tint = scheme.secondary,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = bestStreak.toString() +
                                if (bestStreak == 1) " dia" else " dias",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                            ),
                            color = scheme.secondary,
                        )
                    }
                }
            }
        }

        // Cartão Pro em gradiente do protótipo.
        item {
            ProCard(isPro = isPro, priceText = proPrice, onClick = onOpenPaywall)
        }

        item { SectionTitle("Seu dia") }
        item {
            MenuButton(
                icon = Icons.Filled.MenuBook,
                tint = extra.tintSun,
                iconColor = extra.sunColor,
                title = "Diário",
                subtitle = "Humor, energia, sono e a pergunta do dia",
                tag = "mais_diario",
                onClick = {
                    onOpenSection(app.constancia.ui.navigation.MaisSection.DIARIO)
                },
            )
        }
        item {
            MenuButton(
                icon = Icons.Filled.CalendarMonth,
                tint = extra.tintAqua,
                iconColor = extra.aquaColor,
                title = "Calendário",
                subtitle = "O mês dia a dia e a página de cada dia",
                tag = "mais_calendario",
                onClick = {
                    onOpenSection(app.constancia.ui.navigation.MaisSection.CALENDARIO)
                },
            )
        }
        item { SectionTitle("Progresso") }
        item {
            MenuButton(
                icon = Icons.Filled.BarChart,
                tint = scheme.primaryContainer,
                iconColor = scheme.primary,
                title = "Relatórios detalhados",
                subtitle = "Padrões, raio-X e ano em revista",
                tag = "mais_progresso",
                onClick = {
                    onOpenSection(app.constancia.ui.navigation.MaisSection.PROGRESSO)
                },
            )
        }
        item {
            MenuButton(
                icon = Icons.Filled.EmojiEvents,
                tint = extra.tintFlame,
                iconColor = scheme.secondary,
                title = "Desafios",
                subtitle = "21 e 30 dias, no seu ritmo",
                tag = "mais_desafios",
                onClick = {
                    onOpenSection(app.constancia.ui.navigation.MaisSection.DESAFIOS)
                },
            )
        }
        item {
            SectionTitle("Ajustes", tag = "mais_ajustes")
        }
        run {
            item {
                SettingLine(
                    icon = Icons.Filled.Palette,
                    tint = extra.tintBlue,
                    iconColor = extra.blueColor,
                    label = "Aparência",
                    value = if (darkTheme) "Escuro" else "Claro",
                    valueHighlighted = darkTheme,
                    tag = "mais_ajuste_aparencia",
                    expanded = expandedSetting == "aparencia",
                    onToggle = {
                        expandedSetting =
                            if (expandedSetting == "aparencia") null
                            else "aparencia"
                    },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Tema escuro",
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = darkTheme,
                            onCheckedChange = {
                                scope.launch { deps.prefs.setDarkTheme(it) }
                            },
                        )
                    }
                }
            }
            item {
                SettingLine(
                    icon = Icons.Filled.Whatshot,
                    tint = extra.tintFlame,
                    iconColor = scheme.secondary,
                    label = "Metas de tarefas",
                    value = when {
                        dailyGoal > 0 -> "$dailyGoal por dia"
                        weeklyGoal > 0 -> "$weeklyGoal por semana"
                        else -> "Desligada"
                    },
                    valueHighlighted = dailyGoal > 0 || weeklyGoal > 0,
                    tag = "mais_ajuste_metas",
                    expanded = expandedSetting == "metas",
                    onToggle = {
                        expandedSetting =
                            if (expandedSetting == "metas") null else "metas"
                    },
                ) {
                    Text(
                        "Quantos itens concluir por dia e por " +
                            "semana — sem pontos, só a sua sequência.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    GoalStepperRow(
                        label = "Meta diária",
                        plusTag = "meta_diaria_mais",
                        value = dailyGoal,
                        suffix = if (dailyGoal == 0) {
                            "desligada"
                        } else if (dailyGoal == 1) {
                            "tarefa/dia"
                        } else {
                            "tarefas/dia"
                        },
                        onChange = { value ->
                            scope.launch { deps.prefs.setTaskDailyGoal(value) }
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    GoalStepperRow(
                        label = "Meta semanal",
                        plusTag = "meta_semanal_mais",
                        value = weeklyGoal,
                        suffix = if (weeklyGoal == 0) {
                            "desligada"
                        } else if (weeklyGoal == 1) {
                            "tarefa/semana"
                        } else {
                            "tarefas/semana"
                        },
                        onChange = { value ->
                            scope.launch { deps.prefs.setTaskWeeklyGoal(value) }
                        },
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Pausar a meta",
                                style = MaterialTheme.typography.bodyLarge,
                            )
                            Text(
                                "Dias de pausa não quebram a sequência.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant,
                            )
                        }
                        Switch(
                            checked = goalPausedToday,
                            onCheckedChange = { paused ->
                                scope.launch {
                                    deps.tasks.setGoalPaused(paused, today)
                                }
                            },
                        )
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Dias de descanso da meta",
                        style = MaterialTheme.typography.bodyLarge,
                    )
                    Text(
                        "Nesses dias a meta não conta nem quebra a " +
                            "sequência — sem precisar pausar toda semana.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(8.dp))
                    IsoWeekdayChips(
                        selected = goalIgnoreWeekdays,
                        onToggle = { day ->
                            scope.launch {
                                deps.prefs.setGoalIgnoreWeekdays(
                                    if (day in goalIgnoreWeekdays) {
                                        goalIgnoreWeekdays - day
                                    } else {
                                        goalIgnoreWeekdays + day
                                    },
                                )
                            }
                        },
                    )
                }
            }
            item {
                SettingLine(
                    icon = Icons.Filled.WbSunny,
                    tint = extra.tintSun,
                    iconColor = extra.sunColor,
                    label = "Modo férias",
                    value = if (vacationMode) "Ligado" else "Desligado",
                    valueHighlighted = vacationMode,
                    tag = "mais_ajuste_ferias",
                    expanded = expandedSetting == "ferias",
                    onToggle = {
                        expandedSetting =
                            if (expandedSetting == "ferias") null else "ferias"
                    },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Pausa a meta e todos os hábitos de uma " +
                                "vez. As sequências ficam protegidas " +
                                "até você voltar.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = vacationMode,
                            onCheckedChange = { enabled ->
                                scope.launch {
                                    deps.setVacationMode(enabled, today)
                                }
                            },
                        )
                    }
                }
            }
            item {
                // Saúde dos alertas (2026-11-07): o usuário VÊ se o
                // aparelho deixa os lembretes passarem, testa na hora e
                // é levado à configuração certa — antes, permissão
                // negada = lembrete morto em silêncio.
                SettingLine(
                    icon = Icons.Filled.Notifications,
                    tint = extra.tintSun,
                    iconColor = extra.sunColor,
                    label = "Notificações do aparelho",
                    value = if (notifGranted) "Ativadas" else "Desativadas",
                    valueWarning = !notifGranted,
                    tag = "mais_ajuste_notificacoes",
                    contentTag = "notif_status_card",
                    expanded = expandedSetting == "notificacoes",
                    onToggle = {
                        expandedSetting =
                            if (expandedSetting == "notificacoes") null
                            else "notificacoes"
                    },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (notifGranted) {
                                "Ativadas — seus lembretes de hábito, " +
                                    "de tarefa e a revisão do dia " +
                                    "aparecem neste aparelho."
                            } else {
                                "Desativadas no sistema — NENHUM " +
                                    "lembrete aparece até você " +
                                    "ativar. É a causa mais comum de " +
                                    "\"o app não avisou\"."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (notifGranted) {
                                scheme.onSurfaceVariant
                            } else {
                                extra.red
                            },
                            fontWeight = if (notifGranted) {
                                null
                            } else {
                                FontWeight.Bold
                            },
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { notifTick++ },
                            modifier = Modifier.testTag("notif_refresh_btn"),
                        ) {
                            Text("Atualizar")
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        if (notifGranted) {
                            Button(
                                onClick = {
                                    postTestNotification()
                                    testSent = true
                                },
                                modifier = Modifier.testTag("notif_test_btn"),
                            ) {
                                Text("Enviar teste")
                            }
                        } else {
                            Button(
                                onClick = { openNotificationSettings() },
                                modifier = Modifier
                                    .testTag("notif_settings_btn"),
                            ) {
                                Text("Ativar nas configurações")
                            }
                        }
                    }
                    if (testSent && notifGranted) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Teste enviado — desça a barra de " +
                                "notificações do aparelho pra ver.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                    if (notifGranted && !exactGranted) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Horário exato não liberado: lembretes de " +
                                "tarefa podem chegar alguns minutos " +
                                "depois do horário marcado.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(
                            onClick = { openExactAlarmSettings() },
                            modifier = Modifier.testTag("notif_exact_btn"),
                        ) {
                            Text("Liberar horário exato")
                        }
                    }
                    // M3 (Fase 2): a terceira perna da saúde — a
                    // otimização de bateria. Em aparelho real é a
                    // causa nº 1 de lembrete que não chega (o
                    // fabricante fecha o app em segundo plano), e o
                    // cartão não a enxergava.
                    Spacer(Modifier.height(12.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "Bateria",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            Text(
                                if (batteryExempt) {
                                    "Sem restrições — o aparelho não " +
                                        "fecha o Constância em segundo " +
                                        "plano."
                                } else {
                                    "Otimização ativa — o aparelho " +
                                        "pode fechar o app e atrasar ou " +
                                        "engolir lembretes."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (batteryExempt) {
                                    scheme.onSurfaceVariant
                                } else {
                                    extra.red
                                },
                                fontWeight = if (batteryExempt) {
                                    null
                                } else {
                                    FontWeight.Bold
                                },
                            )
                        }
                        if (!batteryExempt) {
                            Spacer(Modifier.size(8.dp))
                            OutlinedButton(
                                onClick = { openBatteryOptimizationSettings() },
                                modifier = Modifier.testTag("notif_battery_btn"),
                            ) {
                                Text("Liberar")
                            }
                        }
                    }
                }
            }
            item {
                SettingLine(
                    icon = Icons.Filled.Notifications,
                    tint = extra.tintSun,
                    iconColor = extra.sunColor,
                    label = "Daily Review",
                    value = if (reviewEnabled) reviewTime else "Desligado",
                    valueHighlighted = reviewEnabled,
                    tag = "mais_ajuste_daily_review",
                    expanded = expandedSetting == "daily_review",
                    onToggle = {
                        expandedSetting =
                            if (expandedSetting == "daily_review") null
                            else "daily_review"
                    },
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Um resumo do seu dia, todo dia, no " +
                                "horário que você escolher.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                            modifier = Modifier.weight(1f),
                        )
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = reviewEnabled,
                            onCheckedChange = { enabled ->
                                scope.launch {
                                    deps.prefs.setDailyReviewEnabled(enabled)
                                    if (enabled) {
                                        parseTimeOrNull(reviewTime)?.let { t ->
                                            NotificationScheduler()
                                                .scheduleDailyReview(
                                                    t.hour, t.minute,
                                                )
                                        }
                                    } else {
                                        NotificationScheduler()
                                            .cancelDailyReview()
                                    }
                                }
                            },
                        )
                    }
                    if (reviewEnabled) {
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Horário",
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f),
                            )
                            TimeTextField(
                                value = reviewTimeText ?: reviewTime,
                                onValueChange = { value ->
                                    reviewTimeText = value
                                    val parsed = app.constancia.domain
                                        .parseTimeOrNull(value)
                                    if (parsed != null && value.length == 5) {
                                        val hhmm = parsed.hour.toString()
                                            .padStart(2, '0') + ":" +
                                            parsed.minute.toString()
                                                .padStart(2, '0')
                                        scope.launch {
                                            deps.prefs
                                                .setDailyReviewTime(hhmm)
                                            NotificationScheduler()
                                                .scheduleDailyReview(
                                                    parsed.hour, parsed.minute,
                                                )
                                        }
                                    }
                                },
                                modifier = Modifier.width(100.dp),
                            )
                        }
                    }
                }
            }
            item {
                SettingLine(
                    icon = Icons.Filled.Notifications,
                    tint = extra.tintSun,
                    iconColor = extra.sunColor,
                    label = "Lembrete automático",
                    value = when (autoReminderMinutes) {
                        0 -> "Na hora"
                        10 -> "10 min"
                        30 -> "30 min"
                        60 -> "1 h antes"
                        else -> "Desligado"
                    },
                    valueHighlighted = autoReminderMinutes != -1,
                    tag = "mais_ajuste_lembrete_automatico",
                    expanded = expandedSetting == "lembrete_automatico",
                    onToggle = {
                        expandedSetting =
                            if (expandedSetting == "lembrete_automatico") {
                                null
                            } else {
                                "lembrete_automatico"
                            }
                    },
                ) {
                    Text(
                        "Tarefa nova COM horário ganha um " +
                            "lembrete sozinha, mesmo sem você " +
                            "mexer no campo de lembrete.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        listOf(
                            "Desligado" to -1,
                            "Na hora" to 0,
                            "10 min" to 10,
                            "30 min" to 30,
                            "1 h antes" to 60,
                        ).forEach { (label, value) ->
                            val selected = autoReminderMinutes == value
                            Box(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(99.dp))
                                    .background(
                                        if (selected) {
                                            scheme.primaryContainer
                                        } else {
                                            scheme.surfaceVariant
                                        },
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) {
                                            scheme.primary
                                        } else {
                                            scheme.outline
                                        },
                                        RoundedCornerShape(99.dp),
                                    )
                                    .clickable {
                                        scope.launch {
                                            deps.prefs
                                                .setAutoReminderMinutes(value)
                                        }
                                    }
                                    .padding(
                                        horizontal = 11.dp,
                                        vertical = 8.dp,
                                    ),
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme
                                        .typography.labelLarge,
                                    color = if (selected) {
                                        scheme.onPrimaryContainer
                                    } else {
                                        scheme.onSurface
                                    },
                                )
                            }
                        }
                    }
                }
            }
            item {
                SettingLine(
                    icon = Icons.Filled.Download,
                    tint = extra.tintAqua,
                    iconColor = extra.aquaColor,
                    label = "Exportar meus dados",
                    value = "JSON ou CSV",
                    tag = "mais_ajuste_exportar",
                    expanded = expandedSetting == "exportar",
                    onToggle = {
                        expandedSetting =
                            if (expandedSetting == "exportar") null
                            else "exportar"
                    },
                ) {
                    Text(
                        "Seus hábitos e seu diário são seus — leve quando quiser.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(12.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SecondaryButton(
                            text = "Exportar JSON",
                            onClick = {
                                scope.launch {
                                    exportMsg = doExport(deps, today, csv = false)
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                        SecondaryButton(
                            text = "Exportar CSV",
                            onClick = {
                                scope.launch {
                                    exportMsg = doExport(deps, today, csv = true)
                                }
                            },
                            modifier = Modifier.weight(1f),
                        )
                    }
                    if (exportMsg != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            exportMsg ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        item {
            MenuButton(
                icon = Icons.Filled.WbSunny,
                tint = extra.tintSun,
                iconColor = extra.sunColor,
                title = "Telas iniciais",
                subtitle = "Rever as boas-vindas, hábitos e tarefas",
                tag = "mais_onboarding",
                onClick = onOpenOnboarding,
            )
        }
        item {
            Column {
                MenuButton(
                    icon = Icons.Filled.Sync,
                    tint = extra.tintAqua,
                    iconColor = extra.aquaColor,
                    title = "Sincronização",
                    subtitle = if (syncSubtitle == "em breve") "Em breve" else syncSubtitle,
                    tag = "mais_sync",
                    onClick = { syncMsg = "Disponível em breve" },
                )
                if (syncMsg != null) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        syncMsg ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = 4.dp),
                    )
                }
            }
        }
        item {
            Spacer(Modifier.height(8.dp))
            Text(
                "Constância v1.0.0",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/** Cartão Pro da aba Mais (.pro-card do protótipo): gradiente roxo,
 *  círculo decorativo, selo, título, texto e a linha de preço com o
 *  botão branco "Conhecer". */
@Composable
private fun ProCard(isPro: Boolean, priceText: String?, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(Color(0xFF4B1D96), Color(0xFF2A0A54)),
                    start = androidx.compose.ui.geometry.Offset(0f, 0f),
                    end = androidx.compose.ui.geometry.Offset(360f, 300f),
                ),
            )
            .clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = 50.dp, y = (-60).dp)
                .size(150.dp)
                .clip(RoundedCornerShape(999.dp))
                .background(Color(0xFFC4A6F5).copy(alpha = 0.18f)),
        )
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Text(
                text = "CONSTÂNCIA PRO",
                style = MaterialTheme.typography.labelMedium.copy(
                    fontSize = 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 0.12.em,
                ),
                color = Color(0xFFC4A6F5),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = if (isPro) {
                    "Você já é Pro"
                } else {
                    // Definição de 2026-11-01: a copy vende o que o
                    // código gateia — sem limite + análises avançadas.
                    "Sem limites + análises avançadas"
                },
                style = MaterialTheme.typography.headlineSmall.copy(fontSize = 17.sp),
                color = Color.White,
            )
            Spacer(Modifier.height(5.dp))
            Text(
                text = "Hábitos e tarefas ilimitados, padrões cruzados, " +
                    "raio-X de atrasos e a revista completa do seu ano.",
                style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.5.sp),
                color = Color(0xFFDCCFFB),
                modifier = Modifier.widthIn(max = 270.dp),
            )
            if (!isPro) {
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    // Preço SÓ da loja (ProductDetails, plano de
                    // entrada já com sufixo de período): sem produto
                    // carregado, nenhum preço é exibido (nada hardcoded).
                    if (priceText != null) {
                        Text(
                            text = priceText,
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontSize = 14.sp,
                                fontWeight = FontWeight.ExtraBold,
                            ),
                            color = Color.White,
                            maxLines = 1,
                            softWrap = false,
                        )
                        Spacer(Modifier.width(8.dp))
                    }
                    Spacer(Modifier.weight(1f))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color.White)
                            .clickable(onClick = onClick)
                            .padding(horizontal = 11.dp, vertical = 7.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "Conhecer",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                            ),
                            color = Color(0xFF2A0A54),
                            maxLines = 1,
                            softWrap = false,
                        )
                    }
                }
            }
        }
    }
}

/** Tile de ícone suave 40dp raio 13 (menu e ajustes). */
@Composable
private fun IconTile(
    icon: ImageVector,
    tint: Color,
    iconColor: Color,
    size: androidx.compose.ui.unit.Dp = 40.dp,
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(RoundedCornerShape(13.dp))
            .background(tint),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = null,
            tint = iconColor,
            modifier = Modifier.size(20.dp),
        )
    }
}

/** Botão do menu "Atalhos" do protótipo: surface raio 18, tile de ícone
 *  suave, título, subtítulo e a seta em lavanda. */
@Composable
private fun MenuButton(
    icon: ImageVector,
    tint: Color,
    iconColor: Color,
    title: String,
    subtitle: String,
    tag: String,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(scheme.surface)
            .border(1.dp, extra.lineSoft, RoundedCornerShape(18.dp))
            .testTag(tag)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconTile(icon = icon, tint = tint, iconColor = iconColor, size = 36.dp)
        Spacer(Modifier.width(13.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(fontSize = 14.5.sp),
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Icon(
            Icons.Filled.ChevronRight,
            contentDescription = null,
            tint = extra.ink3,
            modifier = Modifier.size(20.dp),
        )
    }
}

private suspend fun doExport(deps: AppDeps, today: String, csv: Boolean): String {
    return try {
        val habits = deps.habits.habitsFlow().first()
        // A5 (varredura): "exportar meus dados" era truncado em
        // silêncio — check-ins só do ano corrente, tarefas só de hoje
        // e diário só de 365 dias. Agora é tudo: histórico completo.
        val checkins = deps.checkins.checkinsInRangeFlow("0001-01-01", "9999-12-31").first()
        val tasks = deps.tasks.allTasksFlow().first()
        val diary = deps.diary.allEntriesFlow().first()
        val (fileName, content, mime) = if (csv) {
            Triple("constancia.csv", buildExportCsv(habits, checkins), "text/csv")
        } else {
            Triple("constancia.json", buildExportJson(habits, checkins, tasks, diary), "application/json")
        }
        shareTextFile(fileName, content, mime)
        "Pronto — escolha onde salvar ou enviar"
    } catch (t: Throwable) {
        "Não foi possível exportar agora"
    }
}

/** Título pequeno de seção da aba Mais (Agrupado). */
@Composable
private fun SectionTitle(title: String, tag: String? = null) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium.copy(
            fontWeight = FontWeight.ExtraBold,
        ),
        modifier = Modifier
            .padding(start = 2.dp, top = 10.dp)
            .then(if (tag != null) Modifier.testTag(tag) else Modifier),
    )
}

/**
 * Linha de ajuste no padrão Linhas (Agrupado): ícone, rótulo, valor
 * atual e chevron; tocar expande os controles no lugar. Valor fora
 * do padrão em roxo; aviso (notificações desligadas) em vermelho.
 */
@Composable
private fun SettingLine(
    icon: ImageVector,
    tint: Color,
    iconColor: Color,
    label: String,
    value: String,
    valueHighlighted: Boolean = false,
    valueWarning: Boolean = false,
    tag: String,
    contentTag: String? = null,
    expanded: Boolean,
    onToggle: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val extra = MaterialTheme.constanciaExtra
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(scheme.surface)
            .border(1.dp, extra.lineSoft, RoundedCornerShape(18.dp)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(tag)
                .clickable(onClick = onToggle)
                .padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconTile(icon = icon, tint = tint, iconColor = iconColor, size = 36.dp)
            Spacer(Modifier.width(12.dp))
            Text(
                label,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 14.5.sp,
                ),
                modifier = Modifier.weight(1f),
            )
            Text(
                value,
                style = MaterialTheme.typography.bodyMedium.copy(
                    fontWeight = if (valueHighlighted || valueWarning) {
                        FontWeight.ExtraBold
                    } else {
                        FontWeight.SemiBold
                    },
                ),
                color = when {
                    valueWarning -> extra.red
                    valueHighlighted -> scheme.primary
                    else -> scheme.onSurfaceVariant
                },
                maxLines = 1,
                softWrap = false,
            )
            Spacer(Modifier.width(4.dp))
            Icon(
                if (expanded) Icons.Filled.ExpandLess
                else Icons.Filled.ExpandMore,
                contentDescription = null,
                tint = extra.ink3,
                modifier = Modifier.size(20.dp),
            )
        }
        if (expanded) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(
                        if (contentTag != null) Modifier.testTag(contentTag)
                        else Modifier,
                    )
                    .padding(start = 14.dp, end = 14.dp, bottom = 14.dp),
                content = content,
            )
        }
    }
}

/** Botão secundário: borda 1.5dp, raio 12dp, fundo bg, texto ink 13/700. */
@Composable
private fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .border(1.5.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.background)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text,
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

/** Linha de ajuste com stepper − / + (metas de tarefas, item 2). */
/** Letras dos dias na ordem ISO (1=segunda .. 7=domingo). */
private val ISO_DAY_LETTERS = listOf("S", "T", "Q", "Q", "S", "S", "D")

/**
 * Fase D (R10.1): seletor de dias da semana em círculos de 40dp —
 * mesmo desenho dos dias do formulário de hábito. [selected] guarda
 * dias ISO (1=segunda .. 7=domingo); tocar alterna o dia.
 */
@Composable
private fun IsoWeekdayChips(
    selected: Set<Int>,
    onToggle: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        (1..7).forEach { isoDay ->
            val isSelected = isoDay in selected
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(
                        if (isSelected) scheme.primary else scheme.surface,
                        CircleShape,
                    )
                    .then(
                        if (isSelected) Modifier
                        else Modifier.border(
                            BorderStroke(1.5.dp, scheme.outline),
                            CircleShape,
                        ),
                    )
                    .clickable { onToggle(isoDay) },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = ISO_DAY_LETTERS[isoDay - 1],
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isSelected) scheme.onPrimary
                    else scheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun GoalStepperRow(
    label: String,
    plusTag: String? = null,
    value: Int,
    suffix: String,
    onChange: (Int) -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            modifier = Modifier.weight(1f),
        )
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(scheme.surfaceVariant)
                .clickable(enabled = value > 0) {
                    onChange((value - 1).coerceAtLeast(0))
                },
            contentAlignment = Alignment.Center,
        ) {
            Text("−", style = MaterialTheme.typography.titleMedium)
        }
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 11.dp),
        )
        Box(
            modifier = Modifier
                .size(32.dp)
                .clip(RoundedCornerShape(99.dp))
                .background(scheme.primaryContainer)
                .then(
                    if (plusTag != null) Modifier.testTag(plusTag)
                    else Modifier,
                )
                .clickable { onChange(value + 1) },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "+",
                style = MaterialTheme.typography.titleMedium,
                color = scheme.onPrimaryContainer,
            )
        }
        Text(
            text = suffix,
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 10.dp).widthIn(min = 74.dp),
        )
    }
}
