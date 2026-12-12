package app.constancia

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

/**
 * Auditoria funcional 2026-12-11 (parte 2 das tarefas): roteiros
 * 66–69 — ações da linha e desfazer, filtros/ordenar/agrupar com
 * persistência por visão, vistas salvas e modelos, estados vazios,
 * contadores e o teto de 100 tarefas abertas do grátis.
 *
 * Mesmo ambiente do ConstanciaUiTest: banco zerado a cada teste,
 * onboarding concluído e edge-to-edge ligado. Semeadura pelo
 * repositório (deps.tasks.add) e gesto de verdade na tela para o
 * que está sob auditoria; o estado final é conferido no banco.
 *
 * Fatos do código que moldam os cenários:
 * - A visão Entrada filtra por PROJETO (entradaTasks), não por
 *   data: tarefa com prazo e projeto ENTRADA aparece nela, e o
 *   contador da Entrada conta abertas do projeto ENTRADA.
 * - O botão undo_completion só existe se a conclusão passou pela
 *   UI (lastReversal no holder); concluir via deps.setDone não o
 *   cria. Por isso o roteiro 66 conclui pela bolinha nesse trecho.
 * - Os modelos de fábrica só são semeados no rememberAppDeps de
 *   produção; aqui o roteiro 68 chama ensureFactoryTemplates().
 */
@RunWith(AndroidJUnit4::class)
class AuditoriaTarefas2UiTest {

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
        // Ambiente real: edge-to-edge como no MainActivity.
        val activity = resumedActivity()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            androidx.core.view.WindowCompat
                .setDecorFitsSystemWindows(activity.window, false)
        }
        composeRule.setContent { AppContent(deps) }
    }

    private val device: UiDevice
        get() = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())

    /** Screenshot: sinaliza via logcat; o script do CI captura via `adb exec-out screencap`. */
    private fun shot(name: String) {
        android.util.Log.d("UITEST_SHOT", name)
        try { Thread.sleep(1500) } catch (_: InterruptedException) { }
    }

    private fun nodesWith(text: String) =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun nodesWithTag(tag: String) =
        composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    private fun countText(text: String) =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().size

    /** Rola uma LazyColumn para cima com gesto no próprio nó da lista. */
    private fun swipeList(listTag: String, times: Int = 1) {
        repeat(times) {
            composeRule.onNodeWithTag(listTag).performTouchInput { swipeUp() }
            composeRule.waitForIdle()
        }
    }

    /** Espera o texto existir, rolando a lista se ele estiver fora da viewport. */
    private fun awaitText(text: String, listTag: String, maxSwipes: Int = 6) {
        var tries = 0
        while (!nodesWith(text) && tries < maxSwipes) {
            swipeList(listTag)
            tries++
        }
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith(text) }
    }

    /** Toca no centro real de um texto, rolando ate ele ficar visivel. */
    private fun tapTextAtCenter(text: String) {
        var rounds = 0
        while (rounds < 8) {
            composeRule.waitForIdle()
            val node = runCatching {
                composeRule.onNodeWithText(text).fetchSemanticsNode()
            }.getOrNull()
            if (node != null) {
                val b = node.boundsInRoot
                when {
                    b.center.y in 140f..485f -> {
                        device.click(b.center.x.toInt(), b.center.y.toInt())
                        composeRule.waitForIdle()
                        return
                    }
                    b.center.y > 485f ->
                        device.swipe(160, 470, 160, 330, 12)
                    else ->
                        device.swipe(160, 330, 160, 470, 12)
                }
            } else {
                device.swipe(160, 470, 160, 330, 12)
            }
            rounds++
        }
        composeRule.onNodeWithText(text).performClick()
    }

    /** Como tapTextAtCenter, mas para um nó por tag + índice. */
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
                    b.center.y > 485f ->
                        device.swipe(160, 470, 160, 330, 12)
                    else ->
                        device.swipe(160, 330, 160, 470, 12)
                }
            } else {
                device.swipe(160, 470, 160, 330, 12)
            }
            rounds++
        }
        composeRule.onAllNodesWithTag(tag)[index].performClick()
    }

    /** Espera um texto existir rolando com toques reais na tela. */
    private fun awaitTextReal(text: String, maxSwipes: Int = 10) {
        var tries = 0
        while (!nodesWith(text) && tries < maxSwipes) {
            device.swipe(160, 500, 160, 200, 15)
            composeRule.waitForIdle()
            tries++
        }
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith(text) }
    }

    /** Espera uma tag existir, rolando a lista se necessário. */
    private fun awaitTag(tag: String, listTag: String, maxSwipes: Int = 6) {
        var tries = 0
        while (!nodesWithTag(tag) && tries < maxSwipes) {
            swipeList(listTag)
            tries++
        }
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWithTag(tag) }
    }

    /**
     * Emulador lento às vezes mostra o diálogo do sistema "System UI isn't
     * responding" por cima do app — ele é modal e engole os toques.
     */
    private fun dismissAnrIfPresent() {
        runCatching {
            val wait = device.findObject(androidx.test.uiautomator.By.text("Wait"))
            if (wait != null) {
                wait.click()
                Thread.sleep(500)
            }
        }
    }

    /**
     * Fecha o teclado pelo InputMethodManager (nunca pressBack cego:
     * sem teclado aberto o back fecharia a Activity/folha). Sem
     * teclado aberto é no-op. Mesmo helper das auditorias 1.
     */
    private fun hideKeyboard() {
        val activity = resumedActivity()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val imm = activity.getSystemService(
                Context.INPUT_METHOD_SERVICE,
            ) as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(activity.window.decorView.windowToken, 0)
        }
        composeRule.waitForIdle()
        try { Thread.sleep(300) } catch (_: InterruptedException) { }
    }

    /**
     * Clica (semântica) no contêiner clicável cujo descendente é o
     * texto dado, nas folhas de vista salva/modelos. Essas folhas
     * NÃO usam skipPartiallyExpanded (diferente da de ajustes):
     * abrem meio expandidas, o conteúdo alto nasce abaixo da dobra
     * física e o performScrollTo só garante visibilidade dentro do
     * viewport de rolagem — o centro do chip/botão pode ficar fora
     * da tela (ou atrás do teclado) e o performClick por coordenada
     * não acerta nada. Semântica em vez de coordenada, como no
     * clickBoxWithText da AuditoriaHabitos1: o handler real do
     * clicável roda, e botão desabilitado nem expõe OnClick.
     */
    private fun clickSheetText(text: String) {
        composeRule.onNode(
            hasClickAction() and hasAnyDescendant(hasText(text)),
            useUnmergedTree = true,
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    /** Activity atualmente RESUMED (a regra é createComposeRule, sem .activity). */
    private fun resumedActivity(): android.app.Activity {
        var found: android.app.Activity? = null
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            found = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
                .getInstance()
                .getActivitiesInStage(
                    androidx.test.runner.lifecycle.Stage.RESUMED,
                )
                .firstOrNull()
        }
        return found ?: error("nenhuma activity RESUMED")
    }

    /**
     * Nó semântico do campo de texto dono da tag (árvore NÃO mesclada):
     * é o nó que carrega a ação SetText — o EditableText mora nele.
     */
    private fun textFieldNode(tag: String) = composeRule.onNode(
        (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))) and
            hasSetTextAction(),
        useUnmergedTree = true,
    ).fetchSemanticsNode()

    /** Texto EXIBIDO pelo campo (semântica EditableText). */
    private fun displayTextOf(tag: String): String =
        textFieldNode(tag)
            .config[androidx.compose.ui.semantics.SemanticsProperties.EditableText]
            .text

    // -- Helpers desta auditoria ------------------------------------

    /** Semeia uma tarefa pelo repositório e devolve o id. */
    private fun seedTask(
        title: String,
        dueDate: String?,
        project: app.constancia.model.TaskProject =
            app.constancia.model.TaskProject.ENTRADA,
        priority: Int = 2,
        session: app.constancia.model.Session =
            app.constancia.model.Session.TARDE,
        dueTime: String? = null,
        reminderMinutesBefore: Int? = null,
    ): String = runBlocking {
        deps.tasks.add(
            app.constancia.model.NewTask(
                title = title,
                project = project,
                priority = priority,
                dueDate = dueDate,
                session = session,
                dueTime = dueTime,
                reminderMinutesBefore = reminderMinutesBefore,
            ),
        )
    }

    private fun allTasks() = runBlocking { deps.tasks.allTasksFlow().first() }

    /** Espera o estado da tarefa no banco satisfazer [check]. */
    private fun awaitTaskState(
        id: String,
        check: (app.constancia.model.TaskItem?) -> Boolean,
    ) {
        composeRule.waitUntil(timeoutMillis = 20000) {
            check(runBlocking { deps.tasks.getById(id) })
        }
    }

    private fun scrollTasksTop() {
        composeRule.onNodeWithTag("tasks_list").performScrollToIndex(0)
        composeRule.waitForIdle()
    }

    /** Troca de visão pelo segmentado (volta ao topo: o chip é item da lista). */
    private fun goView(tag: String) {
        scrollTasksTop()
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }

    /** Abre a folha "Ajustes da lista" pelo botão do cabeçalho. */
    private fun openFilters() {
        scrollTasksTop()
        composeRule.onNodeWithTag("tasks_filters_btn").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("Ajustes da lista") }
        composeRule.waitForIdle()
    }

    private fun closeFilters() {
        composeRule.onNodeWithTag("filters_close").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { !nodesWithTag("filters_close") }
        composeRule.waitForIdle()
    }

    /** Ordenar/agrupar fecha a folha sozinho (holder.showFilters = false). */
    private fun chooseFilterOption(tag: String) {
        composeRule.onNodeWithTag(tag).performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { !nodesWithTag("filters_close") }
        composeRule.waitForIdle()
    }

    /**
     * Toca na ação de linha ([tag]) que está na MESMA linha do título
     * [title]: entre todos os pares título×ação compostos, o de menor
     * distância vertical é a linha certa — imune ao título duplicado
     * do cartão "Próxima" e a índices que mudam quando a lista rola.
     * O chamador garante o título composto (awaitText antes).
     */
    private fun tapRowAction(tag: String, title: String) {
        var rounds = 0
        while (rounds < 12) {
            composeRule.waitForIdle()
            val titles = composeRule.onAllNodesWithText(title)
                .fetchSemanticsNodes()
            val actions = composeRule.onAllNodesWithTag(tag)
                .fetchSemanticsNodes()
            if (titles.isNotEmpty() && actions.isNotEmpty()) {
                var best: androidx.compose.ui.semantics.SemanticsNode? = null
                var bestDist = Float.MAX_VALUE
                for (t in titles) {
                    for (a in actions) {
                        val d = kotlin.math.abs(
                            t.boundsInRoot.center.y - a.boundsInRoot.center.y,
                        )
                        if (d < bestDist) {
                            bestDist = d
                            best = a
                        }
                    }
                }
                val b = best!!.boundsInRoot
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
        error("não achei $tag na linha de '$title'")
    }

    /**
     * Clica (semântica, ver clickSheetText) no contêiner clicável de
     * texto [action] mais próximo (vertical) do texto-âncora
     * [anchor] — para botões repetidos das folhas ("Criar tarefas",
     * "Excluir", chip "Casa"), onde o índice puro é frágil. A folha
     * de modelos abre meio expandida: por coordenada o toque cai
     * fora da tela; as distâncias valem no espaço da coluna mesmo
     * com o item abaixo da dobra (verticalScroll compõe tudo).
     */
    private fun tapTextNearText(anchor: String, action: String) {
        composeRule.waitForIdle()
        val anchorY = composeRule.onAllNodesWithText(anchor)
            .fetchSemanticsNodes().first().boundsInRoot.center.y
        val actions = composeRule.onAllNodes(
            hasClickAction() and hasAnyDescendant(hasText(action)),
            useUnmergedTree = true,
        ).fetchSemanticsNodes()
        val index = actions.indices.minByOrNull {
            kotlin.math.abs(actions[it].boundsInRoot.center.y - anchorY)
        } ?: error("não achei '$action' perto de '$anchor'")
        composeRule.onAllNodes(
            hasClickAction() and hasAnyDescendant(hasText(action)),
            useUnmergedTree = true,
        )[index].performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    /** Afirma a ordem vertical dos títulos compostos na tela. */
    private fun assertTitleOrder(vararg titles: String) {
        val ys = titles.map { title ->
            composeRule.onAllNodesWithText(title).fetchSemanticsNodes()
                .firstOrNull()?.boundsInRoot?.center?.y
                ?: error("título '$title' não composto para ordenar")
        }
        org.junit.Assert.assertTrue(
            "ordem esperada ${titles.toList()}, y=$ys",
            ys.zipWithNext().all { (a, b) -> a < b },
        )
    }

    /**
     * Contador dentro do chip de visão (nó de texto filho do chip).
     * Árvore NÃO mesclada: o ViewSegment é uma Row clicável, e o
     * clickable funde rótulo+contador no nó do próprio chip — na
     * árvore mesclada não existe filho com o número, então
     * hasAnyAncestor(tag) + hasText nunca casa e a espera estoura
     * mesmo com o contador certo na tela.
     */
    private fun assertViewCount(tag: String, expected: Int) {
        composeRule.waitUntil(timeoutMillis = 20000) {
            composeRule.onAllNodes(
                hasAnyAncestor(hasTestTag(tag)) and hasText(expected.toString()),
                useUnmergedTree = true,
            ).fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNode(
            hasAnyAncestor(hasTestTag(tag)) and hasText(expected.toString()),
            useUnmergedTree = true,
        ).assertExists()
    }

    /** Selo de filtros ativos no botão do cabeçalho, com o número. */
    private fun assertFilterBadge(expected: String) {
        scrollTasksTop()
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWithTag("filter_badge") }
        composeRule.onNode(
            hasAnyAncestor(hasTestTag("filter_badge")) and hasText(expected),
        ).assertExists()
    }

    /**
     * Cabeçalho de grupo por projeto: o rótulo também é o chip da
     * linha, então a prova é existirem DOIS nós com o texto
     * (cabeçalho + chip) com a linha composta. Rola de leve até o
     * cabeçalho (item logo acima do cartão) entrar na composição.
     */
    private fun assertProjectHeader(label: String, title: String) {
        awaitText(title, "tasks_list")
        var rounds = 0
        while (countText(label) < 2 && rounds < 8) {
            if (rounds < 4) {
                device.swipe(160, 330, 160, 430, 12)
            } else {
                device.swipe(160, 430, 160, 330, 12)
            }
            composeRule.waitForIdle()
            rounds++
        }
        org.junit.Assert.assertTrue(
            "cabeçalho de projeto '$label' não apareceu (nós=${countText(label)})",
            countText(label) >= 2,
        )
    }

    @Test
    fun roteiro66_tarefas_linhaVisoesEDesfazer() {
        // Ações da linha (Hoje/Amanhã na Entrada, lixeira), os três
        // desfazeres (snackbar, undo_completion, desmarcar feita),
        // adiar pelo cartão Próxima, reagendar em massa, sessões
        // recolhíveis e Feitas hoje expandir/recolher.
        val todayJ = java.time.LocalDate.now()
        val today = todayJ.toString()
        val yesterday = todayJ.minusDays(1).toString()
        val tomorrow = todayJ.plusDays(1).toString()
        // Âncora fora do projeto ENTRADA para não poluir a Entrada
        // (a visão filtra por projeto, não por data).
        val ancoraId = seedTask(
            "Âncora", yesterday,
            project = app.constancia.model.TaskProject.TRABALHO,
            priority = 1,
        )
        val semUmId = seedTask("Sem data um", null)
        val semDoisId = seedTask("Sem data dois", null)

        composeRule.onNodeWithTag("tab_TAREFAS").performClick()
        dismissAnrIfPresent()
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWithTag("next_task_title") }
        composeRule.onNodeWithTag("next_task_title").assertTextEquals("Âncora")

        // Sem data -> Hoje pela ação da linha, na Entrada.
        goView("view_chip_ENTRADA")
        awaitText("Sem data um", "tasks_list")
        tapRowAction("task_row_today", "Sem data um")
        awaitTaskState(semUmId) { it?.dueDate == today }
        goView("view_chip_HOJE")
        awaitText("Sem data um", "tasks_list")

        // Sem data -> Amanhã pela ação da linha; aparece em Próximos.
        goView("view_chip_ENTRADA")
        awaitText("Sem data dois", "tasks_list")
        tapRowAction("task_row_tomorrow", "Sem data dois")
        awaitTaskState(semDoisId) { it?.dueDate == tomorrow }
        goView("view_chip_PROXIMOS")
        awaitText("Sem data dois", "tasks_list")

        // Excluir pela lixeira: some sem diálogo (o banco esvazia já).
        val apagarId = seedTask(
            "Apagar essa", today,
            project = app.constancia.model.TaskProject.PESSOAL,
        )
        goView("view_chip_HOJE")
        awaitText("Apagar essa", "tasks_list")
        tapRowAction("task_row_delete", "Apagar essa")
        awaitTaskState(apagarId) { it == null }
        composeRule.waitUntil(timeoutMillis = 20000) { !nodesWith("Apagar essa") }
        // Excluir agora oferece Desfazer (2026-12-12): o snackbar
        // aparece — e precisa sair da frente p/ o próximo Desfazer
        // (o da conclusão) ser o único na tela.
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("Tarefa excluída")
        }
        runCatching {
            composeRule.onNode(
                hasClickAction() and
                    hasAnyDescendant(hasContentDescription("Dismiss")),
                useUnmergedTree = true,
            ).performSemanticsAction(SemanticsActions.OnClick)
        }
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWith("Tarefa excluída")
        }

        // Snackbar Desfazer: concluir pela bolinha e tocar "Desfazer"
        // rápido (o snackbar flutua acima da barra; clique de
        // semântica, sem rolar a lista atrás dele).
        val desfazerId = seedTask(
            "Desfazer essa", today,
            project = app.constancia.model.TaskProject.PESSOAL,
        )
        awaitText("Desfazer essa", "tasks_list")
        tapRowAction("task_check", "Desfazer essa")
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("Desfazer") }
        composeRule.onNodeWithText("Desfazer").performClick()
        awaitTaskState(desfazerId) { it?.done == false }
        awaitText("Desfazer essa", "tasks_list")

        // undo_completion na Feitas: exige conclusão PELA UI (é ela
        // que guarda o pacote de reversão no holder).
        val feitaId = seedTask(
            "Feita essa", today,
            project = app.constancia.model.TaskProject.PESSOAL,
        )
        awaitText("Feita essa", "tasks_list")
        tapRowAction("task_check", "Feita essa")
        awaitTaskState(feitaId) { it?.done == true }
        goView("view_chip_FEITAS")
        awaitTag("undo_completion", "tasks_list")
        tapTagAtCenter("undo_completion")
        awaitTaskState(feitaId) { it?.done == false }

        // Desmarcar feita pela bolinha, na Feitas.
        runBlocking { deps.tasks.setDone(feitaId, true) }
        awaitText("Feita essa", "tasks_list")
        tapRowAction("task_check", "Feita essa")
        awaitTaskState(feitaId) { it?.done == false }

        // Isola o cartão Próxima: só Âncora (atrasada) e Sem data um
        // (hoje) disputam; as demais de hoje saem do cenário.
        runBlocking {
            deps.tasks.delete(desfazerId)
            deps.tasks.delete(feitaId)
        }
        goView("view_chip_HOJE")
        scrollTasksTop()
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWithTag("next_task_title") }
        composeRule.onNodeWithTag("next_task_title").assertTextEquals("Âncora")
        tapTagAtCenter("next_postpone")
        awaitTaskState(ancoraId) { it?.dueDate == tomorrow }
        scrollTasksTop()
        // O cartão troca para a tarefa de hoje (a emissão do flow é
        // assíncrona em relação à escrita no banco).
        composeRule.waitUntil(timeoutMillis = 20000) {
            runCatching {
                composeRule.onNodeWithTag("next_task_title")
                    .fetchSemanticsNode()
                    .config[
                        androidx.compose.ui.semantics
                            .SemanticsProperties.Text
                    ].first().text == "Sem data um"
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("next_task_title")
            .assertTextEquals("Sem data um")

        // Reagendar em massa: 2 atrasadas viram hoje e a seção some.
        val atrasadaUmId = seedTask(
            "Atrasada um", yesterday,
            project = app.constancia.model.TaskProject.PESSOAL,
        )
        val atrasadaDoisId = seedTask(
            "Atrasada dois", todayJ.minusDays(2).toString(),
            project = app.constancia.model.TaskProject.PESSOAL,
        )
        awaitText("Ficou para trás", "tasks_list")
        tapTagAtCenter("reschedule_overdue")
        awaitTaskState(atrasadaUmId) { it?.dueDate == today }
        awaitTaskState(atrasadaDoisId) { it?.dueDate == today }
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWith("Ficou para trás")
        }

        // Sessões recolhíveis: Manhã recolhe e volta no toque.
        seedTask(
            "Manhã um", today,
            project = app.constancia.model.TaskProject.PESSOAL,
            session = app.constancia.model.Session.MANHA,
        )
        seedTask(
            "Manhã dois", today,
            project = app.constancia.model.TaskProject.PESSOAL,
            session = app.constancia.model.Session.MANHA,
        )
        seedTask(
            "Tarde uma", today,
            project = app.constancia.model.TaskProject.PESSOAL,
            session = app.constancia.model.Session.TARDE,
        )
        awaitText("Manhã um", "tasks_list")
        tapTagAtCenter("session_toggle_MANHA")
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWith("Manhã um") && !nodesWith("Manhã dois")
        }
        tapTagAtCenter("session_toggle_MANHA")
        awaitText("Manhã um", "tasks_list")

        // Feitas hoje: recolhida mostra o título NA linha do toggle;
        // expandida, o título desce para a linha da tarefa. A prova
        // é a distância vertical entre "Feitas hoje" e o título.
        val feitaHojeId = seedTask(
            "Feita hoje uma", today,
            project = app.constancia.model.TaskProject.PESSOAL,
        )
        runBlocking { deps.tasks.setDone(feitaHojeId, true) }
        awaitText("Feitas hoje", "tasks_list")
        fun titleOffsetFromToggle(): Float {
            val toggleY = composeRule.onAllNodesWithText("Feitas hoje")
                .fetchSemanticsNodes().first().boundsInRoot.center.y
            val titleY = composeRule.onAllNodesWithText("Feita hoje uma")
                .fetchSemanticsNodes().first().boundsInRoot.center.y
            return titleY - toggleY
        }
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("Feita hoje uma") &&
                kotlin.math.abs(titleOffsetFromToggle()) < 20f
        }
        tapTagAtCenter("done_today_toggle")
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("Feita hoje uma") && titleOffsetFromToggle() > 40f
        }
        tapTagAtCenter("done_today_toggle")
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("Feita hoje uma") &&
                kotlin.math.abs(titleOffsetFromToggle()) < 20f
        }
        shot("108_auditoria_linha_visoes_desfazer")
    }

    @Test
    fun roteiro67_tarefas_filtrosOrdenarAgruparPersistir() {
        // Filtros rápidos (Com prazo / Com lembrete + selo), ordenar
        // (Prioridade / Prazo / Inteligente), agrupar (Projeto /
        // Prioridade / Nenhum / Sessão) e persistência do
        // agrupamento por visão. Cenários isolados por fase: as
        // tarefas de uma fase são apagadas pelo repositório antes da
        // próxima, para os títulos/ordens não se contaminarem.
        //
        // Ordenar roda na Entrada: na Hoje só entram tarefas de hoje
        // e o sortByDue desempata por prioridade ANTES do horário,
        // então Prazo e Prioridade dariam a mesma ordem. Na Entrada
        // (projeto ENTRADA, qualquer data) os três modos se separam.
        val todayJ = java.time.LocalDate.now()
        val today = todayJ.toString()
        val yesterday = todayJ.minusDays(1).toString()
        val tomorrow = todayJ.plusDays(1).toString()

        // -- Filtros rápidos, na Entrada (mostra as três) ----------
        val comDataId = seedTask("Com data", today)
        val semDataId = seedTask("Sem data filtro", null)
        val comLembreteId = seedTask(
            "Com lembrete", today,
            dueTime = "09:00", reminderMinutesBefore = 30,
        )
        composeRule.onNodeWithTag("tab_TAREFAS").performClick()
        dismissAnrIfPresent()
        goView("view_chip_ENTRADA")
        awaitText("Sem data filtro", "tasks_list")

        openFilters()
        composeRule.onNodeWithTag("filter_due").performClick()
        closeFilters()
        awaitText("Com data", "tasks_list")
        org.junit.Assert.assertTrue(nodesWith("Com lembrete"))
        org.junit.Assert.assertFalse(nodesWith("Sem data filtro"))
        assertFilterBadge("1")

        openFilters()
        composeRule.onNodeWithTag("filter_due").performClick()
        composeRule.onNodeWithTag("filter_reminder").performClick()
        closeFilters()
        awaitText("Com lembrete", "tasks_list")
        org.junit.Assert.assertFalse(nodesWith("Com data"))
        org.junit.Assert.assertFalse(nodesWith("Sem data filtro"))
        assertFilterBadge("1")

        openFilters()
        composeRule.onNodeWithTag("filter_reminder").performClick()
        closeFilters()
        runBlocking {
            deps.tasks.delete(comDataId)
            deps.tasks.delete(semDataId)
            deps.tasks.delete(comLembreteId)
        }

        // -- Ordenar, na Entrada -----------------------------------
        // A: P3 hoje 08:00 · B: P1 amanhã · C: P2 ontem.
        // Prioridade: B,C,A · Prazo: C,A,B · Inteligente: C,A,B.
        val ordemAId = seedTask(
            "Ordem A", today, priority = 3, dueTime = "08:00",
        )
        val ordemBId = seedTask("Ordem B", tomorrow, priority = 1)
        val ordemCId = seedTask("Ordem C", yesterday, priority = 2)
        goView("view_chip_ENTRADA")
        awaitText("Ordem A", "tasks_list")

        openFilters()
        chooseFilterOption("sort_PRIORITY")
        awaitText("Ordem B", "tasks_list")
        assertTitleOrder("Ordem B", "Ordem C", "Ordem A")

        openFilters()
        chooseFilterOption("sort_DUE")
        awaitText("Ordem C", "tasks_list")
        assertTitleOrder("Ordem C", "Ordem A", "Ordem B")

        openFilters()
        chooseFilterOption("sort_SMART")
        awaitText("Ordem C", "tasks_list")
        assertTitleOrder("Ordem C", "Ordem A", "Ordem B")
        runBlocking {
            deps.tasks.delete(ordemAId)
            deps.tasks.delete(ordemBId)
            deps.tasks.delete(ordemCId)
        }

        // -- Agrupar, na Hoje --------------------------------------
        // Âncora atrasada segura o cartão Próxima (título único);
        // Grupo um/dois/três variam projeto, prioridade e sessão.
        seedTask(
            "Âncora grupo", yesterday,
            project = app.constancia.model.TaskProject.SAUDE,
            priority = 1,
        )
        seedTask(
            "Grupo um", today,
            project = app.constancia.model.TaskProject.TRABALHO,
            priority = 1,
            session = app.constancia.model.Session.MANHA,
        )
        seedTask(
            "Grupo dois", today,
            project = app.constancia.model.TaskProject.CASA,
            priority = 2,
            session = app.constancia.model.Session.TARDE,
        )
        seedTask(
            "Grupo três", today,
            project = app.constancia.model.TaskProject.PESSOAL,
            priority = 3,
            session = app.constancia.model.Session.NOITE,
        )
        goView("view_chip_HOJE")
        // Padrão: agrupado por sessão.
        awaitText("Manhã", "tasks_list")
        awaitText("Tarde", "tasks_list")
        awaitText("Noite", "tasks_list")

        openFilters()
        chooseFilterOption("group_PROJECT")
        assertProjectHeader("Trabalho", "Grupo um")
        assertProjectHeader("Casa", "Grupo dois")

        openFilters()
        chooseFilterOption("group_PRIORITY")
        awaitText("P1 · Alta", "tasks_list")
        awaitText("P2 · Média", "tasks_list")
        awaitText("P3 · Baixa", "tasks_list")

        openFilters()
        chooseFilterOption("group_NONE")
        awaitText("Grupo um", "tasks_list")
        org.junit.Assert.assertFalse(nodesWith("Manhã"))
        org.junit.Assert.assertFalse(nodesWith("P1 · Alta"))
        awaitText("Grupo três", "tasks_list")
        assertTitleOrder("Grupo um", "Grupo dois", "Grupo três")

        openFilters()
        chooseFilterOption("group_SESSION")
        awaitText("Manhã", "tasks_list")
        awaitText("Tarde", "tasks_list")

        // -- Persistência por visão --------------------------------
        // Hoje agrupada por Projeto; Feitas abre no padrão dela;
        // voltar à Hoje restaura Projeto sem reabrir a folha.
        openFilters()
        chooseFilterOption("group_PROJECT")
        assertProjectHeader("Trabalho", "Grupo um")
        goView("view_chip_FEITAS")
        awaitText(
            "Ainda nada por aqui — conclua a primeira tarefa do dia.",
            "tasks_list",
        )
        // Dá tempo de as opções da Feitas (padrão: sessão) emitirem;
        // sem isso o groupBy ainda seria o da Hoje e a volta não
        // provaria restauração nenhuma.
        Thread.sleep(800)
        composeRule.waitForIdle()
        goView("view_chip_HOJE")
        assertProjectHeader("Trabalho", "Grupo um")
        shot("109_auditoria_filtros_ordenar_agrupar")
    }

    @Test
    fun roteiro68_tarefas_vistasSalvasEModelos() {
        // Vista salva (criar P1 + Atrasadas, aplicar, excluir) e
        // modelos de lista (instanciar de fábrica, salvar projeto
        // como modelo, excluir o modelo sem apagar as tarefas).
        val todayJ = java.time.LocalDate.now()
        val today = todayJ.toString()
        val yesterday = todayJ.minusDays(1).toString()
        val tomorrow = todayJ.plusDays(1).toString()
        seedTask(
            "Urgente atrasada", yesterday,
            project = app.constancia.model.TaskProject.TRABALHO,
            priority = 1,
        )
        seedTask(
            "Normal hoje", today,
            project = app.constancia.model.TaskProject.PESSOAL,
            priority = 2,
        )
        // Abertas de Casa para virar modelo (amanhã: fora da Hoje).
        val casaUmId = seedTask(
            "Casa um", tomorrow,
            project = app.constancia.model.TaskProject.CASA,
        )
        val casaDoisId = seedTask(
            "Casa dois", tomorrow,
            project = app.constancia.model.TaskProject.CASA,
        )
        // O setup de teste não semeia os modelos de fábrica (só o
        // rememberAppDeps de produção chama isto).
        runBlocking { deps.tasks.ensureFactoryTemplates() }

        composeRule.onNodeWithTag("tab_TAREFAS").performClick()
        dismissAnrIfPresent()
        goView("view_chip_HOJE")
        awaitText("Normal hoje", "tasks_list")

        // -- Criar vista salva "Urgentes": P1 + Atrasadas -----------
        openFilters()
        composeRule.onNodeWithTag("filters_new_view")
            .performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("Nova vista") }
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWith("Ajustes da lista")
        }
        composeRule.waitForIdle()
        // Chips e salvar por semântica (clickSheetText): a folha
        // abre meio expandida e esses itens nascem abaixo da dobra
        // física — por coordenada o toque não acerta. Chips
        // primeiro (teclado ainda fechado), nome por último.
        clickSheetText("P1 alta")
        clickSheetText("Atrasadas")
        // Campo do nome não tem tag: entre os campos editáveis, o da
        // folha é o mais baixo na tela (a captura rápida fica no topo).
        val fields = composeRule.onAllNodes(hasSetTextAction())
            .fetchSemanticsNodes()
        val nameIndex = fields.indices.maxByOrNull {
            fields[it].boundsInRoot.center.y
        } ?: error("campo de nome da vista não encontrado")
        composeRule.onAllNodes(hasSetTextAction())[nameIndex]
            .performTextInput("Urgentes")
        clickSheetText("Salvar vista")
        // Salvar fecha a folha e já aplica a vista; o teclado do
        // campo de nome não pode ficar sobre a lista.
        composeRule.waitUntil(timeoutMillis = 20000) { !nodesWith("Nova vista") }
        hideKeyboard()
        // A vista gravada carrega os filtros escolhidos (prova de
        // que os chips registraram, não só de que o nome salvou).
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking { deps.tasks.savedViewsFlow().first() }.any {
                it.name == "Urgentes" && it.priority == 1 &&
                    it.period == "overdue"
            }
        }
        // Chip na barra de vistas (no topo da lista) e, dentro da
        // vista aplicada, só a atrasada P1. Chip e título da seção
        // não são exigidos compostos ao mesmo tempo: o título pode
        // nascer abaixo da dobra da LazyColumn.
        scrollTasksTop()
        composeRule.waitUntil(timeoutMillis = 20000) { countText("Urgentes") >= 1 }
        awaitText("Urgente atrasada", "tasks_list")
        org.junit.Assert.assertFalse(nodesWith("Normal hoje"))

        // -- Aplicar de novo pelo chip ------------------------------
        goView("view_chip_HOJE")
        awaitText("Normal hoje", "tasks_list")
        scrollTasksTop()
        tapTextAtCenter("Urgentes")
        awaitText("Urgente atrasada", "tasks_list")
        org.junit.Assert.assertFalse(nodesWith("Normal hoje"))

        // -- Excluir a vista: chip some, volta à Hoje ---------------
        awaitText("Excluir vista", "tasks_list")
        tapTextAtCenter("Excluir vista")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking { deps.tasks.savedViewsFlow().first() }.isEmpty()
        }
        scrollTasksTop()
        // No topo o chip estaria composto se ainda existisse; a
        // emissão do flow até o holder é assíncrona.
        composeRule.waitUntil(timeoutMillis = 20000) { !nodesWith("Urgentes") }
        awaitText("Normal hoje", "tasks_list")

        // -- Modelo de fábrica: "Fechamento do mês" -----------------
        // (itens todos de Trabalho; assim as abertas de Casa seguem
        // sendo exatamente as 2 semeadas para o próximo trecho.)
        openFilters()
        composeRule.onNodeWithTag("filters_templates")
            .performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("Fechamento do mês")
        }
        composeRule.waitForIdle()
        tapTextNearText("Fechamento do mês", "Criar tarefas")
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWith("Fechamento do mês")
        }
        val factoryTitles = listOf(
            "Conferir o extrato",
            "Pagar as contas do mês",
            "Revisar as assinaturas",
            "Guardar os comprovantes",
        )
        composeRule.waitUntil(timeoutMillis = 20000) {
            val tasks = allTasks()
            factoryTitles.all { title ->
                tasks.any { it.title == title && it.dueDate == today }
            }
        }
        awaitText("Conferir o extrato", "tasks_list")

        // -- Salvar abertas de Casa como modelo ---------------------
        openFilters()
        composeRule.onNodeWithTag("filters_templates")
            .performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("Rotina da manhã")
        }
        composeRule.waitForIdle()
        tapTextNearText(
            "Salvar tarefas abertas de um projeto como modelo", "Casa",
        )
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("Salvar 2 tarefas como modelo")
        }
        // Botão no fim da folha meio expandida: semântica, não
        // coordenada (ver clickSheetText).
        clickSheetText("Salvar 2 tarefas como modelo")
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("Lista de Casa")
        }
        org.junit.Assert.assertTrue(nodesWith("2 tarefas"))

        // -- Excluir o modelo salvo; as tarefas continuam -----------
        tapTextNearText("Lista de Casa", "Excluir")
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWith("Lista de Casa")
        }
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking { deps.tasks.templatesFlow().first() }
                .none { it.name == "Lista de Casa" }
        }
        awaitTaskState(casaUmId) { it != null && !it.done }
        awaitTaskState(casaDoisId) { it != null && !it.done }
        org.junit.Assert.assertTrue(
            allTasks().any { it.title == "Conferir o extrato" },
        )
        shot("110_auditoria_vistas_e_modelos")
    }

    @Test
    fun roteiro69_tarefas_tetoCemVaziosContadores() {
        // Estados vazios das 4 visões, contadores dos chips e o teto
        // de 100 tarefas abertas: captura rápida e FAB abrem o
        // paywall, sem perder o texto digitado nem criar a 101ª.
        val todayJ = java.time.LocalDate.now()
        val today = todayJ.toString()
        val yesterday = todayJ.minusDays(1).toString()
        val tomorrow = todayJ.plusDays(1).toString()

        composeRule.onNodeWithTag("tab_TAREFAS").performClick()
        dismissAnrIfPresent()

        // -- Vazios -------------------------------------------------
        goView("view_chip_HOJE")
        awaitText(
            "Nada para hoje. Aproveite o respiro — ou adiante algo de amanhã.",
            "tasks_list",
        )
        goView("view_chip_PROXIMOS")
        awaitText(
            "Sem tarefas nos próximos 7 dias. Planeje a semana na captura acima.",
            "tasks_list",
        )
        goView("view_chip_ENTRADA")
        awaitText(
            "Caixa vazia: o que você capturar sem data cai aqui, sem pressa.",
            "tasks_list",
        )
        goView("view_chip_FEITAS")
        awaitText(
            "Ainda nada por aqui — conclua a primeira tarefa do dia.",
            "tasks_list",
        )

        // -- Contadores ---------------------------------------------
        // Datadas fora do projeto ENTRADA: o contador da Entrada é
        // por projeto, então só a sem-data conta nele.
        // Hoje = 2 de hoje + 1 atrasada; Próximos = 1; Entrada = 1;
        // Feitas = 1.
        val counterIds = mutableListOf<String>()
        counterIds += seedTask(
            "Contagem hoje um", today,
            project = app.constancia.model.TaskProject.PESSOAL,
        )
        counterIds += seedTask(
            "Contagem hoje dois", today,
            project = app.constancia.model.TaskProject.PESSOAL,
        )
        counterIds += seedTask(
            "Contagem atrasada", yesterday,
            project = app.constancia.model.TaskProject.PESSOAL,
        )
        counterIds += seedTask(
            "Contagem amanhã", tomorrow,
            project = app.constancia.model.TaskProject.PESSOAL,
        )
        counterIds += seedTask("Contagem sem data", null)
        val feitaContagemId = seedTask(
            "Contagem feita", today,
            project = app.constancia.model.TaskProject.PESSOAL,
        )
        counterIds += feitaContagemId
        runBlocking { deps.tasks.setDone(feitaContagemId, true) }
        goView("view_chip_HOJE")
        assertViewCount("view_chip_HOJE", 3)
        assertViewCount("view_chip_PROXIMOS", 1)
        assertViewCount("view_chip_ENTRADA", 1)
        assertViewCount("view_chip_FEITAS", 1)
        runBlocking { counterIds.forEach { deps.tasks.delete(it) } }

        // -- Teto: 100 abertas --------------------------------------
        // Semeia fora da Hoje para a lista gigante não recompor a
        // cada inserção.
        goView("view_chip_FEITAS")
        for (i in 1..100) {
            seedTask(
                "Teto $i", today,
                project = app.constancia.model.TaskProject.PESSOAL,
            )
        }
        goView("view_chip_HOJE")
        // Espera a UI enxergar as 100 (o portão lê o estado da tela).
        assertViewCount("view_chip_HOJE", 100)

        // Captura rápida no teto: paywall, texto fica, nada é criado.
        scrollTasksTop()
        composeRule.onNodeWithTag("tasks_quick_input")
            .performTextInput("Não cabe")
        composeRule.onNodeWithTag("tasks_quick_add").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWithTag("paywall_list") }
        org.junit.Assert.assertEquals(
            100, allTasks().count { !it.done },
        )
        org.junit.Assert.assertTrue(
            allTasks().none { it.title == "Não cabe" },
        )
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { !nodesWithTag("paywall_list") }
        scrollTasksTop()
        org.junit.Assert.assertEquals(
            "Não cabe", displayTextOf("tasks_quick_input"),
        )

        // FAB no teto: paywall em vez do formulário. O teclado da
        // captura rápida cobre o rodapé onde o FAB mora.
        hideKeyboard()
        composeRule.onNodeWithTag("fab_create").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWithTag("create_task") }
        composeRule.onNodeWithTag("create_task").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWithTag("paywall_list") }
        org.junit.Assert.assertFalse(nodesWithTag("task_name_field"))
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { !nodesWithTag("paywall_list") }
        shot("111_auditoria_teto_cem")
    }
}
