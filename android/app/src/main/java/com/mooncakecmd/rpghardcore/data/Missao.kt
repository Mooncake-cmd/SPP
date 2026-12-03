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
 *
 * `id` é STRING, não Long: confirmado por bug real reportado pelo usuário que o site atribui ids
 * compostos com underscore (`Date.now() + "_" + idx + "_" + random`, script.js:118-120) a missões
 * antigas migradas de antes do campo `id` existir -- um `Long` nunca consegue representar isso, e
 * tentar desserializar essa string como número quebra a sincronização inteira (mesmo princípio já
 * usado em `Conquista.id`, que tem exatamente esse mesmo formato legado, ver RpgDao.kt). Missões
 * criadas pelo próprio Android continuam usando `System.currentTimeMillis().toString()` -- só
 * precisa aceitar o formato legado vindo de fora, nunca gerar um novo.
 */
@Entity(tableName = "missoes")
@Serializable
data class Missao(
    @PrimaryKey val id: String,
    val descricao: String,
    val pontos: Int,
    val atributos: List<String> = emptyList(),
    val categoria: String,
    val recorrenciaTipo: String = "diaria",
    /** Só relevante quando `recorrenciaTipo == "semanal"` -- dia da semana em que a missão fica
     * ativa (0=domingo..6=sábado, mesma convenção de `Date.getDay()` no site). Sem isso,
     * `resetDiario` não tem como decidir se uma missão semanal estava ativa num dia específico do
     * laço de recuperação (ver plano, Fase 4). */
    val diaSemana: Int? = null,
    val chefaoId: Long? = null,
    val feitoEm: Map<String, FeitoEmEntryLocal> = emptyMap(),
    val feitoHoje: Boolean = false,
    val diasSeguidosIncompleta: Int = 0,
    /** Locais/transitórios, nunca sincronizados (mesma regra de feitoHoje/diasSeguidosIncompleta)
     * -- usados só pra desmarcar uma missão reverter EXATAMENTE o que a última marcação concedeu,
     * mesmo princípio de ultimoValorConcedido/diasAntesDoUltimoCompleto em alternarItem (script.js). */
    val ultimoValorConcedido: Int? = null,
    val diasAntesDoUltimoCompleto: Int? = null,
    /** Quanto de HP foi REALMENTE aplicado na última marcação (após o clamp em maxHp -- pode ser
     * menor que a cura teórica, ou até 0, se já estava perto/no máximo). Local-only. Sem isso,
     * desmarcar uma missão concluída com vida cheia descontava a cura TEÓRICA inteira, fazendo o
     * jogador perder HP de verdade por um ganho que nunca aconteceu (bug real, idêntico ao site --
     * ver GameRepository.alternarMissao). */
    val ultimaCuraAplicada: Int? = null,
    /** "Trancar" uma missão por N dias (data ISO até quando fica travada). Local-only -- confirmado
     * por leitura direta de sync-engine.js que `CAMPOS_CONTEUDO_ITEM_SYNC` NÃO inclui `travadaAte`,
     * ou seja, é por-dispositivo, igual ao site (`item.travadaAte`, script.js). Enquanto travada,
     * editar/excluir ficam bloqueados; concluir/desconcluir continua livre de propósito. */
    val travadaAte: String? = null
)

/** `estaMissaoTravada` no site -- comparação pura contra a data de hoje, sem job nenhum (destrava
 * sozinha quando a data passa). Usada tanto pelo repositório (bloquear editar/excluir/trancar)
 * quanto pela UI (mostrar badge/desabilitar botões). */
fun estaMissaoTravada(missao: Missao): Boolean {
    val travadaAte = missao.travadaAte ?: return false
    return travadaAte >= java.time.LocalDate.now().toString()
}
