package app.constancia

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import app.constancia.data.LocalSyncRepository
import app.constancia.data.local.ChallengeRepositoryImpl
import app.constancia.data.local.CheckinRepositoryImpl
import app.constancia.data.local.DiaryRepositoryImpl
import app.constancia.data.local.HabitRepositoryImpl
import app.constancia.data.local.PrefsRepositoryImpl
import app.constancia.data.local.TaskRepositoryImpl
import app.constancia.db.ConstanciaDb
import app.constancia.model.FrequencyType
import app.constancia.model.GoalType
import app.constancia.model.Habit
import app.constancia.model.Session
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

/**
 * Criar/editar hábito no padrão Linhas (2026-12-13, roteiros 82–83):
 * essenciais recolhidos com valor, Mais detalhes recolhido, botão
 * fixo no rodapé e edição preenchida abrindo os detalhes. Os campos
 * em si já têm prova de campo a campo nos roteiros 54/59/60; aqui a
 * prova é a apresentação nova sem perder nenhum valor no caminho.
 */
@RunWith(AndroidJUnit4::class)
class CriarHabitoLinhasUiTest {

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
        val driver = AndroidSqliteDriver(
            ConstanciaDb.Schema, appContext, "constancia.db",
        )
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
        resetPrefs()
        val activity = resumedActivity()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            androidx.core.view.WindowCompat
                .setDecorFitsSystemWindows(activity.window, false)
        }
        composeRule.setContent { AppContent(deps) }
    }

    // Prefs persistem entre testes: zera antes e depois (lição da
    // auditoria da Hoje), mesmo se o roteiro falhar no meio.
    private fun resetPrefs() {
        runBlocking {
            deps.prefs.setOnboardingDone()
            deps.prefs.setPro(false)
            deps.prefs.setDarkTheme(false)
            deps.prefs.setTaskDailyGoal(0)
            deps.prefs.setTaskWeeklyGoal(0)
            deps.prefs.setDailyReviewEnabled(false)
            deps.prefs.setAutoReminderMinutes(null)
            deps.prefs.setGoalIgnoreWeekdays(emptySet())
            deps.prefs.setVacationMode(false)
            deps.prefs.setVacationHabitIds(emptySet())
            deps.prefs.setVacationGoalPauseOpened(false)
        }
    }

    @After
    fun tearDown() {
        runCatching { resetPrefs() }
    }

    private fun shot(name: String) {
        android.util.Log.d("UITEST_SHOT", name)
        try {
            Thread.sleep(1200)
        } catch (_: InterruptedException) {
        }
    }

    private fun nodesWith(text: String) =
        composeRule.onAllNodesWithText(text)
            .fetchSemanticsNodes().isNotEmpty()

    private fun nodesWithTag(tag: String) =
        composeRule.onAllNodesWithTag(tag)
            .fetchSemanticsNodes().isNotEmpty()

    private fun waitText(text: String) {
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith(text) }
        composeRule.waitForIdle()
    }

    private fun waitTag(tag: String) {
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWithTag(tag) }
        composeRule.waitForIdle()
    }

    private fun resumedActivity(): android.app.Activity {
        var found: android.app.Activity? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            found = androidx.test.runner.lifecycle
                .ActivityLifecycleMonitorRegistry.getInstance()
                .getActivitiesInStage(
                    androidx.test.runner.lifecycle.Stage.RESUMED,
                )
                .firstOrNull()
        }
        return found ?: error("nenhuma activity RESUMED")
    }

    private fun hideKeyboard() {
        val activity = resumedActivity()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val imm = activity.getSystemService(
                Context.INPUT_METHOD_SERVICE,
            ) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(
                activity.window.decorView.windowToken, 0,
            )
        }
        composeRule.waitForIdle()
    }

    /** Expande/recolhe uma linha da folha pelo toque nela. */
    private fun tapRow(tag: String) {
        composeRule.onNodeWithTag(tag).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun clickBoxWithDesc(desc: String) {
        composeRule.onNode(
            hasClickAction() and hasAnyDescendant(
                hasContentDescription(desc),
            ),
            useUnmergedTree = true,
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    /** Campo editável dono do rótulo (Unidade/Passo não têm tag). */
    private fun fieldByLabel(label: String):
        androidx.compose.ui.test.SemanticsNodeInteraction {
        fun center(
            node: androidx.compose.ui.semantics.SemanticsNode,
        ): androidx.compose.ui.geometry.Offset =
            androidx.compose.ui.geometry.Offset(
                node.positionInRoot.x + node.size.width / 2f,
                node.positionInRoot.y + node.size.height / 2f,
            )
        val labelCenter = center(
            composeRule.onNodeWithText(label).fetchSemanticsNode(),
        )
        val fields = composeRule.onAllNodes(
            hasSetTextAction(),
            useUnmergedTree = true,
        )
        val nodes = fields.fetchSemanticsNodes()
        val best = nodes.indices.minByOrNull { i ->
            val c = center(nodes[i])
            val dx = c.x - labelCenter.x
            val dy = c.y - labelCenter.y
            dx * dx + dy * dy
        } ?: error("nenhum campo editável para o rótulo: $label")
        return fields[best]
    }

    private fun setFieldByLabel(label: String, value: String) {
        fieldByLabel(label).performScrollTo()
            .performTextReplacement(value)
        composeRule.waitForIdle()
    }

    /**
     * Toca nas letras de descanso pelos índices ISO (0=seg..6=dom).
     * Só a fileira do descanso está composta quando a linha dela
     * expande (a frequência recolhe junto).
     */
    private fun tapRestDays(indices: List<Int>) {
        val letters = listOf("D", "S", "T", "Q")
        fun letterInteractions() = letters.flatMap { letter ->
            val all = composeRule.onAllNodesWithText(letter)
            (0 until all.fetchSemanticsNodes().size).map { all[it] }
        }
        composeRule.waitUntil(timeoutMillis = 20000) {
            letterInteractions().size == 7
        }
        val ordered = letterInteractions().sortedBy {
            val node = it.fetchSemanticsNode()
            node.positionInRoot.x + node.size.width / 2f
        }
        indices.forEach { index ->
            ordered[index].performScrollTo().performClick()
            composeRule.waitForIdle()
        }
    }

    private fun openCreateSheet() {
        composeRule.onNodeWithTag("fab_create").performClick()
        composeRule.onNodeWithTag("create_habit").performClick()
        waitTag("habit_name_field")
    }

    private fun saveSheet() {
        hideKeyboard()
        // Rodapé fixo: clique direto, sem rolar a folha. Se o toque
        // se perder com o teclado recolhendo (run 49112086634),
        // repete enquanto a folha seguir aberta — salvar de verdade
        // fecha a folha e o nome some da semântica.
        var tries = 0
        while (nodesWithTag("habit_name_field") && tries < 4) {
            composeRule.onNodeWithTag("habit_save").performClick()
            runCatching {
                composeRule.waitUntil(timeoutMillis = 5000) {
                    !nodesWithTag("habit_name_field")
                }
            }
            tries++
        }
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWithTag("habit_name_field")
        }
        composeRule.waitForIdle()
    }

    @Test
    fun roteiro82_criarHabito_linhasRecolhidasBotaoFixoEValores() {
        openCreateSheet()
        hideKeyboard()

        // Recolhida: nome + 3 essenciais com valor + Mais detalhes.
        // Nada de dentro dos detalhes compõe antes de abrir.
        composeRule.onNodeWithTag("habit_form_row_tipo_meta")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("habit_form_row_frequencia")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("habit_form_row_sessao")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("habit_form_mais_detalhes")
            .assertIsDisplayed()
        composeRule.onNodeWithTag("habit_save").assertIsDisplayed()
        org.junit.Assert.assertTrue(nodesWith("Marcar feito"))
        org.junit.Assert.assertTrue(nodesWith("Todo dia"))
        org.junit.Assert.assertTrue(nodesWith("Manhã"))
        org.junit.Assert.assertFalse(
            nodesWithTag("habit_form_row_icone_cor"),
        )
        org.junit.Assert.assertFalse(
            nodesWithTag("habit_form_row_lembretes"),
        )
        org.junit.Assert.assertFalse(
            nodesWithTag("habit_reminder_time_field"),
        )
        shot("113_criar_habito_linhas_recolhida")

        // Simples: só o nome e o botão fixo, sem rolar a folha.
        composeRule.onNodeWithTag("habit_name_field")
            .performTextInput("Meditar")
        composeRule.onNodeWithTag("habit_save").assertIsDisplayed()
        composeRule.onNodeWithTag("habit_save").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWithTag("habit_name_field")
        }
        val meditar = runBlocking {
            deps.habits.habitsFlow().first().single()
        }
        org.junit.Assert.assertEquals("Meditar", meditar.name)
        org.junit.Assert.assertEquals(GoalType.BINARY, meditar.goalType)
        org.junit.Assert.assertEquals(
            FrequencyType.DAILY, meditar.frequencyType,
        )
        org.junit.Assert.assertEquals(Session.MANHA, meditar.session)
        org.junit.Assert.assertEquals("water", meditar.icon)
        org.junit.Assert.assertEquals(0xFF0B7A55L, meditar.color)

        // Completo: cada linha atualiza o valor e tudo grava.
        // Sobre a aba Hábitos (sem as letras da semana da Hoje atrás
        // da folha, que confundiriam a busca das letras de descanso).
        composeRule.onNodeWithTag("tab_HABITOS").performClick()
        composeRule.waitForIdle()
        openCreateSheet()
        composeRule.onNodeWithTag("habit_name_field")
            .performTextInput("Beber água")
        hideKeyboard()
        tapRow("habit_form_row_tipo_meta")
        composeRule.onNodeWithText("Quantidade")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("habit_target_field")
            .performScrollTo().performTextReplacement("2,5")
        setFieldByLabel("Unidade", "litros")
        setFieldByLabel("Passo", "0,5")
        hideKeyboard()
        tapRow("habit_form_row_tipo_meta")
        waitText("2,5 litros")

        tapRow("habit_form_row_frequencia")
        composeRule.onNodeWithText("Dias da semana")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        tapRow("habit_form_row_sessao")
        composeRule.onNodeWithTag("session_opt_1")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        waitText("Tarde")

        tapRow("habit_form_mais_detalhes")
        waitTag("habit_form_row_icone_cor")
        waitTag("habit_form_row_descanso")
        waitTag("habit_form_row_integracao")
        waitTag("habit_form_row_lembretes")
        org.junit.Assert.assertTrue(nodesWith("Água"))
        org.junit.Assert.assertTrue(nodesWith("Nenhum"))
        org.junit.Assert.assertTrue(nodesWith("Desligada"))
        org.junit.Assert.assertTrue(nodesWith("Sem lembrete"))
        shot("114_criar_habito_mais_detalhes")

        tapRow("habit_form_row_icone_cor")
        clickBoxWithDesc("book")
        composeRule.onNodeWithTag("habit_color_2")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        waitText("Leitura")

        tapRow("habit_form_row_descanso")
        tapRestDays(listOf(5, 6))
        waitText("Sáb, dom")

        tapRow("habit_form_row_integracao")
        val switches = composeRule.onAllNodes(isToggleable())
        org.junit.Assert.assertEquals(
            2, switches.fetchSemanticsNodes().size,
        )
        switches[0].performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        switches[1].performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        waitText("Hoje e calendário")

        tapRow("habit_form_row_lembretes")
        composeRule.onNodeWithTag("habit_reminder_time_field")
            .performScrollTo().performTextInput("9999")
        composeRule.onNodeWithTag("habit_reminder_add")
            .performScrollTo().performClick()
        waitText("Hora inválida — use HH:mm (ex.: 07:30).")
        composeRule.onNodeWithTag("habit_reminder_time_field")
            .performTextReplacement("")
        composeRule.onNodeWithTag("habit_reminder_time_field")
            .performTextInput("0730")
        composeRule.onNodeWithTag("habit_reminder_add")
            .performScrollTo().performClick()
        waitText("07:30 ×")
        waitText("07:30")

        saveSheet()
        val beber = runBlocking {
            deps.habits.habitsFlow().first()
                .first { it.name == "Beber água" }
        }
        org.junit.Assert.assertEquals(GoalType.QUANTITY, beber.goalType)
        org.junit.Assert.assertEquals(2.5, beber.targetQuantity, 0.0)
        org.junit.Assert.assertEquals("litros", beber.quantityUnit)
        org.junit.Assert.assertEquals(0.5, beber.quantityStep, 0.0)
        org.junit.Assert.assertEquals(
            FrequencyType.DAYS_OF_WEEK, beber.frequencyType,
        )
        org.junit.Assert.assertEquals(
            listOf(1, 2, 3, 4, 5, 6, 7), beber.daysOfWeek,
        )
        org.junit.Assert.assertEquals(setOf(6, 7), beber.ignoreWeekdays)
        org.junit.Assert.assertEquals(Session.TARDE, beber.session)
        org.junit.Assert.assertEquals("book", beber.icon)
        org.junit.Assert.assertEquals(0xFFD97706L, beber.color)
        org.junit.Assert.assertTrue(beber.showInToday)
        org.junit.Assert.assertTrue(beber.showInCalendar)
        org.junit.Assert.assertEquals(
            listOf("07:30"),
            runBlocking {
                deps.habits.habitRemindersFlow(beber.id).first()
                    .map { it.time }
            },
        )
    }

    @Test
    fun roteiro83_editarHabitoPreenchido_maisDetalhesAbreESalvaSemPerder() {
        val seeded = Habit(
            id = "linhas83-ler",
            name = "Ler",
            icon = "book",
            color = 0xFFD97706L,
            goalType = GoalType.QUANTITY,
            targetQuantity = 2.5,
            quantityUnit = "litros",
            quantityStep = 0.5,
            frequencyType = FrequencyType.DAYS_OF_WEEK,
            daysOfWeek = listOf(2, 4, 6),
            ignoreWeekdays = setOf(6, 7),
            weeklyTarget = 3,
            session = Session.NOITE,
            reminderEnabled = true,
            reminderTime = "07:30",
            paused = false,
            createdAt = "2026-01-01T12:00:00Z",
            sortOrder = 0,
            showInToday = true,
            showInCalendar = true,
        )
        runBlocking {
            deps.habits.save(seeded)
            deps.habits.setHabitReminders(
                seeded.id, listOf("07:30", "21:00"),
            )
        }

        composeRule.onNodeWithTag("tab_HABITOS").performClick()
        waitText("Ler")
        composeRule.onNodeWithTag("habit_menu_" + seeded.id)
            .performScrollTo().performClick()
        composeRule.onNodeWithTag("habit_edit_" + seeded.id)
            .performClick()
        waitText("Editar hábito")
        hideKeyboard()

        // Valores dos essenciais já resumidos nas linhas.
        waitText("2,5 litros")
        waitText("Seg, qua, sex")
        waitText("Noite")
        // Mais detalhes já abre expandido: as linhas de dentro
        // existem sem tocar no grupo, com os valores preenchidos.
        waitTag("habit_form_row_icone_cor")
        waitTag("habit_form_row_descanso")
        waitTag("habit_form_row_integracao")
        waitTag("habit_form_row_lembretes")
        waitText("Leitura")
        waitText("Sáb, dom")
        waitText("Hoje e calendário")
        waitText("07:30 · 21:00")
        shot("115_editar_habito_linhas_preenchido")

        // Lembretes gravados estão dentro da linha.
        tapRow("habit_form_row_lembretes")
        waitText("07:30 ×")
        waitText("21:00 ×")

        // Salvar sem mexer: nada se perde.
        saveSheet()
        val saved = runBlocking { deps.habits.getById(seeded.id) }
        org.junit.Assert.assertEquals(seeded, saved)
        org.junit.Assert.assertEquals(
            listOf("07:30", "21:00"),
            runBlocking {
                deps.habits.habitRemindersFlow(seeded.id).first()
                    .map { it.time }.sorted()
            },
        )

        // Renomear e salvar: o resto continua exatamente igual.
        composeRule.onNodeWithTag("habit_menu_" + seeded.id)
            .performScrollTo().performClick()
        composeRule.onNodeWithTag("habit_edit_" + seeded.id)
            .performClick()
        waitText("Editar hábito")
        composeRule.onNodeWithTag("habit_name_field")
            .performTextReplacement("Ler à noite")
        saveSheet()
        val renamed = runBlocking { deps.habits.getById(seeded.id) }
        org.junit.Assert.assertEquals(
            seeded.copy(name = "Ler à noite"), renamed,
        )
        org.junit.Assert.assertEquals(
            listOf("07:30", "21:00"),
            runBlocking {
                deps.habits.habitRemindersFlow(seeded.id).first()
                    .map { it.time }.sorted()
            },
        )
    }
}
