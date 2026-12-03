// ============================================================
// === MOTOR DE SINCRONIZAÇÃO (Telegram) — módulo compartilhado ===
// ============================================================
// Extraído de script.js (seção "SINCRONIZAÇÃO COM O TELEGRAM") pra ter uma ÚNICA fonte de verdade
// consumida tanto pelo site (via import() dinâmico, ver carregarSyncEngine em script.js) quanto pelo
// app Android (rodando dentro de uma WebView escondida, com uma ponte Kotlin↔JS — ver android/).
// Sem isso, a lógica de sync acabaria duplicada/copiada manualmente entre os dois lados e dessincronia
// com o tempo à medida que a sincronização evolui.
//
// Tudo aqui é JS puro + localStorage/crypto.subtle/WebSocket (via teleproto) — nenhuma referência a
// `document`/DOM e nenhuma referência ao objeto global `dados` do site. Isso é o que faz o módulo
// funcionar igual tanto no browser do site quanto dentro de uma WebView Android: localStorage,
// crypto.subtle, WebSocket e import() de módulo ES já existem nativamente em qualquer WebView moderna
// com domStorageEnabled=true, servida por uma origem https real (ver android/ — WebViewAssetLoader).
//
// O que FICA em script.js (fronteira de aplicar-no-DOM/no objeto `dados`, não reaproveitável): todas
// as `aplicar*Sincronizados`, as funções de UI do modal de conflito vital, indicador de nuvem, modal
// de login. Cada plataforma (site, Android) implementa essa fronteira do seu próprio jeito — Kotlin
// aplica em Compose/Room, o site aplica em `dados`/DOM.

// ------------------------------------------------------------
// --- Carregamento da biblioteca MTProto (teleproto) ---
// ------------------------------------------------------------

let promiseTeleproto = null;
export function carregarTeleproto() {
    if (!promiseTeleproto) promiseTeleproto = import("./teleproto/teleproto.min.js");
    return promiseTeleproto;
}

// ------------------------------------------------------------
// --- Credenciais e sessão (armazenamento local, por aparelho — nunca sincronizado) ---
// ------------------------------------------------------------

export function obterCredenciaisTelegram() {
    try {
        const bruto = localStorage.getItem("spp_telegram_credenciais");
        if (!bruto) return null;
        const c = JSON.parse(bruto);
        if (!c.apiId || !c.apiHash) return null;
        return c;
    } catch { return null; }
}
export function salvarCredenciaisTelegram(apiId, apiHash) {
    localStorage.setItem("spp_telegram_credenciais", JSON.stringify({ apiId: parseInt(apiId), apiHash: String(apiHash).trim() }));
}
export function obterSessaoTelegram() { return localStorage.getItem("spp_telegram_sessao") || ""; }
export function salvarSessaoTelegram(sessao) { localStorage.setItem("spp_telegram_sessao", sessao); }
export function limparSessaoTelegram() { localStorage.removeItem("spp_telegram_sessao"); }

// Como este aparelho aparece em Telegram → Configurações → Dispositivos.
export function infoDispositivoTelegram() {
    const ua = navigator.userAgent;
    const navegador = /Edg\//.test(ua) ? "Edge" : /OPR\//.test(ua) ? "Opera" : /Firefox\//.test(ua) ? "Firefox" : /Chrome\//.test(ua) ? "Chrome" : /Safari\//.test(ua) ? "Safari" : "navegador";
    const win = /Windows NT (\d+\.\d+)/.exec(ua);
    const mapaWin = { "6.1": "7", "6.2": "8", "6.3": "8.1", "10.0": "10/11" };
    const sistema = win ? `Windows ${mapaWin[win[1]] || win[1]}` : /Android/.test(ua) ? "Android" : /iPhone|iPad/.test(ua) ? "iOS" : /Mac OS X/.test(ua) ? "macOS" : /Linux/.test(ua) ? "Linux" : "Web";
    const tipo = /Android|iPhone|iPad|Mobile/.test(ua) ? "celular" : "computador";
    return { model: `RPG HARDCORE · ${tipo} (${navegador} no ${sistema})`, system: sistema, version: "site" };
}

export function criarClienteTelegram(mod, credenciais, sessao) {
    const info = infoDispositivoTelegram();
    const cliente = new mod.TelegramClient(new mod.StringSession(sessao || ""), credenciais.apiId, credenciais.apiHash, {
        connectionRetries: 3,
        floodSleepThreshold: 300,
        deviceModel: info.model,
        systemVersion: info.system,
        appVersion: info.version,
        langCode: "pt",
        useWSS: true
    });
    cliente.setParseMode(undefined);
    return cliente;
}

export function erroTelegram(e) {
    const codigo = (e && e.errorMessage) || (e instanceof Error ? e.message : String(e));
    if (/PHONE_NUMBER_INVALID/.test(codigo)) return "Número inválido. Use o formato internacional, com código do país e DDD (ex: +55...).";
    if (/PHONE_CODE_INVALID|PHONE_CODE_EMPTY/.test(codigo)) return "Código incorreto.";
    if (/PHONE_CODE_EXPIRED/.test(codigo)) return "O código venceu. Peça outro.";
    if (/PASSWORD_HASH_INVALID/.test(codigo)) return "Senha de duas etapas incorreta.";
    if (/API_ID_INVALID|API_ID_PUBLISHED_FLOOD/.test(codigo)) return "api_id ou api_hash inválidos. Confira em my.telegram.org.";
    if (/FLOOD_WAIT/.test(codigo)) return "O Telegram pediu para esperar um pouco antes de tentar de novo.";
    if (/AUTH_KEY_UNREGISTERED|SESSION_REVOKED|USER_DEACTIVATED/.test(codigo)) return "A sessão do Telegram foi encerrada. Entre de novo.";
    return `O Telegram respondeu: ${codigo}`;
}

// --- Login em etapas: telefone -> código -> (senha de duas etapas, só se a conta tiver) ---

export function criarLoginTelegram(mod, credenciais) {
    const cliente = criarClienteTelegram(mod, credenciais, "");
    let telefone = "";
    let hashCodigoTelefone = "";
    return {
        async enviarCodigo(telefoneDigitado) {
            await cliente.connect();
            telefone = telefoneDigitado.replace(/[^\d+]/g, "");
            const resultado = await cliente.sendCode(credenciais, telefone);
            hashCodigoTelefone = resultado.phoneCodeHash;
            return { porApp: !!resultado.isCodeViaApp };
        },
        async confirmarCodigo(codigo) {
            try {
                const resultado = await cliente.invoke(new mod.Api.auth.SignIn({ phoneNumber: telefone, phoneCodeHash: hashCodigoTelefone, phoneCode: codigo.trim() }));
                if (resultado instanceof mod.Api.auth.AuthorizationSignUpRequired) throw new Error("Este número não tem conta no Telegram.");
                return "ok";
            } catch (e) {
                if (e && e.errorMessage === "SESSION_PASSWORD_NEEDED") return "senha";
                throw e;
            }
        },
        async confirmarSenha(senha) {
            let falhou = null;
            await cliente.signInWithPassword(credenciais, { password: async () => senha, onError: async (e) => { falhou = e; return true; } });
            if (falhou) throw falhou;
        },
        async finalizar() {
            const eu = await cliente.getMe();
            const nome = [eu.firstName, eu.lastName].filter(Boolean).join(" ") || eu.username || "Telegram";
            const sessao = cliente.session.save();
            await cliente.disconnect();
            return { sessao, nome };
        },
        async cancelar() { await cliente.disconnect().catch(() => {}); }
    };
}

// --- Cliente conectado (compartilhado neste contexto de execução — reconecta se credenciais/sessão mudarem) ---

let clienteTelegramCompartilhado = null; // { chave, cliente }
let pararObservacaoTelegram = null;
let syncTempoRealTelegramPendente = null;
const SYNC_TEMPO_REAL_TELEGRAM_DEBOUNCE_MS = 2000;

// Avisa em tempo real quando OUTRO aparelho publica uma mudança (mensagem nova com a marca de
// progresso ou de posições). "aoMudar" é chamado tanto pra mudanças de outro aparelho quanto pro
// próprio upload deste (Saved Messages também entrega de volta pra quem mandou) -- sem problema: uma
// sincronização disparada por eco do próprio upload não acha nada de novo pra mandar de novo, então a
// cadeia para sozinha depois de 1 passada extra inofensiva, nunca em loop.
export function observarMudancasTelegram(mod, cliente, aoMudar) {
    const filtro = new mod.NewMessage({});
    const handler = (evento) => {
        const legenda = (evento.message && evento.message.message) || "";
        if (legenda.includes(TAG_PROGRESSO_TELEGRAM) || legenda.includes(TAG_POSICOES_TELEGRAM)) aoMudar();
    };
    cliente.addEventHandler(handler, filtro);
    return () => cliente.removeEventHandler(handler, filtro);
}

// "aoMudar" (opcional): callback chamado (já debounced) quando outro aparelho publica uma mudança --
// o CHAMADOR decide o que fazer (no site: rodar sincronizarProgresso/sincronizarPosicoes de novo e
// aplicar o resultado; no Android: o mesmo, via bridge.js). Generalização do que antes era uma chamada
// direta e hardcoded a executarSyncTelegram/executarSyncPosicoesTelegram.
export async function obterClienteTelegramConectado(mod, credenciais, sessao, aoMudar) {
    const chave = credenciais.apiId + ":" + sessao;
    if (!clienteTelegramCompartilhado || clienteTelegramCompartilhado.chave !== chave) {
        if (clienteTelegramCompartilhado) await clienteTelegramCompartilhado.cliente.disconnect().catch(() => {});
        if (pararObservacaoTelegram) { pararObservacaoTelegram(); pararObservacaoTelegram = null; }
        clienteTelegramCompartilhado = { chave, cliente: criarClienteTelegram(mod, credenciais, sessao) };
    }
    if (!clienteTelegramCompartilhado.cliente.connected) {
        await clienteTelegramCompartilhado.cliente.connect();
        if (pararObservacaoTelegram) { pararObservacaoTelegram(); pararObservacaoTelegram = null; }
        if (aoMudar) {
            pararObservacaoTelegram = observarMudancasTelegram(mod, clienteTelegramCompartilhado.cliente, () => {
                clearTimeout(syncTempoRealTelegramPendente);
                syncTempoRealTelegramPendente = setTimeout(aoMudar, SYNC_TEMPO_REAL_TELEGRAM_DEBOUNCE_MS);
            });
        }
    }
    return clienteTelegramCompartilhado.cliente;
}
export async function descartarConexaoTelegram() {
    const antigo = clienteTelegramCompartilhado;
    clienteTelegramCompartilhado = null;
    if (pararObservacaoTelegram) { pararObservacaoTelegram(); pararObservacaoTelegram = null; }
    if (antigo) await antigo.cliente.disconnect().catch(() => {});
}
export async function desconectarTelegram(credenciais, sessao, aoMudar) {
    const mod = await carregarTeleproto();
    const cliente = await obterClienteTelegramConectado(mod, credenciais, sessao, aoMudar);
    try { await cliente.invoke(new mod.Api.auth.LogOut()); }
    finally {
        await cliente.disconnect().catch(() => {});
        clienteTelegramCompartilhado = null;
        if (pararObservacaoTelegram) { pararObservacaoTelegram(); pararObservacaoTelegram = null; }
    }
}

// --- Operações básicas sobre "Mensagens Salvas" ---

export function numeroDeTelegram(valor) { return typeof valor === "number" ? valor : Number((valor && valor.toString()) || 0); }

export function mensagemTelegramParaObjeto(mod, m) {
    const documento = (m.media instanceof mod.Api.MessageMediaDocument && m.media.document instanceof mod.Api.Document) ? m.media.document : null;
    const nomeArquivo = documento && documento.attributes.find(a => a instanceof mod.Api.DocumentAttributeFilename);
    return {
        id: m.id,
        legenda: m.message || "",
        nomeArquivo: nomeArquivo ? nomeArquivo.fileName : undefined,
        tamanho: documento ? numeroDeTelegram(documento.size) : undefined,
        data: m.date
    };
}

// api: { search(tag), files(limit), upload(nome, bytes, legenda, onProgresso), download(id, onProgresso), remove(ids) }
export function criarApiTelegram(mod, cliente) {
    const peer = "me";
    return {
        async search(tag) {
            const mensagens = await cliente.getMessages(peer, { search: tag, limit: 1000 });
            return mensagens.filter(m => m instanceof mod.Api.Message).map(m => mensagemTelegramParaObjeto(mod, m));
        },
        async files(limit = 200) {
            const mensagens = await cliente.getMessages(peer, { filter: new mod.Api.InputMessagesFilterDocument(), limit });
            return mensagens.filter(m => m instanceof mod.Api.Message).map(m => mensagemTelegramParaObjeto(mod, m));
        },
        async upload(nome, bytes, legenda, onProgresso) {
            const arquivo = new mod.CustomFile(nome, bytes.byteLength, "", mod.Buffer.from(bytes.buffer, bytes.byteOffset, bytes.byteLength));
            const enviado = await cliente.uploadFile({ file: arquivo, workers: 1, maxBufferSize: bytes.byteLength + 1, onProgress: p => onProgresso && onProgresso(p) });
            const mensagem = await cliente.sendFile(peer, { file: enviado, caption: legenda, forceDocument: true });
            return mensagemTelegramParaObjeto(mod, mensagem);
        },
        async download(idMensagem, onProgresso) {
            const [mensagem] = await cliente.getMessages(peer, { ids: idMensagem });
            if (!mensagem) throw new Error("A mensagem não foi encontrada no Telegram (pode ter sido apagada em outro aparelho).");
            const dados = await cliente.downloadMedia(mensagem, {
                progressCallback: (feito, total) => { if (onProgresso) { const t = numeroDeTelegram(total); onProgresso(t ? numeroDeTelegram(feito) / t : 0); } }
            });
            if (!dados || typeof dados === "string") throw new Error("O Telegram não devolveu o arquivo.");
            return new Uint8Array(dados.buffer, dados.byteOffset, dados.byteLength);
        },
        async remove(ids) { await cliente.deleteMessages(peer, ids, { revoke: true }); }
    };
}

// --- Documento marcado (JSON genérico numa mensagem só, achado pela legenda) ---

export async function mensagensDocumentoMarcado(api, tag, nomeArquivo) {
    const [achadas, recentes] = await Promise.all([api.search(tag), api.files(100)]);
    const vistas = new Set();
    return [...achadas, ...recentes]
        .filter(m => m.legenda.includes(tag) && (!m.nomeArquivo || m.nomeArquivo === nomeArquivo) && !vistas.has(m.id) && vistas.add(m.id))
        .sort((a, b) => b.data - a.data || b.id - a.id);
}
export async function lerDocumentoMarcadoTelegram(api, tag, nomeArquivo) {
    const mensagens = await mensagensDocumentoMarcado(api, tag, nomeArquivo);
    if (!mensagens.length) return null;
    const bytes = await api.download(mensagens[0].id);
    return JSON.parse(new TextDecoder().decode(bytes));
}
export async function escreverDocumentoMarcadoTelegram(api, tag, nomeArquivo, objeto, descricaoLegenda) {
    const antigas = await mensagensDocumentoMarcado(api, tag, nomeArquivo);
    const legenda = `${tag}\n${descricaoLegenda} (gerado pelo RPG HARDCORE -- não apague).`;
    const bytes = new TextEncoder().encode(JSON.stringify(objeto));
    await api.upload(nomeArquivo, bytes, legenda);
    if (antigas.length) await api.remove(antigas.map(m => m.id));
}

// --- Identidade de conteúdo dos livros (chaveConteudo) + transporte dos arquivos (próxima etapa de
// --- uso no Android, mas já extraído aqui pra não duplicar depois) ---

export async function calcularChaveConteudoLivro(nome, tamanho) {
    const normalizado = nome.trim().normalize("NFC").toLowerCase().replace(/\s+/g, " ");
    const dadosParaHash = new TextEncoder().encode(`${normalizado}|${tamanho}`);
    const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", dadosParaHash));
    return Array.from(digest.slice(0, 12), b => b.toString(16).padStart(2, "0")).join("");
}

export const MARCA_LIVRO_TELEGRAM = "#spp_livro";
export const TAMANHO_MAXIMO_ARQUIVO_TELEGRAM = 2000 * 1024 * 1024;

export function legendaLivroTelegram(chaveConteudo, nome, tamanho, tipo) {
    return `${MARCA_LIVRO_TELEGRAM}\n📖 ${nome}\nspp:${JSON.stringify({ k: chaveConteudo, n: nome, s: tamanho, t: tipo })}`;
}
export function interpretarLegendaLivroTelegram(mensagem) {
    if (!mensagem.legenda.includes(MARCA_LIVRO_TELEGRAM)) return null;
    const linha = mensagem.legenda.split("\n").find(l => l.startsWith("spp:"));
    if (!linha) return null;
    try {
        const meta = JSON.parse(linha.slice("spp:".length));
        if (!meta.k || !meta.n) return null;
        return { chaveConteudo: meta.k, nome: meta.n, tamanho: meta.s || mensagem.tamanho || 0, tipo: meta.t || "", idMensagem: mensagem.id, data: mensagem.data * 1000 };
    } catch { return null; }
}
export async function listarLivrosNaNuvemTelegram(api) {
    const mensagens = await api.search(MARCA_LIVRO_TELEGRAM);
    const livros = new Map();
    for (const m of mensagens) {
        const livro = interpretarLegendaLivroTelegram(m);
        if (!livro) continue;
        const existente = livros.get(livro.chaveConteudo);
        if (!existente || existente.data < livro.data) livros.set(livro.chaveConteudo, livro);
    }
    return [...livros.values()];
}
export async function enviarLivroNuvemTelegram(api, nome, tipo, bytes, onProgresso) {
    if (bytes.byteLength > TAMANHO_MAXIMO_ARQUIVO_TELEGRAM) throw new Error("Arquivo maior que 2GB: o Telegram não aceita.");
    const chaveConteudo = await calcularChaveConteudoLivro(nome, bytes.byteLength);
    const existente = (await listarLivrosNaNuvemTelegram(api)).find(l => l.chaveConteudo === chaveConteudo);
    if (existente) return { livro: existente, jaExistia: true };
    const mensagem = await api.upload(nome, bytes, legendaLivroTelegram(chaveConteudo, nome, bytes.byteLength, tipo), onProgresso);
    return { livro: { chaveConteudo, nome, tamanho: bytes.byteLength, tipo, idMensagem: mensagem.id, data: mensagem.data * 1000 }, jaExistia: false };
}
export async function baixarLivroNuvemTelegram(api, livro, onProgresso) {
    return api.download(livro.idMensagem, onProgresso);
}
export async function removerLivroNuvemTelegram(api, chaveConteudo) {
    const mensagens = await api.search(MARCA_LIVRO_TELEGRAM);
    const ids = [];
    for (const m of mensagens) { const livro = interpretarLegendaLivroTelegram(m); if (livro && livro.chaveConteudo === chaveConteudo) ids.push(m.id); }
    if (ids.length) await api.remove(ids);
}

// ------------------------------------------------------------
// --- Lógica pura de merge (sem DOM/sem `dados` global) ---
// ------------------------------------------------------------

export function mergerPorChaveMaisRecente(a, b) {
    const out = { ...a };
    for (const [chave, item] of Object.entries(b)) {
        if (!out[chave] || item.atualizadoEm > out[chave].atualizadoEm) out[chave] = item;
    }
    return out;
}

export function mergeLogsRevisao(logA, logB) {
    const vistos = new Set();
    const resultado = [];
    for (const entrada of [...logA, ...logB]) {
        const chave = entrada.cardId + "|" + entrada.dataHora;
        if (vistos.has(chave)) continue;
        vistos.add(chave);
        resultado.push(entrada);
    }
    resultado.sort((x, y) => new Date(x.dataHora) - new Date(y.dataHora));
    return resultado;
}

export function mergeFeitoPorData(a, b) { return mergerPorChaveMaisRecente(a, b); }

export function calcularContribuicaoPropriaPorDelta(mapaAtual, mapaNoUltimoSync, totalPublicadoAnterior) {
    const novoTotal = { ...totalPublicadoAnterior };
    for (const chave of new Set([...Object.keys(mapaAtual), ...Object.keys(mapaNoUltimoSync)])) {
        const delta = (mapaAtual[chave] || 0) - (mapaNoUltimoSync[chave] || 0);
        if (delta !== 0) novoTotal[chave] = (novoTotal[chave] || 0) + delta;
    }
    return novoTotal;
}
export function valorFinalComOutrosDispositivos(meuTotalPublicado, statsPorDispositivo, proprioId, extrairMapa) {
    const total = { ...meuTotalPublicado };
    for (const [idDispositivo, registro] of Object.entries(statsPorDispositivo)) {
        if (idDispositivo === proprioId) continue;
        for (const [chave, valor] of Object.entries(extrairMapa(registro))) {
            total[chave] = (total[chave] || 0) + valor;
        }
    }
    return total;
}

export function mergerItensMissao(mapaA, mapaB) {
    const out = {};
    for (const chave of new Set([...Object.keys(mapaA), ...Object.keys(mapaB)])) {
        const a = mapaA[chave], b = mapaB[chave];
        if (a && !b) { out[chave] = a; continue; }
        if (b && !a) { out[chave] = b; continue; }
        const maisRecente = (b.atualizadoEm > a.atualizadoEm) ? b : a;
        out[chave] = { ...maisRecente, feitoEm: mergeFeitoPorData(a.feitoEm || {}, b.feitoEm || {}) };
    }
    return out;
}

export function calcularMudancasLocaisItens(espelho, atual, hadChaves, agora, iguaisConteudo) {
    const doc = { ...espelho };
    let mudou = false;
    const hadSet = new Set(hadChaves);
    for (const [chave, item] of Object.entries(atual)) {
        const existente = doc[chave];
        const feitoEmAtual = item.feitoEm || {};
        if (existente && !existente.removido && iguaisConteudo(existente, item)) {
            const feitoEmMesclado = mergeFeitoPorData(existente.feitoEm || {}, feitoEmAtual);
            if (JSON.stringify(feitoEmMesclado) !== JSON.stringify(existente.feitoEm || {})) {
                doc[chave] = { ...existente, feitoEm: feitoEmMesclado };
                mudou = true;
            }
            continue;
        }
        if (existente && !hadSet.has(chave) && !existente.removido) continue;
        doc[chave] = { ...item, feitoEm: mergeFeitoPorData(existente ? (existente.feitoEm || {}) : {}, feitoEmAtual), removido: false, atualizadoEm: agora };
        mudou = true;
    }
    for (const chave of hadChaves) {
        const existente = doc[chave];
        if (!atual[chave] && existente && !existente.removido) {
            doc[chave] = { ...existente, removido: true, atualizadoEm: agora };
            mudou = true;
        }
    }
    return { doc, mudou };
}

export function arrayComIdParaMapa(lista) {
    const mapa = {};
    for (const item of lista) mapa[item.id] = item;
    return mapa;
}
export function mapaParaArrayComId(mapa, ordemLocalAtual) {
    const vistos = new Set();
    const resultado = [];
    for (const item of ordemLocalAtual) {
        const chave = String(item.id);
        vistos.add(chave);
        const atualizado = mapa[chave];
        if (atualizado && !atualizado.removido) resultado.push(atualizado);
    }
    for (const [chave, item] of Object.entries(mapa)) {
        if (!vistos.has(chave) && !item.removido) resultado.push(item);
    }
    return resultado;
}

export const CAMPOS_CONTEUDO_SRS = ["tema", "subtema", "tipo", "resposta", "clozePartes"];
export const CAMPOS_AGENDAMENTO_SRS = ["data_proxima_revisao", "intervalo_atual", "fsrsEstabilidade", "fsrsDificuldade", "fsrsUltimaRevisao"];

export function selecionarCampos(obj, campos) {
    const out = {};
    for (const c of campos) out[c] = obj[c];
    return out;
}
export function iguaisPorCampos(a, b, campos) {
    return campos.every(c => JSON.stringify(a[c]) === JSON.stringify(b[c]));
}

export function calcularMudancasLocaisComAgendamento(espelho, atual, hadChaves, agora, camposConteudo, camposAgendamento) {
    const doc = { ...espelho };
    let mudou = false;
    const hadSet = new Set(hadChaves);
    for (const [chave, item] of Object.entries(atual)) {
        const existente = doc[chave];
        if (!existente || existente.removido) {
            if (existente && existente.removido && !hadSet.has(chave)) continue;
            doc[chave] = {
                ...selecionarCampos(item, camposConteudo), atualizadoEmConteudo: agora,
                ...selecionarCampos(item, camposAgendamento), atualizadoEmAgendamento: agora,
                removido: false
            };
            mudou = true;
            continue;
        }
        if (!hadSet.has(chave)) continue;
        let novo = existente;
        if (!iguaisPorCampos(existente, item, camposConteudo)) {
            novo = { ...novo, ...selecionarCampos(item, camposConteudo), atualizadoEmConteudo: agora };
            mudou = true;
        }
        if (!iguaisPorCampos(existente, item, camposAgendamento)) {
            novo = { ...novo, ...selecionarCampos(item, camposAgendamento), atualizadoEmAgendamento: agora };
            mudou = true;
        }
        doc[chave] = novo;
    }
    for (const chave of hadChaves) {
        const existente = doc[chave];
        if (!atual[chave] && existente && !existente.removido) {
            doc[chave] = { ...existente, removido: true, atualizadoEmConteudo: agora, atualizadoEmAgendamento: agora };
            mudou = true;
        }
    }
    return { doc, mudou };
}
export function mergerComAgendamento(mapaA, mapaB, camposConteudo, camposAgendamento) {
    const out = {};
    for (const chave of new Set([...Object.keys(mapaA), ...Object.keys(mapaB)])) {
        const a = mapaA[chave], b = mapaB[chave];
        if (a && !b) { out[chave] = a; continue; }
        if (b && !a) { out[chave] = b; continue; }
        const bVenceConteudo = b.atualizadoEmConteudo > a.atualizadoEmConteudo;
        const bVenceAgendamento = b.atualizadoEmAgendamento > a.atualizadoEmAgendamento;
        const aMax = Math.max(a.atualizadoEmConteudo, a.atualizadoEmAgendamento);
        const bMax = Math.max(b.atualizadoEmConteudo, b.atualizadoEmAgendamento);
        out[chave] = {
            ...selecionarCampos(bVenceConteudo ? b : a, camposConteudo),
            atualizadoEmConteudo: Math.max(a.atualizadoEmConteudo, b.atualizadoEmConteudo),
            ...selecionarCampos(bVenceAgendamento ? b : a, camposAgendamento),
            atualizadoEmAgendamento: Math.max(a.atualizadoEmAgendamento, b.atualizadoEmAgendamento),
            removido: (bMax > aMax) ? !!b.removido : !!a.removido
        };
    }
    return out;
}
export function calcularMudancasLocaisSrsItems(espelho, atual, hadChaves, agora) {
    return calcularMudancasLocaisComAgendamento(espelho, atual, hadChaves, agora, CAMPOS_CONTEUDO_SRS, CAMPOS_AGENDAMENTO_SRS);
}
export function mergerSrsItems(mapaA, mapaB) {
    return mergerComAgendamento(mapaA, mapaB, CAMPOS_CONTEUDO_SRS, CAMPOS_AGENDAMENTO_SRS);
}

// "travadaAte" entrou aqui pra corrigir um bug real reportado pelo usuário: trancar uma missão num
// aparelho não bloqueava editar/excluir ela nos outros -- cada aparelho só respeitava a própria
// trava local. Sincronizar esse campo como qualquer outro conteúdo (mesmo mecanismo de "mais
// recente vence") resolve isso sem precisar de nenhuma lógica nova de merge.
export const CAMPOS_CONTEUDO_ITEM_SYNC = ["descricao", "pontos", "atributos", "categoria", "recorrencia", "chefaoId", "travadaAte"];
export function itemParaSync(item) {
    return { id: item.id, feitoEm: item.feitoEm || {}, ...selecionarCampos(item, CAMPOS_CONTEUDO_ITEM_SYNC) };
}
export function itensIguaisPorConteudo(a, b) {
    return CAMPOS_CONTEUDO_ITEM_SYNC.every(c => JSON.stringify(a[c]) === JSON.stringify(b[c]));
}

export function calcularMudancasLocais(espelho, atual, hadChaves, agora, iguais) {
    const doc = { ...espelho };
    let mudou = false;
    const hadSet = new Set(hadChaves);
    for (const [chave, item] of Object.entries(atual)) {
        const existente = doc[chave];
        if (existente && !existente.removido && iguais(existente, item)) continue;
        if (existente && !hadSet.has(chave) && !existente.removido) continue;
        doc[chave] = { ...item, removido: false, atualizadoEm: agora };
        mudou = true;
    }
    for (const chave of hadChaves) {
        const existente = doc[chave];
        if (!atual[chave] && existente && !existente.removido) {
            doc[chave] = { ...existente, removido: true, atualizadoEm: agora };
            mudou = true;
        }
    }
    return { doc, mudou };
}

export const CAMPOS_ORGANIZACAO_BIBLIOTECA = ["titulo", "prateleira", "concluido", "dataConclusao", "tipo", "formatoMobi", "dataUpload"];
export const iguaisConteudoAnotacao = (a, b) => a.trecho === b.trecho && a.nota === b.nota && a.local === b.local;

export function arrayAnotacoesParaMapa(anotacoes) {
    const mapa = {};
    for (const a of (anotacoes || [])) mapa[String(a.id)] = { ...a, removido: false };
    return mapa;
}
export function mapaParaArrayAnotacoes(mapa, ordemLocalAtual) {
    const vistos = new Set();
    const resultado = [];
    for (const a of (ordemLocalAtual || [])) {
        const chave = String(a.id);
        vistos.add(chave);
        const atualizado = mapa[chave];
        if (atualizado && !atualizado.removido) resultado.push(atualizado);
    }
    const novas = Object.entries(mapa).filter(([chave, a]) => !vistos.has(chave) && !a.removido).map(([, a]) => a);
    return [...novas, ...resultado];
}

export function bibliotecaIguaisPorConteudo(a, b) {
    return CAMPOS_ORGANIZACAO_BIBLIOTECA.every(c => JSON.stringify(a[c]) === JSON.stringify(b[c]));
}
export function arrayBibliotecaParaMapa(biblioteca) {
    const mapa = {};
    for (const livro of biblioteca) {
        if (!livro.chaveConteudo) continue;
        mapa[livro.chaveConteudo] = { ...selecionarCampos(livro, CAMPOS_ORGANIZACAO_BIBLIOTECA), chaveConteudo: livro.chaveConteudo, anotacoes: livro.anotacoes || [] };
    }
    return mapa;
}
export function calcularMudancasLocaisBiblioteca(espelho, atual, hadChaves, agora, iguaisOrganizacao) {
    const doc = { ...espelho };
    let mudou = false;
    const hadSet = new Set(hadChaves);
    for (const [chave, livro] of Object.entries(atual)) {
        const existente = doc[chave];
        const anotacoesAtuais = arrayAnotacoesParaMapa(livro.anotacoes);
        const { doc: anotacoesMescladas, mudou: anotacoesMudaram } = calcularMudancasLocais(
            existente ? (existente.anotacoes || {}) : {}, anotacoesAtuais,
            existente ? (existente.anotacoesHad || []) : [], agora, iguaisConteudoAnotacao
        );
        if (existente && !existente.removido && iguaisOrganizacao(existente, livro)) {
            if (anotacoesMudaram) {
                doc[chave] = { ...existente, anotacoes: anotacoesMescladas, anotacoesHad: Object.keys(anotacoesAtuais) };
                mudou = true;
            }
            continue;
        }
        if (existente && !hadSet.has(chave) && !existente.removido) continue;
        doc[chave] = { ...livro, anotacoes: anotacoesMescladas, anotacoesHad: Object.keys(anotacoesAtuais), removido: false, atualizadoEm: agora };
        mudou = true;
    }
    for (const chave of hadChaves) {
        const existente = doc[chave];
        if (!atual[chave] && existente && !existente.removido) {
            doc[chave] = { ...existente, removido: true, atualizadoEm: agora };
            mudou = true;
        }
    }
    return { doc, mudou };
}
export function mergerBiblioteca(mapaA, mapaB) {
    const out = {};
    for (const chave of new Set([...Object.keys(mapaA), ...Object.keys(mapaB)])) {
        const a = mapaA[chave], b = mapaB[chave];
        if (a && !b) { out[chave] = a; continue; }
        if (b && !a) { out[chave] = b; continue; }
        const maisRecente = (b.atualizadoEm > a.atualizadoEm) ? b : a;
        out[chave] = { ...maisRecente, anotacoes: mergerPorChaveMaisRecente(a.anotacoes || {}, b.anotacoes || {}) };
    }
    return out;
}

export const CAMPOS_CONTEUDO_OBJETIVO = ["titulo", "tipo", "prazo", "concluido"];
export function objetivosIguaisPorConteudo(a, b) { return CAMPOS_CONTEUDO_OBJETIVO.every(c => JSON.stringify(a[c]) === JSON.stringify(b[c])); }
export const iguaisConteudoMarco = (a, b) => a.texto === b.texto && a.feito === b.feito;

export function calcularMudancasLocaisObjetivos(espelho, atual, hadChaves, agora, iguaisConteudo) {
    const doc = { ...espelho };
    let mudou = false;
    const hadSet = new Set(hadChaves);
    for (const [chave, obj] of Object.entries(atual)) {
        const existente = doc[chave];
        const marcosAtuais = arrayAnotacoesParaMapa(obj.marcos);
        const { doc: marcosMesclados, mudou: marcosMudaram } = calcularMudancasLocais(
            existente ? (existente.marcos || {}) : {}, marcosAtuais,
            existente ? (existente.marcosHad || []) : [], agora, iguaisConteudoMarco
        );
        if (existente && !existente.removido && iguaisConteudo(existente, obj)) {
            if (marcosMudaram) {
                doc[chave] = { ...existente, marcos: marcosMesclados, marcosHad: Object.keys(marcosAtuais) };
                mudou = true;
            }
            continue;
        }
        if (existente && !hadSet.has(chave) && !existente.removido) continue;
        doc[chave] = { ...obj, marcos: marcosMesclados, marcosHad: Object.keys(marcosAtuais), removido: false, atualizadoEm: agora };
        mudou = true;
    }
    for (const chave of hadChaves) {
        const existente = doc[chave];
        if (!atual[chave] && existente && !existente.removido) {
            doc[chave] = { ...existente, removido: true, atualizadoEm: agora };
            mudou = true;
        }
    }
    return { doc, mudou };
}
export function mergerObjetivos(mapaA, mapaB) {
    const out = {};
    for (const chave of new Set([...Object.keys(mapaA), ...Object.keys(mapaB)])) {
        const a = mapaA[chave], b = mapaB[chave];
        if (a && !b) { out[chave] = a; continue; }
        if (b && !a) { out[chave] = b; continue; }
        const maisRecente = (b.atualizadoEm > a.atualizadoEm) ? b : a;
        out[chave] = { ...maisRecente, marcos: mergerPorChaveMaisRecente(a.marcos || {}, b.marcos || {}) };
    }
    return out;
}

export function aplicarListaSimplesSincronizada(listaFinalMapa, arrayLocalAtual) {
    return mapaParaArrayAnotacoes(listaFinalMapa, arrayLocalAtual);
}

export function lembretesParaMapa(lembretes) {
    const mapa = {};
    for (const [data, itens] of Object.entries(lembretes || {})) {
        for (const item of itens) mapa[String(item.id)] = { ...item, data, removido: false };
    }
    return mapa;
}

export const CAMPOS_CONTEUDO_CHEFAO = ["nome", "maxHp", "estado", "dataSelado", "respawnEm"];
export function chefoesIguaisPorConteudo(a, b) { return CAMPOS_CONTEUDO_CHEFAO.every(c => JSON.stringify(a[c]) === JSON.stringify(b[c])); }

// A SOMA do dano de dois aparelhos pode zerar o HP sem que NENHUM dos dois, individualmente, tenha
// visto isso acontecer. Completa a transição AQUI, no CONTEÚDO que vai ser publicado -- se isso fosse
// feito só ao aplicar em "dados" (local), o documento no Telegram continuaria dizendo "ativo" pra
// sempre, e TODO aparelho que sincronizasse depois ia detectar a mesma transição de novo e duplicar a
// conquista. Simétrico pra reverter (HP>0 mas conteúdo ainda diz "selado"). NUNCA re-soma
// pontosAcumulados aqui -- o dano em si já foi contabilizado separadamente, no aparelho de origem.
//
// DIFERENTE da versão original em script.js: é PURA de verdade (sem `dados.historicoConquistas.
// unshift` escondido) -- devolve `novasConquistas` explicitamente; o CHAMADOR (aqui mesmo, dentro de
// sincronizarProgresso, pra ambas as plataformas) é responsável por juntar isso à lista de conquistas
// ANTES do merge de historicoConquistas (mesma ordem exigida por completo, só que explícita agora --
// sem essa ordem, a conquista nova seria descartada em silêncio pelo merge de conquistas).
// `diasRespawnMs`: o chamador passa o equivalente a DIAS_RESPAWN_CHEFAO (script.js) em milissegundos
// -- essa constante fica fora daqui de propósito, é compartilhada com a lógica LOCAL de chefões
// (fora da seção de sync) que não faz parte deste módulo.
export function completarTransicaoChefoes(chefoesContentBruto, danoChefoesFinal, agora, diasRespawnMs) {
    const out = {};
    const novasConquistas = [];
    for (const [chave, chefao] of Object.entries(chefoesContentBruto)) {
        if (chefao.removido) { out[chave] = chefao; continue; }
        const hp = Math.max(0, Math.min(chefao.maxHp, chefao.maxHp - (danoChefoesFinal[chave] || 0)));
        if (hp === 0 && chefao.estado === "ativo") {
            out[chave] = { ...chefao, estado: "selado", dataSelado: new Date(agora).toISOString(), respawnEm: new Date(agora + diasRespawnMs).toISOString(), atualizadoEm: agora };
            novasConquistas.push({ id: agora + "_chefao_" + chave, titulo: chefao.nome, tipo: "Chefão", dataConclusao: new Date(agora).toLocaleDateString(), passos: [] });
        } else if (hp > 0 && chefao.estado === "selado") {
            out[chave] = { ...chefao, estado: "ativo", dataSelado: null, respawnEm: null, atualizadoEm: agora };
        } else {
            out[chave] = chefao;
        }
    }
    return { chefoesContentFinal: out, novasConquistas };
}

export function categoriasParaMapa(categorias) {
    const mapa = {};
    for (const nome of (categorias || [])) mapa[nome] = { nome, removido: false };
    return mapa;
}
export function mapaParaCategorias(mapa, ordemLocalAtual) {
    const vistos = new Set();
    const resultado = [];
    for (const nome of (ordemLocalAtual || [])) {
        vistos.add(nome);
        const atualizado = mapa[nome];
        if (atualizado && !atualizado.removido) resultado.push(nome);
    }
    for (const [nome, registro] of Object.entries(mapa)) {
        if (!vistos.has(nome) && !registro.removido) resultado.push(nome);
    }
    return resultado;
}

export const CAMPOS_CONTEUDO_CONTA_FIXA = ["nome", "valor", "diaVencimento", "categoria"];
export const CAMPOS_AGENDAMENTO_CONTA_FIXA = ["proximoVencimento", "penalizouVencimento"];
export function calcularMudancasLocaisContasFixas(espelho, atual, hadChaves, agora) {
    return calcularMudancasLocaisComAgendamento(espelho, atual, hadChaves, agora, CAMPOS_CONTEUDO_CONTA_FIXA, CAMPOS_AGENDAMENTO_CONTA_FIXA);
}
export function mergerContasFixas(mapaA, mapaB) {
    return mergerComAgendamento(mapaA, mapaB, CAMPOS_CONTEUDO_CONTA_FIXA, CAMPOS_AGENDAMENTO_CONTA_FIXA);
}

export function orcamentosParaMapa(orcamentos) {
    const mapa = {};
    for (const [categoria, valor] of Object.entries(orcamentos || {})) mapa[categoria] = { valor, removido: false };
    return mapa;
}
export function mapaParaOrcamentos(mapa) {
    const out = {};
    for (const [categoria, registro] of Object.entries(mapa)) {
        if (!registro.removido) out[categoria] = registro.valor;
    }
    return out;
}

export const iguaisConteudoInvestimento = (a, b) => a.data === b.data && a.valorTotal === b.valorTotal && (a.aporte || 0) === (b.aporte || 0) && a.lancamentoId === b.lancamentoId;
export function recalcularHistoricoInvestimentos(historico) {
    const ordenado = [...historico].sort((a, b) => a.data.localeCompare(b.data) || a.id - b.id);
    let anterior = null;
    for (const h of ordenado) {
        const aporte = h.aporte || 0;
        h.rendimentoValor = anterior ? (h.valorTotal - anterior.valorTotal) - aporte : 0;
        h.rendimentoPercentual = (anterior && anterior.valorTotal > 0) ? (h.rendimentoValor / anterior.valorTotal) * 100 : 0;
        anterior = h;
    }
    return ordenado;
}

export const iguaisConteudoLancamento = (a, b) => a.data === b.data && a.tipo === b.tipo && a.categoria === b.categoria && a.valor === b.valor && a.descricao === b.descricao;
export const iguaisConteudoMeta = (a, b) => a.nome === b.nome && a.valorAlvo === b.valorAlvo && a.valorGuardado === b.valorGuardado && a.prazo === b.prazo && a.bonusXpDado === b.bonusXpDado;
export const iguaisConteudoCategoriaFinancas = (a, b) => a.nome === b.nome;
export const iguaisConteudoOrcamento = (a, b) => a.valor === b.valor;
export const iguaisConteudoRecompensa = (a, b) => a.nome === b.nome && a.custo === b.custo;
export const iguaisConteudoLembrete = (a, b) => a.texto === b.texto && a.data === b.data;
export const iguaisConteudoConquista = (a, b) => a.titulo === b.titulo && a.tipo === b.tipo && a.dataConclusao === b.dataConclusao;

export function vitalIguais(a, b) { return JSON.stringify(a) === JSON.stringify(b); }
export function vitalEhPristino(v) { return v.hp === v.maxHp && v.streakAtual === 0 && (!v.historicoDiario || v.historicoDiario.length === 0); }

export function mergerPosicoesLeitura(mapaA, mapaB) { return mergerPorChaveMaisRecente(mapaA, mapaB); }

// ------------------------------------------------------------
// --- Estado de sincronização (bookkeeping — nunca no `dados`/estado de UI ao vivo) ---
// ------------------------------------------------------------

export function estadoSyncTelegramPadrao() {
    return {
        espelhoProgresso: { itens: {}, srsItens: {}, srsRevisoesLog: [], stats: {}, biblioteca: {}, objetivos: {}, recompensas: {}, lembretes: {}, historicoConquistas: {}, chefoes: {}, lancamentos: {}, metas: {}, categoriasFinancas: {}, contasFixas: {}, orcamentos: {}, historicoInvestimentos: {} },
        hadChaves: { itens: [], srsItens: [], biblioteca: [], objetivos: [], recompensas: [], lembretes: [], historicoConquistas: [], chefoes: [], lancamentos: [], metas: [], categoriasFinancas: [], contasFixas: [], orcamentos: [], historicoInvestimentos: [] },
        statsNoUltimoSync: { pontosAcumulados: 0, maestriaAcumulada: {}, danoChefoes: {} },
        statsPublicado: { pontosAcumulados: { total: 0 }, maestriaAcumulada: {}, danoChefoes: {} },
        espelhoPosicoes: {},
        hadChavesPosicoes: [],
        espelhoVital: null
    };
}
export function obterEstadoSyncTelegram() {
    try {
        const bruto = localStorage.getItem("spp_telegram_estado_sync");
        if (!bruto) return estadoSyncTelegramPadrao();
        const estado = { ...estadoSyncTelegramPadrao(), ...JSON.parse(bruto) };
        if (!estado.statsNoUltimoSync.danoChefoes) estado.statsNoUltimoSync.danoChefoes = {};
        if (!estado.statsPublicado.danoChefoes) estado.statsPublicado.danoChefoes = {};
        return estado;
    } catch { return estadoSyncTelegramPadrao(); }
}
export function salvarEstadoSyncTelegram(estado) {
    localStorage.setItem("spp_telegram_estado_sync", JSON.stringify(estado));
}

export function obterIdDispositivoSync() {
    let id = localStorage.getItem("spp_dispositivo_id");
    if (!id) {
        id = crypto.randomUUID ? crypto.randomUUID() : `${Date.now()}-${Math.random().toString(36).slice(2)}`;
        localStorage.setItem("spp_dispositivo_id", id);
    }
    return id;
}

export const TAG_PROGRESSO_TELEGRAM = "#spp_progresso";
export const ARQUIVO_PROGRESSO_TELEGRAM = "spp-progresso.json";
export const TAG_POSICOES_TELEGRAM = "#spp_posicoes";
export const ARQUIVO_POSICOES_TELEGRAM = "spp-posicoes.json";

const SEED_TELEGRAM = 1;
export function agoraOuSeedTelegram(hadChaves, agora) { return (hadChaves && hadChaves.length > 0) ? agora : SEED_TELEGRAM; }

function estruturaProgressoVazia() {
    return { itens: {}, srsItens: {}, srsRevisoesLog: [], stats: {}, biblioteca: {}, objetivos: {}, recompensas: {}, lembretes: {}, historicoConquistas: {}, chefoes: {}, lancamentos: {}, metas: {}, categoriasFinancas: {}, contasFixas: {}, orcamentos: {}, historicoInvestimentos: {} };
}

// ------------------------------------------------------------
// --- Conflito de HP/streak/histórico diário: singletons em memória (NUNCA persistidos, de propósito
// --- -- não sobrevivem a um reload/reinício do processo que hospeda este módulo, nem no site nem
// --- numa WebView Android; ver comentário de vitalResolvidoRecentemente/espelho congelado abaixo). ---
// ------------------------------------------------------------

let conflitoVitalPendenteTelegram = null;
let vitalResolvidoRecentemente = false;

export function obterConflitoVitalPendente() { return conflitoVitalPendenteTelegram; }

// escolha: "local" (mantém o lado local, sobrescreve a nuvem) ou "remoto" (adota a nuvem). Versão pura
// do que antes era a parte não-DOM de aplicarEscolhaConflitoVitalTelegram (script.js) -- o CHAMADOR
// aplica o `vencedor` devolvido aqui no seu próprio estado (dados/DOM no site; Compose/Room no
// Android) e dispara uma sincronização nova pra publicar a escolha.
export function resolverConflitoVital(escolha) {
    if (!conflitoVitalPendenteTelegram) return null;
    const vencedor = escolha === "remoto" ? conflitoVitalPendenteTelegram.remoto : conflitoVitalPendenteTelegram.local;
    conflitoVitalPendenteTelegram = null;
    vitalResolvidoRecentemente = true;
    return vencedor;
}

// ------------------------------------------------------------
// --- Orquestrador: uma passada de sincronização ---
// ------------------------------------------------------------
//
// `categoriasLocais` é ESPARSO de propósito -- cada chave é OPCIONAL. Uma categoria cujo chamador não
// informa simplesmente passa por `remoto` intocada (nunca é apagada/sobrescrita em silêncio), o que é
// o que torna seguro um cliente PARCIAL (ex: o app Android, que no início só entende missões e
// chefões) nunca corromper uma categoria que ainda não entende, nem pra outros aparelhos nem pra si
// mesmo quando entender essa categoria no futuro (ver agoraOuSeedTelegram -- hadChaves vazio trata a
// 1ª vez que uma categoria passa a ser possuída como "nunca sincronizei isso antes", igual a um
// aparelho novo). O site sempre chama com TODAS as chaves preenchidas (ver script.js) -- por isso o
// comportamento do site fica byte a byte idêntico ao de antes desta extração.
//
// Formato esperado de cada chave (todas opcionais):
//   itens: Array<{id, descricao, pontos, atributos, categoria, recorrencia, chefaoId, feitoEm}>
//   statsOwn: { pontosAcumulados: number, maestriaAcumulada: object }
//   srsItens: Array<card>  srsRevisoesLog: Array<entrada>
//   chefoes: Array<{id, nome, hp, maxHp, estado, dataSelado, respawnEm}>  (habilita danoChefoes)
//   biblioteca: Array<livro>  objetivos: Array<objetivo>  recompensas: Array<recompensa>
//   lembretes: {data: [itens]}  historicoConquistas: Array<conquista>
//   lancamentos, metas: Array  categoriasFinancas: Array<string>  contasFixas: Array
//   orcamentos: {categoria: limite}  historicoInvestimentos: Array
//   vital: { hp, maxHp, streakAtual, streakRecorde, historicoDiario, ultimaData }
//
// `opcoes.diasRespawnMs`: equivalente a DIAS_RESPAWN_CHEFAO (script.js) em milissegundos -- padrão 5 dias.
export async function sincronizarProgresso(api, estado, agora, meuId, categoriasLocais, opcoes = {}) {
    const diasRespawnMs = opcoes.diasRespawnMs ?? (5 * 24 * 60 * 60 * 1000);
    const possuo = (chave) => categoriasLocais[chave] !== undefined;

    const remoto = (await lerDocumentoMarcadoTelegram(api, TAG_PROGRESSO_TELEGRAM, ARQUIVO_PROGRESSO_TELEGRAM)) || estruturaProgressoVazia();

    // --- Itens (missões) ---
    let itensFinal = remoto.itens || {};
    if (possuo("itens")) {
        const mapaItensAtual = arrayComIdParaMapa(categoriasLocais.itens.map(itemParaSync));
        const { doc: itensComMudancas } = calcularMudancasLocaisItens(estado.espelhoProgresso.itens || {}, mapaItensAtual, estado.hadChaves.itens || [], agoraOuSeedTelegram(estado.hadChaves.itens, agora), itensIguaisPorConteudo);
        itensFinal = mergerItensMissao(remoto.itens || {}, itensComMudancas);
    }

    // --- Cards de SRS ---
    let srsFinal = remoto.srsItens || {};
    if (possuo("srsItens")) {
        const mapaSrsAtual = arrayComIdParaMapa(categoriasLocais.srsItens);
        const { doc: srsComMudancas } = calcularMudancasLocaisSrsItems(estado.espelhoProgresso.srsItens || {}, mapaSrsAtual, estado.hadChaves.srsItens || [], agoraOuSeedTelegram(estado.hadChaves.srsItens, agora));
        srsFinal = mergerSrsItems(remoto.srsItens || {}, srsComMudancas);
    }

    // --- Log de revisões (histórico puro, só união) ---
    const logFinal = possuo("srsRevisoesLog") ? mergeLogsRevisao(categoriasLocais.srsRevisoesLog || [], remoto.srsRevisoesLog || []) : (remoto.srsRevisoesLog || []);

    // --- Chefões: conteúdo mesclado (calculado antes do bloco de stats, ver comentário na função original) ---
    let chefoesContentBruto = remoto.chefoes || {};
    if (possuo("chefoes")) {
        const mapaChefoesAtual = arrayComIdParaMapa(categoriasLocais.chefoes);
        const { doc: chefoesComMudancas } = calcularMudancasLocais(estado.espelhoProgresso.chefoes || {}, mapaChefoesAtual, estado.hadChaves.chefoes || [], agoraOuSeedTelegram(estado.hadChaves.chefoes, agora), chefoesIguaisPorConteudo);
        chefoesContentBruto = mergerPorChaveMaisRecente(remoto.chefoes || {}, chefoesComMudancas);
    }

    // --- Finanças: lançamentos, metas, categorias, contas fixas, orçamentos, histórico de investimentos ---
    let lancamentosFinal = remoto.lancamentos || {};
    if (possuo("lancamentos")) {
        const mapaAtual = arrayAnotacoesParaMapa(categoriasLocais.lancamentos);
        const { doc: comMudancas } = calcularMudancasLocais(estado.espelhoProgresso.lancamentos || {}, mapaAtual, estado.hadChaves.lancamentos || [], agoraOuSeedTelegram(estado.hadChaves.lancamentos, agora), iguaisConteudoLancamento);
        lancamentosFinal = mergerPorChaveMaisRecente(remoto.lancamentos || {}, comMudancas);
    }
    let metasFinal = remoto.metas || {};
    if (possuo("metas")) {
        const mapaAtual = arrayAnotacoesParaMapa(categoriasLocais.metas);
        const { doc: comMudancas } = calcularMudancasLocais(estado.espelhoProgresso.metas || {}, mapaAtual, estado.hadChaves.metas || [], agoraOuSeedTelegram(estado.hadChaves.metas, agora), iguaisConteudoMeta);
        metasFinal = mergerPorChaveMaisRecente(remoto.metas || {}, comMudancas);
    }
    let categoriasFinancasFinal = remoto.categoriasFinancas || {};
    if (possuo("categoriasFinancas")) {
        const mapaAtual = categoriasParaMapa(categoriasLocais.categoriasFinancas);
        const { doc: comMudancas } = calcularMudancasLocais(estado.espelhoProgresso.categoriasFinancas || {}, mapaAtual, estado.hadChaves.categoriasFinancas || [], agoraOuSeedTelegram(estado.hadChaves.categoriasFinancas, agora), iguaisConteudoCategoriaFinancas);
        categoriasFinancasFinal = mergerPorChaveMaisRecente(remoto.categoriasFinancas || {}, comMudancas);
    }
    let contasFixasFinal = remoto.contasFixas || {};
    if (possuo("contasFixas")) {
        const mapaAtual = arrayComIdParaMapa(categoriasLocais.contasFixas);
        const { doc: comMudancas } = calcularMudancasLocaisContasFixas(estado.espelhoProgresso.contasFixas || {}, mapaAtual, estado.hadChaves.contasFixas || [], agoraOuSeedTelegram(estado.hadChaves.contasFixas, agora));
        contasFixasFinal = mergerContasFixas(remoto.contasFixas || {}, comMudancas);
    }
    let orcamentosFinal = remoto.orcamentos || {};
    if (possuo("orcamentos")) {
        const mapaAtual = orcamentosParaMapa(categoriasLocais.orcamentos);
        const { doc: comMudancas } = calcularMudancasLocais(estado.espelhoProgresso.orcamentos || {}, mapaAtual, estado.hadChaves.orcamentos || [], agoraOuSeedTelegram(estado.hadChaves.orcamentos, agora), iguaisConteudoOrcamento);
        orcamentosFinal = mergerPorChaveMaisRecente(remoto.orcamentos || {}, comMudancas);
    }
    let historicoInvestFinal = remoto.historicoInvestimentos || {};
    if (possuo("historicoInvestimentos")) {
        const mapaAtual = arrayAnotacoesParaMapa(categoriasLocais.historicoInvestimentos);
        const { doc: comMudancas } = calcularMudancasLocais(estado.espelhoProgresso.historicoInvestimentos || {}, mapaAtual, estado.hadChaves.historicoInvestimentos || [], agoraOuSeedTelegram(estado.hadChaves.historicoInvestimentos, agora), iguaisConteudoInvestimento);
        historicoInvestFinal = mergerPorChaveMaisRecente(remoto.historicoInvestimentos || {}, comMudancas);
    }

    // --- Stats (XP/maestria/dano de chefão) por delta -- categoria não possuída republica o que já
    // --- estava publicado, sem recalcular (nunca "zera" a contribuição de um aparelho que não rastreia essa stat) ---
    let deltaPontos = estado.statsPublicado.pontosAcumulados || { total: 0 };
    let deltaMaestria = estado.statsPublicado.maestriaAcumulada || {};
    if (possuo("statsOwn")) {
        const pontosAntesDoMerge = categoriasLocais.statsOwn.pontosAcumulados || 0;
        const maestriaAntesDoMerge = categoriasLocais.statsOwn.maestriaAcumulada || {};
        deltaPontos = calcularContribuicaoPropriaPorDelta({ total: pontosAntesDoMerge }, { total: estado.statsNoUltimoSync.pontosAcumulados || 0 }, estado.statsPublicado.pontosAcumulados || { total: 0 });
        deltaMaestria = calcularContribuicaoPropriaPorDelta(maestriaAntesDoMerge, estado.statsNoUltimoSync.maestriaAcumulada || {}, estado.statsPublicado.maestriaAcumulada || {});
    }
    let deltaDanoChefoes = estado.statsPublicado.danoChefoes || {};
    if (possuo("chefoes")) {
        const danoChefoesAntesDoMerge = {};
        categoriasLocais.chefoes.forEach(c => { danoChefoesAntesDoMerge[c.id] = c.maxHp - c.hp; });
        // Respawn/revivificação desde a ÚLTIMA sincronização deste aparelho: o espelho mostrava
        // "selado", mas o conteúdo JÁ MESCLADO agora mostra "ativo" -- reseta a própria leitura e a
        // contagem (baseline/publicado) desse chefão pra 0, senão um HP local atrasado (do ciclo
        // antigo) seria comparado contra uma baseline igualmente atrasada e se acharia no direito de
        // publicar a diferença como dano/cura real, inflando/reduzindo o total por puro atraso.
        for (const chave of Object.keys(chefoesContentBruto)) {
            const eraSeladoNoEspelho = (estado.espelhoProgresso.chefoes || {})[chave] && (estado.espelhoProgresso.chefoes || {})[chave].estado === "selado";
            if (eraSeladoNoEspelho && chefoesContentBruto[chave].estado === "ativo") {
                danoChefoesAntesDoMerge[chave] = 0;
                estado.statsNoUltimoSync.danoChefoes[chave] = 0;
                estado.statsPublicado.danoChefoes[chave] = 0;
            }
        }
        deltaDanoChefoes = calcularContribuicaoPropriaPorDelta(danoChefoesAntesDoMerge, estado.statsNoUltimoSync.danoChefoes || {}, estado.statsPublicado.danoChefoes || {});
    }
    const statsFinal = { ...(remoto.stats || {}), [meuId]: { atualizadoEm: agora, pontosAcumulados: deltaPontos, maestriaAcumulada: deltaMaestria, danoChefoes: deltaDanoChefoes } };
    const pontosFinal = valorFinalComOutrosDispositivos(deltaPontos, statsFinal, meuId, s => s.pontosAcumulados).total;
    const maestriaFinal = valorFinalComOutrosDispositivos(deltaMaestria, statsFinal, meuId, s => s.maestriaAcumulada);
    const danoChefoesFinal = valorFinalComOutrosDispositivos(deltaDanoChefoes, statsFinal, meuId, s => s.danoChefoes || {});

    // --- Biblioteca (organização + anotações) ---
    let bibliotecaFinal = remoto.biblioteca || {};
    if (possuo("biblioteca")) {
        const mapaAtual = arrayBibliotecaParaMapa(categoriasLocais.biblioteca);
        const { doc: comMudancas } = calcularMudancasLocaisBiblioteca(estado.espelhoProgresso.biblioteca || {}, mapaAtual, estado.hadChaves.biblioteca || [], agoraOuSeedTelegram(estado.hadChaves.biblioteca, agora), bibliotecaIguaisPorConteudo);
        bibliotecaFinal = mergerBiblioteca(remoto.biblioteca || {}, comMudancas);
    }

    // --- Objetivos + marcos ---
    let objetivosFinal = remoto.objetivos || {};
    if (possuo("objetivos")) {
        const mapaAtual = arrayComIdParaMapa(categoriasLocais.objetivos);
        const { doc: comMudancas } = calcularMudancasLocaisObjetivos(estado.espelhoProgresso.objetivos || {}, mapaAtual, estado.hadChaves.objetivos || [], agoraOuSeedTelegram(estado.hadChaves.objetivos, agora), objetivosIguaisPorConteudo);
        objetivosFinal = mergerObjetivos(remoto.objetivos || {}, comMudancas);
    }

    // --- Chefões: completa a transição ativo<->selado -- SEMPRE roda (mesmo sem possuo("chefoes")):
    // --- é pura e a soma de dano entre aparelhos pode selar/reviver um chefão que ESTE aparelho não
    // --- rastreia localmente, mas que outro aparelho ainda vê como "ativo" até esta passada completar.
    const { chefoesContentFinal, novasConquistas } = completarTransicaoChefoes(chefoesContentBruto, danoChefoesFinal, agora, diasRespawnMs);

    // --- Recompensas, lembretes ---
    let recompensasFinal = remoto.recompensas || {};
    if (possuo("recompensas")) {
        const mapaAtual = arrayComIdParaMapa(categoriasLocais.recompensas);
        const { doc: comMudancas } = calcularMudancasLocais(estado.espelhoProgresso.recompensas || {}, mapaAtual, estado.hadChaves.recompensas || [], agoraOuSeedTelegram(estado.hadChaves.recompensas, agora), iguaisConteudoRecompensa);
        recompensasFinal = mergerPorChaveMaisRecente(remoto.recompensas || {}, comMudancas);
    }
    let lembretesFinal = remoto.lembretes || {};
    if (possuo("lembretes")) {
        const mapaAtual = lembretesParaMapa(categoriasLocais.lembretes);
        const { doc: comMudancas } = calcularMudancasLocais(estado.espelhoProgresso.lembretes || {}, mapaAtual, estado.hadChaves.lembretes || [], agoraOuSeedTelegram(estado.hadChaves.lembretes, agora), iguaisConteudoLembrete);
        lembretesFinal = mergerPorChaveMaisRecente(remoto.lembretes || {}, comMudancas);
    }

    // --- Histórico de conquistas: igual às outras categorias simples QUANDO possuída; mas uma
    // --- conquista nova gerada por completarTransicaoChefoes (acima) entra mesmo sem a categoria ser
    // --- possuída (chave sempre nova, nunca colide com nada que já exista no documento remoto) --
    // --- preserva a garantia de ordem (transição de chefão ANTES do merge de conquistas) nos dois casos.
    let conquistasFinal;
    if (possuo("historicoConquistas")) {
        const mapaAtual = arrayAnotacoesParaMapa([...novasConquistas, ...categoriasLocais.historicoConquistas]);
        const { doc: comMudancas } = calcularMudancasLocais(estado.espelhoProgresso.historicoConquistas || {}, mapaAtual, estado.hadChaves.historicoConquistas || [], agoraOuSeedTelegram(estado.hadChaves.historicoConquistas, agora), iguaisConteudoConquista);
        conquistasFinal = mergerPorChaveMaisRecente(remoto.historicoConquistas || {}, comMudancas);
    } else if (novasConquistas.length) {
        conquistasFinal = mergerPorChaveMaisRecente(remoto.historicoConquistas || {}, arrayAnotacoesParaMapa(novasConquistas));
    } else {
        conquistasFinal = remoto.historicoConquistas || {};
    }

    // --- HP/streak/histórico diário: NUNCA mescla sozinho quando os dois lados divergem do espelho --
    // --- ver bloco grande de comentário na versão original (script.js) pra todo o raciocínio. Um
    // --- chamador que não fornece `vital` nunca participa da decisão (nem publica, nem é sobrescrito)
    // --- -- mas ainda recebe de volta um conflito JÁ pendente de uma passada anterior, se houver, pra
    // --- nunca se perder em silêncio.
    let vitalFinal, vitalSeguroParaAplicar, vitalConflict;
    let espelhoVitalParaCongelar = estado.espelhoProgresso.vital || null;
    if (possuo("vital")) {
        const vitalLocalAgora = categoriasLocais.vital;
        const espelhoVital = estado.espelhoProgresso.vital || null;
        const vitalRemoto = remoto.vital || null;
        vitalSeguroParaAplicar = true;
        if (vitalResolvidoRecentemente) {
            vitalFinal = vitalLocalAgora;
            vitalResolvidoRecentemente = false;
        } else if (conflitoVitalPendenteTelegram) {
            vitalFinal = vitalRemoto || espelhoVital || vitalLocalAgora;
            vitalSeguroParaAplicar = false;
        } else if (!espelhoVital) {
            if (!vitalRemoto || vitalEhPristino(vitalLocalAgora)) {
                vitalFinal = vitalRemoto || vitalLocalAgora;
            } else {
                conflitoVitalPendenteTelegram = { local: vitalLocalAgora, remoto: vitalRemoto };
                vitalFinal = vitalRemoto;
                vitalSeguroParaAplicar = false;
            }
        } else {
            const localMudou = !vitalIguais(vitalLocalAgora, espelhoVital);
            const remotoMudou = vitalRemoto ? !vitalIguais(vitalRemoto, espelhoVital) : false;
            if (localMudou && remotoMudou) {
                conflitoVitalPendenteTelegram = { local: vitalLocalAgora, remoto: vitalRemoto };
                vitalFinal = vitalRemoto;
                vitalSeguroParaAplicar = false;
            } else if (remotoMudou) {
                vitalFinal = vitalRemoto;
            } else {
                vitalFinal = vitalLocalAgora;
            }
        }
        espelhoVitalParaCongelar = espelhoVital;
        vitalConflict = conflitoVitalPendenteTelegram;
    } else {
        vitalFinal = remoto.vital || null;
        vitalSeguroParaAplicar = false;
        vitalConflict = conflitoVitalPendenteTelegram;
    }

    const progressoFinal = {
        itens: itensFinal, srsItens: srsFinal, srsRevisoesLog: logFinal, stats: statsFinal, biblioteca: bibliotecaFinal,
        objetivos: objetivosFinal, recompensas: recompensasFinal, lembretes: lembretesFinal, historicoConquistas: conquistasFinal,
        chefoes: chefoesContentFinal,
        lancamentos: lancamentosFinal, metas: metasFinal, categoriasFinancas: categoriasFinancasFinal,
        contasFixas: contasFixasFinal, orcamentos: orcamentosFinal, historicoInvestimentos: historicoInvestFinal,
        vital: vitalFinal
    };

    if (JSON.stringify(progressoFinal) !== JSON.stringify(remoto)) {
        await escreverDocumentoMarcadoTelegram(api, TAG_PROGRESSO_TELEGRAM, ARQUIVO_PROGRESSO_TELEGRAM, progressoFinal, "Progresso do RPG HARDCORE: missões, XP, cards de revisão e biblioteca");
    }

    estado.espelhoProgresso = progressoFinal;
    // NUNCA avança o espelho de vital enquanto o conflito não for resolvido (ver comentário na versão
    // original) -- só relevante quando este chamador possui `vital`; um chamador que não possui nunca
    // escreveu nele de qualquer forma.
    if (possuo("vital") && !vitalSeguroParaAplicar) estado.espelhoProgresso.vital = espelhoVitalParaCongelar;
    if (possuo("itens")) estado.hadChaves.itens = Object.keys(itensFinal).filter(k => !itensFinal[k].removido);
    if (possuo("srsItens")) estado.hadChaves.srsItens = Object.keys(srsFinal).filter(k => !srsFinal[k].removido);
    if (possuo("biblioteca")) estado.hadChaves.biblioteca = Object.keys(bibliotecaFinal).filter(k => !bibliotecaFinal[k].removido);
    if (possuo("objetivos")) estado.hadChaves.objetivos = Object.keys(objetivosFinal).filter(k => !objetivosFinal[k].removido);
    if (possuo("recompensas")) estado.hadChaves.recompensas = Object.keys(recompensasFinal).filter(k => !recompensasFinal[k].removido);
    if (possuo("lembretes")) estado.hadChaves.lembretes = Object.keys(lembretesFinal).filter(k => !lembretesFinal[k].removido);
    if (possuo("historicoConquistas")) estado.hadChaves.historicoConquistas = Object.keys(conquistasFinal).filter(k => !conquistasFinal[k].removido);
    if (possuo("chefoes")) estado.hadChaves.chefoes = Object.keys(chefoesContentFinal).filter(k => !chefoesContentFinal[k].removido);
    if (possuo("lancamentos")) estado.hadChaves.lancamentos = Object.keys(lancamentosFinal).filter(k => !lancamentosFinal[k].removido);
    if (possuo("metas")) estado.hadChaves.metas = Object.keys(metasFinal).filter(k => !metasFinal[k].removido);
    if (possuo("categoriasFinancas")) estado.hadChaves.categoriasFinancas = Object.keys(categoriasFinancasFinal).filter(k => !categoriasFinancasFinal[k].removido);
    if (possuo("contasFixas")) estado.hadChaves.contasFixas = Object.keys(contasFixasFinal).filter(k => !contasFixasFinal[k].removido);
    if (possuo("orcamentos")) estado.hadChaves.orcamentos = Object.keys(orcamentosFinal).filter(k => !orcamentosFinal[k].removido);
    if (possuo("historicoInvestimentos")) estado.hadChaves.historicoInvestimentos = Object.keys(historicoInvestFinal).filter(k => !historicoInvestFinal[k].removido);
    estado.statsNoUltimoSync = { pontosAcumulados: pontosFinal, maestriaAcumulada: maestriaFinal, danoChefoes: danoChefoesFinal };
    estado.statsPublicado = { pontosAcumulados: deltaPontos, maestriaAcumulada: deltaMaestria, danoChefoes: deltaDanoChefoes };

    return {
        estado, remoto, progressoFinal,
        itensFinal, srsFinal, logFinal, chefoesContentFinal, danoChefoesFinal, novasConquistas,
        lancamentosFinal, metasFinal, categoriasFinancasFinal, contasFixasFinal, orcamentosFinal, historicoInvestFinal,
        bibliotecaFinal, objetivosFinal, recompensasFinal, lembretesFinal, conquistasFinal,
        pontosFinal, maestriaFinal,
        vitalFinal, vitalSeguroParaAplicar, vitalConflict
    };
}

// Sincronização separada e leve da posição de leitura (ver cabeçalho da seção original em script.js).
// `atual`: mapa {chaveConteudo: {pagina}} já montado pelo chamador a partir do seu próprio estado local.
export async function sincronizarPosicoes(api, estado, agora, atual) {
    const remoto = (await lerDocumentoMarcadoTelegram(api, TAG_POSICOES_TELEGRAM, ARQUIVO_POSICOES_TELEGRAM)) || {};
    const { doc: comMudancas } = calcularMudancasLocais(estado.espelhoPosicoes || {}, atual, estado.hadChavesPosicoes || [], agoraOuSeedTelegram(estado.hadChavesPosicoes, agora), (a, b) => a.pagina === b.pagina);
    const posicoesFinal = mergerPosicoesLeitura(remoto, comMudancas);
    if (JSON.stringify(posicoesFinal) !== JSON.stringify(remoto)) {
        await escreverDocumentoMarcadoTelegram(api, TAG_POSICOES_TELEGRAM, ARQUIVO_POSICOES_TELEGRAM, posicoesFinal, "Posições de leitura do RPG HARDCORE");
    }
    estado.espelhoPosicoes = posicoesFinal;
    estado.hadChavesPosicoes = Object.keys(posicoesFinal).filter(k => !posicoesFinal[k].removido);
    return { estado, posicoesFinal };
}
