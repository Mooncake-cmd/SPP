package com.mooncakecmd.rpghardcore.syncbridge

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import android.webkit.ConsoleMessage
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import com.mooncakecmd.rpghardcore.syncbridge.model.CheckTeleprotoResult
import com.mooncakecmd.rpghardcore.syncbridge.model.ConfirmarCodigoResult
import com.mooncakecmd.rpghardcore.syncbridge.model.CredenciaisTelegram
import com.mooncakecmd.rpghardcore.syncbridge.model.EnviarCodigoResult
import com.mooncakecmd.rpghardcore.syncbridge.model.EstadoLoginTelegram
import com.mooncakecmd.rpghardcore.syncbridge.model.ItemComTimestamp
import com.mooncakecmd.rpghardcore.syncbridge.model.ResolverConflitoVitalRequest
import com.mooncakecmd.rpghardcore.syncbridge.model.ResolverConflitoVitalResult
import com.mooncakecmd.rpghardcore.syncbridge.model.SyncProgressoRequest
import com.mooncakecmd.rpghardcore.syncbridge.model.SyncProgressoResult
import com.mooncakecmd.rpghardcore.syncbridge.model.VitalConflict
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

private const val TAG = "SyncBridge"
// Domínio PRÓPRIO em vez do padrão da biblioteca (appassets.androidx.webkit.net) -- esse domínio
// padrão causa `net::ERR_DNS_NO_MATCHING_SUPPORTED_ALPN` em pelo menos um aparelho/rede reais
// (confirmado via tela de diagnóstico visual: a requisição não era interceptada localmente e
// vazava pra uma resolução de DNS de verdade, que falhava). `.internal` é um TLD reservado que
// nunca deveria resolver de verdade em nenhuma rede -- ver WebViewAssetLoader.Builder().setDomain().
private const val DOMINIO_ASSETS = "appassets.rpghardcore.internal"
private const val HOST_URL = "https://$DOMINIO_ASSETS/assets/sync/host.html"
private const val TIMEOUT_PAGINA_MS = 15_000L
private const val TIMEOUT_CHAMADA_MS = 20_000L
private const val MAX_DIAGNOSTICOS = 10

/**
 * Fachada Kotlin pra WebView escondida que hospeda sync-engine.js (ver plano §2 e
 * android/sync-bridge/src/main/assets/sync/{host.html,bridge.js}). Uma instância por processo
 * (ver SyncBridgeHolder) -- nunca uma por tela, porque uma sincronização pode estar em voo quando
 * o usuário navega.
 *
 * `WebView.evaluateJavascript` só captura o retorno SÍNCRONO da expressão avaliada; o trabalho de
 * verdade (rede, merge) é assíncrono. Por isso cada chamada: (1) gera um `requestId`, (2) registra
 * um CompletableDeferred pendente por esse id, (3) injeta uma chamada em bridge.js que, quando
 * terminar, invoca window.AndroidSync.onSyncResult/onSyncError (ver AndroidSyncInterface) com esse
 * mesmo id -- aí sim o CompletableDeferred é resolvido.
 */
class SyncBridge internal constructor(context: Context) {
    private val pending = ConcurrentHashMap<String, CompletableDeferred<String>>()
    private val pageReady = CompletableDeferred<Unit>()
    // isLenient: o lado JS (script.js/sync-engine.js) não distingue number de string pra campos de
    // id -- `item.id` é um Number pra missões novas (Date.now()) mas uma String composta pra
    // missões/recompensas antigas migradas antes do campo `id` existir (script.js:118-124, "ts_idx_
    // random"). `JSON.stringify` serializa isso ora como `"id":123` (sem aspas), ora como
    // `"id":"123_0_456"` (com aspas) -- o mesmo campo Kotlin (`String`) precisa aceitar os dois.
    // Sem lenient, kotlinx.serialization exige aspas pra todo campo String e quebra a
    // desserialização INTEIRA do resultado assim que topa com um id numérico puro (bug real
    // reportado pelo usuário logo depois da Fase 7h corrigir o caso oposto).
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    // `evaluateJavascript` nunca propaga um erro de JS de volta pro Kotlin (ver doc da classe) --
    // sem isto, uma falha silenciosa de carregamento (ex.: sync-engine.js/teleproto não resolvendo
    // dentro da WebView) trava o app pra sempre sem NENHUM sinal visível. Guarda as últimas mensagens
    // de console/erro de carregamento pra anexar na mensagem de exceção de timeout -- assim o próprio
    // app mostra o diagnóstico na tela, sem precisar de `adb logcat`.
    private val diagnosticos = CopyOnWriteArrayList<String>()
    private fun registrarDiagnostico(msg: String) {
        Log.e(TAG, msg)
        diagnosticos.add(msg)
        while (diagnosticos.size > MAX_DIAGNOSTICOS) diagnosticos.removeAt(0)
    }

    private val assetLoader = WebViewAssetLoader.Builder()
        .setDomain(DOMINIO_ASSETS)
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()

    @Suppress("SetJavaScriptEnabled")
    private val webView: WebView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                assetLoader.shouldInterceptRequest(request.url)

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                // Só pra diagnóstico (ver plano/conversa sobre o login travando): se isto nunca
                // aparecer antes do timeout de página, loadUrl nem começou a navegar de verdade.
                registrarDiagnostico("onPageStarted: $url")
            }

            override fun onPageFinished(view: WebView, url: String?) {
                registrarDiagnostico("onPageFinished: $url")
                if (!pageReady.isCompleted) pageReady.complete(Unit)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                registrarDiagnostico("Falha ao carregar ${request.url}: ${error.description}")
            }

            // Se o processo (separado) que roda o motor da WebView travar/morrer, NENHUM dos
            // callbacks acima dispara -- sem isto, essa é a única forma de um timeout acontecer
            // sem NENHUM diagnóstico (o cenário exato relatado: timeout limpo, zero detalhes).
            // Retornar true evita que o app inteiro seja matado pelo sistema por não tratar o evento.
            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                val motivo = "Processo da WebView encerrado (crash=${detail.didCrash()})"
                registrarDiagnostico(motivo)
                val erro = SyncBridgeException(motivo + diagnosticoSufixo())
                if (!pageReady.isCompleted) pageReady.completeExceptionally(erro)
                pending.values.forEach { it.completeExceptionally(erro) }
                pending.clear()
                return true
            }
        }
        webChromeClient = object : WebChromeClient() {
            override fun onConsoleMessage(message: ConsoleMessage): Boolean {
                if (message.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    registrarDiagnostico(
                        "Erro JS: ${message.message()} (${message.sourceId()}:${message.lineNumber()})"
                    )
                }
                return true
            }
        }
        addJavascriptInterface(AndroidSyncInterface(pending), "AndroidSync")
    }

    init {
        webView.loadUrl(HOST_URL)
    }

    /** Resolve quando bridge.js já terminou de carregar e `window.__spp` já existe. */
    suspend fun aguardarPronto() {
        try {
            withTimeout(TIMEOUT_PAGINA_MS) { pageReady.await() }
        } catch (e: TimeoutCancellationException) {
            throw SyncBridgeException(
                "A página de sincronização não carregou a tempo." + diagnosticoSufixo()
            )
        }
    }

    /**
     * Chama `window.__spp.<funcaoJs>(requestId[, payloadJson])` e espera a resposta assíncrona via
     * AndroidSyncInterface. `payloadJson` omitido chama a função com só o requestId.
     */
    private suspend fun invocarEAguardar(funcaoJs: String, payloadJson: String? = null): String {
        aguardarPronto()
        val requestId = UUID.randomUUID().toString()
        val deferred = CompletableDeferred<String>()
        pending[requestId] = deferred
        val argumentos = if (payloadJson != null) {
            "${JSONObject.quote(requestId)}, ${JSONObject.quote(payloadJson)}"
        } else {
            JSONObject.quote(requestId)
        }
        withContext(Dispatchers.Main) {
            webView.evaluateJavascript("window.__spp.$funcaoJs($argumentos);", null)
        }
        return try {
            withTimeout(TIMEOUT_CHAMADA_MS) { deferred.await() }
        } catch (e: TimeoutCancellationException) {
            pending.remove(requestId)
            throw SyncBridgeException(
                "Sem resposta de \"$funcaoJs\" depois de ${TIMEOUT_CHAMADA_MS / 1000}s." + diagnosticoSufixo()
            )
        }
    }

    private fun diagnosticoSufixo(): String =
        if (diagnosticos.isEmpty()) "" else "\n\nDetalhes técnicos:\n" + diagnosticos.joinToString("\n")

    /**
     * PoC da Fase 2 (ver plano): roda mergerPorChaveMaisRecente (sync-engine.js) de ponta a ponta
     * através da ponte real -- JSON nos dois sentidos + callback assíncrono, nada simulado.
     */
    suspend fun pocMerge(a: Map<String, ItemComTimestamp>, b: Map<String, ItemComTimestamp>): Map<String, ItemComTimestamp> {
        val payload = json.encodeToString(PocMergePayload(a, b))
        val resultJson = invocarEAguardar("pocMerge", payload)
        return json.decodeFromString(resultJson)
    }

    /** Checagem de risco da Fase 2: confirma que import() de teleproto.min.js funciona dentro da WebView. */
    suspend fun checarImportTeleproto(): CheckTeleprotoResult {
        val resultJson = invocarEAguardar("checarImportTeleproto")
        return json.decodeFromString(resultJson)
    }

    // --- Fase 3: login do Telegram ----------------------------------------------------------------

    suspend fun estadoLogin(): EstadoLoginTelegram = json.decodeFromString(invocarEAguardar("estadoLogin"))

    suspend fun salvarCredenciais(apiId: Int, apiHash: String) {
        invocarEAguardar("salvarCredenciais", json.encodeToString(CredenciaisTelegram(apiId, apiHash)))
    }

    suspend fun loginEnviarCodigo(telefone: String): EnviarCodigoResult =
        json.decodeFromString(invocarEAguardar("loginEnviarCodigo", json.encodeToString(TelefonePayload(telefone))))

    suspend fun loginConfirmarCodigo(codigo: String): ConfirmarCodigoResult =
        json.decodeFromString(invocarEAguardar("loginConfirmarCodigo", json.encodeToString(CodigoPayload(codigo))))

    suspend fun loginConfirmarSenha(senha: String) {
        invocarEAguardar("loginConfirmarSenha", json.encodeToString(SenhaPayload(senha)))
    }

    suspend fun loginFinalizar() {
        invocarEAguardar("loginFinalizar")
    }

    suspend fun desconectar() {
        invocarEAguardar("desconectar")
    }

    // --- Fase 3: sincronização real (missões + chefões) -------------------------------------------

    /**
     * Uma passada de sincronização de verdade -- `categoriasLocais` é SEMPRE o subconjunto esparso
     * que o Android entende nesta fase (itens/statsOwn/chefoes); qualquer outra categoria do site
     * (vital, biblioteca, finanças, ...) passa por `remoto` intocada dentro de sync-engine.js (ver
     * plano §1). Lança SyncBridgeException se o Telegram não estiver conectado neste aparelho.
     */
    suspend fun sincronizarProgresso(request: SyncProgressoRequest): SyncProgressoResult =
        json.decodeFromString(invocarEAguardar("sincronizarProgresso", json.encodeToString(request)))

    /** Resolve um conflito de HP/streak pendente (ver plano §2.5) -- "local" ou "remoto". Devolve
     * `null` se não havia nenhum conflito pendente pra resolver. */
    suspend fun resolverConflitoVital(escolha: String): ResolverConflitoVitalResult =
        json.decodeFromString(invocarEAguardar("resolverConflitoVital", json.encodeToString(ResolverConflitoVitalRequest(escolha))))

    /** Conflito já pendente de uma sincronização anterior, se houver -- ver plano, Fase 3 ("mesmo
     * sem tela de HP/streak, nunca perder um conflito em silêncio"). */
    suspend fun conflitoVitalPendente(): VitalConflict? =
        json.decodeFromString(invocarEAguardar("conflitoVitalPendente"))

    @Serializable
    private data class PocMergePayload(val a: Map<String, ItemComTimestamp>, val b: Map<String, ItemComTimestamp>)
    @Serializable
    private data class TelefonePayload(val telefone: String)
    @Serializable
    private data class CodigoPayload(val codigo: String)
    @Serializable
    private data class SenhaPayload(val senha: String)
}
