package com.mooncakecmd.rpghardcore.syncbridge

import android.webkit.JavascriptInterface
import kotlinx.coroutines.CompletableDeferred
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
        pending.remove(requestId)?.completeExceptionally(SyncBridgeException(errorJson))
    }
}
