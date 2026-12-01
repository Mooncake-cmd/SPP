package com.mooncakecmd.rpghardcore.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** Uma entrada de feitoEm (data ISO -> {valor, atualizadoEm}) -- mesmo formato de script.js. */
@Serializable
data class FeitoEmEntryLocal(val valor: Boolean, val atualizadoEm: Long)

/**
 * Espelha `dados.itens` do site (ver CLAUDE.md/plano, §5). Campos que entram na sincronização
 * (descricao/pontos/atributos/categoria/recorrencia/chefaoId/feitoEm) são exatamente os de
 * `CAMPOS_CONTEUDO_ITEM_SYNC` em sync-engine.js; `feitoHoje`/`diasSeguidosIncompleta` são
 * locais/transitórios, NUNCA sincronizados (mesma regra do site -- ver itemParaSync).
 *
 * Atenção: `chefaoId` precisa sobreviver mesmo sem UI de edição dedicada pra ele em todo contexto
 * -- se uma missão já vinculada a um chefão (por outro aparelho) for editada aqui, perder esse
 * campo ao salvar apagaria o vínculo pros outros aparelhos (ver plano, Fase 3).
 */
@Entity(tableName = "missoes")
@Serializable
data class Missao(
    @PrimaryKey val id: Long,
    val descricao: String,
    val pontos: Int,
    val atributos: List<String> = emptyList(),
    val categoria: String,
    val recorrenciaTipo: String = "diaria",
    val chefaoId: Long? = null,
    val feitoEm: Map<String, FeitoEmEntryLocal> = emptyMap(),
    val feitoHoje: Boolean = false,
    val diasSeguidosIncompleta: Int = 0
)
