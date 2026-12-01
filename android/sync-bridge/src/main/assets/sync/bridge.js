// Cola entre a WebView e o Kotlin: importa o motor de sincronização real (sync-engine.js, staged
// aqui pela task Gradle copySyncEngineAssets a partir da raiz do repo -- fonte única com o site) e
// expõe `window.__spp.*` pro lado Kotlin chamar via WebView.evaluateJavascript, devolvendo o
// resultado (ou erro) via `window.AndroidSync` (addJavascriptInterface, registrado em
// SyncBridge.kt). Cada chamada carrega um `requestId` (gerado no Kotlin) pra o lado nativo saber
// qual CompletableDeferred resolver -- evaluateJavascript só captura o retorno SÍNCRONO, então o
// resultado de verdade (assíncrono) só pode voltar por essa ponte separada.
import * as se from "./sync-engine.js";

function responder(requestId, fn) {
    Promise.resolve().then(fn).then(
        (resultado) => window.AndroidSync.onSyncResult(requestId, JSON.stringify(resultado)),
        (erro) => window.AndroidSync.onSyncError(requestId, JSON.stringify({ message: String((erro && erro.message) || erro) }))
    );
}

window.__spp = {
    // PoC da Fase 2 (ver plano): roda uma primitiva de merge REAL (não um "echo" artificial) pra
    // provar a cadeia inteira -- JSON nos dois sentidos, import() de módulo ES servido via
    // WebViewAssetLoader, callback assíncrono de volta pro Kotlin.
    pocMerge(requestId, payloadJson) {
        responder(requestId, () => {
            const { a, b } = JSON.parse(payloadJson);
            return se.mergerPorChaveMaisRecente(a, b);
        });
    },
    // Checagem de risco da Fase 2 (ver plano, §6 "WebSocket/polyfill de Buffer do teleproto dentro
    // da WebView"): confirma que o import() dinâmico de teleproto.min.js funciona de dentro da
    // WebView via WebViewAssetLoader, SEM conectar a lugar nenhum -- não precisa de credenciais
    // reais, só verifica que os exports esperados existem.
    checarImportTeleproto(requestId) {
        responder(requestId, async () => {
            const mod = await se.carregarTeleproto();
            return {
                temTelegramClient: typeof mod.TelegramClient === "function",
                temStringSession: typeof mod.StringSession === "function"
            };
        });
    }
};
