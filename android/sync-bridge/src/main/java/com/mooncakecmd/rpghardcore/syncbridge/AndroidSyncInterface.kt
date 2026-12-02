package com.mooncakecmd.rpghardcore.syncbridge

import android.webkit.JavascriptInterface
import kotlinx.coroutines.CompletableDeferred
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.util.concurrent.ConcurrentHashMap

/**
 * Lado Kotlin do callback que bridge.js chama quando uma chamada assíncrona termina
 * (window.AndroidSync.onSyncResult/onSyncError). Métodos @JavascriptInterface rodam numa thread
 * de background própria da WebView, nunca na main thread -- por isso só resolvem o
 * CompletableDeferred pendente (thread-safe), nunca tocam em Compose/estado de UI diretamente.
 */
internal class AndroidSyncInterface(
    private val pending: ConcurrentHashMap<String, CompletableDeferred<String>>
) {
    @JavascriptInterface
    fun onSyncResult(requestId: String, resultJson: String) {
        pending.remove(requestId)?.complete(resultJson)
    }

    @JavascriptInterface
    fun onSyncError(requestId: String, errorJson: String) {
        // errorJson vem como {"message": "..."} (ver bridge.js:responder) -- extrai só o texto pra
        // não vazar JSON cru numa tela de erro do app; se o parse falhar por algum motivo, cai pro
        // JSON bruto mesmo (melhor que esconder o erro).
        val mensagem = runCatching {
            Json.parseToJsonElement(errorJson).jsonObject["message"]?.jsonPrimitive?.content
        }.getOrNull() ?: errorJson
        pending.remove(requestId)?.completeExceptionally(SyncBridgeException(mensagem))
    }
}
