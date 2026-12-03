package com.mooncakecmd.rpghardcore.syncbridge.model

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

// --- Login do Telegram (ver bridge.js: estadoLogin/salvarCredenciais/loginEnviarCodigo/...) -------

@Serializable
data class EstadoLoginTelegram(val temCredenciais: Boolean, val temSessao: Boolean)

@Serializable
data class CredenciaisTelegram(val apiId: Int, val apiHash: String)

@Serializable
data class EnviarCodigoResult(val porApp: Boolean)

@Serializable
data class ConfirmarCodigoResult(val resultado: String) // "ok" | "senha"

// --- Formato sincronizado de missões/chefões (ver sync-engine.js: itemParaSync/CAMPOS_CONTEUDO_*) -

@Serializable
data class FeitoEmEntry(val valor: Boolean, val atualizadoEm: Long)

@Serializable
data class RecorrenciaPayload(val tipo: String, val diaSemana: Int? = null)

/** Forma que viaja pra sync-engine.js (categoriasLocais.itens) -- mesmos campos de itemParaSync.
 * `atributos` é STRING separada por vírgula (ex.: "Força,Inteligência"), NÃO array -- esse é o
 * formato real de `item.atributos` no site (script.js:549: `item.atributos.split(',')`); sync-
 * engine.js não transforma o campo, só repassa o que vier. A conversão pra `List<String>` (mais
 * conveniente no Kotlin) acontece na fronteira, em GameRepository (paraSyncPayload/
 * aplicarItensSincronizados), igual ao site faz localmente quando precisa de uma lista.
 *
 * `id` é STRING, não Long: o site atribui ids compostos com underscore a itens antigos migrados
 * de antes do campo `id` existir (`Date.now() + "_" + idx + "_" + random`, script.js:118-120) --
 * ver `Missao.id` (:app) pra mais contexto desse bug real. */
@Serializable
data class ItemSyncPayload(
    val id: String,
    val descricao: String,
    val pontos: Int,
    val atributos: String = "",
    val categoria: String,
    val recorrencia: RecorrenciaPayload,
    val chefaoId: Long? = null,
    val feitoEm: Map<String, FeitoEmEntry> = emptyMap(),
    /** `travadaAte` entrou em `CAMPOS_CONTEUDO_ITEM_SYNC` (sync-engine.js) -- trancar uma missão
     * agora sincroniza de verdade entre aparelhos (bug real reportado pelo usuário: antes só o
     * aparelho que trancou via respeitava a trava). */
    val travadaAte: String? = null
)

/** Forma que volta de sync-engine.js (itensFinal[chave]) -- igual ao payload, + `removido`. */
@Serializable
data class ItemSyncResult(
    val id: String,
    val descricao: String,
    val pontos: Int,
    val atributos: String = "",
    val categoria: String,
    val recorrencia: RecorrenciaPayload,
    val chefaoId: Long? = null,
    val feitoEm: Map<String, FeitoEmEntry> = emptyMap(),
    val removido: Boolean = false,
    val travadaAte: String? = null
)

/** categoriasLocais.chefoes -- objeto completo (inclui hp, mesmo que o merge só compare o resto:
 * ver CAMPOS_CONTEUDO_CHEFAO em sync-engine.js). */
@Serializable
data class ChefaoSyncPayload(
    val id: Long,
    val nome: String,
    val hp: Int,
    val maxHp: Int,
    val estado: String,
    val dataSelado: String? = null,
    val respawnEm: String? = null
)

/** chefoesContentFinal[chave] -- NUNCA confiar no `hp` daqui (pode estar obsoleto/não existir);
 * o HP real sempre vem recomputado de danoChefoesFinal (ver ChefaoRepository). */
@Serializable
data class ChefaoSyncResult(
    val id: Long,
    val nome: String,
    val maxHp: Int,
    val estado: String,
    val dataSelado: String? = null,
    val respawnEm: String? = null,
    val removido: Boolean = false
)

@Serializable
data class ConquistaSync(
    val id: String,
    val titulo: String,
    val tipo: String,
    val dataConclusao: String,
    val passos: List<String> = emptyList()
)

@Serializable
data class StatsOwnPayload(val pontosAcumulados: Long, val maestriaAcumulada: Map<String, Long> = emptyMap())

/** categoriasLocais.recompensas -- mesmos campos de `iguaisConteudoRecompensa` em sync-engine.js
 * (nome/custo). `id` é STRING pelo mesmo motivo de `ItemSyncPayload.id` (ver ali). */
@Serializable
data class RecompensaSyncPayload(val id: String, val nome: String, val custo: Int)

/** recompensasFinal[chave]. */
@Serializable
data class RecompensaSyncResult(val id: String, val nome: String, val custo: Int, val removido: Boolean = false)

/** Uma entrada do histórico de 30 dias -- mesmos campos/ordem de VitalPrefs.HistoricoDiarioEntry
 * (:app), repetido aqui porque :sync-bridge não depende de :app. */
@Serializable
data class HistoricoDiarioEntrySync(val data: String, val hp: Int, val xp: Long)

/** Snapshot de vital -- campos NESTA ORDEM, igual a vitalAtual() no site (script.js), porque
 * sync-engine.js compara snapshots via JSON.stringify (vitalIguais/vitalEhPristino). */
@Serializable
data class VitalPayload(
    val hp: Int,
    val maxHp: Int,
    val streakAtual: Int,
    val streakRecorde: Int,
    val historicoDiario: List<HistoricoDiarioEntrySync> = emptyList(),
    val ultimaData: String? = null
)

/** Categorias que o Android envia -- a partir da Fase 4, SEMPRE inclui `vital` (Android passa a
 * possuir essa categoria de verdade); biblioteca/finanças/objetivos/etc. continuam fora, passando
 * por `remoto` intocadas no lado de sync-engine.js (ver plano §1 "categoriasLocais esparso"). */
@Serializable
data class CategoriasLocaisPayload(
    val itens: List<ItemSyncPayload>,
    val statsOwn: StatsOwnPayload,
    val chefoes: List<ChefaoSyncPayload>,
    val vital: VitalPayload,
    val recompensas: List<RecompensaSyncPayload> = emptyList()
)

@Serializable
data class SyncProgressoRequest(val categoriasLocais: CategoriasLocaisPayload, val diasRespawnMs: Long)

@Serializable
data class VitalConflict(val local: JsonElement, val remoto: JsonElement)

@Serializable
data class SyncProgressoResult(
    val itensFinal: Map<String, ItemSyncResult>,
    val chefoesContentFinal: Map<String, ChefaoSyncResult>,
    val danoChefoesFinal: Map<String, Int>,
    val novasConquistas: List<ConquistaSync>,
    val pontosFinal: Long,
    val maestriaFinal: Map<String, Long>,
    val vitalConflict: VitalConflict? = null,
    /** `vitalFinal` só é seguro aplicar localmente quando `vitalSeguroParaAplicar` for true --
     * nunca durante um conflito pendente/recém-detectado (mesma regra de
     * executarSyncTelegram/vitalSeguroParaAplicar no site). */
    val vitalFinal: JsonElement? = null,
    val vitalSeguroParaAplicar: Boolean = false,
    val recompensasFinal: Map<String, RecompensaSyncResult> = emptyMap()
)

@Serializable
data class ResolverConflitoVitalRequest(val escolha: String) // "local" | "remoto"

@Serializable
data class ResolverConflitoVitalResult(val vencedor: JsonElement? = null)
