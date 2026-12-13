package app.constancia

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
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
import app.constancia.model.FrequencyType
import app.constancia.model.GoalType
import app.constancia.model.Habit
import app.constancia.model.Session
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TestWatcher
import org.junit.runner.Description
import org.junit.runner.RunWith
import java.time.LocalDate

/**
 * Auditoria funcional 2026-12-11, parte 2 dos hábitos (roteiros
 * 58–61): ciclo completo (cancelar/começar/concluído/expirado),
 * lembretes na aba e na folha, frequências e erros de quantidade da
 * folha, e o teto do grátis com pausado contando e arquivado não.
 *
 * Mesmo ambiente do ConstanciaUiTest: banco zerado a cada teste,
 * onboarding concluído, edge-to-edge ligado. Semeadura via deps
 * (runBlocking), gestos reais quando o item pode nascer fora da
 * viewport da LazyColumn.
 */
@RunWith(AndroidJUnit4::class)
class AuditoriaHabitos2UiTest {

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
        // Mesmo ambiente real do ConstanciaUiTest: edge-to-edge ligado.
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

    private fun nodesWith(text: String, substring: Boolean = false) =
        composeRule.onAllNodesWithText(text, substring = substring)
            .fetchSemanticsNodes().isNotEmpty()

    private fun nodesWithTag(tag: String) =
        composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()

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
     * Fecha o teclado virtual sem pressBack (que, sem teclado, sairia
     * da tela): pede direto ao InputMethodManager.
     */
    private fun hideKeyboard() {
        val activity = resumedActivity()
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            val imm = activity.getSystemService(Context.INPUT_METHOD_SERVICE)
                as android.view.inputmethod.InputMethodManager
            imm.hideSoftInputFromWindow(activity.window.decorView.windowToken, 0)
        }
        composeRule.waitForIdle()
    }

    /**
     * Nó semântico do campo de texto dono da tag (árvore NÃO mesclada):
     * é o nó que carrega a ação SetText — o `EditableText` mora nele.
     */
    private fun textFieldNode(tag: String) = composeRule.onNode(
        (hasTestTag(tag) or hasAnyAncestor(hasTestTag(tag))) and
            hasSetTextAction(),
        useUnmergedTree = true,
    ).fetchSemanticsNode()

    /** Texto EXIBIDO pelo campo (com máscara, o texto transformado). */
    private fun displayTextOf(tag: String): String =
        textFieldNode(tag)
            .config[androidx.compose.ui.semantics.SemanticsProperties.EditableText]
            .text

    /** Semeia um hábito binário diário simples via repositório. */
    private fun seedHabit(id: String, name: String, sortOrder: Int) {
        runBlocking {
            deps.habits.save(
                Habit(
                    id = id,
                    name = name,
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
                    sortOrder = sortOrder,
                ),
            )
        }
    }

    /**
     * Abre os detalhes de um cartão e a linha pedida. Sem esperar a
     * tag antes: cartão abaixo da dobra nem é composto pela
     * LazyColumn — quem rola até ele é o tapTagAtCenter.
     */
    private fun openDetailsRow(habitId: String, rowTag: String) {
        tapTagAtCenter("habit_details_" + habitId)
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWithTag(rowTag) }
        tapTagAtCenter(rowTag)
        composeRule.waitForIdle()
    }

    /** Recolhe os detalhes de um cartão (encurta a lista p/ o próximo). */
    private fun collapseDetails(habitId: String) {
        tapTagAtCenter("habit_details_" + habitId)
        composeRule.waitForIdle()
    }

    /**
     * Toca no texto [text] que está na mesma linha do campo [tag]
     * (ex.: o "Adicionar" do diálogo de lembretes, que duplica o
     * "Adicionar" da seção atrás do diálogo).
     */
    private fun tapTextNearTag(text: String, tag: String) {
        val fieldY = composeRule.onNodeWithTag(tag)
            .fetchSemanticsNode().boundsInRoot.center.y
        val candidates = composeRule.onAllNodesWithText(text)
        val nodes = candidates.fetchSemanticsNodes()
        val best = nodes.indices.minByOrNull { i ->
            kotlin.math.abs(nodes[i].boundsInRoot.center.y - fieldY)
        } ?: error("texto não encontrado: $text")
        candidates[best].performClick()
        composeRule.waitForIdle()
    }

    /**
     * Campo editável dono do rótulo [label] — Passo e Unidade da
     * folha de hábito não têm testTag; o campo é o editável mais
     * perto do nó do rótulo (que mora dentro do próprio campo).
     *
     * Distância pela posição SEM recorte (positionInRoot + size),
     * nunca por boundsInRoot — mesmo defeito do tapDayLetter: o
     * tapSaveExpectBlocked rola a folha até o Salvar (fim dela) e
     * Meta/Passo ficam acima da dobra; o boundsInRoot recortado
     * colapsa os dois na borda superior da viewport e, como os dois
     * ocupam a mesma coluna esquerda (mesmo x), empatam na distância
     * ao rótulo também recortado — o empate cai no primeiro da
     * árvore, a Meta. Foi assim que o "9" do passo-maior-que-a-meta
     * foi parar na Meta (meta 9, passo ainda 0) e o erro esperado
     * nunca existiu (run 48904114640). Sem recorte, o rótulo do
     * Passo continua colado no campo do Passo, esteja a folha
     * rolada onde estiver.
     */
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

    /**
     * Troca o texto do campo do rótulo [label] e afirma o conteúdo
     * EXIBIDO por ele antes de seguir: se o finder um dia pegar o
     * campo vizinho, a falha aponta o campo errado na hora, em vez
     * de virar "erro esperado não existe" dois passos depois.
     */
    private fun setFieldByLabel(label: String, value: String) {
        fieldByLabel(label).performScrollTo()
            .performTextReplacement(value)
        composeRule.waitUntil(timeoutMillis = 20000) {
            fieldByLabel(label).fetchSemanticsNode()
                .config[
                    androidx.compose.ui.semantics.SemanticsProperties
                        .EditableText
                ].text == value
        }
        org.junit.Assert.assertEquals(
            value,
            fieldByLabel(label).fetchSemanticsNode()
                .config[
                    androidx.compose.ui.semantics.SemanticsProperties
                        .EditableText
                ].text,
        )
    }

    /** Erro da folha: espera existir, rola até ele e afirma visível. */
    private fun assertSheetErrorVisible(substring: String) {
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith(substring, substring = true)
        }
        val node = composeRule.onAllNodesWithText(substring, substring = true)[0]
        node.performScrollTo()
        composeRule.waitForIdle()
        node.assertIsDisplayed()
    }

    /**
     * Toca de verdade (coordenada) no Salvar da folha e afirma que
     * ela NÃO fechou — o clique semântico num botão desabilitado não
     * prova o bloqueio; o gesto real, sim.
     */
    private fun tapSaveExpectBlocked() {
        hideKeyboard()
        composeRule.waitForIdle()
        val b = composeRule.onNodeWithTag("habit_save")
            .fetchSemanticsNode().boundsInRoot
        device.click(b.center.x.toInt(), b.center.y.toInt())
        composeRule.waitForIdle()
        org.junit.Assert.assertTrue(nodesWithTag("habit_name_field"))
    }

    /** Salva a folha pelo clique semântico e espera ela fechar. */
    private fun saveSheet() {
        hideKeyboard()
        composeRule.onNodeWithTag("habit_save").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWithTag("habit_name_field")
        }
        composeRule.waitForIdle()
    }

    /**
     * Toca numa letra de dia da folha. As letras se repetem (D S T Q
     * Q S S na frequência, S T Q Q S S D no descanso), então o alvo é
     * por posição: linhas agrupadas pelo y, índice pelo x dentro da
     * linha. Só usado com a folha sobre a aba Hábitos (a Hoje tem a
     * faixa da semana com as mesmas letras atrás da folha).
     *
     * Agrupamento pela posição SEM recorte (positionInRoot + size),
     * nunca por boundsInRoot: boundsInRoot é recortado pela viewport
     * da folha (Column com verticalScroll), então a fileira abaixo
     * da dobra colapsa no y da borda inferior e as duas fileiras
     * viram uma só no agrupamento (falha do CI 48900963241:
     * expected:<2> but was:<1>). A folha compõe tudo de uma vez —
     * frequência (DAYS_OF_WEEK) e descanso (toda frequência menos
     * WEEKLY_X) existem na árvore mesmo fora da dobra; quem rola até
     * a letra alvo é o performScrollTo antes do clique.
     */
    private fun tapDayLetter(
        rowIndex: Int,
        indexInRow: Int,
        expectedRows: Int,
        restRow: Boolean = false,
    ) {
        val letters = listOf("D", "S", "T", "Q")
        fun letterNodes() = letters.flatMap { letter ->
            composeRule.onAllNodesWithText(letter).fetchSemanticsNodes()
        }
        // Espera a frequência pedida compor (trocar de frequência
        // insere/remove uma fileira inteira de 7 letras).
        composeRule.waitUntil(timeoutMillis = 20000) {
            letterNodes().size == expectedRows * 7
        }
        fun centerY(
            node: androidx.compose.ui.semantics.SemanticsNode,
        ): Float = node.positionInRoot.y + node.size.height / 2f
        fun centerX(
            node: androidx.compose.ui.semantics.SemanticsNode,
        ): Float = node.positionInRoot.x + node.size.width / 2f
        val rows = mutableListOf<MutableList<androidx.compose.ui.semantics.SemanticsNode>>()
        letterNodes().sortedBy { centerY(it) }.forEach { node ->
            val row = rows.lastOrNull()
            if (row == null ||
                kotlin.math.abs(centerY(node) - centerY(row.first())) > 24f
            ) {
                rows.add(mutableListOf(node))
            } else {
                row.add(node)
            }
        }
        org.junit.Assert.assertEquals(expectedRows, rows.size)
        rows.forEach { row -> row.sortBy { centerX(it) } }
        org.junit.Assert.assertEquals(7, rows[rowIndex].size)
        // Identidade das fileiras pelo título da linha: a frequência
        // fica acima de "Dias de descanso" e o descanso, abaixo dele.
        // Linhas: frequência e descanso não expandem ao mesmo tempo,
        // então a fileira única é identificada por [restRow].
        val restTitleY = centerY(
            composeRule.onNodeWithText("Dias de descanso")
                .fetchSemanticsNode(),
        )
        if (expectedRows == 2) {
            org.junit.Assert.assertTrue(centerY(rows[0].first()) < restTitleY)
            org.junit.Assert.assertTrue(centerY(rows[1].first()) > restTitleY)
        } else if (restRow) {
            org.junit.Assert.assertTrue(centerY(rows[0].first()) > restTitleY)
        } else {
            org.junit.Assert.assertTrue(centerY(rows[0].first()) < restTitleY)
        }
        val targetId = rows[rowIndex][indexInRow].id
        val interaction = letters.flatMap { letter ->
            val all = composeRule.onAllNodesWithText(letter)
            (0 until all.fetchSemanticsNodes().size).map { all[it] }
        }.first { it.fetchSemanticsNode().id == targetId }
        // Rolar a folha até a letra alvo antes do clique, senão o
        // gesto cai fora da viewport da folha.
        interaction.performScrollTo().performClick()
        composeRule.waitForIdle()
    }

    /** Abre o menu ⋮ de um cartão e espera os itens existirem. */
    private fun openHabitMenu(habitId: String) {
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWithTag("habit_menu_" + habitId)
        }
        tapTagAtCenter("habit_menu_" + habitId)
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWithTag("habit_pause_" + habitId)
        }
    }

    @Test
    fun roteiro58_habitos_cicloCompleto() {
        // Ciclo de ponta a ponta: cancelar o diálogo não cria nada;
        // começar um de 7 mostra "0 de 7 dias" e o valor "ciclo
        // ativo" na linha; ciclo batido celebra e oferece o próximo;
        // ciclo vencido sem meta oferece tentar de novo.
        val today = LocalDate.now()
        fun ymd(offsetDays: Long): String = today.plusDays(offsetDays).toString()
        seedHabit("aud58-meditar", "Meditar", 0)
        seedHabit("aud58-correr", "Correr", 1)
        seedHabit("aud58-nadar", "Nadar", 2)
        runBlocking {
            // Correr: ciclo de 7 começando 6 dias atrás (janela
            // [hoje-6, hoje] num hábito diário) com check-in em todos
            // os dias — o último toggle marca completedAt no banco
            // (refreshCycleCompletion), que é o que a seção lê para
            // celebrar. Sem isso, progresso cheio sozinho não mostra
            // a celebração.
            deps.habits.startCycle("aud58-correr", 7, ymd(-6))
            for (offset in -6L..0L) {
                deps.checkins.toggle("aud58-correr", ymd(offset))
            }
            // Nadar: ciclo de 7 começando 10 dias atrás (janela
            // terminou 4 dias atrás), sem nenhum check-in = expirado.
            deps.habits.startCycle("aud58-nadar", 7, ymd(-10))
        }
        composeRule.onNodeWithTag("tab_HABITOS").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("Meditar") }

        // --- Meditar: cancelar não cria; começar cria de verdade ---
        openDetailsRow("aud58-meditar", "habit_row_ciclo_aud58-meditar")
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("Iniciar ciclo") }
        org.junit.Assert.assertTrue(nodesWith("sem ciclo ativo"))
        tapTextAtCenter("Iniciar ciclo")
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("Novo ciclo") }
        org.junit.Assert.assertTrue(
            nodesWith("Quantos dias de meta neste ciclo?", substring = true),
        )
        listOf("7", "21", "30", "66", "90").forEach { option ->
            org.junit.Assert.assertTrue("opção $option", nodesWith(option))
        }
        composeRule.onNodeWithText("Cancelar").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { !nodesWith("Novo ciclo") }
        org.junit.Assert.assertTrue(nodesWith("sem ciclo ativo"))
        org.junit.Assert.assertFalse(nodesWith("0 de 7 dias"))
        org.junit.Assert.assertEquals(
            0,
            runBlocking { deps.habits.cyclesFlow("aud58-meditar").first().size },
        )
        // Agora de verdade: opção 7 (o padrão do diálogo é 30).
        tapTextAtCenter("Iniciar ciclo")
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("Novo ciclo") }
        composeRule.onNodeWithText("7").performClick()
        composeRule.onNodeWithText("Começar ciclo").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("0 de 7 dias") }
        // Recolher e reabrir os detalhes: a linha resume "ciclo ativo".
        collapseDetails("aud58-meditar")
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWithTag("habit_row_ciclo_aud58-meditar")
        }
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWithTag("habit_details_aud58-meditar")
        }
        tapTagAtCenter("habit_details_aud58-meditar")
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("ciclo ativo") }
        tapTagAtCenter("habit_row_ciclo_aud58-meditar")
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("0 de 7 dias") }
        collapseDetails("aud58-meditar")

        // --- Correr: ciclo concluído celebra e começa o próximo ---
        openDetailsRow("aud58-correr", "habit_row_ciclo_aud58-correr")
        org.junit.Assert.assertTrue(nodesWith("🏆 1 ciclo concluído"))
        awaitTextReal("🎉 Ciclo concluído!")
        org.junit.Assert.assertTrue(
            nodesWith("Você completou o ciclo de 7 dias.", substring = true),
        )
        tapTextAtCenter("Começar próximo ciclo")
        // O ciclo novo começa hoje e o check-in de hoje (que fechou
        // o ciclo anterior) já conta dentro da janela nova:
        // cycleDoneDays conta os dias feitos entre startDate e
        // endDate, então nasce "1 de 7 dias", não "0 de 7 dias".
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("1 de 7 dias") }
        val correrCycles = runBlocking {
            deps.habits.cyclesFlow("aud58-correr").first()
        }
        org.junit.Assert.assertEquals(2, correrCycles.size)
        org.junit.Assert.assertTrue(correrCycles.first().completedAt != null)
        org.junit.Assert.assertEquals(today.toString(), correrCycles.last().startDate)
        org.junit.Assert.assertTrue(correrCycles.last().completedAt == null)
        collapseDetails("aud58-correr")

        // --- Nadar: ciclo expirado sem meta, tentar de novo ---
        openDetailsRow("aud58-nadar", "habit_row_ciclo_aud58-nadar")
        awaitTextReal("O ciclo terminou sem bater a meta.")
        tapTextAtCenter("Tentar de novo")
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("0 de 7 dias") }
        val nadarCycles = runBlocking {
            deps.habits.cyclesFlow("aud58-nadar").first()
        }
        org.junit.Assert.assertEquals(2, nadarCycles.size)
        org.junit.Assert.assertEquals(today.toString(), nadarCycles.last().startDate)
        org.junit.Assert.assertEquals(7, nadarCycles.last().targetDays)
        shot("100_habitos_ciclo_completo")
    }

    @Test
    fun roteiro59_habitos_lembretesNaAbaENaFolha() {
        // Lembretes nos dois lugares: diálogo da aba (adicionar,
        // duplicado não duplica, hora inválida avisa, remover,
        // cancelar mantém) e folha de criação (máscara, erro,
        // duplicado, remover chip, salvar grava a lista).
        seedHabit("aud59-meditar", "Meditar", 0)
        composeRule.onNodeWithTag("tab_HABITOS").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("Meditar") }
        openDetailsRow("aud59-meditar", "habit_row_lembretes_aud59-meditar")
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("sem lembrete") }
        tapTextAtCenter("Adicionar")
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("Lembretes do hábito")
        }
        fun addDialogTime(time: String) {
            composeRule.onNodeWithTag("habit_reminder_dialog_field")
                .performTextInput(time)
            tapTextNearTag("Adicionar", "habit_reminder_dialog_field")
        }
        addDialogTime("07:30")
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("07:30 ×") }
        addDialogTime("21:00")
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("21:00 ×") }
        // Duplicado: continua um chip só de cada horário.
        addDialogTime("07:30")
        org.junit.Assert.assertEquals(
            1,
            composeRule.onAllNodesWithText("07:30 ×")
                .fetchSemanticsNodes().size,
        )
        org.junit.Assert.assertEquals(
            1,
            composeRule.onAllNodesWithText("21:00 ×")
                .fetchSemanticsNodes().size,
        )
        // Hora inválida: erro visível (conserto da auditoria — antes
        // o toque morria em silêncio neste diálogo).
        addDialogTime("99:99")
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("Hora inválida — use HH:mm.")
        }
        composeRule.onNodeWithText("Hora inválida — use HH:mm.")
            .assertIsDisplayed()
        // Salvar grava o rascunho (o campo inválido não entra).
        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWith("Lembretes do hábito")
        }
        hideKeyboard()
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("07:30 · 21:00")
        }
        org.junit.Assert.assertEquals(
            listOf("07:30", "21:00"),
            runBlocking {
                deps.habits.habitRemindersFlow("aud59-meditar").first()
                    .map { it.time }.sorted()
            },
        )
        // Reabrir e remover um chip: sobra só o outro, na linha e no flow.
        tapTextAtCenter("Editar")
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("Lembretes do hábito")
        }
        composeRule.onNodeWithText("07:30 ×").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { !nodesWith("07:30 ×") }
        composeRule.onNodeWithText("Salvar").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWith("Lembretes do hábito")
        }
        hideKeyboard()
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWith("07:30 · 21:00") && nodesWith("21:00")
        }
        org.junit.Assert.assertEquals(
            listOf("21:00"),
            runBlocking {
                deps.habits.habitRemindersFlow("aud59-meditar").first()
                    .map { it.time }.sorted()
            },
        )
        // Cancelar mantém: remover no rascunho e cancelar não grava.
        tapTextAtCenter("Editar")
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("Lembretes do hábito")
        }
        composeRule.onNodeWithText("21:00 ×").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { !nodesWith("21:00 ×") }
        composeRule.onNodeWithText("Cancelar").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWith("Lembretes do hábito")
        }
        hideKeyboard()
        org.junit.Assert.assertTrue(nodesWith("21:00"))
        org.junit.Assert.assertEquals(
            listOf("21:00"),
            runBlocking {
                deps.habits.habitRemindersFlow("aud59-meditar").first()
                    .map { it.time }.sorted()
            },
        )

        // --- Folha de criação: máscara, erro, duplicado, remover ---
        composeRule.onNodeWithTag("fab_create").performClick()
        composeRule.onNodeWithTag("create_habit").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWithTag("habit_name_field")
        }
        composeRule.onNodeWithTag("habit_name_field").performTextInput("Ler")
        composeRule.onNodeWithTag("habit_form_mais_detalhes")
            .performScrollTo().performClick()
        composeRule.onNodeWithTag("habit_form_row_lembretes")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        // Máscara (domain/TimeInput.kt): primeiro dígito 3–9 é hora
        // de UM dígito — o buffer guarda no máximo 3 dígitos e
        // "9999" exibe "09:99" (o 4º dígito nem entra). Minuto 99
        // continua inválido, que é o que o erro abaixo prova.
        composeRule.onNodeWithTag("habit_reminder_time_field")
            .performScrollTo().performTextInput("9999")
        composeRule.waitUntil(timeoutMillis = 20000) {
            displayTextOf("habit_reminder_time_field") == "09:99"
        }
        composeRule.onNodeWithTag("habit_reminder_add").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("Hora inválida — use HH:mm (ex.: 07:30).")
        }
        composeRule.onNodeWithText("Hora inválida — use HH:mm (ex.: 07:30).")
            .performScrollTo().assertIsDisplayed()
        // Horário válido vira chip; duplicado continua um chip só.
        composeRule.onNodeWithTag("habit_reminder_time_field")
            .performTextReplacement("")
        composeRule.onNodeWithTag("habit_reminder_time_field")
            .performTextInput("0730")
        composeRule.waitUntil(timeoutMillis = 20000) {
            displayTextOf("habit_reminder_time_field") == "07:30"
        }
        composeRule.onNodeWithTag("habit_reminder_add").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("07:30 ×") }
        composeRule.onNodeWithTag("habit_reminder_time_field")
            .performTextInput("0730")
        composeRule.onNodeWithTag("habit_reminder_add").performClick()
        composeRule.waitForIdle()
        org.junit.Assert.assertEquals(
            1,
            composeRule.onAllNodesWithText("07:30 ×")
                .fetchSemanticsNodes().size,
        )
        // Tocar no chip remove; adicionar outro e salvar grava esse.
        composeRule.onNodeWithText("07:30 ×").performScrollTo().performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { !nodesWith("07:30 ×") }
        composeRule.onNodeWithTag("habit_reminder_time_field")
            .performScrollTo().performTextInput("0800")
        composeRule.waitUntil(timeoutMillis = 20000) {
            displayTextOf("habit_reminder_time_field") == "08:00"
        }
        composeRule.onNodeWithTag("habit_reminder_add").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("08:00 ×") }
        saveSheet()
        val ler = runBlocking {
            deps.habits.habitsFlow().first().first { it.name == "Ler" }
        }
        org.junit.Assert.assertEquals(
            listOf("08:00"),
            runBlocking {
                deps.habits.habitRemindersFlow(ler.id).first()
                    .map { it.time }.sorted()
            },
        )
        shot("101_habitos_lembretes_aba_e_folha")
    }

    @Test
    fun roteiro60_habitos_folhaFrequenciasEErrosDeQuantidade() {
        // Folha de hábito: X por semana esconde o descanso e o
        // stepper manda na meta; dias da semana sem nenhum dia
        // bloqueia; folga sáb/dom grava ignoreWeekdays; e cada erro
        // de quantidade (meta vazia/zero, passo zero/maior que a
        // meta/inválido) bloqueia o salvar até corrigir.
        composeRule.onNodeWithTag("fab_create").performClick()
        composeRule.onNodeWithTag("create_habit").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWithTag("habit_name_field")
        }
        composeRule.onNodeWithTag("habit_name_field")
            .performTextInput("Treinar")
        composeRule.onNodeWithTag("habit_form_row_frequencia")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("X por semana")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        // Meta semanal não tem dias de descanso: mesmo abrindo
        // Mais detalhes, a linha do descanso não existe.
        composeRule.onNodeWithTag("habit_form_mais_detalhes")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        org.junit.Assert.assertFalse(nodesWith("Dias de descanso"))
        org.junit.Assert.assertFalse(nodesWithTag("habit_form_row_descanso"))
        composeRule.onNodeWithTag("habit_form_mais_detalhes")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        org.junit.Assert.assertTrue(nodesWith("3x"))
        // O teclado do nome cobre a parte de baixo da folha: sem
        // fechar, o clique por coordenada no stepper cai nele.
        hideKeyboard()
        // Stepper: +/− são os textos ao lado do valor "Nx" (busca
        // pela linha do valor, não pelo texto solto na tela). O
        // performScrollTo traz o botão pra dentro da viewport da
        // folha antes do clique — composto não é visível.
        fun tapStepper(symbol: String, currentValue: String) {
            val valueY = composeRule.onNodeWithText(currentValue)
                .fetchSemanticsNode().boundsInRoot.center.y
            val candidates = composeRule.onAllNodesWithText(symbol)
            val nodes = candidates.fetchSemanticsNodes()
            val best = nodes.indices.minByOrNull { i ->
                kotlin.math.abs(nodes[i].boundsInRoot.center.y - valueY)
            } ?: error("stepper sem $symbol")
            candidates[best].performScrollTo().performClick()
            composeRule.waitForIdle()
        }
        tapStepper("+", "3x")
        org.junit.Assert.assertTrue(nodesWith("4x"))
        tapStepper("+", "4x")
        org.junit.Assert.assertTrue(nodesWith("5x"))
        tapStepper("−", "5x")
        org.junit.Assert.assertTrue(nodesWith("4x"))
        saveSheet()
        composeRule.onNodeWithTag("tab_HABITOS").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("4x por semana", substring = true)
        }
        val treinar = runBlocking { deps.habits.habitsFlow().first().single() }
        org.junit.Assert.assertEquals(
            FrequencyType.WEEKLY_X, treinar.frequencyType,
        )
        org.junit.Assert.assertEquals(4, treinar.weeklyTarget)

        // --- Editar: dias da semana, nenhum dia bloqueia ---
        openHabitMenu(treinar.id)
        composeRule.onNodeWithTag("habit_edit_" + treinar.id).performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("Editar hábito")
        }
        composeRule.onNodeWithTag("habit_form_row_frequencia")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Dias da semana")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        // O título da linha do descanso identifica a fileira da
        // frequência (acima dele); as letras do descanso só compõem
        // quando a linha dele expande.
        composeRule.onNodeWithTag("habit_form_mais_detalhes")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        // Nasce com todos os dias marcados (daysOfWeek vazio vira
        // 1..7 na folha): desmarcar os 7 da frequência. Ordem dom..sáb.
        for (index in 0..6) {
            tapDayLetter(rowIndex = 0, indexInRow = index, expectedRows = 1)
        }
        assertSheetErrorVisible("Escolha pelo menos um dia")
        tapSaveExpectBlocked()
        // Marcar seg/qua/sex (índices 1/3/5 na ordem dom..sáb).
        tapDayLetter(rowIndex = 0, indexInRow = 1, expectedRows = 1)
        tapDayLetter(rowIndex = 0, indexInRow = 3, expectedRows = 1)
        tapDayLetter(rowIndex = 0, indexInRow = 5, expectedRows = 1)
        org.junit.Assert.assertFalse(
            nodesWith("Escolha pelo menos um dia", substring = true),
        )
        saveSheet()
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("Seg, qua, sex", substring = true)
        }
        val treinarDias = runBlocking { deps.habits.getById(treinar.id) }
        org.junit.Assert.assertEquals(
            FrequencyType.DAYS_OF_WEEK, treinarDias?.frequencyType,
        )
        org.junit.Assert.assertEquals(
            listOf(2, 4, 6), treinarDias?.daysOfWeek,
        )

        // --- Editar: todo dia com folga sáb/dom ---
        openHabitMenu(treinar.id)
        composeRule.onNodeWithTag("habit_edit_" + treinar.id).performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("Editar hábito")
        }
        composeRule.onNodeWithTag("habit_form_row_frequencia")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Todo dia")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("habit_form_mais_detalhes")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("habit_form_row_descanso")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        // Só resta a fileira do descanso (ordem ISO seg..dom):
        // sáb = índice 5, dom = índice 6.
        tapDayLetter(rowIndex = 0, indexInRow = 5, expectedRows = 1, restRow = true)
        tapDayLetter(rowIndex = 0, indexInRow = 6, expectedRows = 1, restRow = true)
        saveSheet()
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("folga sáb, dom", substring = true)
        }
        val treinarFolga = runBlocking { deps.habits.getById(treinar.id) }
        org.junit.Assert.assertEquals(
            FrequencyType.DAILY, treinarFolga?.frequencyType,
        )
        org.junit.Assert.assertEquals(
            setOf(6, 7), treinarFolga?.ignoreWeekdays,
        )

        // --- Quantidade: cada erro bloqueia até corrigir ---
        composeRule.onNodeWithTag("fab_create").performClick()
        composeRule.onNodeWithTag("create_habit").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWithTag("habit_name_field")
        }
        composeRule.onNodeWithTag("habit_name_field")
            .performTextInput("Beber água")
        composeRule.onNodeWithTag("habit_form_row_tipo_meta")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Quantidade")
            .performScrollTo().performClick()
        composeRule.waitForIdle()
        // Meta vazia.
        composeRule.onNodeWithTag("habit_target_field")
            .performScrollTo().performTextReplacement("")
        assertSheetErrorVisible("Informe a meta")
        tapSaveExpectBlocked()
        // Meta zero.
        composeRule.onNodeWithTag("habit_target_field")
            .performScrollTo().performTextReplacement("0")
        assertSheetErrorVisible("A meta precisa ser maior que zero.")
        tapSaveExpectBlocked()
        // Passo zero (meta válida de novo).
        composeRule.onNodeWithTag("habit_target_field")
            .performScrollTo().performTextReplacement("8")
        setFieldByLabel("Passo", "0")
        assertSheetErrorVisible("O passo precisa ser maior que zero.")
        tapSaveExpectBlocked()
        // Passo maior que a meta (a meta continua 8: o bloqueio
        // anterior não pode ter mexido nela).
        org.junit.Assert.assertEquals(
            "8", displayTextOf("habit_target_field"),
        )
        setFieldByLabel("Passo", "9")
        assertSheetErrorVisible("O passo não pode ser maior que a meta")
        tapSaveExpectBlocked()
        // Passo inválido: o filtro do campo aceita "1.2.3" (só
        // limita a 5 caracteres) mas não parseia — erro visível
        // (conserto da auditoria; antes salvava 1 em silêncio).
        setFieldByLabel("Passo", "1.2.3")
        assertSheetErrorVisible("Informe o passo")
        tapSaveExpectBlocked()
        // Corrigido: meta 8, unidade km, passo 0,5 salva.
        setFieldByLabel("Passo", "0,5")
        setFieldByLabel("Unidade", "km")
        org.junit.Assert.assertFalse(
            nodesWith("Informe o passo", substring = true),
        )
        org.junit.Assert.assertFalse(
            nodesWith("passo não pode ser maior", substring = true),
        )
        saveSheet()
        val beber = runBlocking {
            deps.habits.habitsFlow().first().first { it.name == "Beber água" }
        }
        org.junit.Assert.assertEquals(GoalType.QUANTITY, beber.goalType)
        org.junit.Assert.assertEquals(8.0, beber.targetQuantity, 0.0)
        org.junit.Assert.assertEquals("km", beber.quantityUnit)
        org.junit.Assert.assertEquals(0.5, beber.quantityStep, 0.0)
        // Cartão mostra "0 de 8 km" e o + soma o passo (0,5).
        awaitTextReal("0 de 8 km")
        tapTagAtCenter("habit_qty_inc_" + beber.id)
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("0,5 de 8 km")
        }
        shot("102_habitos_folha_frequencias_e_quantidade")
    }

    @Test
    fun roteiro61_habitos_tetoPausadoContaArquivadoNao() {
        // Teto do grátis (5): pausado continua contando, arquivado
        // libera a vaga. Restaurar no teto abre o convite Pro
        // (recomendação aprovada 2026-12-12 — antes furava p/ 6).
        for (i in 1..5) {
            seedHabit("aud61-h$i", "Hábito $i", i - 1)
        }
        composeRule.onNodeWithTag("tab_HABITOS").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith("Hábito 1") }

        // Com 5 cartões o fim da LazyColumn (criar/arquivados) nasce
        // fora da composição: os swipes curtos do tapTagAtCenter não
        // vencem a lista e ele desiste sem nó. Rolar com gestos
        // grandes até a tag compor; quem posiciona na zona segura
        // de toque continua sendo o tapTagAtCenter.
        fun tapEndOfListTag(tag: String) {
            var tries = 0
            while (!nodesWithTag(tag) && tries < 12) {
                device.swipe(160, 500, 160, 200, 15)
                composeRule.waitForIdle()
                tries++
            }
            composeRule.waitUntil(timeoutMillis = 20000) { nodesWithTag(tag) }
            tapTagAtCenter(tag)
        }

        fun tapCreateExpectPaywall() {
            tapEndOfListTag("habits_create")
            composeRule.waitUntil(timeoutMillis = 20000) {
                nodesWithTag("paywall_list")
            }
            org.junit.Assert.assertFalse(nodesWithTag("habit_name_field"))
            composeRule.onNodeWithContentDescription("Voltar").performClick()
            composeRule.waitUntil(timeoutMillis = 20000) {
                !nodesWithTag("paywall_list")
            }
            composeRule.waitForIdle()
        }

        fun scrollHabitsToTop(anchorText: String) {
            var tries = 0
            while (!nodesWith(anchorText) && tries < 10) {
                device.swipe(160, 300, 160, 520, 12)
                composeRule.waitForIdle()
                tries++
            }
            composeRule.waitUntil(timeoutMillis = 20000) {
                nodesWith(anchorText)
            }
        }

        // No teto: criar abre o paywall, não a folha.
        tapCreateExpectPaywall()

        // Pausado conta: pausar o Hábito 1 não libera vaga.
        scrollHabitsToTop("Hábito 1")
        openHabitMenu("aud61-h1")
        composeRule.onNodeWithTag("habit_pause_aud61-h1").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWith("Em pausa — sequência protegida.")
        }
        org.junit.Assert.assertTrue(
            runBlocking { deps.habits.getById("aud61-h1")?.paused == true },
        )
        tapCreateExpectPaywall()

        // Arquivado não conta: arquivar o Hábito 2 abre a folha.
        scrollHabitsToTop("Hábito 2")
        openHabitMenu("aud61-h2")
        composeRule.onNodeWithTag("habit_archive_aud61-h2").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking { deps.habits.archivedFlow().first().size == 1 }
        }
        tapEndOfListTag("habits_create")
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWithTag("habit_name_field")
        }
        composeRule.onNodeWithTag("habit_name_field")
            .performTextInput("Hábito 6")
        saveSheet()
        org.junit.Assert.assertEquals(
            5,
            runBlocking { deps.habits.habitsFlow().first().size },
        )
        // De volta a 5 contáveis: paywall de novo.
        tapCreateExpectPaywall()

        // Restaurar no teto: abre o convite Pro e o arquivado FICA
        // arquivado (total segue 5). Toggle e "Restaurar" moram no
        // mesmo fim de lista: mesma rolagem até compor.
        tapEndOfListTag("habits_archived_toggle")
        tapEndOfListTag("habit_unarchive_aud61-h2")
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWithTag("paywall_list")
        }
        org.junit.Assert.assertEquals(
            5,
            runBlocking { deps.habits.habitsFlow().first().size },
        )
        org.junit.Assert.assertEquals(
            1,
            runBlocking { deps.habits.archivedFlow().first().size },
        )
        composeRule.onNodeWithContentDescription("Voltar").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWithTag("paywall_list")
        }
        composeRule.waitForIdle()

        // Com vaga (arquivar outro), restaurar volta a funcionar.
        scrollHabitsToTop("Hábito 3")
        openHabitMenu("aud61-h3")
        composeRule.onNodeWithTag("habit_archive_aud61-h3").performClick()
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking { deps.habits.archivedFlow().first().size == 2 }
        }
        tapEndOfListTag("habit_unarchive_aud61-h2")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking { deps.habits.habitsFlow().first().size == 5 }
        }
        org.junit.Assert.assertEquals(
            1,
            runBlocking { deps.habits.archivedFlow().first().size },
        )
        scrollHabitsToTop("Hábito 2")
        org.junit.Assert.assertTrue(nodesWith("Hábito 2"))
        shot("103_habitos_teto_pausado_e_arquivado")
    }
}
