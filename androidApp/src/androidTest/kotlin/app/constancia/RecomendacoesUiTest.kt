package app.constancia

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.UiDevice
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import app.constancia.data.LocalSyncRepository
import app.constancia.data.local.ChallengeRepositoryImpl
import app.constancia.data.local.CheckinRepositoryImpl
import app.constancia.data.local.DiaryRepositoryImpl
import app.constancia.data.local.HabitRepositoryImpl
import app.constancia.data.local.PrefsRepositoryImpl
import app.constancia.data.local.TaskRepositoryImpl
import app.constancia.db.ConstanciaDb
import app.constancia.model.Habit
import app.constancia.model.NewTask
import app.constancia.model.ReminderSpec
import app.constancia.model.ReminderType
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

/**
 * Recomendações da auditoria 2026-12-11 aprovadas em bloco pelo
 * Renner em 2026-12-12 — roteiros 70–74:
 * 70 concluir marca subtarefas (desfazer restaura estados) e
 *    excluir tarefa com Desfazer restaura tudo;
 * 71 excluir hábito com Desfazer restaura check-ins e lembretes;
 * 72 renomear lista (duplicado recusado) e excluir lista com
 *    Desfazer (tarefas voltam p/ Entrada e religam);
 * 73 selo da lista na linha + contagem dos Próximos em 320dp;
 * 74 lembrete relativo sem data: aviso e sem lembrete morto; com
 *    horário, ancora nele (absoluto).
 * Mesmo ambiente das auditorias: banco zerado, onboarding feito.
 */
@RunWith(AndroidJUnit4::class)
class RecomendacoesUiTest {

    @get:Rule(order = 1)
    val composeRule = createComposeRule()

    @get:Rule(order = 0)
    val shotOnFailure = object : TestWatcher() {
        override fun failed(e: Throwable?, description: Description?) {
            runCatching { shot("FAIL_" + (description?.methodName ?: "unknown")) }
        }
    }

    private lateinit var appContext: Context
    private lateinit var deps: AppDeps

    @Before
    fun setup() {
        appContext = ApplicationProvider.getApplicationContext()
        appContext.deleteDatabase("constancia.db")
        val driver = AndroidSqliteDriver(ConstanciaDb.Schema, appContext, "constancia.db")
        val db = ConstanciaDb(driver)
        val checkins = CheckinRepositoryImpl(db)
        val prefs = PrefsRepositoryImpl()
        deps = AppDeps(
            habits = HabitRepositoryImpl(
                db, checkins, app.constancia.notify.NotificationScheduler(),
            ),
            checkins = checkins,
            tasks = TaskRepositoryImpl(
                db, checkins, app.constancia.notify.NotificationScheduler(),
                prefs,
            ),
            diary = DiaryRepositoryImpl(db),
            challenges = ChallengeRepositoryImpl(db),
            sync = LocalSyncRepository(),
            prefs = prefs,
        )
        runBlocking { deps.challenges.ensureSeed() }
        runBlocking { deps.prefs.setOnboardingDone() }
        val activity = resumedActivity()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            androidx.core.view.WindowCompat
                .setDecorFitsSystemWindows(activity.window, false)
        }
        composeRule.setContent { AppContent(deps) }
    }

    private val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    private fun shot(name: String) {
        android.util.Log.d("UITEST_SHOT", name)
        try { Thread.sleep(1500) } catch (_: InterruptedException) { }
    }

    private fun nodesWith(text: String) =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun nodesWithTag(tag: String) =
        composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun waitText(text: String) {
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith(text) }
        composeRule.waitForIdle()
    }

    private fun waitTag(tag: String) {
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWithTag(tag) }
        composeRule.waitForIdle()
    }

    private fun clickBoxWithText(text: String) {
        composeRule.onNode(
            hasClickAction() and hasAnyDescendant(hasText(text)),
            useUnmergedTree = true,
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun clickTagSemantics(tag: String, index: Int = 0) {
        composeRule.onAllNodesWithTag(tag)[index]
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun dismissSnackbar() {
        runCatching {
            composeRule.onNode(
                hasClickAction() and
                    hasAnyDescendant(hasContentDescription("Dismiss")),
                useUnmergedTree = true,
            ).performSemanticsAction(SemanticsActions.OnClick)
        }
        composeRule.waitForIdle()
    }

    private fun tapTagAtCenter(tag: String, index: Int = 0) {
        var rounds = 0
        while (rounds < 8) {
            composeRule.waitForIdle()
            val node = runCatching {
                composeRule.onAllNodesWithTag(tag)[index].fetchSemanticsNode()
            }.getOrNull()
            if (node != null) {
                val b = node.boundsInRoot
                when {
                    b.center.y in 140f..485f -> {
                        device.click(b.center.x.toInt(), b.center.y.toInt())
                        composeRule.waitForIdle()
                        return
                    }
                    b.center.y > 485f -> device.swipe(160, 470, 160, 330, 12)
                    else -> device.swipe(160, 330, 160, 470, 12)
                }
            } else {
                device.swipe(160, 470, 160, 330, 12)
            }
            rounds++
        }
        composeRule.onAllNodesWithTag(tag)[index].performClick()
    }

    private fun goTab(tag: String) {
        tapTagAtCenter(tag)
        composeRule.waitForIdle()
    }

    private fun resumedActivity(): android.app.Activity {
        var activity: android.app.Activity? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            activity = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
                .getInstance()
                .getActivitiesInStage(
                    androidx.test.runner.lifecycle.Stage.RESUMED,
                )
                .firstOrNull()
        }
        return activity!!
    }

    private fun todayYmd(): String =
        java.time.LocalDate.now().toString()

    // ------------------------------------------------------------ 70
    @Test
    fun roteiro70_completeMarksSubtasksAndDeleteUndoRestores() {
        val (listId, taskId) = runBlocking {
            val list = deps.tasks.addTaskList("Faculdade")
            val id = deps.tasks.add(
                NewTask(
                    title = "Estudar cálculo",
                    dueDate = todayYmd(),
                    dueTime = "15:30",
                    listId = list,
                    subtaskTitles = listOf("Ler capítulo", "Fazer exercícios"),
                    reminders = listOf(
                        ReminderSpec(ReminderType.RELATIVE, minuteOffset = 30),
                    ),
                ),
            )
            val task = deps.tasks.getById(id)!!
            deps.tasks.setSubtaskDone(task.subtasks[0].id, true)
            list to id
        }
        goTab("tab_TAREFAS")
        waitText("Estudar cálculo")

        // Concluir pela bolinha: subtarefas pendentes são marcadas.
        clickTagSemantics("task_check")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking {
                val t = deps.tasks.getById(taskId)
                t != null && t.done && t.subtasks.all { it.done }
            }
        }
        waitText("Tarefa concluída")

        // Desfazer restaura os estados ANTERIORES ([feita, pendente]).
        clickBoxWithText("Desfazer")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking {
                val t = deps.tasks.getById(taskId)
                t != null && !t.done &&
                    t.subtasks.map { it.done } == listOf(true, false)
            }
        }
        dismissSnackbar()
        waitText("Estudar cálculo")

        // Excluir pela linha: imediato + Desfazer, sem diálogo.
        clickTagSemantics("task_row_delete")
        waitText("Tarefa excluída")
        shot("105_excluir_com_desfazer")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking { deps.tasks.getById(taskId) == null }
        }
        clickBoxWithText("Desfazer")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking {
                val t = deps.tasks.getById(taskId)
                t != null && t.listId == listId &&
                    t.subtasks.map { it.done } == listOf(true, false) &&
                    t.reminders.size == 1 &&
                    t.reminders[0].minuteOffset == 30
            }
        }
        waitText("Estudar cálculo")
    }

    // ------------------------------------------------------------ 71
    @Test
    fun roteiro71_deleteHabitUndoRestoresHistory() {
        runBlocking {
            deps.habits.save(
                Habit(
                    id = "rec71-ler",
                    name = "Ler",
                    icon = "check",
                    color = 0L,
                    goalType = app.constancia.model.GoalType.BINARY,
                    targetQuantity = 1.0,
                    quantityUnit = "",
                    frequencyType = app.constancia.model.FrequencyType.DAILY,
                    daysOfWeek = emptyList(),
                    weeklyTarget = 3,
                    session = app.constancia.model.Session.MANHA,
                    reminderEnabled = false,
                    reminderTime = "",
                    paused = false,
                    createdAt = "2026-01-01T12:00:00Z",
                    sortOrder = 0,
                ),
            )
            deps.checkins.toggle("rec71-ler", todayYmd())
            deps.habits.setHabitReminders("rec71-ler", listOf("07:30"))
        }
        goTab("tab_HABITOS")
        waitText("Ler")
        tapTagAtCenter("habit_menu_rec71-ler")
        waitTag("habit_delete_rec71-ler")
        clickTagSemantics("habit_delete_rec71-ler")
        waitText("Hábito excluído")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking { deps.habits.getById("rec71-ler") == null }
        }
        clickBoxWithText("Desfazer")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking {
                deps.habits.getById("rec71-ler") != null &&
                    deps.checkins.checkinsForHabit("rec71-ler").size == 1 &&
                    deps.habits.habitRemindersFlow("rec71-ler")
                        .first().map { it.time } == listOf("07:30")
            }
        }
        waitText("Ler")
    }

    // ------------------------------------------------------------ 72
    @Test
    fun roteiro72_renameAndDeleteListWithUndo() {
        val (listId, taskId) = runBlocking {
            val faculdade = deps.tasks.addTaskList("Faculdade")
            deps.tasks.addTaskList("Trabalho")
            val id = deps.tasks.add(
                NewTask(
                    title = "Estudar",
                    dueDate = todayYmd(),
                    listId = faculdade,
                ),
            )
            faculdade to id
        }
        goTab("tab_TAREFAS")
        waitText("Estudar")

        // Renomear p/ nome duplicado: erro visível, nada muda.
        tapTagAtCenter("list_picker")
        waitTag("list_rename_$listId")
        clickTagSemantics("list_rename_$listId")
        waitTag("list_rename_field")
        composeRule.onNodeWithTag("list_rename_field")
            .performTextReplacement("Trabalho")
        clickTagSemantics("list_rename_confirm")
        waitTag("list_rename_error")
        waitText("Já existe uma lista com esse nome")

        // Renomear p/ nome livre: salva.
        composeRule.onNodeWithTag("list_rename_field")
            .performTextReplacement("Pós-graduação")
        clickTagSemantics("list_rename_confirm")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking {
                deps.tasks.taskListsFlow().first()
                    .any { it.id == listId && it.name == "Pós-graduação" }
            }
        }

        // Excluir a lista: tarefas voltam p/ Entrada; Desfazer religa.
        tapTagAtCenter("list_picker")
        waitTag("list_delete_$listId")
        clickTagSemantics("list_delete_$listId")
        waitText("Lista excluída")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking {
                deps.tasks.taskListsFlow().first()
                    .none { it.id == listId } &&
                    deps.tasks.getById(taskId)?.listId == null
            }
        }
        clickBoxWithText("Desfazer")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking {
                deps.tasks.taskListsFlow().first()
                    .any { it.id == listId } &&
                    deps.tasks.getById(taskId)?.listId == listId
            }
        }
    }

    // ------------------------------------------------------------ 73
    @Test
    fun roteiro73_listChipOnRowAndProximosCountFits320() {
        val tomorrow = java.time.LocalDate.now().plusDays(1).toString()
        runBlocking {
            val list = deps.tasks.addTaskList("Faculdade")
            deps.tasks.add(
                NewTask(
                    title = "Entregar trabalho da disciplina",
                    dueDate = tomorrow,
                    listId = list,
                ),
            )
            deps.tasks.add(
                NewTask(title = "Comprar material", dueDate = tomorrow),
            )
        }
        goTab("tab_TAREFAS")
        // Visão Entrada (projeto): as duas aparecem; a da lista
        // mostra o selo com o nome da lista.
        clickTagSemantics("view_chip_ENTRADA")

        // Contagem dos Próximos (2) cabe dentro do segmento em 320dp:
        // o nó do número fica dentro dos limites do chip.
        val chip = composeRule.onNodeWithTag("view_chip_PROXIMOS")
            .fetchSemanticsNode()
        val count = composeRule.onAllNodesWithText("2")
            .fetchSemanticsNodes()
            .firstOrNull { node ->
                val b = node.boundsInRoot
                val c = chip.boundsInRoot
                b.center.y in c.top..c.bottom
            }
        org.junit.Assert.assertNotNull(
            "contagem dos Próximos não encontrada na faixa",
            count,
        )
        val cb = chip.boundsInRoot
        val nb = count!!.boundsInRoot
        org.junit.Assert.assertTrue(
            "contagem cortada: número $nb fora do segmento $cb",
            nb.left >= cb.left - 1f && nb.right <= cb.right + 1f,
        )
        // Selo da lista na linha (rola um pouco se nasceu abaixo da
        // dobra — a lista não compõe fora da tela).
        // O selo mora dentro da linha clicável: a tag só aparece na
        // árvore não mesclada.
        fun chipExists() = composeRule
            .onAllNodesWithTag("task_list_chip", useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()
        var tries = 0
        while (!chipExists() && tries < 6) {
            device.swipe(160, 470, 160, 340, 12)
            composeRule.waitForIdle()
            tries++
        }
        composeRule.waitUntil(timeoutMillis = 20000) { chipExists() }
        waitText("Faculdade")
        shot("104_lista_na_linha_e_proximos_320")
    }

    // ------------------------------------------------------------ 74
    @Test
    fun roteiro74_relativeReminderWithoutDateWarnsOrAnchors() {
        goTab("tab_TAREFAS")
        // Entrada: sem data padrão — o cenário do lembrete morto.
        clickTagSemantics("view_chip_ENTRADA")
        waitTag("tasks_quick_input")

        // "!30m" sem data nem horário: avisa e NÃO cria o lembrete.
        composeRule.onNodeWithTag("tasks_quick_input")
            .performTextInput("Ligar pra mãe !30m")
        clickTagSemantics("tasks_quick_add")
        waitText(
            "Tarefa criada sem o lembrete: " +
                "lembrete relativo precisa de data ou horário.",
        )
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking {
                val t = deps.tasks.allTasksFlow().first()
                    .firstOrNull { it.title == "Ligar pra mãe" }
                t != null && t.reminders.isEmpty() &&
                    t.reminderMinutesBefore == null
            }
        }
        dismissSnackbar()

        // Com horário, o relativo ancora nele hoje (30 min antes =
        // 15:00) e vira lembrete absoluto.
        composeRule.onNodeWithTag("tasks_quick_input")
            .performTextInput("Reunião 15:30 !30m")
        clickTagSemantics("tasks_quick_add")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking {
                val t = deps.tasks.allTasksFlow().first()
                    .firstOrNull { it.title == "Reunião" }
                t != null && t.reminders.size == 1 &&
                    t.reminders[0].type == ReminderType.ABSOLUTE &&
                    t.reminders[0].atMillis != null
            }
        }
        val trigger = runBlocking {
            deps.tasks.allTasksFlow().first()
                .first { it.title == "Reunião" }
                .reminders[0].atMillis
        }
        val expected = java.time.LocalDate.now()
            .atTime(15, 0)
            .atZone(java.time.ZoneId.systemDefault())
            .toInstant()
            .toEpochMilli()
        org.junit.Assert.assertEquals(expected, trigger)
    }
}
