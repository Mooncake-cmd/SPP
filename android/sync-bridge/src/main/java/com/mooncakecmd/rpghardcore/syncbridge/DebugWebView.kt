package com.mooncakecmd.rpghardcore.syncbridge

import android.content.Context
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.webkit.WebViewAssetLoader

/**
 * Ferramenta TEMPORÁRIA de diagnóstico (ver conversa sobre o login/sincronização travando sem
 * nenhum erro visível, mesmo com timeouts/captura de console/onRenderProcessGone instrumentados em
 * SyncBridge -- nada disparou). Uma WebView VISÍVEL carregando a MESMA host.html que a WebView
 * escondida usa, pra ver com os próprios olhos o que o Chromium realmente mostra (página em
 * branco, a própria tela de erro de rede do Chromium, etc.) sem precisar de `adb logcat`. Remover
 * depois que a causa raiz for identificada e corrigida.
 */
@Suppress("SetJavaScriptEnabled")
fun criarWebViewDeDiagnostico(context: Context): WebView {
    // Mesmo domínio próprio usado em SyncBridge.kt -- ver comentário lá sobre o
    // ERR_DNS_NO_MATCHING_SUPPORTED_ALPN causado pelo domínio padrão da biblioteca.
    val dominio = "appassets.rpghardcore.internal"
    val assetLoader = WebViewAssetLoader.Builder()
        .setDomain(dominio)
        .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(context))
        .build()
    return WebView(context).apply {
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView, request: WebResourceRequest): WebResourceResponse? =
                assetLoader.shouldInterceptRequest(request.url)
        }
        loadUrl("https://$dominio/assets/sync/host.html")
    }
}
