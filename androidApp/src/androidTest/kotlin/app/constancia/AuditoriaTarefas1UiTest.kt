package app.constancia

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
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
import androidx.compose.ui.test.performTextReplacement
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
import app.constancia.model.FrequencyType
import app.constancia.model.GoalType
import app.constancia.model.Habit
import app.constancia.model.NewTask
import app.constancia.model.ReminderType
import app.constancia.model.Session
import app.constancia.model.TaskItem
import app.constancia.model.TaskProject
import java.time.LocalDate
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith

/**
 * Auditoria funcional 2026-12-11 — roteiros 62–65: captura rápida
 * (chips, parser, desfazer, lista filtrada), formulário básico e
 * "Mais detalhes" (repetir, prazo, lembretes, hábito) e ações do
 * detalhe organizado. Mesmo ambiente do ConstanciaUiTest: banco
 * zerado, onboarding concluído e edge-to-edge real.
 *
 * As provas são gesto -> tela e/ou estado gravado (deps). Onde o
 * cartão "Próxima" duplicaria o título do alvo, uma atrasada P1
 * ("Âncora") é semeada antes (padrão do roteiro 51).
 */
@RunWith(AndroidJUnit4::class)
class AuditoriaTarefas1UiTest {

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

    /** Screenshot: sinaliza via logcat; o script do CI captura via `adb exec-out screencap`. */
    private fun shot(name: String) {
        android.util.Log.d("UITEST_SHOT", name)
        try { Thread.sleep(1500) } catch (_: InterruptedException) { }
    }

    private fun nodesWith(text: String) =
        composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()

    private fun nodesWithTag(tag: String) =
        composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

    /** Linhas (2026-12-11): expande uma linha do formulário de tarefa. */
    private fun expandFormRow(tag: String) {
        composeRule.onNodeWithTag(tag).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun openMaisDetalhes() = expandFormRow("form_mais_detalhes")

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
        composeRule.waitUntil(timeoutMillis = 8000) { nodesWith(text) }
    }

    /**
     * Geometria SEM recorte (positionInRoot + size), nunca
     * boundsInRoot: boundsInRoot é recortado pela viewport, então
     * um nó composto abaixo da dobra (a seção é um item só da
     * LazyColumn: compor o item compõe as linhas fora da tela)
     * colapsa no y=0/borda. Foi a causa dos roteiros 64/65 na run
     * 48904114640 — detalhe aberto, mas lembretesY=[0.0] e o
     * detailOpenFor não confirmava — e do roteiro 62: o
     * tapCheckForTitle escolhia a bolinha pelo centro recortado
     * (várias colapsadas no mesmo y), concluía a tarefa errada e
     * a espera da ocorrência de amanhã de "Regar plantas" estourava
     * na linha 691. Mesmo conserto do tapDayLetter da
     * AuditoriaHabitos2UiTest. O clique por coordenada só acontece
     * com o centro sem recorte dentro da zona segura, onde ele
     * coincide com o centro visível.
     */
    private fun topY(node: SemanticsNode): Float = node.positionInRoot.y

    private fun bottomY(node: SemanticsNode): Float =
        node.positionInRoot.y + node.size.height

    private fun centerY(node: SemanticsNode): Float =
        node.positionInRoot.y + node.size.height / 2f

    private fun centerX(node: SemanticsNode): Float =
        node.positionInRoot.x + node.size.width / 2f

    /** Toca no centro real de um texto, rolando ate ele ficar visivel. */
    private fun tapTextAtCenter(text: String) {
        var rounds = 0
        while (rounds < 12) {
            composeRule.waitForIdle()
            val node = runCatching {
                composeRule.onNodeWithText(text).fetchSemanticsNode()
            }.getOrNull()
            if (node != null) {
                // Centro sem recorte: abaixo da dobra o y real é
                // > 485 (rola p/ cima); recortado ele colapsava
                // p/ 0 e a rolagem ia p/ o sentido errado.
                val cy = centerY(node)
                when {
                    cy in 140f..485f -> {
                        device.click(centerX(node).toInt(), cy.toInt())
                        composeRule.waitForIdle()
                        return
                    }
                    cy > 485f ->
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
        while (rounds < 12) {
            composeRule.waitForIdle()
            val node = runCatching {
                composeRule.onAllNodesWithTag(tag)[index].fetchSemanticsNode()
            }.getOrNull()
            if (node != null) {
                // Centro sem recorte: abaixo da dobra o y real é
                // > 485 (rola p/ cima); recortado ele colapsava
                // p/ 0 e a rolagem ia p/ o sentido errado.
                val cy = centerY(node)
                when {
                    cy in 140f..485f -> {
                        device.click(centerX(node).toInt(), cy.toInt())
                        composeRule.waitForIdle()
                        return
                    }
                    cy > 485f ->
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

    /**
     * Espera um texto existir na lista de tarefas.
     *
     * Conserto do roteiro 65 (2026-12-11): a versão anterior só
     * rolava para cima com swipe real de 300px. Com fling, o swipe
     * passa do item alvo (ou o alvo já ficou acima da viewport
     * depois do goTop/troca de visão, com a lista no fim) e os
     * swipes seguintes batem no fim da lista sem o texto compor
     * em nenhuma checagem — ComposeTimeoutException aqui dentro.
     * Agora a busca principal é determinística: rola item a item
     * (performScrollToIndex) checando a cada item composto; os
     * gestos reais ficam como reserva, nos dois sentidos.
     */
    private fun awaitTextReal(text: String, maxSwipes: Int = 10) {
        if (nodesWith(text)) return
        // Cada seção é UM item da LazyColumn (RowsCard com todas as
        // linhas): compor o item compõe todos os títulos dele,
        // mesmo abaixo da dobra. O scrollToIndex é assíncrono e,
        // no emulador lento, 100 ms não bastavam: a varredura
        // atropelava os índices, pousava no FIM da lista e o alvo
        // ficava acima/fora da zona tocável (regressão dos
        // roteiros 62/64/65 na run 48900963241). Agora cada índice
        // espera o texto pousar antes de avançar, e há uma segunda
        // varredura de volta (descendo os índices) se a primeira
        // passar do alvo.
        fun scrollAndWait(index: Int): Boolean {
            val scrolled = runCatching {
                composeRule.onNodeWithTag("tasks_list")
                    .performScrollToIndex(index)
            }.isSuccess
            if (!scrolled) return false
            repeat(4) {
                composeRule.waitForIdle()
                if (nodesWith(text)) return true
                try { Thread.sleep(100) } catch (_: InterruptedException) { }
            }
            composeRule.waitForIdle()
            return nodesWith(text)
        }
        // Nº de itens da lista (CollectionInfo da LazyColumn):
        // varrer só índices reais, sem clamp no fim repetindo a
        // espera a cada índice inexistente.
        val itemCount = runCatching {
            composeRule.onNodeWithTag("tasks_list")
                .fetchSemanticsNode().config[SemanticsProperties.CollectionInfo]
                .rowCount
        }.getOrNull()?.takeIf { it > 0 } ?: 31
        for (index in 0 until itemCount) {
            if (scrollAndWait(index)) return
        }
        for (index in itemCount - 1 downTo 0) {
            if (scrollAndWait(index)) return
        }
        var tries = 0
        while (!nodesWith(text) && tries < maxSwipes) {
            device.swipe(160, 500, 160, 200, 15)
            composeRule.waitForIdle()
            tries++
        }
        tries = 0
        while (!nodesWith(text) && tries < maxSwipes) {
            device.swipe(160, 200, 160, 500, 15)
            composeRule.waitForIdle()
            tries++
        }
        composeRule.waitUntil(timeoutMillis = 8000) { nodesWith(text) }
    }

    /** Espera uma tag existir, rolando a lista se necessário. */
    private fun awaitTag(tag: String, listTag: String, maxSwipes: Int = 6) {
        var tries = 0
        while (!nodesWithTag(tag) && tries < maxSwipes) {
            swipeList(listTag)
            tries++
        }
        composeRule.waitUntil(timeoutMillis = 8000) { nodesWithTag(tag) }
    }

    // ---------- helpers desta auditoria ----------

    /**
     * Fecha o teclado pelo InputMethodManager (nunca pressBack cego:
     * depois de adicionar na captura o teclado pode já ter fechado e
     * o back fecharia a Activity). Sem teclado aberto é no-op.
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
     * Volta a lista de tarefas ao topo (cabeçalho/captura/chips
     * compostos). O performScrollToIndex é assíncrono: sem esperar
     * o chip de visão compor, o passo seguinte (clique no chip ou
     * busca do título) pode rodar com a lista ainda no fim e o
     * alvo acima da viewport (roteiro 65). Repete até o topo
     * compor; se nunca compuser, segue e o passo seguinte falha
     * no ponto certo, como antes.
     */
    private fun goTop() {
        repeat(10) {
            if (nodesWithTag("view_chip_HOJE")) {
                composeRule.waitForIdle()
                return
            }
            runCatching {
                composeRule.onNodeWithTag("tasks_list")
                    .performScrollToIndex(0)
            }
            composeRule.waitForIdle()
            try { Thread.sleep(150) } catch (_: InterruptedException) { }
        }
        composeRule.waitForIdle()
    }

    private fun switchView(tag: String) {
        goTop()
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }

    private fun tapQuickChip(tag: String) {
        goTop()
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }

    /** Captura rápida pelo campo do topo da aba Tarefas. */
    private fun captureQuick(text: String) {
        goTop()
        composeRule.onNodeWithTag("tasks_quick_input").performTextInput(text)
        composeRule.onNodeWithTag("tasks_quick_add").performClick()
        composeRule.waitForIdle()
    }

    private fun allTasks(): List<TaskItem> =
        runBlocking { deps.tasks.allTasksFlow().first() }

    private fun taskByTitle(title: String): TaskItem? =
        allTasks().singleOrNull { it.title == title }

    /** Espera uma tarefa com o título satisfazer a condição no banco. */
    private fun waitTask(title: String, condition: (TaskItem) -> Boolean) {
        composeRule.waitUntil(timeoutMillis = 8000) {
            allTasks().any { it.title == title && condition(it) }
        }
    }

    /** Semeia a atrasada P1 que ocupa o cartão "Próxima" (padrão roteiro 51). */
    private fun seedAnchor(todayJ: LocalDate) {
        runBlocking {
            deps.tasks.add(
                NewTask(
                    title = "Âncora",
                    priority = 1,
                    dueDate = todayJ.minusDays(1).toString(),
                ),
            )
        }
    }

    /**
     * Conclui pela bolinha da linha do título dado: entre todos os
     * task_check compostos, o da linha é o mais próximo na vertical
     * do título (o título precisa ser único — daí a Âncora).
     */
    private fun tapCheckForTitle(title: String) {
        hideKeyboard()
        goTop()
        awaitTextReal(title)
        // A bolinha da linha é a task_check alinhada ao título
        // (mesmo cabeçalho da TodoRow: centros a poucos px). O
        // clique é por SEMÂNTICA no handler real da bolinha, não
        // por coordenada: com a varredura determinística do
        // awaitTextReal a lista pode pousar no fim e a bolinha
        // ficar fora da zona segura 140–485 sem rolagem que a
        // traga de volta (roteiro 62, run 48900963241 — antes a
        // busca por swipe parava com ela dentro da zona). Mesmo
        // padrão do expandDetailRow/detail_editar deste arquivo.
        composeRule.waitForIdle()
        // Identidade pelo centro SEM recorte (ver topY): com a
        // lista pousada longe, título e bolinhas abaixo da dobra
        // colapsavam no mesmo y recortado e a "mais próxima" era
        // outra tarefa (roteiro 62: concluía a errada e a
        // ocorrência de amanhã nunca vinha).
        val titleNode = composeRule.onNodeWithText(title)
            .fetchSemanticsNode()
        val ty = centerY(titleNode)
        val checks = composeRule.onAllNodesWithTag("task_check")
            .fetchSemanticsNodes()
        val nearestIndex = checks.indices.minByOrNull {
            kotlin.math.abs(centerY(checks[it]) - ty)
        }
        if (nearestIndex == null ||
            kotlin.math.abs(
                centerY(checks[nearestIndex]) - ty,
            ) > 60f
        ) {
            error(
                "bolinha de '$title' não alinhada ao título " +
                    "(tituloY=$ty, checks=" +
                    checks.map { centerY(it) } + ")",
            )
        }
        composeRule.onAllNodesWithTag("task_check")[nearestIndex]
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    /** Abre o formulário de nova tarefa pelo botão central (+). */
    private fun openTaskForm() {
        composeRule.onNodeWithTag("fab_create").performClick()
        composeRule.onNodeWithTag("create_task").performClick()
        composeRule.waitUntil(timeoutMillis = 8000) {
            nodesWithTag("task_name_field")
        }
        composeRule.waitForIdle()
    }

    private fun openTaskFormNamed(name: String) {
        openTaskForm()
        composeRule.onNodeWithTag("task_name_field").performTextInput(name)
        composeRule.waitForIdle()
    }

    /** Salva o formulário e espera a folha fechar. */
    private fun saveForm() {
        composeRule.onNodeWithTag("task_save").performClick()
        composeRule.waitUntil(timeoutMillis = 8000) {
            !nodesWithTag("task_name_field")
        }
        composeRule.waitForIdle()
    }

    private fun cancelForm() {
        composeRule.onNodeWithText("Cancelar").performClick()
        composeRule.waitUntil(timeoutMillis = 8000) {
            !nodesWithTag("task_name_field")
        }
        composeRule.waitForIdle()
    }

    /** Toca um chip/opção por texto dentro da folha ou do detalhe. */
    private fun tapTextScroll(text: String) {
        composeRule.onNodeWithText(text).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    private fun tapTagScroll(tag: String) {
        composeRule.onNodeWithTag(tag).performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    /** Digita letras minúsculas/espaço por KEYCODE real (campo focado). */
    private fun keyTypeLetters(text: String) {
        val inst = InstrumentationRegistry.getInstrumentation()
        text.forEach { c ->
            val code = when (c) {
                in 'a'..'z' -> android.view.KeyEvent.KEYCODE_A + (c - 'a')
                ' ' -> android.view.KeyEvent.KEYCODE_SPACE
                else -> error("keyTypeLetters não aceita '$c'")
            }
            inst.sendKeyDownUpSync(code)
        }
        composeRule.waitForIdle()
    }

    /**
     * O detalhe aberto é o da tarefa do título? A linha de
     * lembretes do detalhe nasce logo abaixo do título da própria
     * linha. Sem essa conferência, um detalhe anterior ainda
     * expandido (ex.: "Lembrete essa" segue na Entrada, que filtra
     * por projeto, ao expandir "Sem data essa"; "Editada essa"
     * segue na Hoje ao expandir "Excluir essa") fazia o wait por
     * detail_row_lembretes passar com o detalhe ERRADO aberto.
     */
    private fun detailOpenFor(title: String): Boolean {
        val lembretes = composeRule
            .onAllNodesWithTag("detail_row_lembretes")
            .fetchSemanticsNodes()
        if (lembretes.isEmpty()) return false
        val titles = composeRule.onAllNodesWithText(title)
            .fetchSemanticsNodes()
        val checks = composeRule.onAllNodesWithTag("task_check")
            .fetchSemanticsNodes()
        // Identidade sem depender de ordem: existe linha de
        // lembretes abaixo do título, a distância de um detalhe
        // (< 900 px em 320×640) e NENHUMA outra linha de tarefa
        // (task_check) entre o título e ela. A versão anterior
        // olhava só o PRIMEIRO detail_row_lembretes: com um
        // detalhe anterior ainda expandido acima na mesma lista
        // (expandedId é único, mas a linha anterior segue
        // composta até o toque no alvo), ela respondia "não" com
        // o detalhe certo já aberto — e o retry, que é toggle,
        // FECHAVA o que tinha aberto (roteiros 64/65). O guarda
        // da task_check interveniente também impede o falso
        // positivo simétrico (detalhe anterior ABAIXO do alvo).
        // Toda a geometria é SEM recorte (ver topY): com
        // boundsInRoot, a linha de lembretes abaixo da dobra
        // colapsava p/ y=0, nunca ficava "abaixo do título" e o
        // detalhe certo aberto não era confirmado (roteiros
        // 64/65, run 48904114640: titulosY=[614.0]/[349.0],
        // lembretesY=[0.0]).
        return titles.any { node ->
            lembretes.any { lembrete ->
                topY(lembrete) >= bottomY(node) &&
                    topY(lembrete) - topY(node) < 900f &&
                    checks.none { check ->
                        topY(check) >= bottomY(node) &&
                            topY(check) < topY(lembrete)
                    }
            }
        }
    }

    /** Expande o detalhe da tarefa (título único) tocando na linha. */
    private fun expandDetail(title: String) {
        hideKeyboard()
        goTop()
        awaitTextReal(title)
        // Toque por SEMÂNTICA no contêiner clicável da linha (o
        // Row do cabeçalho da TodoRow, cujo descendente é o
        // título): o handler real de expandir roda sem depender
        // de coordenada — snackbar "Tarefa concluída", faixa
        // fixa dos Próximos (stickyHeader) e a lista pousada no
        // fim pela varredura do awaitTextReal engoliam o toque
        // por coordenada ou o faziam cair no chip do dia. Mesmo
        // padrão do clickSheetText da AuditoriaTarefas2.
        // Título é TOGGLE: só repete o toque se NENHUM detalhe
        // estiver composto (toque não abriu nada); se há detalhe
        // composto mas não é o desta tarefa, repetir fecharia o
        // certo — falha com diagnóstico em vez de alternar.
        repeat(3) {
            if (detailOpenFor(title)) {
                composeRule.waitForIdle()
                return
            }
            val rows = composeRule.onAllNodes(
                hasClickAction() and
                    hasAnyDescendant(hasText(title)),
                useUnmergedTree = true,
            ).fetchSemanticsNodes()
            if (rows.size == 1) {
                composeRule.onNode(
                    hasClickAction() and
                        hasAnyDescendant(hasText(title)),
                    useUnmergedTree = true,
                ).performSemanticsAction(SemanticsActions.OnClick)
                composeRule.waitForIdle()
            } else {
                // Sem contêiner único (não esperado): volta ao
                // toque por coordenada na zona segura.
                tapTextAtCenter(title)
            }
            repeat(15) {
                if (detailOpenFor(title)) {
                    composeRule.waitForIdle()
                    return
                }
                try { Thread.sleep(200) } catch (_: InterruptedException) { }
                composeRule.waitForIdle()
            }
            if (nodesWithTag("detail_row_lembretes")) {
                val titlesY = composeRule.onAllNodesWithText(title)
                    .fetchSemanticsNodes()
                    .map { topY(it) }
                val lembretesY = composeRule
                    .onAllNodesWithTag("detail_row_lembretes")
                    .fetchSemanticsNodes()
                    .map { topY(it) }
                error(
                    "detalhe composto mas não confirmado p/ " +
                        "'$title' (titulosY=$titlesY, " +
                        "lembretesY=$lembretesY); não repete o " +
                        "toque p/ não fechar o detalhe aberto",
                )
            }
            // Nenhum detalhe composto: o toque não abriu nada,
            // repetir não fecha nada. Recompõe o título antes.
            awaitTextReal(title)
        }
        error("detalhe de '$title' não abriu após 3 toques")
    }

    /**
     * Expande uma linha do detalhe (padrão roteiro 51: rola até o
     * rodapé e clica por semântica, pois o centro da linha nasce
     * atrás da navegação flutuante).
     */
    private fun expandDetailRow(tag: String) {
        composeRule.onNodeWithTag("detail_excluir").performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(tag)
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    @Test
    fun roteiro62_tarefas_capturaChipsParserEListaFiltrada() {
        val todayJ = LocalDate.now()
        val today = todayJ.toString()
        val tomorrow = todayJ.plusDays(1).toString()
        seedAnchor(todayJ)
        composeRule.onNodeWithTag("tab_TAREFAS").performClick()
        composeRule.waitForIdle()

        // Chip Hoje: a captura vence hoje e aparece na visão Hoje.
        tapQuickChip("quick_chip_today")
        captureQuick("Pagar conta")
        waitTask("Pagar conta") { it.dueDate == today }
        awaitText("Pagar conta", "tasks_list")

        // Padrão dos Próximos: sem tocar chip, a captura vence amanhã.
        switchView("view_chip_PROXIMOS")
        captureQuick("Comprar ração")
        waitTask("Comprar ração") { it.dueDate == tomorrow }
        awaitText("Comprar ração", "tasks_list")

        // Reset do chip ao trocar de visão: escolher Amanhã, passar
        // pela Entrada e voltar à Hoje — o chip volta ao padrão da
        // visão (Hoje), então a captura vence hoje, não amanhã.
        tapQuickChip("quick_chip_tomorrow")
        switchView("view_chip_ENTRADA")
        switchView("view_chip_HOJE")
        captureQuick("Ligar pro banco")
        waitTask("Ligar pro banco") { it.dueDate == today }
        assertEquals(today, taskByTitle("Ligar pro banco")?.dueDate)

        // Parser grava data, horário e lembrete ("!30m").
        captureQuick("Reunião amanhã às 10h !30m")
        waitTask("Reunião") { it.dueDate == tomorrow }
        val reuniao = taskByTitle("Reunião")
        assertNotNull(reuniao)
        assertEquals(tomorrow, reuniao!!.dueDate)
        assertEquals("10:00", reuniao.dueTime)
        assertEquals(30, reuniao.reminderMinutesBefore)
        assertTrue(
            reuniao.reminders.any {
                it.type == ReminderType.RELATIVE && it.minuteOffset == 30
            },
        )

        // Parser grava a duração ("por 30min") e a linha mostra o chip.
        captureQuick("Estudar por 30min")
        waitTask("Estudar") { it.durationMinutes == 30 }
        assertEquals(today, taskByTitle("Estudar")?.dueDate)
        awaitText("Estudar", "tasks_list")
        assertTrue(nodesWith("~30 min"))

        // Repetição capturada sem data: a série começa hoje (conserto
        // da auditoria) e concluir gera a ocorrência de amanhã.
        switchView("view_chip_ENTRADA")
        tapQuickChip("quick_chip_nodate")
        captureQuick("Regar plantas todo dia")
        waitTask("Regar plantas") { it.dueDate == today }
        val regar = taskByTitle("Regar plantas")
        assertNotNull(regar)
        assertEquals("Todo dia", regar!!.repeatRule)
        assertTrue(regar.repeatSpec.isNotBlank())
        switchView("view_chip_HOJE")
        tapCheckForTitle("Regar plantas")
        composeRule.waitUntil(timeoutMillis = 8000) {
            val todas = allTasks().filter { it.title == "Regar plantas" }
            todas.size == 2 &&
                todas.any { it.done && it.dueDate == today } &&
                todas.any { !it.done && it.dueDate == tomorrow }
        }

        // Desfazer o reconhecimento: o chip "Amanhã" abaixo do campo
        // (o primeiro texto exato "Amanhã" da tela — o segundo é o
        // chip de data da captura) devolve o trecho ao título. Na
        // Entrada sem data, a tarefa fica sem data.
        switchView("view_chip_ENTRADA")
        tapQuickChip("quick_chip_nodate")
        goTop()
        composeRule.onNodeWithTag("tasks_quick_input")
            .performTextInput("Comprar pão amanhã")
        composeRule.waitUntil(timeoutMillis = 8000) {
            composeRule.onAllNodesWithText("Amanhã")
                .fetchSemanticsNodes().size >= 2
        }
        composeRule.onAllNodesWithText("Amanhã")[0].performClick()
        composeRule.waitUntil(timeoutMillis = 8000) {
            composeRule.onAllNodesWithText("Amanhã")
                .fetchSemanticsNodes().size == 1
        }
        composeRule.onNodeWithTag("tasks_quick_add").performClick()
        composeRule.waitForIdle()
        waitTask("Comprar pão amanhã") { it.dueDate == null }
        assertNull(taskByTitle("Comprar pão amanhã")?.dueDate)
        awaitText("Comprar pão amanhã", "tasks_list")

        // Lista filtrada: criar "Faculdade" pelo seletor (padrão
        // roteiro 45), deixá-la selecionada e capturar sem # — a
        // tarefa nasce na lista filtrada e aparece no filtro.
        goTop()
        composeRule.onNodeWithTag("list_picker").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("list_sheet_new")
            .performScrollTo().performClick()
        composeRule.onNodeWithTag("list_name_field")
            .performTextInput("Faculdade")
        composeRule.onNodeWithTag("list_create_confirm").performClick()
        composeRule.waitForIdle()
        val listId = runBlocking {
            deps.tasks.taskListsFlow().first()
                .single { it.name == "Faculdade" }.id
        }
        // A criação seleciona a lista; esperar o seletor mostrar o nome.
        composeRule.waitUntil(timeoutMillis = 8000) { nodesWith("Faculdade") }
        composeRule.waitForIdle()
        captureQuick("Ler capítulo")
        waitTask("Ler capítulo") { it.listId == listId }
        assertEquals(listId, taskByTitle("Ler capítulo")?.listId)
        awaitText("Ler capítulo", "tasks_list")
        hideKeyboard()
        shot("104_auditoria_captura_lista_filtrada")
    }

    @Test
    fun roteiro63_tarefas_formularioBasico() {
        composeRule.onNodeWithTag("tab_TAREFAS").performClick()
        composeRule.waitForIdle()

        // Salvar sem nome: erro visível e a folha continua aberta.
        openTaskForm()
        composeRule.onNodeWithTag("task_save").performClick()
        composeRule.waitUntil(timeoutMillis = 8000) {
            nodesWith("Dê um nome à tarefa")
        }
        assertTrue(nodesWithTag("task_name_field"))
        // Cancelar fecha sem criar nada.
        cancelForm()
        assertTrue(allTasks().isEmpty())

        // Reabrir, digitar nome e fechar no X: nada é criado.
        openTaskFormNamed("Descartada")
        composeRule.onNodeWithContentDescription("Fechar").performClick()
        composeRule.waitUntil(timeoutMillis = 8000) {
            !nodesWithTag("task_name_field")
        }
        composeRule.waitForIdle()
        assertTrue(allTasks().isEmpty())
        assertFalse(nodesWith("Descartada"))

        // Sem data pelo formulário (task_due_0 = "Sem data"): a
        // tarefa aparece na Entrada, com dueDate nulo.
        openTaskFormNamed("Ideia solta")
        expandFormRow("form_row_quando")
        tapTagScroll("task_due_0")
        saveForm()
        waitTask("Ideia solta") { it.dueDate == null }
        switchView("view_chip_ENTRADA")
        awaitText("Ideia solta", "tasks_list")

        // Lista + prioridade + duração + anotação + subtarefas.
        openTaskFormNamed("Relatório mensal")
        expandFormRow("form_row_lista")
        tapTextScroll("Trabalho")
        expandFormRow("form_row_prioridade")
        // task_prio_2 = "Alta" (Baixa/Média/Alta).
        tapTagScroll("task_prio_2")
        openMaisDetalhes()
        expandFormRow("form_row_duracao")
        tapTextScroll("45 min")
        expandFormRow("form_row_anotacao")
        // O campo de anotação não tem tag: tocar no placeholder foca
        // o campo e a digitação vai por KEYCODE real.
        tapTextScroll("Detalhes, links, contexto… (opcional)")
        keyTypeLetters("levar planilha")
        composeRule.waitUntil(timeoutMillis = 8000) {
            nodesWith("levar planilha")
        }
        expandFormRow("form_row_subtarefas")
        composeRule.onNodeWithTag("task_sub_input").performScrollTo()
            .performTextInput("Coletar dados")
        tapTagScroll("task_sub_add")
        composeRule.onNodeWithTag("task_sub_input").performScrollTo()
            .performTextInput("Revisar números")
        tapTagScroll("task_sub_add")
        composeRule.waitUntil(timeoutMillis = 8000) {
            nodesWith("Coletar dados") && nodesWith("Revisar números")
        }
        // Remover a primeira subtarefa pelo ícone (descrição exata).
        composeRule.onAllNodesWithContentDescription("Remover subtarefa")[0]
            .performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 8000) {
            !nodesWith("Coletar dados") && nodesWith("Revisar números")
        }
        saveForm()
        waitTask("Relatório mensal") { it.project == TaskProject.TRABALHO }
        val relatorio = taskByTitle("Relatório mensal")
        assertNotNull(relatorio)
        assertEquals(TaskProject.TRABALHO, relatorio!!.project)
        assertEquals(1, relatorio.priority)
        assertEquals(45, relatorio.durationMinutes)
        assertEquals("levar planilha", relatorio.note)
        assertEquals(1, relatorio.subtasks.size)
        assertEquals("Revisar números", relatorio.subtasks.single().title)

        // Busca pela anotação acha a tarefa; na linha da busca o selo
        // P1 e o chip "~45 min" aparecem (na Hoje o cartão "Próxima"
        // duplicaria o título e a linha pode nascer fora da tela).
        switchView("view_chip_HOJE")
        goTop()
        composeRule.onNodeWithTag("tasks_search_btn").performClick()
        composeRule.onNodeWithTag("task_search_field").performScrollTo()
            .performTextInput("planilha")
        composeRule.waitUntil(timeoutMillis = 8000) {
            nodesWith("Resultados da busca") &&
                nodesWith("Relatório mensal")
        }
        composeRule.onNodeWithText("Relatório mensal")
            .performScrollTo().assertIsDisplayed()
        assertTrue(nodesWith("P1"))
        assertTrue(nodesWith("~45 min"))

        // Fechar a busca limpa o termo: reabrir mostra o campo vazio
        // (placeholder de volta, sem o termo nem resultados).
        goTop()
        composeRule.onNodeWithTag("tasks_search_btn").performClick()
        composeRule.waitUntil(timeoutMillis = 8000) {
            !nodesWithTag("task_search_field")
        }
        composeRule.onNodeWithTag("tasks_search_btn").performClick()
        composeRule.waitUntil(timeoutMillis = 8000) {
            nodesWithTag("task_search_field")
        }
        assertTrue(nodesWith("Buscar por título ou anotação…"))
        assertFalse(nodesWith("planilha"))
        assertFalse(nodesWith("Resultados da busca"))
        hideKeyboard()
        shot("105_auditoria_formulario_basico")
    }

    @Test
    fun roteiro64_tarefas_formularioMaisDetalhes() {
        val todayJ = LocalDate.now()
        val today = todayJ.toString()
        val tomorrow = todayJ.plusDays(1).toString()
        seedAnchor(todayJ)
        // Hábito binário diário semeado p/ o vínculo no fim do roteiro.
        runBlocking {
            deps.habits.save(
                Habit(
                    id = "auditoria-meditar",
                    name = "Meditar",
                    icon = "check",
                    color = 0L,
                    goalType = GoalType.BINARY,
                    targetQuantity = 1.0,
                    quantityUnit = "",
                    frequencyType = FrequencyType.DAILY,
                    daysOfWeek = emptyList(),
                    weeklyTarget = 3,
                    session = Session.MANHA,
                    reminderEnabled = false,
                    reminderTime = "",
                    paused = false,
                    createdAt = "2026-01-01T12:00:00Z",
                    sortOrder = 0,
                ),
            )
        }
        composeRule.onNodeWithTag("tab_TAREFAS").performClick()
        composeRule.waitForIdle()

        // Repetir Seg a Sex pelo atalho.
        openTaskFormNamed("Academia")
        openMaisDetalhes()
        expandFormRow("form_row_repetir")
        tapTagScroll("task_repeat_1")
        tapTextScroll("Seg a Sex")
        saveForm()
        waitTask("Academia") { it.repeatRule == "Seg a Sex" }
        val academia = taskByTitle("Academia")
        assertNotNull(academia)
        assertEquals(today, academia!!.dueDate)
        assertEquals(
            "v1|WEEKLY|1|1,2,3,4,5|-|-|-|-|DUE_DATE|-",
            academia.repeatSpec,
        )
        awaitText("Academia", "tasks_list")
        assertTrue(nodesWith("Seg a Sex"))

        // Frequência diária a cada 3 dias: Diária + stepper "+" duas
        // vezes; concluir gera a próxima ocorrência em +3 dias.
        openTaskFormNamed("Trocar filtro")
        openMaisDetalhes()
        expandFormRow("form_row_repetir")
        tapTagScroll("task_repeat_1")
        tapTagScroll("task_freq_0")
        tapTextScroll("+")
        tapTextScroll("+")
        saveForm()
        waitTask("Trocar filtro") { it.repeatRule == "A cada 3 dias" }
        assertEquals(
            "v1|DAILY|3|-|-|-|-|-|DUE_DATE|-",
            taskByTitle("Trocar filtro")?.repeatSpec,
        )
        switchView("view_chip_HOJE")
        tapCheckForTitle("Trocar filtro")
        val plus3 = todayJ.plusDays(3).toString()
        composeRule.waitUntil(timeoutMillis = 8000) {
            val todas = allTasks().filter { it.title == "Trocar filtro" }
            todas.size == 2 &&
                todas.any { it.done && it.dueDate == today } &&
                todas.any { !it.done && it.dueDate == plus3 }
        }

        // Mensal na semana do mês: Mensal -> "Na semana do mês" -> 2ª.
        // A regra gravada guarda monthWeek=2 e o dia da semana da
        // data da tarefa (hoje, padrão do formulário).
        openTaskFormNamed("Pagar aluguel")
        openMaisDetalhes()
        expandFormRow("form_row_repetir")
        tapTagScroll("task_repeat_1")
        tapTagScroll("task_freq_2")
        tapTagScroll("task_monthly_mode_1")
        tapTextScroll("2ª")
        saveForm()
        val isoDow = todayJ.dayOfWeek.value
        waitTask("Pagar aluguel") { it.repeatSpec.isNotBlank() }
        assertEquals(
            "v1|MONTHLY|1|-|-|2|$isoDow|-|DUE_DATE|-",
            taskByTitle("Pagar aluguel")?.repeatSpec,
        )
        assertTrue(taskByTitle("Pagar aluguel")!!.repeatRule.isNotBlank())

        // Prazo final: Quando Amanhã + prazo "+7 dias"
        // (task_deadline_3) grava deadlineDate = hoje + 7.
        openTaskFormNamed("Entregar projeto")
        expandFormRow("form_row_quando")
        tapTagScroll("task_due_2")
        openMaisDetalhes()
        expandFormRow("form_row_prazo")
        tapTagScroll("task_deadline_3")
        saveForm()
        waitTask("Entregar projeto") { it.dueDate == tomorrow }
        assertEquals(
            todayJ.plusDays(7).toString(),
            taskByTitle("Entregar projeto")?.deadlineDate,
        )

        // Prazo antes da data: erro visível e nada é salvo.
        openTaskFormNamed("Projeto erro prazo")
        expandFormRow("form_row_quando")
        tapTagScroll("task_due_2")
        openMaisDetalhes()
        expandFormRow("form_row_prazo")
        // task_deadline_1 = "Hoje", antes do Amanhã do Quando.
        tapTagScroll("task_deadline_1")
        composeRule.onNodeWithTag("task_save").performClick()
        composeRule.waitUntil(timeoutMillis = 8000) {
            nodesWith("O prazo final não pode ser antes da data da tarefa.")
        }
        assertTrue(nodesWithTag("task_name_field"))
        assertNull(taskByTitle("Projeto erro prazo"))
        cancelForm()
        assertNull(taskByTitle("Projeto erro prazo"))

        // Lembretes relativos: Amanhã às 10:00 + "30 min antes" e
        // "1 h antes" gravam os dois relativos (30 e 60).
        openTaskFormNamed("Consulta")
        expandFormRow("form_row_quando")
        tapTagScroll("task_due_2")
        composeRule.onNodeWithTag("task_time_field").performScrollTo()
            .performTextInput("1000")
        composeRule.waitForIdle()
        openMaisDetalhes()
        expandFormRow("form_row_lembretes")
        tapTextScroll("30 min antes")
        tapTextScroll("1 h antes")
        saveForm()
        waitTask("Consulta") { it.reminders.size == 2 }
        val consulta = taskByTitle("Consulta")
        assertNotNull(consulta)
        assertEquals(tomorrow, consulta!!.dueDate)
        assertEquals("10:00", consulta.dueTime)
        assertEquals(
            setOf(30, 60),
            consulta.reminders
                .filter { it.type == ReminderType.RELATIVE }
                .mapNotNull { it.minuteOffset }
                .toSet(),
        )

        // Reabrir em Editar: "Mais detalhes" já abre expandido (há
        // lembretes preenchidos) e a linha resume "2 lembretes".
        switchView("view_chip_PROXIMOS")
        expandDetail("Consulta")
        composeRule.onNodeWithTag("detail_excluir").performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("detail_editar")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 8000) {
            nodesWithTag("task_name_field")
        }
        composeRule.waitForIdle()
        // Sem tocar em form_mais_detalhes: a linha de lembretes já existe.
        assertTrue(nodesWithTag("form_row_lembretes"))
        composeRule.onNodeWithTag("form_row_lembretes").performScrollTo()
        composeRule.waitForIdle()
        assertTrue(nodesWith("2 lembretes"))
        cancelForm()

        // Hábito vinculado: criar vinculando "Meditar" e concluir a
        // tarefa marca o check-in do hábito hoje.
        openTaskFormNamed("Alongar")
        openMaisDetalhes()
        expandFormRow("form_row_habito")
        tapTextScroll("Meditar")
        saveForm()
        waitTask("Alongar") { it.habitId == "auditoria-meditar" }
        assertEquals(today, taskByTitle("Alongar")?.dueDate)
        switchView("view_chip_HOJE")
        tapCheckForTitle("Alongar")
        composeRule.waitUntil(timeoutMillis = 8000) {
            runBlocking { deps.checkins.get("auditoria-meditar", today) } != null
        }
        val checkin = runBlocking {
            deps.checkins.get("auditoria-meditar", today)
        }
        assertNotNull(checkin)
        hideKeyboard()
        shot("106_auditoria_mais_detalhes")
    }

    @Test
    fun roteiro65_tarefas_detalheAcoes() {
        val todayJ = LocalDate.now()
        val today = todayJ.toString()
        val yesterday = todayJ.minusDays(1).toString()
        val tomorrow = todayJ.plusDays(1).toString()
        seedAnchor(todayJ)
        val ids = runBlocking {
            mapOf(
                "adiar" to deps.tasks.add(
                    NewTask(title = "Adiar essa", dueDate = today),
                ),
                "ontem" to deps.tasks.add(
                    NewTask(title = "Ontem essa", dueDate = today),
                ),
                "reagendar" to deps.tasks.add(
                    NewTask(title = "Reagendar essa", dueDate = today),
                ),
                "reagendarData" to deps.tasks.add(
                    NewTask(title = "Reagendar data essa", dueDate = today),
                ),
                "sub" to deps.tasks.add(
                    NewTask(
                        title = "Sub essa",
                        dueDate = today,
                        subtaskTitles = listOf("Parte um", "Parte dois"),
                    ),
                ),
                "lembrete" to deps.tasks.add(
                    NewTask(
                        title = "Lembrete essa",
                        dueDate = tomorrow,
                        dueTime = "10:00",
                    ),
                ),
                "semData" to deps.tasks.add(
                    NewTask(title = "Sem data essa"),
                ),
                "editar" to deps.tasks.add(
                    NewTask(
                        title = "Editar essa",
                        dueDate = today,
                        project = TaskProject.PESSOAL,
                        note = "nota que fica",
                    ),
                ),
                "excluir" to deps.tasks.add(
                    NewTask(title = "Excluir essa", dueDate = today),
                ),
            )
        }
        composeRule.onNodeWithTag("tab_TAREFAS").performClick()
        composeRule.waitForIdle()

        // Adiar pelo detalhe: sai da Hoje e vence amanhã.
        expandDetail("Adiar essa")
        tapTagAtCenter("detail_adiar_amanha")
        waitTask("Adiar essa") { it.dueDate == tomorrow }
        composeRule.waitUntil(timeoutMillis = 8000) {
            !nodesWith("Adiar essa")
        }

        // Concluir como de ontem: done com completedAt de ontem.
        expandDetail("Ontem essa")
        tapTagAtCenter("detail_concluir_ontem")
        composeRule.waitUntil(timeoutMillis = 8000) {
            val t = runBlocking { deps.tasks.getById(ids.getValue("ontem")) }
            t != null && t.done &&
                (t.completedAt?.startsWith(yesterday) == true)
        }
        val ontem = runBlocking { deps.tasks.getById(ids.getValue("ontem")) }
        assertNotNull(ontem)
        assertTrue(ontem!!.done)
        assertTrue(ontem.completedAt!!.startsWith(yesterday))
        // O concluir dispara o snackbar "Tarefa concluída /
        // Desfazer" (Long, flutuando acima da navegação): ele
        // cobre a faixa inferior da zona segura de toque e pode
        // engolir o toque no título seguinte. Espera ele sair
        // antes de expandir a próxima tarefa.
        runCatching {
            composeRule.waitUntil(timeoutMillis = 3000) {
                nodesWith("Tarefa concluída")
            }
        }
        composeRule.waitUntil(timeoutMillis = 12000) {
            !nodesWith("Tarefa concluída")
        }

        // Reagendar "Semana que vem": segunda-feira da semana que vem
        // (rescheduleDate NEXT_WEEK: delta = (8 - isoDow) % 7, com
        // 0 virando 7 — sempre no futuro).
        val isoDow = todayJ.dayOfWeek.value
        val deltaSemana = ((8 - isoDow) % 7).let { if (it == 0) 7 else it }
        val semanaQueVem = todayJ.plusDays(deltaSemana.toLong()).toString()
        expandDetail("Reagendar essa")
        expandDetailRow("detail_row_reagendar")
        composeRule.waitUntil(timeoutMillis = 8000) {
            nodesWith("Semana que vem")
        }
        tapTextScroll("Semana que vem")
        waitTask("Reagendar essa") { it.dueDate == semanaQueVem }
        assertEquals(semanaQueVem, taskByTitle("Reagendar essa")?.dueDate)

        // Reagendar a partir da data: "+1 semana da data" soma 7 dias
        // sobre a data da tarefa (hoje).
        expandDetail("Reagendar data essa")
        expandDetailRow("detail_row_reagendar")
        composeRule.waitUntil(timeoutMillis = 8000) {
            nodesWith("+1 semana da data")
        }
        tapTextScroll("+1 semana da data")
        val plus7 = todayJ.plusDays(7).toString()
        waitTask("Reagendar data essa") { it.dueDate == plus7 }
        assertEquals(plus7, taskByTitle("Reagendar data essa")?.dueDate)

        // Subtarefa no detalhe: tocar marca, tocar de novo desmarca;
        // o progresso da linha acompanha ("1/2 subtarefas").
        expandDetail("Sub essa")
        composeRule.waitUntil(timeoutMillis = 8000) {
            nodesWith("0/2 subtarefas") && nodesWith("Parte um")
        }
        tapTextScroll("Parte um")
        composeRule.waitUntil(timeoutMillis = 8000) {
            nodesWith("1/2 subtarefas")
        }
        assertTrue(
            taskByTitle("Sub essa")!!.subtasks
                .single { it.title == "Parte um" }.done,
        )
        tapTextScroll("Parte um")
        composeRule.waitUntil(timeoutMillis = 8000) {
            nodesWith("0/2 subtarefas")
        }
        assertFalse(
            taskByTitle("Sub essa")!!.subtasks
                .single { it.title == "Parte um" }.done,
        )

        // Lembretes no detalhe: relativo de 30 min, horário fixo
        // adicionado e removido pelo chip "às 09:00 ×".
        switchView("view_chip_PROXIMOS")
        expandDetail("Lembrete essa")
        expandDetailRow("detail_row_lembretes")
        composeRule.waitUntil(timeoutMillis = 8000) {
            nodesWith("30 min antes")
        }
        tapTextScroll("30 min antes")
        waitTask("Lembrete essa") { t ->
            t.reminders.any {
                it.type == ReminderType.RELATIVE && it.minuteOffset == 30
            }
        }
        composeRule.onNodeWithTag("reminder_abs_time_field")
            .performScrollTo().performTextInput("0900")
        composeRule.waitForIdle()
        tapTextScroll("Adicionar horário fixo")
        waitTask("Lembrete essa") { t ->
            t.reminders.any { it.type == ReminderType.ABSOLUTE }
        }
        composeRule.waitUntil(timeoutMillis = 8000) {
            nodesWith("às 09:00 ×")
        }
        tapTextScroll("às 09:00 ×")
        waitTask("Lembrete essa") { t ->
            t.reminders.none { it.type == ReminderType.ABSOLUTE } &&
                t.reminders.any {
                    it.type == ReminderType.RELATIVE && it.minuteOffset == 30
                }
        }

        // Sem data: os relativos ficam inertes com o aviso exato.
        switchView("view_chip_ENTRADA")
        expandDetail("Sem data essa")
        expandDetailRow("detail_row_lembretes")
        composeRule.waitUntil(timeoutMillis = 8000) {
            nodesWith("Sem uma data, lembretes relativos não disparam.")
        }

        // Editar renomeando: título novo na tela e no banco, com os
        // demais campos intactos.
        switchView("view_chip_HOJE")
        expandDetail("Editar essa")
        composeRule.onNodeWithTag("detail_excluir").performScrollTo()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("detail_editar")
            .performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitUntil(timeoutMillis = 8000) {
            nodesWithTag("task_name_field")
        }
        composeRule.onNodeWithTag("task_name_field")
            .performTextReplacement("Editada essa")
        saveForm()
        waitTask("Editada essa") { it.id == ids.getValue("editar") }
        val editada = runBlocking {
            deps.tasks.getById(ids.getValue("editar"))
        }
        assertNotNull(editada)
        assertEquals("Editada essa", editada!!.title)
        assertEquals(today, editada.dueDate)
        assertEquals(TaskProject.PESSOAL, editada.project)
        assertEquals("nota que fica", editada.note)
        hideKeyboard()
        goTop()
        awaitTextReal("Editada essa")

        // Excluir pelo detalhe: some da lista e do banco.
        expandDetail("Excluir essa")
        hideKeyboard()
        tapTagAtCenter("detail_excluir")
        composeRule.waitUntil(timeoutMillis = 8000) {
            runBlocking { deps.tasks.getById(ids.getValue("excluir")) } == null
        }
        assertNull(
            runBlocking { deps.tasks.getById(ids.getValue("excluir")) },
        )
        composeRule.waitUntil(timeoutMillis = 8000) {
            !nodesWith("Excluir essa")
        }
        hideKeyboard()
        shot("107_auditoria_detalhe_acoes")
    }
}
