// Testes de paridade do motor de sincronização (sync-engine.js), sem depender de credenciais reais
// de Telegram: o transporte (api.search/files/upload/download/remove) é simulado em memória, só pra
// exercitar a lógica de merge/orquestração de ponta a ponta (o que de fato mudou nesta extração).
// Roda com: node --experimental-vm-modules sync-engine.test.mjs (ou só `node sync-engine.test.mjs`,
// já que não usa nenhuma API experimental -- import() dinâmico e ESM top-level já são estáveis).
import assert from "node:assert/strict";
import * as se from "./sync-engine.js";

let totalTestes = 0, falhas = 0;
function teste(nome, fn) {
    totalTestes++;
    try { fn(); console.log(`ok - ${nome}`); }
    catch (e) { falhas++; console.error(`FALHOU - ${nome}`); console.error(e); }
}
async function testeAsync(nome, fn) {
    totalTestes++;
    try { await fn(); console.log(`ok - ${nome}`); }
    catch (e) { falhas++; console.error(`FALHOU - ${nome}`); console.error(e); }
}

// --- Fake "Telegram": um documento marcado por tag, guardado em memória --------------------------
function criarApiFake() {
    const mensagens = []; // { id, legenda, nomeArquivo, tamanho, data, bytes }
    let proximoId = 1;
    return {
        async search(tag) { return mensagens.filter(m => m.legenda.includes(tag)).map(semBytes); },
        async files() { return mensagens.map(semBytes); },
        async upload(nome, bytes, legenda) {
            const m = { id: proximoId++, legenda, nomeArquivo: nome, tamanho: bytes.byteLength, data: Date.now() / 1000, bytes };
            mensagens.push(m);
            return semBytes(m);
        },
        async download(id) {
            const m = mensagens.find(m => m.id === id);
            if (!m) throw new Error("mensagem não encontrada");
            return m.bytes;
        },
        async remove(ids) {
            for (const id of ids) {
                const i = mensagens.findIndex(m => m.id === id);
                if (i >= 0) mensagens.splice(i, 1);
            }
        }
    };
    function semBytes(m) { const { bytes, ...resto } = m; return resto; }
}

// ---------------------------------------------------------------------------------------------
// 1. Primitivas puras (sanidade básica -- confirma que a extração não alterou a lógica em si)
// ---------------------------------------------------------------------------------------------

teste("mergerPorChaveMaisRecente: item mais novo vence, chave exclusiva de cada lado sobrevive", () => {
    const a = { x: { v: 1, atualizadoEm: 10 }, y: { v: "só-a", atualizadoEm: 5 } };
    const b = { x: { v: 2, atualizadoEm: 20 }, z: { v: "só-b", atualizadoEm: 1 } };
    const out = se.mergerPorChaveMaisRecente(a, b);
    assert.equal(out.x.v, 2);
    assert.equal(out.y.v, "só-a");
    assert.equal(out.z.v, "só-b");
});

teste("mergerPorChaveMaisRecente: empate -> 'a' vence (convenção: 'a' é sempre o remoto)", () => {
    const a = { x: { v: "remoto", atualizadoEm: 5 } };
    const b = { x: { v: "local-novo-aqui", atualizadoEm: 5 } };
    assert.equal(se.mergerPorChaveMaisRecente(a, b).x.v, "remoto");
});

teste("calcularContribuicaoPropriaPorDelta: só soma a DIFERENÇA desde o último sync, nunca o total bruto", () => {
    const delta1 = se.calcularContribuicaoPropriaPorDelta({ total: 150 }, { total: 100 }, { total: 0 });
    assert.equal(delta1.total, 50);
    // 2ª rodada: local avançou de 150 pra 170, publica mais +20 por cima do que já tinha publicado
    const delta2 = se.calcularContribuicaoPropriaPorDelta({ total: 170 }, { total: 150 }, delta1);
    assert.equal(delta2.total, 70);
});

teste("valorFinalComOutrosDispositivos: nunca soma a própria chave 2x", () => {
    const stats = { devA: { pontosAcumulados: { total: 50 } }, devB: { pontosAcumulados: { total: 30 } } };
    const total = se.valorFinalComOutrosDispositivos({ total: 50 }, stats, "devA", s => s.pontosAcumulados);
    assert.equal(total.total, 80); // 50 (próprio, já publicado) + 30 (devB) -- nunca 50+50+30
});

teste("completarTransicaoChefoes: é pura -- devolve novasConquistas em vez de mutar um array global", () => {
    const bruto = { "1": { nome: "Procrastinação", maxHp: 100, estado: "ativo", dataSelado: null, respawnEm: null } };
    const { chefoesContentFinal, novasConquistas } = se.completarTransicaoChefoes(bruto, { "1": 100 }, 1000, 5 * 86400000);
    assert.equal(chefoesContentFinal["1"].estado, "selado");
    assert.equal(novasConquistas.length, 1);
    assert.equal(novasConquistas[0].titulo, "Procrastinação");
});

// ---------------------------------------------------------------------------------------------
// 2. Ciclo completo "site" (todas as categorias possuídas) -- 2 "aparelhos" via o mesmo documento fake
// ---------------------------------------------------------------------------------------------

function categoriasCompletas(dadosFake) {
    return {
        itens: dadosFake.itens,
        statsOwn: { pontosAcumulados: dadosFake.pontosAcumulados, maestriaAcumulada: dadosFake.maestriaAcumulada },
        srsItens: dadosFake.srsItems, srsRevisoesLog: dadosFake.srsRevisoesLog,
        chefoes: dadosFake.chefoes, biblioteca: dadosFake.biblioteca, objetivos: dadosFake.objetivos,
        recompensas: dadosFake.recompensas, lembretes: dadosFake.lembretes, historicoConquistas: dadosFake.historicoConquistas,
        lancamentos: dadosFake.financas.lancamentos, metas: dadosFake.financas.metas,
        categoriasFinancas: dadosFake.financas.categorias, contasFixas: dadosFake.financas.contasFixas,
        orcamentos: dadosFake.financas.orcamentos, historicoInvestimentos: dadosFake.financas.investimentos.historico,
        vital: { hp: dadosFake.hp, maxHp: dadosFake.maxHp, streakAtual: 0, streakRecorde: 0, historicoDiario: [], ultimaData: null }
    };
}
function dadosFakeVazio() {
    return {
        itens: [], pontosAcumulados: 0, maestriaAcumulada: {}, srsItems: [], srsRevisoesLog: [],
        chefoes: [], biblioteca: [], objetivos: [], recompensas: [], lembretes: {}, historicoConquistas: [],
        financas: { lancamentos: [], metas: [], categorias: [], contasFixas: [], orcamentos: {}, investimentos: { historico: [] } },
        hp: 300, maxHp: 300
    };
}

await testeAsync("ciclo completo: missão concluída no aparelho A aparece no aparelho B depois de sincronizar", async () => {
    const api = criarApiFake();
    const estadoA = se.estadoSyncTelegramPadrao();
    const estadoB = se.estadoSyncTelegramPadrao();
    const dadosA = dadosFakeVazio();
    dadosA.itens.push({ id: 1, descricao: "Estudar 1h", pontos: 10, atributos: ["disciplina"], categoria: "estudo", recorrencia: { tipo: "diaria" }, chefaoId: null, feitoEm: { "2026-01-01": { valor: true, atualizadoEm: 1000 } } });
    dadosA.pontosAcumulados = 10;

    const r1 = await se.sincronizarProgresso(api, estadoA, 1000, "devA", categoriasCompletas(dadosA));
    assert.equal(Object.keys(r1.itensFinal).length, 1);

    const dadosB = dadosFakeVazio();
    const r2 = await se.sincronizarProgresso(api, estadoB, 2000, "devB", categoriasCompletas(dadosB));
    assert.equal(r2.itensFinal["1"].descricao, "Estudar 1h");
    assert.deepEqual(r2.itensFinal["1"].feitoEm["2026-01-01"], { valor: true, atualizadoEm: 1000 });
    // B não tinha XP nenhum próprio -- o total final deve refletir só a contribuição de A (10), nunca 0 nem dobrado.
    assert.equal(r2.pontosFinal, 10);
});

await testeAsync("ciclo completo: dano de chefão por dois aparelhos SOMA (nunca sobrescreve)", async () => {
    const api = criarApiFake();
    const estadoA = se.estadoSyncTelegramPadrao();
    const estadoB = se.estadoSyncTelegramPadrao();
    const dadosA = dadosFakeVazio();
    dadosA.chefoes.push({ id: 7, nome: "Chefão Teste", hp: 100, maxHp: 100, estado: "ativo", dataSelado: null, respawnEm: null });
    const dadosB = dadosFakeVazio();
    dadosB.chefoes.push({ id: 7, nome: "Chefão Teste", hp: 100, maxHp: 100, estado: "ativo", dataSelado: null, respawnEm: null });

    // Os dois aparelhos sincronizam uma vez pra conhecer o chefão (hadChaves fica preenchido).
    await se.sincronizarProgresso(api, estadoA, 1000, "devA", categoriasCompletas(dadosA));
    await se.sincronizarProgresso(api, estadoB, 1100, "devB", categoriasCompletas(dadosB));

    // A aplica 40 de dano localmente, B aplica outros 40 (cada um só viu a PRÓPRIA parte).
    dadosA.chefoes[0].hp = 60;
    dadosB.chefoes[0].hp = 60;

    const rA = await se.sincronizarProgresso(api, estadoA, 2000, "devA", categoriasCompletas(dadosA));
    assert.equal(rA.danoChefoesFinal["7"], 40); // só o dano de A publicado até aqui

    const rB = await se.sincronizarProgresso(api, estadoB, 2100, "devB", categoriasCompletas(dadosB));
    assert.equal(rB.danoChefoesFinal["7"], 80); // soma dos dois -- NUNCA 40 (sobrescrito) nem 120 (contado 2x por alguém)
    assert.equal(rB.chefoesContentFinal["7"].estado, "ativo"); // 80/100 ainda não selou
});

await testeAsync("ciclo completo: chefão selado por soma de dano gera conquista sem duplicar em sincronizações seguintes", async () => {
    const api = criarApiFake();
    const estadoA = se.estadoSyncTelegramPadrao();
    const estadoB = se.estadoSyncTelegramPadrao();
    const dadosA = dadosFakeVazio();
    dadosA.chefoes.push({ id: 9, nome: "Chefão Final", hp: 100, maxHp: 100, estado: "ativo", dataSelado: null, respawnEm: null });
    const dadosB = dadosFakeVazio();
    dadosB.chefoes.push({ id: 9, nome: "Chefão Final", hp: 100, maxHp: 100, estado: "ativo", dataSelado: null, respawnEm: null });
    await se.sincronizarProgresso(api, estadoA, 1000, "devA", categoriasCompletas(dadosA));
    await se.sincronizarProgresso(api, estadoB, 1100, "devB", categoriasCompletas(dadosB));

    // B dá o golpe final sozinho (100 de dano, hp bruto local chega a 0) -- A não mudou desde o
    // baseline (hp ainda 100), então o dano final é só o de B, e já é o suficiente pra selar.
    dadosB.chefoes[0].hp = 0;
    const rB = await se.sincronizarProgresso(api, estadoB, 2000, "devB", categoriasCompletas(dadosB));
    assert.equal(rB.chefoesContentFinal["9"].estado, "selado");
    assert.equal(rB.novasConquistas.length, 1);
    assert.equal(Object.values(rB.conquistasFinal).filter(c => c.tipo === "Chefão").length, 1);

    // A sincroniza depois -- a MESMA conquista não pode aparecer de novo (chave já existe no remoto).
    dadosA.chefoes[0].hp = 0; // A também já tinha percebido a própria metade do dano
    const rA = await se.sincronizarProgresso(api, estadoA, 2100, "devA", categoriasCompletas(dadosA));
    assert.equal(Object.values(rA.conquistasFinal).filter(c => c.tipo === "Chefão").length, 1, "não deve duplicar a conquista");
});

await testeAsync("ciclo completo: respawn reseta a baseline de dano (não confunde revivificação com dano/cura)", async () => {
    const api = criarApiFake();
    const estadoA = se.estadoSyncTelegramPadrao();
    const dadosA = dadosFakeVazio();
    dadosA.chefoes.push({ id: 3, nome: "Respawn Teste", hp: 100, maxHp: 100, estado: "ativo", dataSelado: null, respawnEm: null });
    await se.sincronizarProgresso(api, estadoA, 1000, "devA", categoriasCompletas(dadosA));

    dadosA.chefoes[0].hp = 0; // sela
    await se.sincronizarProgresso(api, estadoA, 2000, "devA", categoriasCompletas(dadosA));
    assert.equal(estadoA.espelhoProgresso.chefoes["3"].estado, "selado");

    // Respawna localmente (simula verificarRespawnChefoes do site: hp volta ao máximo, estado "ativo").
    dadosA.chefoes[0] = { id: 3, nome: "Respawn Teste", hp: 100, maxHp: 100, estado: "ativo", dataSelado: null, respawnEm: null };
    const r = await se.sincronizarProgresso(api, estadoA, 3000, "devA", categoriasCompletas(dadosA));
    assert.equal(r.chefoesContentFinal["3"].estado, "ativo");
    assert.equal(r.danoChefoesFinal["3"], 0, "dano do ciclo antigo não pode sobrar pro ciclo novo");
});

// ---------------------------------------------------------------------------------------------
// 3. Conflito de HP/streak -- as três invariantes
// ---------------------------------------------------------------------------------------------

await testeAsync("conflito vital: dois lados divergem do espelho -> conflito pendente, nunca aplica nenhum dos dois em silêncio", async () => {
    const api = criarApiFake();
    const estadoA = se.estadoSyncTelegramPadrao();
    const estadoB = se.estadoSyncTelegramPadrao();
    const dadosA = dadosFakeVazio(), dadosB = dadosFakeVazio();
    // Os dois começam "pristinos" (nunca jogaram) -- só nesse caso a 1ª sincronização adota a nuvem
    // em silêncio sem levantar conflito (ver vitalEhPristino). Isso estabelece um espelho COMUM antes
    // de qualquer divergência de verdade.
    const vitalPristino = { hp: 300, maxHp: 300, streakAtual: 0, streakRecorde: 0, historicoDiario: [], ultimaData: null };
    const r1 = await se.sincronizarProgresso(api, estadoA, 1000, "devA", { ...categoriasCompletas(dadosA), vital: vitalPristino });
    assert.equal(r1.vitalSeguroParaAplicar, true);
    await se.sincronizarProgresso(api, estadoB, 1100, "devB", { ...categoriasCompletas(dadosB), vital: vitalPristino });

    // Agora os dois mudam HP de formas DIFERENTES desde o espelho (pristino) confirmado.
    const vitalA2 = { hp: 200, maxHp: 300, streakAtual: 3, streakRecorde: 5, historicoDiario: [], ultimaData: "2026-01-02" };
    const vitalB2 = { hp: 180, maxHp: 300, streakAtual: 4, streakRecorde: 5, historicoDiario: [], ultimaData: "2026-01-02" };
    const rA2 = await se.sincronizarProgresso(api, estadoA, 2000, "devA", { ...categoriasCompletas(dadosA), vital: vitalA2 });
    assert.equal(rA2.vitalSeguroParaAplicar, true, "A sincronizou antes de B -- só A mudou até aqui, aplica normalmente");

    const rB2 = await se.sincronizarProgresso(api, estadoB, 2100, "devB", { ...categoriasCompletas(dadosB), vital: vitalB2 });
    assert.equal(rB2.vitalSeguroParaAplicar, false, "B diverge do espelho E do remoto (que já tem a mudança de A) -- conflito");
    assert.ok(rB2.vitalConflict, "conflito deve ser reportado pro chamador, nunca descartado em silêncio");
    assert.equal(rB2.vitalFinal.hp, vitalA2.hp, "enquanto pendente, publica/preserva a nuvem como estava -- nunca o lado ainda não escolhido");
    // Limpa o conflito pendente (singleton em memória do módulo, compartilhado entre os testes neste
    // arquivo -- num processo real cada dispositivo tem seu PRÓPRIO sync-engine.js carregado, nunca
    // dividido entre dois "aparelhos" como aqui; sem isso o próximo teste herdaria este conflito).
    se.resolverConflitoVital("remoto");
});

await testeAsync("conflito vital: resolverConflitoVital publica a escolha sem reabrir o mesmo conflito na sincronização seguinte", async () => {
    const api = criarApiFake();
    const estadoA = se.estadoSyncTelegramPadrao();
    const estadoB = se.estadoSyncTelegramPadrao();
    const dadosA = dadosFakeVazio(), dadosB = dadosFakeVazio();
    const vital0 = { hp: 300, maxHp: 300, streakAtual: 0, streakRecorde: 0, historicoDiario: [], ultimaData: null }; // pristino -- estabelece espelho comum sem conflito
    await se.sincronizarProgresso(api, estadoA, 1000, "devA", { ...categoriasCompletas(dadosA), vital: vital0 });
    await se.sincronizarProgresso(api, estadoB, 1100, "devB", { ...categoriasCompletas(dadosB), vital: vital0 });

    const vitalA2 = { ...vital0, hp: 200, streakAtual: 2, historicoDiario: [{ d: 1 }], ultimaData: "2026-01-01" };
    const vitalB2 = { ...vital0, hp: 150, streakAtual: 2, historicoDiario: [{ d: 1 }], ultimaData: "2026-01-01" };
    await se.sincronizarProgresso(api, estadoA, 2000, "devA", { ...categoriasCompletas(dadosA), vital: vitalA2 });
    const rB2 = await se.sincronizarProgresso(api, estadoB, 2100, "devB", { ...categoriasCompletas(dadosB), vital: vitalB2 });
    assert.equal(rB2.vitalSeguroParaAplicar, false);
    assert.ok(se.obterConflitoVitalPendente(), "conflito deve ficar pendente em memória até o usuário escolher");

    const vencedor = se.resolverConflitoVital("local"); // usuário escolhe "este aparelho" (B)
    assert.equal(vencedor.hp, 150);
    assert.equal(se.obterConflitoVitalPendente(), null);

    // Próxima sincronização de B: publica a escolha sem reabrir o conflito.
    const rB3 = await se.sincronizarProgresso(api, estadoB, 2200, "devB", { ...categoriasCompletas(dadosB), vital: vencedor });
    assert.equal(rB3.vitalFinal.hp, 150);
    assert.equal(rB3.vitalConflict, null, "não pode reabrir o mesmo conflito imediatamente após a escolha");
});

// ---------------------------------------------------------------------------------------------
// 4. Cliente PARCIAL (o caso do Android na Fase 3): só possui itens/chefões/statsOwn -- nunca toca
//    em categorias que não entende, e ainda assim contribui corretamente pra elas quando relevante
//    (conquista nova de um chefão selado por ele).
// ---------------------------------------------------------------------------------------------

await testeAsync("cliente parcial: não apaga/zera categorias que não possui (ex: lembretes, financas)", async () => {
    const api = criarApiFake();
    const estadoSite = se.estadoSyncTelegramPadrao();
    const dadosSite = dadosFakeVazio();
    dadosSite.lembretes = { "2026-01-01": [{ id: 1, texto: "Pagar conta" }] };
    dadosSite.financas.lancamentos = [{ id: 1, data: "2026-01-01", tipo: "saida", categoria: "Casa", valor: 100, descricao: "Aluguel" }];
    await se.sincronizarProgresso(api, estadoSite, 1000, "site", categoriasCompletas(dadosSite));

    // "Android": só possui itens/chefoes/statsOwn.
    const estadoAndroid = se.estadoSyncTelegramPadrao();
    const categoriasAndroid = {
        itens: [{ id: 50, descricao: "Missão do Android", pontos: 5, atributos: [], categoria: "geral", recorrencia: { tipo: "diaria" }, chefaoId: null, feitoEm: {} }],
        statsOwn: { pontosAcumulados: 0, maestriaAcumulada: {} },
        chefoes: []
    };
    const r = await se.sincronizarProgresso(api, estadoAndroid, 2000, "android", categoriasAndroid);
    assert.equal(Object.keys(r.lembretesFinal).length, 1, "lembretes do site devem sobreviver intactos");
    assert.equal(Object.keys(r.lancamentosFinal).length, 1, "lançamentos do site devem sobreviver intactos");
    assert.equal(Object.values(r.itensFinal).some(i => i.descricao === "Missão do Android"), true, "a missão nova do Android deve aparecer");
});

await testeAsync("cliente parcial: sela um chefão -> a conquista nova aparece no documento mesmo sem possuir historicoConquistas", async () => {
    const api = criarApiFake();
    const estadoAndroid = se.estadoSyncTelegramPadrao();
    const categoriasAndroid1 = {
        itens: [], statsOwn: { pontosAcumulados: 0, maestriaAcumulada: {} },
        chefoes: [{ id: 99, nome: "Chefão do Android", hp: 10, maxHp: 10, estado: "ativo", dataSelado: null, respawnEm: null }]
    };
    await se.sincronizarProgresso(api, estadoAndroid, 1000, "android", categoriasAndroid1);

    const categoriasAndroid2 = {
        itens: [], statsOwn: { pontosAcumulados: 0, maestriaAcumulada: {} },
        chefoes: [{ id: 99, nome: "Chefão do Android", hp: 0, maxHp: 10, estado: "ativo", dataSelado: null, respawnEm: null }]
    };
    const r = await se.sincronizarProgresso(api, estadoAndroid, 2000, "android", categoriasAndroid2);
    assert.equal(r.chefoesContentFinal["99"].estado, "selado");
    assert.equal(r.novasConquistas.length, 1);
    assert.equal(Object.values(r.conquistasFinal).filter(c => c.titulo === "Chefão do Android").length, 1, "a conquista deve estar no documento publicado, mesmo sem o Android possuir a categoria inteira");

    // O site, sincronizando depois, deve VER essa conquista (ela precisa estar no `remoto` persistido).
    const estadoSite = se.estadoSyncTelegramPadrao();
    const dadosSite = dadosFakeVazio();
    const rSite = await se.sincronizarProgresso(api, estadoSite, 3000, "site", categoriasCompletas(dadosSite));
    assert.equal(Object.values(rSite.conquistasFinal).some(c => c.titulo === "Chefão do Android"), true);
});

console.log(`\n${totalTestes - falhas}/${totalTestes} passaram.`);
if (falhas > 0) process.exit(1);
