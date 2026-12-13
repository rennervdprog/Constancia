package app.constancia

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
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
import app.constancia.model.FrequencyType
import app.constancia.model.GoalType
import app.constancia.model.Habit
import app.constancia.model.NewTask
import app.constancia.model.Session
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

/**
 * Auditoria funcional da aba Hoje (2026-12-12) — roteiros 75–81:
 * 75 vazio + sino/relatórios + criar pela Hoje;
 * 76 prévia de dia futuro somente leitura (B7/B10) + chama sem
 *    hábito pausado (B9) [no domingo, pílula de ontem → Tela do Dia];
 * 77 linha de tarefa: expandir, subtarefa, prioridade, adiar,
 *    excluir com Desfazer e concluir com Desfazer;
 * 78 meta de tarefas (pausa/descanso/batida), férias e retomar
 *    pausado pela Hoje;
 * 79 Agora (hábito/tarefa/diário) + timer de foco;
 * 80 padrão detectado no Pro abre relatórios (sem selo de amostra);
 * 81 sessões, atrasada, "sempre no Hoje" e resumo do diário.
 * Mesmo ambiente das auditorias: banco zerado, onboarding feito.
 */
@RunWith(AndroidJUnit4::class)
class AuditoriaHojeUiTest {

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
        resetPrefs()
        val activity = resumedActivity()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            androidx.core.view.WindowCompat
                .setDecorFitsSystemWindows(activity.window, false)
        }
        composeRule.setContent { AppContent(deps) }
    }

    // Prefs persistem entre testes (SharedPreferences): sem zerar,
    // o Pro/férias/meta de um roteiro envenena os seguintes (teto
    // some, amostra vira Pro, meta nasce ligada). Zera antes E
    // depois — depois mesmo se o roteiro falhar no meio.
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

    private val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    private fun shot(name: String) {
        android.util.Log.d("UITEST_SHOT", name)
        try { Thread.sleep(1200) } catch (_: InterruptedException) { }
    }

    private fun nodesWith(text: String) =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun nodesWithTag(tag: String) =
        composeRule.onAllNodesWithTag(tag, useUnmergedTree = true)
            .fetchSemanticsNodes().isNotEmpty()

    private fun waitText(text: String) {
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith(text) }
        composeRule.waitForIdle()
    }

    private fun waitTag(tag: String) {
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWithTag(tag) }
        composeRule.waitForIdle()
    }

    private fun scrollUntilText(text: String, maxSwipes: Int = 16) {
        var tries = 0
        while (!nodesWith(text) && tries < maxSwipes) {
            device.swipe(160, 470, 160, 300, 14)
            composeRule.waitForIdle()
            tries++
        }
        // Se passou do alvo, volta procurando (lista não compõe o
        // que ficou para trás).
        tries = 0
        while (!nodesWith(text) && tries < maxSwipes) {
            device.swipe(160, 300, 160, 470, 14)
            composeRule.waitForIdle()
            tries++
        }
        waitText(text)
    }

    private fun scrollUntilTag(tag: String, maxSwipes: Int = 16) {
        var tries = 0
        while (!nodesWithTag(tag) && tries < maxSwipes) {
            device.swipe(160, 470, 160, 300, 14)
            composeRule.waitForIdle()
            tries++
        }
        tries = 0
        while (!nodesWithTag(tag) && tries < maxSwipes) {
            device.swipe(160, 300, 160, 470, 14)
            composeRule.waitForIdle()
            tries++
        }
        waitTag(tag)
    }

    private fun nodeHasText(node: SemanticsNode, text: String): Boolean {
        val own = node.config.getOrNull(SemanticsProperties.Text)
            ?.any { it.text == text } == true
        return own || node.children.any { nodeHasText(it, text) }
    }

    private fun clickBoxWithText(text: String) {
        // O clicável certo é o MENOR que contém o texto: o próprio
        // texto clicável ("Ver relatórios"), o botão ("Excluir")
        // e não a linha/cartão ancestral que também contém.
        val all = composeRule.onAllNodes(
            hasClickAction(),
            useUnmergedTree = true,
        )
        val nodes = all.fetchSemanticsNodes()
        val best = nodes.withIndex()
            .filter { nodeHasText(it.value, text) }
            .minByOrNull {
                val b = it.value.boundsInRoot
                b.width * b.height
            }
        check(best != null) { "sem clicável com o texto $text" }
        all[best.index].performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun clickFirstBoxWithText(text: String) {
        composeRule.onAllNodes(
            hasClickAction() and hasAnyDescendant(hasText(text)),
            useUnmergedTree = true,
        )[0].performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    private fun clickBoxWithDesc(desc: String) {
        composeRule.onNode(
            hasClickAction() and hasAnyDescendant(hasContentDescription(desc)),
            useUnmergedTree = true,
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    /** Toca na ocorrência mais baixa do texto (linha, não o Agora). */
    private fun tapLowestText(text: String) {
        scrollUntilText(text)
        var rounds = 0
        while (rounds < 16) {
            composeRule.waitForIdle()
            val nodes = composeRule.onAllNodesWithText(text)
                .fetchSemanticsNodes()
            val lowest = nodes.maxByOrNull { it.boundsInRoot.center.y }
            if (lowest != null) {
                val c = lowest.boundsInRoot.center
                when {
                    c.y in 140f..485f -> {
                        device.click(c.x.toInt(), c.y.toInt())
                        composeRule.waitForIdle()
                        return
                    }
                    c.y > 485f -> device.swipe(160, 470, 160, 330, 12)
                    else -> device.swipe(160, 330, 160, 470, 12)
                }
            } else {
                device.swipe(160, 470, 160, 330, 12)
            }
            rounds++
        }
        // Último item da lista pode nunca entrar na zona segura
        // (nav flutuante): clica pela semântica no menor clicável.
        clickBoxWithText(text)
    }

    private fun tapTagAtCenter(tag: String, index: Int = 0) {
        scrollUntilTag(tag)
        var rounds = 0
        while (rounds < 16) {
            composeRule.waitForIdle()
            val node = runCatching {
                composeRule.onAllNodesWithTag(tag, useUnmergedTree = true)[index]
                    .fetchSemanticsNode()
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
        composeRule.onAllNodesWithTag(tag, useUnmergedTree = true)[index]
            .performSemanticsAction(SemanticsActions.OnClick)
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

    private fun seedHabit(
        id: String,
        name: String,
        sortOrder: Int = 0,
        session: Session = Session.MANHA,
        paused: Boolean = false,
        showInToday: Boolean = false,
        frequencyType: FrequencyType = FrequencyType.DAILY,
        daysOfWeek: List<Int> = emptyList(),
    ) = Habit(
        id = id,
        name = name,
        icon = "check",
        color = 0L,
        goalType = GoalType.BINARY,
        targetQuantity = 1.0,
        quantityUnit = "",
        frequencyType = frequencyType,
        daysOfWeek = daysOfWeek,
        weeklyTarget = 3,
        session = session,
        reminderEnabled = false,
        reminderTime = "",
        paused = paused,
        createdAt = "2026-01-01T12:00:00Z",
        sortOrder = sortOrder,
        showInToday = showInToday,
    )

    private fun todayJ(): java.time.LocalDate = java.time.LocalDate.now()

    // ------------------------------------------------------------ 75
    @Test
    fun roteiro75_hoje_vazioSinoECriar() {
        waitText("Seu dia começa aqui")
        assertTrue(nodesWith("Criar hábito ou tarefa"))
        shot("106_hoje_vazia")

        // Sino abre Relatórios (decisão registrada B12).
        clickBoxWithDesc("Padrões e relatórios")
        waitTag("reports_list")
        waitText("tarefas × hábitos × diário, cruzados")

        // Volta e cria pela própria Hoje: a folha de criação abre.
        tapTagAtCenter("tab_HOJE")
        waitText("Seu dia começa aqui")
        tapTagAtCenter("home_empty_create")
        waitTag("create_habit")
        assertTrue(nodesWithTag("create_task"))
        assertTrue(nodesWithTag("create_diary"))
        composeRule.onNodeWithTag("create_task")
            .performSemanticsAction(SemanticsActions.OnClick)
        waitTag("task_name_field")
    }

    // ------------------------------------------------------------ 76
    @Test
    fun roteiro76_hoje_previaFuturaSomenteLeituraEChamaSemPausado() {
        val today = todayJ()
        val tomorrow = today.plusDays(1)
        val taskId = runBlocking {
            deps.habits.save(seedHabit("aud76-ativo", "Ativo de hoje", 0))
            deps.habits.save(
                seedHabit("aud76-pausado", "Pausado antigo", 1, paused = true),
            )
            // Sequência de 3 dias do pausado (ontem e anteontem + hoje
            // não: pausado não marca hoje; a sequência vem de trás).
            deps.checkins.toggle("aud76-pausado", today.minusDays(1).toString())
            deps.checkins.toggle("aud76-pausado", today.minusDays(2).toString())
            deps.checkins.toggle("aud76-pausado", today.minusDays(3).toString())
            deps.tasks.add(
                NewTask(
                    title = "Tarefa de amanhã",
                    dueDate = tomorrow.toString(),
                    session = Session.TARDE,
                ),
            )
        }
        waitText("SEU DIA")
        // B9: a chama do topo não vem do pausado (ativo tem 0 dias).
        composeRule.waitForIdle()
        assertFalse(nodesWith("3 dias"))

        if (today.dayOfWeek == java.time.DayOfWeek.SUNDAY) {
            // Domingo não tem dia futuro na faixa: pílula de ontem
            // abre a Tela do Dia e volta.
            val yesterday = today.minusDays(1).toString()
            tapTagAtCenter("week_pill_$yesterday")
            waitTag("day_page_list")
            tapTagAtCenter("day_page_back")
            composeRule.waitUntil(timeoutMillis = 20000) {
                !nodesWithTag("day_page_list")
            }
            return
        }

        // Prévia de amanhã: contexto sem repetir a data (B7/B10).
        tapTagAtCenter("week_pill_$tomorrow")
        waitText("Prévia do dia")
        waitText("Diário disponível no dia")
        shot("107_hoje_previa_amanha")

        // Somente leitura: tocar no check da tarefa não conclui, e
        // o diário não abre p/ o futuro.
        scrollUntilText("Tarefa de amanhã")
        tapTagAtCenter("task_check")
        composeRule.waitForIdle()
        Thread.sleep(600)
        assertFalse(runBlocking { deps.tasks.getById(taskId)!!.done })
        // (O cabeçalho pode ter rolado p/ fora da composição; o que
        // importa é não concluir e o diário futuro não abrir.)
        assertFalse(nodesWith("Como foi o seu dia?"))
    }

    // ------------------------------------------------------------ 77
    @Test
    fun roteiro77_hoje_linhaDeTarefaAcoesEDesfazer() {
        val today = todayJ()
        val taskId = runBlocking {
            deps.tasks.add(
                NewTask(
                    title = "Preparar apresentação",
                    dueDate = today.toString(),
                    session = Session.TARDE,
                    priority = 2,
                    subtaskTitles = listOf("Montar slides", "Ensaiar fala"),
                ),
            )
        }
        waitText("Preparar apresentação")

        // Expandir pela linha (ocorrência mais baixa = sessão).
        tapLowestText("Preparar apresentação")
        scrollUntilText("Montar slides")
        tapLowestText("Montar slides")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking {
                deps.tasks.getById(taskId)!!.subtasks[0].done
            }
        }

        // Prioridade cicla Média -> Alta e grava.
        scrollUntilText("Prioridade: Média")
        clickBoxWithText("Prioridade: Média")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking { deps.tasks.getById(taskId)!!.priority == 1 }
        }

        // Adiar leva p/ amanhã e a tarefa sai do fluxo de hoje.
        scrollUntilText("Adiar p/ amanhã")
        clickBoxWithText("Adiar p/ amanhã")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking {
                deps.tasks.getById(taskId)!!.dueDate ==
                    today.plusDays(1).toString()
            }
        }

        // Nova tarefa de hoje: excluir com Desfazer restaura.
        val deleteId = runBlocking {
            deps.tasks.add(
                NewTask(
                    title = "Apagar e voltar",
                    dueDate = today.toString(),
                    session = Session.NOITE,
                ),
            )
        }
        scrollUntilText("Apagar e voltar")
        tapLowestText("Apagar e voltar")
        scrollUntilText("Excluir")
        clickBoxWithText("Excluir")
        waitText("Tarefa excluída")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking { deps.tasks.getById(deleteId) == null }
        }
        clickBoxWithText("Desfazer")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking { deps.tasks.getById(deleteId) != null }
        }
        dismissSnackbar()

        // Concluir pela bolinha tem Desfazer (igual à aba Tarefas).
        scrollUntilText("Apagar e voltar")
        tapTagAtCenter("task_check")
        waitText("Tarefa concluída")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking { deps.tasks.getById(deleteId)!!.done }
        }
        clickBoxWithText("Desfazer")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking { !deps.tasks.getById(deleteId)!!.done }
        }
        dismissSnackbar()
        shot("108_hoje_tarefa_acoes")
    }

    // ------------------------------------------------------------ 78
    @Test
    fun roteiro78_hoje_metaFeriasEPausados() {
        val today = todayJ()
        runBlocking {
            deps.habits.save(seedHabit("aud78-ativo", "Meditar", 0))
            deps.habits.save(
                seedHabit("aud78-manual", "Correr", 1, paused = true),
            )
            deps.prefs.setTaskDailyGoal(2)
        }
        scrollUntilText("Meta de tarefas")
        waitText("0 de 2 tarefas concluídas hoje")

        // Pausa da meta: texto próprio, sequência protegida.
        runBlocking { deps.tasks.setGoalPaused(true, today.toString()) }
        waitText("Meta em pausa hoje — a sequência está protegida.")
        runBlocking { deps.tasks.setGoalPaused(false, today.toString()) }

        // Dia de descanso fixo (hoje): texto de descanso.
        runBlocking {
            deps.prefs.setGoalIgnoreWeekdays(setOf(today.dayOfWeek.value))
        }
        waitText(
            "Hoje é dia de descanso da meta — não conta " +
                "nem quebra a sequência.",
        )
        runBlocking { deps.prefs.setGoalIgnoreWeekdays(emptySet()) }

        // Meta batida com 2 conclusões de hoje.
        runBlocking {
            val a = deps.tasks.add(
                NewTask(title = "Meta um", dueDate = today.toString()),
            )
            val b = deps.tasks.add(
                NewTask(title = "Meta dois", dueDate = today.toString()),
            )
            deps.tasks.setDone(a, true)
            deps.tasks.setDone(b, true)
        }
        waitText("Meta do dia batida: 2 de 2 tarefas. Mandou bem!")

        // Férias: pausa o ativo e a meta; seção Em pausa retoma.
        runBlocking { deps.setVacationMode(true, today.toString()) }
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking { deps.habits.getById("aud78-ativo")!!.paused }
        }
        scrollUntilText("Meta em pausa hoje — a sequência está protegida.")
        scrollUntilText("Em pausa")
        tapLowestText("Em pausa")
        scrollUntilText("Meditar")
        // Retomar o que as férias pausaram, pela própria Hoje.
        scrollUntilText("Retomar")
        clickBoxWithText("Retomar")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking {
                !deps.habits.getById("aud78-ativo")!!.paused ||
                    !deps.habits.getById("aud78-manual")!!.paused
            }
        }

        // Desligar as férias não retoma a pausa manual antiga.
        runBlocking { deps.setVacationMode(false, today.toString()) }
        composeRule.waitForIdle()
        assertTrue(
            runBlocking { deps.habits.getById("aud78-manual")!!.paused },
        )
        shot("109_hoje_meta_ferias")
        // Não envenenar os próximos roteiros (prefs persistem).
        runBlocking { deps.prefs.setTaskDailyGoal(0) }
    }

    // ------------------------------------------------------------ 79
    @Test
    fun roteiro79_hoje_agoraETimer() {
        val today = todayJ()
        val taskId = runBlocking {
            deps.habits.save(seedHabit("aud79-ler", "Ler", 0))
            deps.tasks.add(
                NewTask(
                    title = "Responder e-mail",
                    dueDate = today.toString(),
                    session = Session.NOITE,
                ),
            )
        }
        waitTag("agora_card")

        // Timer de foco pela linha do hábito: preset, iniciar,
        // pausar e cancelar sem marcar nada.
        scrollUntilText("Ler")
        clickBoxWithDesc("Timer de foco")
        waitText("Timer de foco")
        clickBoxWithText("5 min")
        waitText("05:00")
        clickBoxWithText("Iniciar foco")
        waitText("Focando…")
        // Pausar antes do 1º segundo volta p/ "Pronto para
        // começar" (restante == preset); avança o relógio do
        // Compose (o delay do timer não anda com Thread.sleep).
        composeRule.mainClock.advanceTimeBy(3000)
        composeRule.waitForIdle()
        clickBoxWithText("Pausar")
        // Pausado no estado e "Retomar foco" no botão; se o toque
        // se perdeu na recomposição do relógio, toca de novo.
        runCatching {
            composeRule.waitUntil(timeoutMillis = 5000) {
                nodesWith("Pausado") || nodesWith("Retomar foco")
            }
        }.onFailure {
            // Se "Pausar" já sumiu, o 1º toque funcionou e só a
            // tela demorou a refletir; espera o estado pausado.
            runCatching { clickBoxWithText("Pausar") }
            composeRule.waitUntil(timeoutMillis = 20000) {
                nodesWith("Pausado") || nodesWith("Retomar foco")
            }
        }
        clickBoxWithText("Cancelar")
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWith("Pronto para começar")
        }
        assertTrue(
            runBlocking {
                deps.checkins.get("aud79-ler", today.toString()) == null
            },
        )

        // Agora resolve pendentes um a um até o diário (o estado
        // manda: "Escrever no diário" também existe na linha Noite).
        var guard = 0
        while (guard < 4 && !runBlocking {
                deps.tasks.getById(taskId)!!.done &&
                    deps.checkins.get("aud79-ler", today.toString()) != null
            }
        ) {
            scrollUntilTag("agora_check")
            tapTagAtCenter("agora_check")
            composeRule.waitForIdle()
            if (nodesWith("Tarefa concluída")) {
                // Desfazer da conclusão pela Hoje, depois concluir
                // de verdade no próximo toque do Agora.
                clickBoxWithText("Desfazer")
                composeRule.waitUntil(timeoutMillis = 20000) {
                    runBlocking { !deps.tasks.getById(taskId)!!.done }
                }
                dismissSnackbar()
                scrollUntilTag("agora_check")
                tapTagAtCenter("agora_check")
                composeRule.waitForIdle()
                if (nodesWith("Tarefa concluída")) dismissSnackbar()
            }
            guard++
        }
        waitText("Escrever no diário")
        assertTrue(runBlocking { deps.tasks.getById(taskId)!!.done })
        assertTrue(
            runBlocking {
                deps.checkins.get("aud79-ler", today.toString()) != null
            },
        )

        // Agora do diário abre o diário de hoje.
        tapTagAtCenter("agora_check")
        waitText("Como foi o seu dia?")
        shot("110_hoje_agora_diario")
    }

    // ------------------------------------------------------------ 80
    @Test
    fun roteiro80_hoje_padraoNoProAbreRelatorios() {
        val today = todayJ()
        runBlocking {
            for (back in 6 downTo 3) {
                deps.diary.save(
                    today.minusDays(back.toLong()).toString(),
                    2, "", 3, 5.0,
                )
            }
            for (back in 2 downTo 0) {
                deps.diary.save(
                    today.minusDays(back.toLong()).toString(),
                    5, "", 4, 8.5,
                )
            }
            deps.prefs.setPro(true)
        }
        scrollUntilText("Padrão detectado")
        assertFalse(nodesWith("AMOSTRA DO PRO"))
        scrollUntilText("Ver relatórios")
        clickBoxWithText("Ver relatórios")
        waitTag("reports_list")
        shot("111_hoje_padrao_pro")
        // Não envenenar os próximos roteiros (prefs persistem).
        runBlocking { deps.prefs.setPro(false) }
    }

    // ------------------------------------------------------------ 81
    @Test
    fun roteiro81_hoje_sessoesAtrasadaSempreNoHojeEDiario() {
        val today = todayJ()
        // Dia da semana de amanhã na convenção do hábito (1=dom..7=sáb):
        // hábito NÃO devido hoje, mas com "sempre no Hoje".
        val tomorrowAppDay = today.plusDays(1).dayOfWeek.value % 7 + 1
        runBlocking {
            deps.habits.save(
                seedHabit("aud81-manha", "Alongar", 0, Session.MANHA),
            )
            deps.habits.save(
                seedHabit(
                    "aud81-sempre", "Revisar metas", 1, Session.NOITE,
                    showInToday = true,
                    frequencyType = FrequencyType.DAYS_OF_WEEK,
                    daysOfWeek = listOf(tomorrowAppDay),
                ),
            )
            deps.tasks.add(
                NewTask(
                    title = "Conta vencida",
                    dueDate = today.minusDays(1).toString(),
                    session = Session.TARDE,
                    priority = 1,
                ),
            )
            deps.diary.save(today.toString(), 4, "", 3, 7.5)
        }
        waitText("SEU DIA")
        // Herói já conta o diário feito.
        assertTrue(nodesWith("feito"))
        scrollUntilText("Alongar")
        scrollUntilText("Conta vencida")
        // Atrasada com P1 na sublinha da linha. O título pode compor
        // com a sublinha ainda fora da viewport: rola até ela compor
        // antes de afirmar (flake da run 49105275447, tentativa 2).
        var atrasadaTries = 0
        while (
            composeRule.onAllNodesWithText("Atrasada", substring = true)
                .fetchSemanticsNodes().isEmpty() && atrasadaTries < 8
        ) {
            device.swipe(160, 470, 160, 380, 12)
            composeRule.waitForIdle()
            atrasadaTries++
        }
        assertTrue(
            composeRule.onAllNodesWithText("Atrasada", substring = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
        scrollUntilText("Revisar metas")
        scrollUntilText("Diário do dia")
        assertTrue(
            composeRule.onAllNodesWithText("Humor: Bom", substring = true)
                .fetchSemanticsNodes().isNotEmpty(),
        )
        shot("112_hoje_sessoes")
    }
}
