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

/** Forma que viaja pra sync-engine.js (categoriasLocais.itens) -- mesmos campos de itemParaSync. */
@Serializable
data class ItemSyncPayload(
    val id: Long,
    val descricao: String,
    val pontos: Int,
    val atributos: List<String> = emptyList(),
    val categoria: String,
    val recorrencia: RecorrenciaPayload,
    val chefaoId: Long? = null,
    val feitoEm: Map<String, FeitoEmEntry> = emptyMap()
)

/** Forma que volta de sync-engine.js (itensFinal[chave]) -- igual ao payload, + `removido`. */
@Serializable
data class ItemSyncResult(
    val id: Long,
    val descricao: String,
    val pontos: Int,
    val atributos: List<String> = emptyList(),
    val categoria: String,
    val recorrencia: RecorrenciaPayload,
    val chefaoId: Long? = null,
    val feitoEm: Map<String, FeitoEmEntry> = emptyMap(),
    val removido: Boolean = false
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

/** Categorias que o Android envia nesta fase -- SEMPRE um subconjunto esparso; qualquer categoria
 * não incluída aqui (vital, biblioteca, finanças, objetivos, etc.) passa por `remoto` intocada no
 * lado de sync-engine.js (ver plano §1 "categoriasLocais esparso"). */
@Serializable
data class CategoriasLocaisPayload(
    val itens: List<ItemSyncPayload>,
    val statsOwn: StatsOwnPayload,
    val chefoes: List<ChefaoSyncPayload>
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
    val vitalConflict: VitalConflict? = null
)

@Serializable
data class ResolverConflitoVitalRequest(val escolha: String) // "local" | "remoto"

@Serializable
data class ResolverConflitoVitalResult(val vencedor: JsonElement? = null)
