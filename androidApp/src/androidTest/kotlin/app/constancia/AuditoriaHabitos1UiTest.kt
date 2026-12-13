package app.constancia

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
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
import app.constancia.model.CheckinStatus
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

/**
 * Auditoria funcional 2026-12-11 — aba Hábitos, parte 1 (roteiros
 * 54–57): estado vazio + criar/cancelar pela aba, check/quantidade
 * com teto e piso, menu (pausar/arquivar/excluir) e pular + diário
 * do hábito. Mesmo setup/helpers do ConstanciaUiTest (banco zerado,
 * onboarding feito, edge-to-edge); asserções são gesto → resultado
 * visível e/ou estado via deps, nunca só "o botão existe".
 */
@RunWith(AndroidJUnit4::class)
class AuditoriaHabitos1UiTest {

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

    private fun waitText(text: String) {
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWith(text) }
    }

    private fun waitTag(tag: String) {
        composeRule.waitUntil(timeoutMillis = 20000) { nodesWithTag(tag) }
    }

    /** Espera uma condição de estado via deps (escrita assíncrona). */
    private fun waitDeps(cond: () -> Boolean) {
        var tries = 0
        while (!cond() && tries < 40) {
            Thread.sleep(200)
            composeRule.waitForIdle()
            tries++
        }
        org.junit.Assert.assertTrue(cond())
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

    /** Volta a lista de hábitos ao topo com gestos reais. */
    private fun scrollHabitsToTop() {
        repeat(5) {
            device.swipe(160, 220, 160, 500, 12)
            composeRule.waitForIdle()
        }
    }

    /**
     * Clica (semântica) no contêiner clicável cujo descendente é o
     * texto dado — folha/diálogo: o "Cancelar" da folha, o "Salvar"
     * e o "Excluir" do diálogo e a caixinha do emoji são Box/botão
     * clicável com o texto como filho. Árvore não mesclada: o
     * "Excluir" da linha de arquivados é o próprio Text clicável
     * (sem descendente), então NÃO casa aqui — só o do diálogo casa.
     * Semântica em vez de coordenada: teclado aberto e dobra da
     * folha não engolem o toque.
     */
    private fun clickBoxWithText(text: String) {
        composeRule.onNode(
            hasClickAction() and hasAnyDescendant(hasText(text)),
            useUnmergedTree = true,
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    /** Como clickBoxWithText, para o ícone da folha (contentDescription = chave). */
    private fun clickBoxWithDesc(desc: String) {
        composeRule.onNode(
            hasClickAction() and hasAnyDescendant(hasContentDescription(desc)),
            useUnmergedTree = true,
        ).performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
    }

    /** Fecha o snackbar (X) e espera ele sair da árvore. */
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

    /** Clique de semântica num nó por tag (menu suspenso, folha). */
    private fun clickTagSemantics(tag: String) {
        composeRule.onNodeWithTag(tag)
            .performSemanticsAction(SemanticsActions.OnClick)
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

    /** Hábito de semeadura no padrão do roteiro53. */
    private fun seedHabit(
        id: String,
        name: String,
        sortOrder: Int,
        goalType: GoalType = GoalType.BINARY,
        targetQuantity: Double = 1.0,
        quantityUnit: String = "",
        quantityStep: Double = 1.0,
    ) = Habit(
        id = id,
        name = name,
        icon = "check",
        color = 0L,
        goalType = goalType,
        targetQuantity = targetQuantity,
        quantityUnit = quantityUnit,
        frequencyType = FrequencyType.DAILY,
        daysOfWeek = emptyList(),
        weeklyTarget = 3,
        session = Session.MANHA,
        reminderEnabled = false,
        reminderTime = "",
        paused = false,
        createdAt = "2026-01-01T12:00:00Z",
        sortOrder = sortOrder,
        quantityStep = quantityStep,
    )

    @Test
    fun roteiro54_habitos_vazioCriarPelaAbaECancelarFolha() {
        // Sem semear nada: a aba nasce no estado vazio, com a faixa
        // zerada e o cabeçalho da seção.
        composeRule.onNodeWithTag("tab_HABITOS").performClick()
        waitText("Nenhum hábito ainda. Toque no botão + para criar o primeiro.")
        org.junit.Assert.assertTrue(nodesWith("0 dias"))
        org.junit.Assert.assertTrue(nodesWith("0 hábitos ativos"))
        org.junit.Assert.assertTrue(nodesWith("Seus hábitos"))
        org.junit.Assert.assertTrue(nodesWith("0 ativos"))

        // Criar pela própria aba: salvar sem nome não fecha nem cria
        // (o CTA nasce desabilitado com o nome em branco).
        tapTagAtCenter("habits_create")
        waitTag("habit_name_field")
        composeRule.onNodeWithTag("habit_save").performClick()
        composeRule.waitForIdle()
        Thread.sleep(600)
        org.junit.Assert.assertTrue(nodesWithTag("habit_name_field"))
        org.junit.Assert.assertTrue(
            runBlocking { deps.habits.habitsFlow().first().isEmpty() },
        )

        // Digitar e cancelar: a folha fecha e nada é criado.
        composeRule.onNodeWithTag("habit_name_field")
            .performScrollTo().performTextInput("Rascunho")
        clickBoxWithText("Cancelar")
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWithTag("habit_name_field")
        }
        org.junit.Assert.assertTrue(
            runBlocking { deps.habits.habitsFlow().first().isEmpty() },
        )
        org.junit.Assert.assertFalse(nodesWith("Rascunho"))

        // Reabrir e criar de verdade, escolhendo ícone, cor, sessão
        // e os dois switches de integração (padrão: desligados).
        tapTagAtCenter("habits_create")
        waitTag("habit_name_field")
        composeRule.onNodeWithTag("habit_name_field").performTextInput("Ler")
        // Linhas: sessão é linha essencial; ícone/cor e integração
        // moram em Mais detalhes, cada um na sua linha.
        clickTagSemantics("habit_form_row_sessao")
        clickTagSemantics("session_opt_2")
        clickTagSemantics("habit_form_mais_detalhes")
        clickTagSemantics("habit_form_row_icone_cor")
        clickBoxWithDesc("book")
        clickTagSemantics("habit_color_2")
        clickTagSemantics("habit_form_row_integracao")
        // Os switches não têm tag e o texto ao lado não é clicável:
        // são os únicos toggleables da tela, na ordem da folha
        // (Hoje, depois calendário do diário).
        val switches = composeRule.onAllNodes(isToggleable())
        org.junit.Assert.assertEquals(
            2, switches.fetchSemanticsNodes().size,
        )
        switches[0].performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        switches[1].performSemanticsAction(SemanticsActions.OnClick)
        composeRule.waitForIdle()
        clickTagSemantics("habit_save")
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWithTag("habit_name_field")
        }

        // Cartão na aba, com a sessão da noite no subtítulo e a
        // faixa/cabeçalho contando 1 ativo.
        scrollHabitsToTop()
        waitText("Ler")
        org.junit.Assert.assertTrue(nodesWith("Todo dia · sessão da noite"))
        org.junit.Assert.assertTrue(nodesWith("1 hábito ativo"))
        org.junit.Assert.assertTrue(nodesWith("1 ativo"))
        org.junit.Assert.assertFalse(
            nodesWith("Nenhum hábito ainda. Toque no botão + para criar o primeiro."),
        )

        // O que foi escolhido na folha é o que ficou gravado:
        // ícone book, cor da posição 2 da paleta (não a padrão),
        // sessão NOITE e os dois opt-ins ligados.
        val saved = runBlocking { deps.habits.habitsFlow().first() }
        org.junit.Assert.assertEquals(1, saved.size)
        val ler = saved[0]
        org.junit.Assert.assertEquals("Ler", ler.name)
        org.junit.Assert.assertEquals("book", ler.icon)
        org.junit.Assert.assertEquals(0xFFD97706L, ler.color)
        org.junit.Assert.assertEquals(Session.NOITE, ler.session)
        org.junit.Assert.assertTrue(ler.showInToday)
        org.junit.Assert.assertTrue(ler.showInCalendar)
        shot("96_habitos_vazio_criar")
    }

    @Test
    fun roteiro55_habitos_checkQuantidadeETetoNaAba() {
        val todayYmd = java.time.LocalDate.now().toString()
        runBlocking {
            deps.habits.save(seedHabit("aud55-meditar", "Meditar", 0))
            deps.habits.save(
                seedHabit(
                    "aud55-agua", "Beber água", 1,
                    goalType = GoalType.QUANTITY,
                    targetQuantity = 8.0,
                    quantityUnit = "copos",
                    quantityStep = 2.0,
                ),
            )
        }
        composeRule.onNodeWithTag("tab_HABITOS").performClick()
        waitText("Meditar")

        // Binário: tocar o círculo marca (sequência de 1 dia e
        // check-in gravado); tocar de novo desmarca e apaga.
        tapTagAtCenter("habit_check_aud55-meditar")
        waitText("1 dia de sequência")
        org.junit.Assert.assertTrue(
            runBlocking { deps.checkins.get("aud55-meditar", todayYmd) != null },
        )
        tapTagAtCenter("habit_check_aud55-meditar")
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWith("1 dia de sequência")
        }
        org.junit.Assert.assertTrue(
            runBlocking { deps.checkins.get("aud55-meditar", todayYmd) == null },
        )

        // Quantidade, passo 2: sobe de 2 em 2, desce, bate o teto
        // e o toque extra no teto não passa de 8.
        tapTagAtCenter("habit_qty_inc_aud55-agua")
        tapTagAtCenter("habit_qty_inc_aud55-agua")
        waitText("4 de 8 copos")
        tapTagAtCenter("habit_qty_dec_aud55-agua")
        waitText("2 de 8 copos")
        tapTagAtCenter("habit_qty_inc_aud55-agua")
        tapTagAtCenter("habit_qty_inc_aud55-agua")
        tapTagAtCenter("habit_qty_inc_aud55-agua")
        waitText("8 de 8 copos")
        tapTagAtCenter("habit_qty_inc_aud55-agua")
        composeRule.waitForIdle()
        Thread.sleep(600)
        org.junit.Assert.assertTrue(nodesWith("8 de 8 copos"))
        org.junit.Assert.assertEquals(
            8.0,
            runBlocking { deps.checkins.get("aud55-agua", todayYmd) }!!.quantity,
            0.001,
        )

        // Desce até o piso: 8 → 6 → 4 → 2 → 0, e o toque extra no
        // piso não sai do zero. Descer ATÉ zero apaga o registro
        // (conserto da auditoria: nada de "feito de zero" gravado).
        repeat(4) { tapTagAtCenter("habit_qty_dec_aud55-agua") }
        waitText("0 de 8 copos")
        org.junit.Assert.assertTrue(
            runBlocking { deps.checkins.get("aud55-agua", todayYmd) == null },
        )
        tapTagAtCenter("habit_qty_dec_aud55-agua")
        composeRule.waitForIdle()
        Thread.sleep(600)
        org.junit.Assert.assertTrue(nodesWith("0 de 8 copos"))

        // Círculo com parcial completa a meta; de novo, limpa o dia
        // inteiro (check-in removido, não só zerado).
        tapTagAtCenter("habit_qty_inc_aud55-agua")
        waitText("2 de 8 copos")
        tapTagAtCenter("habit_check_aud55-agua")
        waitText("8 de 8 copos")
        tapTagAtCenter("habit_check_aud55-agua")
        waitText("0 de 8 copos")
        org.junit.Assert.assertTrue(
            runBlocking { deps.checkins.get("aud55-agua", todayYmd) == null },
        )

        // Conserto da auditoria: "−" no piso, sem registro do dia,
        // NÃO cria check-in feito-de-zero.
        tapTagAtCenter("habit_qty_dec_aud55-agua")
        composeRule.waitForIdle()
        Thread.sleep(600)
        org.junit.Assert.assertTrue(nodesWith("0 de 8 copos"))
        org.junit.Assert.assertTrue(
            runBlocking { deps.checkins.get("aud55-agua", todayYmd) == null },
        )

        // E também não apaga o pulo do dia: pula via deps, recompõe
        // trocando de aba e volta, toca "−" no piso — segue pulado.
        runBlocking { deps.checkins.skip("aud55-agua", todayYmd) }
        composeRule.onNodeWithTag("tab_HOJE").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("tab_HABITOS").performClick()
        composeRule.waitForIdle()
        tapTagAtCenter("habit_qty_dec_aud55-agua")
        composeRule.waitForIdle()
        Thread.sleep(600)
        org.junit.Assert.assertTrue(nodesWith("0 de 8 copos"))
        org.junit.Assert.assertEquals(
            CheckinStatus.SKIPPED,
            runBlocking { deps.checkins.get("aud55-agua", todayYmd) }!!.status,
        )
        shot("97_habitos_check_quantidade")
    }

    @Test
    fun roteiro56_habitos_menuPausarArquivarExcluir() {
        runBlocking {
            deps.habits.save(seedHabit("aud56-correr", "Correr", 0))
            deps.habits.save(seedHabit("aud56-nadar", "Nadar", 1))
        }
        composeRule.onNodeWithTag("tab_HABITOS").performClick()
        waitText("Correr")
        org.junit.Assert.assertTrue(nodesWith("2 hábitos ativos"))

        // Pausar pelo menu: some o círculo, entra o aviso de pausa
        // e a faixa de ativos cai para 1.
        tapTagAtCenter("habit_menu_aud56-correr")
        waitTag("habit_pause_aud56-correr")
        clickTagSemantics("habit_pause_aud56-correr")
        waitText("Em pausa — sequência protegida.")
        org.junit.Assert.assertFalse(nodesWithTag("habit_check_aud56-correr"))
        org.junit.Assert.assertTrue(nodesWith("1 hábito ativo"))
        org.junit.Assert.assertTrue(
            runBlocking { deps.habits.getById("aud56-correr")!!.paused },
        )

        // Retomar pelo mesmo item do menu: círculo e contagem voltam.
        tapTagAtCenter("habit_menu_aud56-correr")
        waitTag("habit_pause_aud56-correr")
        clickTagSemantics("habit_pause_aud56-correr")
        composeRule.waitUntil(timeoutMillis = 20000) {
            nodesWithTag("habit_check_aud56-correr")
        }
        org.junit.Assert.assertFalse(nodesWith("Em pausa — sequência protegida."))
        org.junit.Assert.assertTrue(nodesWith("2 hábitos ativos"))

        // Arquivar Nadar: cartão some e nasce a seção recolhida.
        tapTagAtCenter("habit_menu_aud56-nadar")
        waitTag("habit_archive_aud56-nadar")
        clickTagSemantics("habit_archive_aud56-nadar")
        awaitTextReal("Arquivados (1)")
        org.junit.Assert.assertFalse(nodesWith("Nadar"))
        org.junit.Assert.assertEquals(
            1,
            runBlocking { deps.habits.archivedFlow().first().size },
        )

        // Expandir e restaurar: cartão volta, seção some.
        tapTagAtCenter("habits_archived_toggle")
        waitText("Restaurar")
        tapTagAtCenter("habit_unarchive_aud56-nadar")
        waitDeps { runBlocking { deps.habits.archivedFlow().first().isEmpty() } }
        scrollHabitsToTop()
        waitText("Nadar")
        org.junit.Assert.assertTrue(nodesWith("2 hábitos ativos"))
        awaitTextReal("Criar novo hábito")
        org.junit.Assert.assertFalse(nodesWith("Arquivados", substring = true))
        scrollHabitsToTop()

        // Excluir pelo menu (2026-12-12): imediato + Desfazer, sem
        // diálogo. Desfazer traz o cartão e o hábito de volta.
        tapTagAtCenter("habit_menu_aud56-nadar")
        waitTag("habit_delete_aud56-nadar")
        clickTagSemantics("habit_delete_aud56-nadar")
        waitText("Hábito excluído")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking { deps.habits.getById("aud56-nadar") == null }
        }
        clickBoxWithText("Desfazer")
        composeRule.waitUntil(timeoutMillis = 20000) {
            runBlocking { deps.habits.getById("aud56-nadar") != null }
        }
        scrollHabitsToTop()
        waitText("Nadar")

        // Repetir sem desfazer: cartão some e o hábito é apagado.
        tapTagAtCenter("habit_menu_aud56-nadar")
        waitTag("habit_delete_aud56-nadar")
        clickTagSemantics("habit_delete_aud56-nadar")
        waitText("Hábito excluído")
        composeRule.waitUntil(timeoutMillis = 20000) { !nodesWith("Nadar") }
        org.junit.Assert.assertTrue(
            runBlocking { deps.habits.getById("aud56-nadar") == null },
        )
        dismissSnackbar()
        scrollHabitsToTop()
        waitText("Correr")
        org.junit.Assert.assertTrue(nodesWith("1 hábito ativo"))

        // Excluir um arquivado: arquiva Correr (a seção já ficou
        // expandida da vez anterior), exclui pela linha da seção —
        // imediato + Desfazer, sem diálogo (2026-12-12).
        tapTagAtCenter("habit_menu_aud56-correr")
        waitTag("habit_archive_aud56-correr")
        clickTagSemantics("habit_archive_aud56-correr")
        awaitTextReal("Arquivados (1)")
        tapTagAtCenter("habit_delete_archived_aud56-correr")
        waitText("Hábito excluído")
        composeRule.waitUntil(timeoutMillis = 20000) {
            !nodesWith("Arquivados", substring = true)
        }
        org.junit.Assert.assertTrue(
            runBlocking { deps.habits.getById("aud56-correr") == null },
        )
        org.junit.Assert.assertTrue(
            runBlocking { deps.habits.archivedFlow().first().isEmpty() },
        )
        scrollHabitsToTop()
        waitText("Nenhum hábito ainda. Toque no botão + para criar o primeiro.")
        org.junit.Assert.assertTrue(nodesWith("0 hábitos ativos"))
        shot("98_habitos_menu_pausar_arquivar_excluir")
    }

    @Test
    fun roteiro57_habitos_pularEDiarioDoHabito() {
        val today = java.time.LocalDate.now()
        val todayYmd = today.toString()
        runBlocking {
            deps.habits.save(seedHabit("aud57-meditar", "Meditar", 0))
            // Recentes: 4 notas passadas; a seção mostra só as 3
            // mais novas (ordenadas por data desc, take(3)).
            deps.checkins.saveRecord(
                "aud57-meditar", today.minusDays(1).toString(),
                "nota-recente-1", null,
            )
            deps.checkins.saveRecord(
                "aud57-meditar", today.minusDays(2).toString(),
                "nota-recente-2", null,
            )
            deps.checkins.saveRecord(
                "aud57-meditar", today.minusDays(3).toString(),
                "nota-recente-3", null,
            )
            deps.checkins.saveRecord(
                "aud57-meditar", today.minusDays(4).toString(),
                "nota-recente-4", null,
            )
        }
        composeRule.onNodeWithTag("tab_HABITOS").performClick()
        waitText("Meditar")

        // Pular hoje pelos detalhes: vira "Pulado hoje" com o
        // registro SKIPPED gravado; Desfazer volta tudo.
        tapTagAtCenter("habit_details_aud57-meditar")
        waitText("Pular hoje")
        tapTextAtCenter("Pular hoje")
        waitText("Pulado hoje")
        org.junit.Assert.assertEquals(
            CheckinStatus.SKIPPED,
            runBlocking { deps.checkins.get("aud57-meditar", todayYmd) }!!.status,
        )
        tapTextAtCenter("Desfazer")
        waitText("Pular hoje")
        org.junit.Assert.assertFalse(nodesWith("Pulado hoje"))
        org.junit.Assert.assertTrue(
            runBlocking { deps.checkins.get("aud57-meditar", todayYmd) == null },
        )

        // Diário: anotar hoje com texto + emoji; a nota aparece no
        // cartão, o valor da linha vira "nota de hoje" e o registro
        // fica gravado.
        tapTagAtCenter("habit_row_diario_aud57-meditar")
        waitText("Anotar hoje")
        org.junit.Assert.assertTrue(nodesWith("nenhuma nota hoje"))
        tapTextAtCenter("Anotar hoje")
        waitText("Como foi hoje?")
        composeRule.onNode(hasSetTextAction(), useUnmergedTree = true)
            .performTextInput("foi leve")
        clickBoxWithText("🧘")
        clickBoxWithText("Salvar")
        waitText("Editar nota")
        org.junit.Assert.assertTrue(nodesWith("foi leve"))
        org.junit.Assert.assertTrue(nodesWith("nota de hoje"))
        val record = runBlocking {
            deps.checkins.recordFor("aud57-meditar", todayYmd)
        }
        org.junit.Assert.assertTrue(record != null)
        org.junit.Assert.assertEquals("foi leve", record!!.content)
        org.junit.Assert.assertEquals("🧘", record.emoji)

        // Editar: o campo abre pré-preenchido; trocar o texto
        // atualiza o MESMO registro (1 só para hoje).
        tapTextAtCenter("Editar nota")
        waitText("Como foi hoje?")
        val prefilled = composeRule
            .onNode(hasSetTextAction(), useUnmergedTree = true)
            .fetchSemanticsNode()
            .config[androidx.compose.ui.semantics.SemanticsProperties.EditableText]
            .text
        org.junit.Assert.assertEquals("foi leve", prefilled)
        composeRule.onNode(hasSetTextAction(), useUnmergedTree = true)
            .performTextReplacement("foi ótimo")
        clickBoxWithText("Salvar")
        waitText("foi ótimo")
        org.junit.Assert.assertEquals(
            "foi ótimo",
            runBlocking {
                deps.checkins.recordFor("aud57-meditar", todayYmd)
            }!!.content,
        )
        org.junit.Assert.assertEquals(
            1,
            runBlocking {
                deps.checkins.allRecordsFlow().first()
                    .count { it.habitId == "aud57-meditar" && it.date == todayYmd }
            },
        )

        // Limpar (conserto da auditoria): apagar texto E desmarcar
        // o emoji apaga o registro — a ação volta a "Anotar hoje",
        // sem registro fantasma.
        tapTextAtCenter("Editar nota")
        waitText("Como foi hoje?")
        composeRule.onNode(hasSetTextAction(), useUnmergedTree = true)
            .performTextReplacement("")
        clickBoxWithText("🧘")
        clickBoxWithText("Salvar")
        waitText("Anotar hoje")
        org.junit.Assert.assertTrue(nodesWith("nenhuma nota hoje"))
        org.junit.Assert.assertFalse(nodesWith("foi ótimo"))
        org.junit.Assert.assertTrue(
            runBlocking {
                deps.checkins.recordFor("aud57-meditar", todayYmd) == null
            },
        )

        // Recentes: só as 3 mais novas aparecem na seção expandida;
        // a 4ª (mais antiga) fica de fora.
        org.junit.Assert.assertTrue(nodesWith("nota-recente-1", substring = true))
        org.junit.Assert.assertTrue(nodesWith("nota-recente-2", substring = true))
        org.junit.Assert.assertTrue(nodesWith("nota-recente-3", substring = true))
        org.junit.Assert.assertFalse(nodesWith("nota-recente-4", substring = true))
        shot("99_habitos_pular_diario")
    }
}
