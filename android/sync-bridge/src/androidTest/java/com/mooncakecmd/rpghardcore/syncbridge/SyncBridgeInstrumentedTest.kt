package com.mooncakecmd.rpghardcore.syncbridge

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.mooncakecmd.rpghardcore.syncbridge.model.ItemComTimestamp
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/**
 * PoC da Fase 2 (ver plano §4): prova a corrente mecânica inteira da ponte Kotlin↔JS numa WebView
 * real, rodando em instrumentação de verdade (não um teste de unidade simulado) --
 * WebViewAssetLoader servindo o módulo ES, evaluateJavascript + addJavascriptInterface pro
 * resultado assíncrono voltar, JSON nos dois sentidos.
 */
@RunWith(AndroidJUnit4::class)
class SyncBridgeInstrumentedTest {

    @Test
    fun pocMerge_rodaMergerPorChaveMaisRecenteDeVerdade() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bridge = SyncBridge(context)

        // Uma chave com timestamps conflitantes (o lado "b"/local deve vencer, por ter
        // atualizadoEm maior) e uma chave exclusiva de cada lado (as duas devem sobreviver) --
        // exercita a MESMA lógica de mergerPorChaveMaisRecente usada pelo site, não uma cópia.
        val a = mapOf(
            "x" to ItemComTimestamp(valor = "remoto-antigo", atualizadoEm = 10L),
            "y" to ItemComTimestamp(valor = "só-no-remoto", atualizadoEm = 5L)
        )
        val b = mapOf(
            "x" to ItemComTimestamp(valor = "local-novo", atualizadoEm = 20L),
            "z" to ItemComTimestamp(valor = "só-no-local", atualizadoEm = 1L)
        )

        val resultado = bridge.pocMerge(a, b)

        assertEquals("local-novo", resultado["x"]?.valor)
        assertEquals("só-no-remoto", resultado["y"]?.valor)
        assertEquals("só-no-local", resultado["z"]?.valor)
    }

    @Test
    fun checarImportTeleproto_moduloEsmCarregaDentroDaWebView() = runBlocking {
        // Isola o maior risco técnico do plano (§6): import() dinâmico de um bundle ESM de ~1.5MB
        // com polyfill de Buffer, servido via WebViewAssetLoader -- sem conectar a lugar nenhum,
        // não precisa de credenciais reais do Telegram.
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val bridge = SyncBridge(context)

        val resultado = bridge.checarImportTeleproto()

        assertTrue("TelegramClient deveria existir no módulo importado", resultado.temTelegramClient)
        assertTrue("StringSession deveria existir no módulo importado", resultado.temStringSession)
    }
}
