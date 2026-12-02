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
    },

    // --- Fase 3: login do Telegram + sincronização real -----------------------------------------

    estadoLogin(requestId) {
        responder(requestId, () => ({
            temCredenciais: !!se.obterCredenciaisTelegram(),
            temSessao: !!se.obterSessaoTelegram()
        }));
    },
    salvarCredenciais(requestId, payloadJson) {
        responder(requestId, () => {
            const { apiId, apiHash } = JSON.parse(payloadJson);
            se.salvarCredenciaisTelegram(apiId, apiHash);
            return {};
        });
    },
    // Login em etapas -- mesmo fluxo de script.js (telegramLoginEnviarCodigo/ConfirmarCodigo/
    // ConfirmarSenha/finalizarLoginTelegram), só que exposto pra ponte em vez de chamado direto por
    // um onclick de modal. `loginEmAndamento` (abaixo) fica vivo entre as chamadas de uma mesma
    // tentativa de login -- igual a `loginTelegramEmAndamento` no site.
    async loginEnviarCodigo(requestId, payloadJson) {
        responder(requestId, async () => {
            const { telefone } = JSON.parse(payloadJson);
            const mod = await se.carregarTeleproto();
            const credenciais = se.obterCredenciaisTelegram();
            if (!credenciais) throw new Error("Preencha api_id e api_hash antes.");
            loginEmAndamento = se.criarLoginTelegram(mod, credenciais);
            const { porApp } = await loginEmAndamento.enviarCodigo(telefone);
            return { porApp };
        });
    },
    loginConfirmarCodigo(requestId, payloadJson) {
        responder(requestId, async () => {
            const { codigo } = JSON.parse(payloadJson);
            const resultado = await loginEmAndamento.confirmarCodigo(codigo);
            return { resultado }; // "ok" | "senha"
        });
    },
    loginConfirmarSenha(requestId, payloadJson) {
        responder(requestId, async () => {
            const { senha } = JSON.parse(payloadJson);
            await loginEmAndamento.confirmarSenha(senha);
            return {};
        });
    },
    loginFinalizar(requestId) {
        responder(requestId, async () => {
            const { sessao } = await loginEmAndamento.finalizar();
            se.salvarSessaoTelegram(sessao);
            loginEmAndamento = null;
            return {};
        });
    },
    desconectar(requestId) {
        responder(requestId, async () => {
            const credenciais = se.obterCredenciaisTelegram();
            const sessao = se.obterSessaoTelegram();
            se.limparSessaoTelegram();
            if (credenciais && sessao) await se.desconectarTelegram(credenciais, sessao);
            return {};
        });
    },

    // Uma passada de sincronização real. `payloadJson` = { categoriasLocais, diasRespawnMs } --
    // `categoriasLocais` já no formato esparso que sync-engine.js:sincronizarProgresso espera (ver
    // plano §1); a partir da Fase 4 o Android também preenche `vital` de verdade (antes só
    // itens/statsOwn/chefoes -- vital era repassado intocado), e a partir da Fase 7e também
    // `recompensas`. biblioteca/finanças/objetivos/etc. continuam fora, passando por `remoto`
    // intocadas. NÃO registra callback de push em tempo real
    // aqui de propósito (ver nota na Fase 3 do plano): sem um jeito ainda limpo de bridge.js pedir
    // o estado local FRESCO de volta pro Kotlin de forma síncrona, sincronizar fica sob demanda
    // (ao abrir o app / editar algo / botão manual), nunca autônomo.
    sincronizarProgresso(requestId, payloadJson) {
        responder(requestId, async () => {
            const credenciais = se.obterCredenciaisTelegram();
            const sessao = se.obterSessaoTelegram();
            if (!credenciais || !sessao) throw new Error("Telegram não conectado neste aparelho.");
            const { categoriasLocais, diasRespawnMs } = JSON.parse(payloadJson);
            const mod = await se.carregarTeleproto();
            const cliente = await se.obterClienteTelegramConectado(mod, credenciais, sessao);
            const api = se.criarApiTelegram(mod, cliente);
            const agora = Date.now();
            const meuId = se.obterIdDispositivoSync();
            const estado = se.obterEstadoSyncTelegram();
            const resultado = await se.sincronizarProgresso(api, estado, agora, meuId, categoriasLocais, { diasRespawnMs });
            se.salvarEstadoSyncTelegram(resultado.estado);
            return {
                itensFinal: resultado.itensFinal,
                chefoesContentFinal: resultado.chefoesContentFinal,
                danoChefoesFinal: resultado.danoChefoesFinal,
                novasConquistas: resultado.novasConquistas,
                pontosFinal: resultado.pontosFinal,
                maestriaFinal: resultado.maestriaFinal,
                vitalConflict: resultado.vitalConflict || null,
                vitalFinal: resultado.vitalFinal || null,
                vitalSeguroParaAplicar: !!resultado.vitalSeguroParaAplicar,
                recompensasFinal: resultado.recompensasFinal || {}
            };
        });
    },
    // Resolve um conflito de HP/streak já pendente (detectado numa sincronizarProgresso anterior --
    // ver obterConflitoVitalPendente/resolverConflitoVital em sync-engine.js). O Android não tem
    // tela de HP/streak própria na Fase 3, então só usa isto pra limpar o estado e nunca travar o
    // app esperando uma resolução que ele não tem como oferecer de verdade (ver plano, Fase 3).
    resolverConflitoVital(requestId, payloadJson) {
        responder(requestId, () => {
            const { escolha } = JSON.parse(payloadJson);
            return { vencedor: se.resolverConflitoVital(escolha) };
        });
    },
    conflitoVitalPendente(requestId) {
        responder(requestId, () => se.obterConflitoVitalPendente());
    }
};

let loginEmAndamento = null;
