package com.mooncakecmd.rpghardcore.syncbridge

import android.content.Context
import android.util.Log
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader
import com.mooncakecmd.rpghardcore.syncbridge.model.CheckTeleprotoResult
import com.mooncakecmd.rpghardcore.syncbridge.model.ItemComTimestamp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "SyncBridge"
private const val HOST_URL = "https://appassets.androidx.webkit.net/assets/sync/host.html"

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
    private val json = Json { ignoreUnknownKeys = true }

    private val assetLoader = WebViewAssetLoader.Builder()
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()

    @Suppress("SetJavaScriptEnabled")
    private val webView: WebView = WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                assetLoader.shouldInterceptRequest(request.url)

            override fun onPageFinished(view: WebView, url: String?) {
                if (!pageReady.isCompleted) pageReady.complete(Unit)
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                Log.e(TAG, "Falha ao carregar $HOST_URL: ${error.description}")
            }
        }
        addJavascriptInterface(AndroidSyncInterface(pending), "AndroidSync")
    }

    init {
        webView.loadUrl(HOST_URL)
    }

    /** Resolve quando bridge.js já terminou de carregar e `window.__spp` já existe. */
    suspend fun aguardarPronto() {
        pageReady.await()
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
        return deferred.await()
    }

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

    @Serializable
    private data class PocMergePayload(val a: Map<String, ItemComTimestamp>, val b: Map<String, ItemComTimestamp>)
}
