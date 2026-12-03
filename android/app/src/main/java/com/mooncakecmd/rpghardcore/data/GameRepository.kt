package com.mooncakecmd.rpghardcore.data

import android.content.Context
import android.util.Log
import com.mooncakecmd.rpghardcore.syncbridge.SyncBridge
import com.mooncakecmd.rpghardcore.syncbridge.model.CategoriasLocaisPayload
import com.mooncakecmd.rpghardcore.syncbridge.model.ChefaoSyncPayload
import com.mooncakecmd.rpghardcore.syncbridge.model.FeitoEmEntry
import com.mooncakecmd.rpghardcore.syncbridge.model.HistoricoDiarioEntrySync
import com.mooncakecmd.rpghardcore.syncbridge.model.ItemSyncPayload
import com.mooncakecmd.rpghardcore.syncbridge.model.RecompensaSyncPayload
import com.mooncakecmd.rpghardcore.syncbridge.model.RecompensaSyncResult
import com.mooncakecmd.rpghardcore.syncbridge.model.RecorrenciaPayload
import com.mooncakecmd.rpghardcore.syncbridge.model.StatsOwnPayload
import com.mooncakecmd.rpghardcore.syncbridge.model.SyncProgressoRequest
import com.mooncakecmd.rpghardcore.syncbridge.model.VitalConflict
import com.mooncakecmd.rpghardcore.syncbridge.model.VitalPayload
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.decodeFromJsonElement
import java.time.LocalDate
import kotlin.math.ceil
import kotlin.math.pow

private const val DIAS_RESPAWN_CHEFAO_MS = 5L * 24 * 60 * 60 * 1000 // mesmo valor de DIAS_RESPAWN_CHEFAO em script.js
private const val MAX_DIAS_RESET_DIARIO = 3650 // mesmo limite de segurança de resetDiario no site

private fun hojeIso(): String = LocalDate.now().toString() // "AAAA-MM-DD", mesmo formato do site

/** Math.round(pontos * 1.2^diasSeguidosIncompleta) -- calcularPontosEscalonados no site. Pública
 * (não `private`) pra UI reaproveitar no texto "X XP / +Y HP" de cada missão (ver LinhaMissao). */
fun calcularPontosEscalonados(missao: Missao): Int =
    Math.round(missao.pontos * 1.2.pow(missao.diasSeguidosIncompleta)).toInt()

/** `Math.ceil(pontosEfetivos/2) || 1` no site -- cura concedida ao concluir uma missão, a partir
 * dos pontos JÁ escalonados. Pública pela mesma razão de `calcularPontosEscalonados`. */
fun calcularCuraDaMissao(missao: Missao): Int =
    maxOf(1, ceil(calcularPontosEscalonados(missao) / 2.0).toInt())

/** `!recorrencia || tipo==='diaria' || (tipo==='semanal' && diaSemana===dia)` no site -- aqui
 * `recorrenciaTipo` sempre tem um valor (default "diaria"), então só o caso "semanal" precisa de
 * checagem extra. `diaSemanaJs`: 0=domingo..6=sábado, mesma convenção de `Date.getDay()`. */
private fun ativoNoDia(missao: Missao, diaSemanaJs: Int): Boolean =
    if (missao.recorrenciaTipo == "semanal") missao.diaSemana == diaSemanaJs else true

/** `cursor.getDay()` do site (0=domingo) a partir de um `java.time.DayOfWeek` (1=segunda..7=domingo). */
private fun LocalDate.diaSemanaJs(): Int = dayOfWeek.value % 7

/** `pontosParaProximoNivel` no site (script.js:447). */
fun pontosParaProximoNivel(nivel: Int): Long = Math.floor(100 * 1.1.pow(nivel)).toLong()

/** Nível/XP derivados de `pontosAcumulados` -- mesmo algoritmo "em baldes" do site (dentro de
 * `atualizar()`, script.js:6711-6721): consome o total em fatias de `pontosParaProximoNivel(n)`
 * crescentes até sobrar um resto menor que a próxima fatia. */
data class NivelInfo(val nivel: Int, val restoAtual: Long, val faltamParaProximo: Long, val pontosNecessarios: Long)

fun calcularNivel(pontosAcumulados: Long): NivelInfo {
    var nivel = 0
    var resto = pontosAcumulados
    while (resto >= pontosParaProximoNivel(nivel)) {
        resto -= pontosParaProximoNivel(nivel)
        nivel++
    }
    val necessarios = pontosParaProximoNivel(nivel)
    return NivelInfo(nivel, resto, (necessarios - resto).coerceAtLeast(0), necessarios)
}

/** `textoMissaoTravadaAte` no site -- "AAAA-MM-DD" -> "DD/MM/AAAA". */
fun formatarDataIsoPtBr(iso: String): String {
    val data = LocalDate.parse(iso)
    return "%02d/%02d/%04d".format(data.dayOfMonth, data.monthValue, data.year)
}

/** `missaoConcluidaNoDia` no site: só o 1º dia do laço de recuperação pode usar o estado "vivo" de
 * `feitoHoje`; todo dia (inclusive o 1º) também aceita um registro em `feitoEm` pra aquela data. */
private fun missaoConcluidaNoDia(missao: Missao, dataIsoDoDia: String, ehPrimeiroDiaDoLaco: Boolean): Boolean {
    if (ehPrimeiroDiaDoLaco && missao.feitoHoje) return true
    return missao.feitoEm[dataIsoDoDia]?.valor == true
}

/** Snapshot reativo de HP/streak/histórico pra UI (ver VitalPrefs -- SharedPreferences não é
 * observável por si só, então o repositório republica um StateFlow a cada mutação). */
data class VitalSnapshot(
    val hp: Int,
    val maxHp: Int,
    val streakAtual: Int,
    val streakRecorde: Int,
    val historicoDiario: List<HistoricoDiarioEntry>
)

/**
 * Orquestra o estado local (Room + StatsPrefs + VitalPrefs) e a sincronização real via
 * SyncBridge. Equivalente nativo de `aplicar*Sincronizados`, do pedaço de `alternarItem`/
 * `aplicarDanoChefao` que concede XP/cura e aplica dano de chefão ao concluir uma missão, de
 * `resetDiario`/`verificarGameOver`/`confirmarGameOver`, e de
 * `aplicarEscolhaConflitoVitalTelegram` (ver plano, Fases 3 e 4) -- só que escrevendo em
 * Room/SharedPreferences em vez de em `dados`/DOM.
 *
 * Um `Mutex` protege toda mutação de estado local (Room + StatsPrefs + VitalPrefs): o site não
 * precisa disso (JS é single-threaded), mas corrotinas Kotlin podem genuinamente disputar essas
 * leituras-e-escritas (ex: o usuário marca uma missão enquanto uma sincronização está em voo) --
 * é a única sincronização sem equivalente direto no site, adicionada por necessidade de
 * correção. NUNCA chamar uma função que já faz `mutex.withLock` de dentro de outro bloco
 * `mutex.withLock` (o Mutex do Kotlin não é reentrante) -- por isso `resolverConflitoVital`
 * chama `rodarResetDiarioEGameOverUmaVez()`/`sincronizar()` DEPOIS de soltar o lock, nunca de dentro.
 */
class GameRepository(context: Context, private val syncBridge: SyncBridge) {
    private val db = RpgDatabase.get(context)
    private val missaoDao = db.missaoDao()
    private val chefaoDao = db.chefaoDao()
    private val conquistaDao = db.conquistaDao()
    private val recompensaDao = db.recompensaDao()
    private val stats = StatsPrefs(context)
    private val vitalPrefs = VitalPrefs(context)
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    private var resetDiarioEGameOverJaRodaram = false

    private val _vital = MutableStateFlow(vitalPrefs.paraSnapshot())
    val vital: StateFlow<VitalSnapshot> = _vital

    private val _gameOver = MutableStateFlow(vitalPrefs.hp <= 0)
    val gameOver: StateFlow<Boolean> = _gameOver

    private val _vitalConflict = MutableStateFlow<VitalConflict?>(null)
    val vitalConflict: StateFlow<VitalConflict?> = _vitalConflict

    private val _syncEmAndamento = MutableStateFlow(false)
    val syncEmAndamento: StateFlow<Boolean> = _syncEmAndamento

    private val _ultimoErroSync = MutableStateFlow<String?>(null)
    val ultimoErroSync: StateFlow<String?> = _ultimoErroSync

    /** `dados.pontosAcumulados` reativo pra UI (nível/XP) -- SharedPreferences não é observável
     * por si só, mesmo princípio de `_vital`/`atualizarVitalSnapshot`. */
    private val _pontosAcumulados = MutableStateFlow(stats.pontosAcumulados)
    val pontosAcumulados: StateFlow<Long> = _pontosAcumulados
    private fun atualizarPontosSnapshot() { _pontosAcumulados.value = stats.pontosAcumulados }

    /** `dados.maestriaAcumulada` reativo pra UI (Radar de Atributos, Fase 7d). */
    private val _maestriaAcumulada = MutableStateFlow(stats.maestriaAcumulada)
    val maestriaAcumulada: StateFlow<Map<String, Long>> = _maestriaAcumulada
    private fun atualizarMaestriaSnapshot() { _maestriaAcumulada.value = stats.maestriaAcumulada }

    /** Mensagens transitórias de operações bloqueadas (ex.: tentar editar/excluir/trancar uma
     * missão já travada) -- mesmo espírito dos `alert()` do site, só que via Snackbar na UI. */
    private val _avisoOperacao = MutableStateFlow<String?>(null)
    val avisoOperacao: StateFlow<String?> = _avisoOperacao
    fun limparAviso() { _avisoOperacao.value = null }

    /** Chefão que acabou de ser selado por uma ação direta do usuário (concluir uma missão
     * vinculada) -- porta `mostrarModalBossDerrotado` do site. Só populado pelo call site de
     * `aplicarDanoChefao` dentro de `alternarMissao`; nunca durante sincronização (lá o chefão é
     * substituído por inteiro via `aplicarChefoesSincronizados`, sem passar por aqui). */
    private val _chefaoDerrotado = MutableStateFlow<Chefao?>(null)
    val chefaoDerrotado: StateFlow<Chefao?> = _chefaoDerrotado
    fun limparChefaoDerrotado() { _chefaoDerrotado.value = null }

    fun missoesFlow(): Flow<List<Missao>> = missaoDao.observarTodas()
    fun chefoesFlow(): Flow<List<Chefao>> = chefaoDao.observarTodos()
    fun conquistasFlow(): Flow<List<Conquista>> = conquistaDao.observarTodas()
    fun recompensasFlow(): Flow<List<Recompensa>> = recompensaDao.observarTodas()

    /** `calcularDanoPrevistoHoje` no site -- soma agregada, não por missão; chamado pela UI com a
     * lista já coletada do `missoesFlow()`, sem round-trip extra ao banco. */
    fun calcularDanoPrevistoHoje(missoes: List<Missao>): Int {
        val diaSemanaHoje = LocalDate.now().diaSemanaJs()
        return missoes.filter { ativoNoDia(it, diaSemanaHoje) && !it.feitoHoje }.sumOf { calcularPontosEscalonados(it) }
    }

    suspend fun adicionarMissao(
        descricao: String, pontos: Int, atributos: List<String>, categoria: String,
        recorrenciaTipo: String, diaSemana: Int?, chefaoId: Long?
    ) {
        missaoDao.upsert(
            Missao(
                id = System.currentTimeMillis().toString(),
                descricao = descricao,
                pontos = pontos,
                atributos = atributos,
                categoria = categoria,
                recorrenciaTipo = recorrenciaTipo,
                diaSemana = diaSemana,
                chefaoId = chefaoId
            )
        )
    }

    /** Editar conteúdo de uma missão já existente -- porta `editarCampo`/`editarCampoNumerico` do
     * site, como uma única operação atômica (o diálogo edita todos os campos de uma vez, em vez de
     * campo a campo como o site). Bloqueada enquanto a missão estiver travada. Preserva todos os
     * campos locais/transitórios (feitoEm, feitoHoje, diasSeguidosIncompleta,
     * ultimoValorConcedido, diasAntesDoUltimoCompleto, travadaAte) -- nunca sobrescrever isso a
     * partir do diálogo de edição. */
    suspend fun editarMissao(
        id: String, descricao: String, pontos: Int, atributos: List<String>, categoria: String,
        recorrenciaTipo: String, diaSemana: Int?, chefaoId: Long?
    ) = mutex.withLock {
        val existente = missaoDao.buscarPorId(id) ?: return@withLock
        if (estaMissaoTravada(existente)) {
            _avisoOperacao.value = "Essa missão está trancada até ${formatarDataIsoPtBr(existente.travadaAte!!)} — não pode ser editada até lá."
            return@withLock
        }
        missaoDao.upsert(
            existente.copy(
                descricao = descricao, pontos = pontos, atributos = atributos, categoria = categoria,
                recorrenciaTipo = recorrenciaTipo, diaSemana = diaSemana, chefaoId = chefaoId
            )
        )
    }

    /** Excluir uma missão -- porta `removerItem` do site: bloqueada se travada; se a missão
     * estava concluída hoje, estorna os pontos concedidos, a maestria e o dano aplicado ao chefão
     * vinculado (nunca deixar "dano preso" num chefão por uma missão apagada). */
    suspend fun removerMissao(id: String) = mutex.withLock {
        val missao = missaoDao.buscarPorId(id) ?: return@withLock
        if (estaMissaoTravada(missao)) {
            _avisoOperacao.value = "Essa missão está trancada até ${formatarDataIsoPtBr(missao.travadaAte!!)} — não pode ser excluída até lá."
            return@withLock
        }
        if (missao.feitoHoje) {
            val pontosConcedidos = missao.ultimoValorConcedido ?: missao.pontos
            stats.pontosAcumulados = (stats.pontosAcumulados - pontosConcedidos).coerceAtLeast(0)
            atualizarPontosSnapshot()
            // Usa os atributos CREDITADOS na conclusão, não os atuais -- se a missão foi editada
            // depois de concluída (ex.: atributo trocado de "A" pra "Aura"), reverter com base no
            // atributo atual descontaria de quem nunca ganhou o ponto e deixaria o antigo "preso"
            // pra sempre (bug real reportado pelo usuário, com e sem exclusão).
            aplicarDeltaMaestria(missao.ultimosAtributosCreditados.ifEmpty { missao.atributos }, incrementar = false)
            missao.chefaoId?.let { reverterDanoChefao(it, pontosConcedidos) }
        }
        missaoDao.remover(id)
    }

    /** "Trancar" uma missão por N dias -- porta `travarMissao` do site. Local-only (`travadaAte`
     * não entra na sincronização -- ver `Missao.travadaAte`). Não-op (com aviso) se já estiver
     * travada ou se N<=0 -- de propósito não existe "estender"/destravar manualmente (mesma regra
     * do site: só destrava sozinha quando a data passa). */
    suspend fun trancarMissao(id: String, dias: Int) {
        if (dias <= 0) return
        val missao = missaoDao.buscarPorId(id) ?: return
        if (estaMissaoTravada(missao)) {
            _avisoOperacao.value = "Essa missão já está trancada até ${formatarDataIsoPtBr(missao.travadaAte!!)}."
            return
        }
        missaoDao.upsert(missao.copy(travadaAte = LocalDate.now().plusDays(dias.toLong()).toString()))
    }

    suspend fun adicionarChefao(nome: String, maxHp: Int) {
        chefaoDao.upsert(Chefao(id = System.currentTimeMillis(), nome = nome, hp = maxHp, maxHp = maxHp))
    }

    /** Editar nome/HP máximo de um chefão existente. Se o novo `maxHp` for menor que o HP atual,
     * o HP é recortado pro novo máximo (nunca deixar `hp > maxHp`); se o chefão estiver selado,
     * `hp` continua 0 (não "cura" um chefão selado por editar o HP máximo dele). */
    suspend fun editarChefao(id: Long, nome: String, maxHp: Int) {
        val existente = chefaoDao.buscarPorId(id) ?: return
        val novoHp = if (existente.estado == "selado") 0 else existente.hp.coerceAtMost(maxHp)
        chefaoDao.upsert(existente.copy(nome = nome, maxHp = maxHp, hp = novoHp))
    }

    /** Excluir um chefão -- porta `removerChefao` do site: desvincula (`chefaoId=null`) todas as
     * missões ligadas antes de remover, pra não deixar uma missão apontando pra um chefão
     * inexistente. */
    suspend fun removerChefao(id: Long) {
        val vinculadas = missaoDao.listarTodas().filter { it.chefaoId == id }
        if (vinculadas.isNotEmpty()) {
            missaoDao.inserirTodas(vinculadas.map { it.copy(chefaoId = null) })
        }
        chefaoDao.remover(id)
    }

    /** `adicionarRecompensa` no site (script.js:511-516). */
    suspend fun adicionarRecompensa(nome: String, custo: Int) {
        recompensaDao.upsert(Recompensa(id = System.currentTimeMillis().toString(), nome = nome, custo = custo))
    }

    /** Resgatar uma recompensa customizada -- porta `comprarRecompensa` do site (script.js:519-520):
     * debita o custo em XP se houver saldo suficiente; o resgate em si não tem nenhum efeito
     * automático além de debitar XP (o usuário se recompensa por fora) -- `_avisoOperacao` cobre os
     * dois `alert()` do site (sucesso e "pontos insuficientes"). */
    suspend fun resgatarRecompensa(id: String) = mutex.withLock {
        val recompensa = recompensaDao.buscarPorId(id) ?: return@withLock
        if (stats.pontosAcumulados < recompensa.custo) {
            _avisoOperacao.value = "Pontos insuficientes!"
            return@withLock
        }
        stats.pontosAcumulados = (stats.pontosAcumulados - recompensa.custo).coerceAtLeast(0)
        atualizarPontosSnapshot()
        _avisoOperacao.value = "🎉 Resgatado: ${recompensa.nome}!"
    }

    /** `removerRecompensa` no site (script.js:522). */
    suspend fun removerRecompensa(id: String) {
        recompensaDao.remover(id)
    }

    /** Enfermaria -- porta `comprarPocao` do site (script.js:500-508): bloqueia se o HP já estiver
     * cheio ou se faltar XP; nunca cura acima de `maxHp`. */
    suspend fun comprarPocao(custo: Int, cura: Int) = mutex.withLock {
        if (vitalPrefs.hp >= vitalPrefs.maxHp) {
            _avisoOperacao.value = "Sua vida já está cheia!"
            return@withLock
        }
        if (stats.pontosAcumulados < custo) {
            _avisoOperacao.value = "Você precisa de $custo XP."
            return@withLock
        }
        stats.pontosAcumulados = (stats.pontosAcumulados - custo).coerceAtLeast(0)
        atualizarPontosSnapshot()
        vitalPrefs.hp = (vitalPrefs.hp + cura).coerceAtMost(vitalPrefs.maxHp)
        atualizarVitalSnapshot()
        _avisoOperacao.value = "Vida recuperada! (+$cura HP) 💊"
    }

    /**
     * Concluir/desmarcar uma missão hoje -- porta `alternarItem` do site: concede (ou reverte) XP
     * ESCALONADO (`calcularPontosEscalonados`, usa `diasSeguidosIncompleta` ATUAL), cura (ou
     * desfaz a cura) de HP, e aplica/reverte dano ao chefão vinculado. Se desmarcar zerar o HP no
     * caminho, pula a reversão de maestria/diasSeguidosIncompleta -- mesma ordem de execução do
     * site.
     *
     * Correção de um bug real (idêntico ao que o site também já corrigiu, de forma independente,
     * em `alternarItem`): concluir com `hp` perto/no máximo aplica menos cura que a teórica por
     * causa do clamp em `maxHp`, mas desmarcar descontava a cura TEÓRICA inteira -- perda de HP
     * sem nunca ter ganhado. `ultimaCuraAplicada` grava o delta REAL (pós-clamp) na hora de
     * concluir, e desmarcar desfaz exatamente esse valor, não um recálculo teórico.
     */
    suspend fun alternarMissao(missao: Missao) = mutex.withLock {
        val concluindoAgora = !missao.feitoHoje
        val agora = System.currentTimeMillis()
        val feitoEmAtualizado = missao.feitoEm + (hojeIso() to FeitoEmEntryLocal(valor = concluindoAgora, atualizadoEm = agora))

        if (concluindoAgora) {
            val diasAntes = missao.diasSeguidosIncompleta
            val pontosConcedidos = calcularPontosEscalonados(missao)
            val cura = calcularCuraDaMissao(missao)
            stats.pontosAcumulados = (stats.pontosAcumulados + pontosConcedidos).coerceAtLeast(0)
            atualizarPontosSnapshot()
            aplicarDeltaMaestria(missao.atributos, incrementar = true)
            val hpAntes = vitalPrefs.hp
            vitalPrefs.hp = (hpAntes + cura).coerceAtMost(vitalPrefs.maxHp)
            val curaRealAplicada = vitalPrefs.hp - hpAntes
            missao.chefaoId?.let { aplicarDanoChefao(it, pontosConcedidos) }
            missaoDao.upsert(
                missao.copy(
                    feitoHoje = true, feitoEm = feitoEmAtualizado, diasSeguidosIncompleta = 0,
                    ultimoValorConcedido = pontosConcedidos, diasAntesDoUltimoCompleto = diasAntes,
                    ultimaCuraAplicada = curaRealAplicada,
                    // Snapshot dos atributos CREDITADOS agora -- se a missão for editada depois
                    // (atributo trocado), desmarcar/excluir precisa reverter o atributo de verdade
                    // creditado, não o que estiver lá na hora (bug real reportado pelo usuário).
                    ultimosAtributosCreditados = missao.atributos
                )
            )
            atualizarVitalSnapshot()
        } else {
            val pontosDevolver = missao.ultimoValorConcedido ?: missao.pontos
            val curaDevolver = missao.ultimaCuraAplicada ?: calcularCuraDaMissao(missao)
            val atributosParaReverter = missao.ultimosAtributosCreditados.ifEmpty { missao.atributos }
            stats.pontosAcumulados = (stats.pontosAcumulados - pontosDevolver).coerceAtLeast(0)
            atualizarPontosSnapshot()
            missao.chefaoId?.let { reverterDanoChefao(it, pontosDevolver) }
            val novoHp = vitalPrefs.hp - curaDevolver
            if (novoHp <= 0) {
                vitalPrefs.hp = 0
                missaoDao.upsert(missao.copy(feitoHoje = false, feitoEm = feitoEmAtualizado))
                atualizarVitalSnapshot()
                _gameOver.value = true
                return@withLock
            }
            vitalPrefs.hp = novoHp
            aplicarDeltaMaestria(atributosParaReverter, incrementar = false)
            missaoDao.upsert(
                missao.copy(
                    feitoHoje = false, feitoEm = feitoEmAtualizado,
                    diasSeguidosIncompleta = missao.diasAntesDoUltimoCompleto ?: missao.diasSeguidosIncompleta
                )
            )
            atualizarVitalSnapshot()
        }
    }

    /**
     * Porta `rodarResetDiarioEGameOverUmaVez` do site: guarda em memória pra nunca dobrar, e
     * NUNCA roda enquanto um conflito de HP/streak estiver pendente (o usuário precisa resolver
     * isso primeiro -- mesma regra do site). Chamado no início do app e a cada retomada em
     * primeiro plano (ver GameViewModel/NavGraph) -- sem job de meia-noite exato: o laço de
     * recuperação de `resetDiario` já cobre qualquer quantidade de dias perdidos.
     */
    suspend fun rodarResetDiarioEGameOverUmaVez() {
        if (resetDiarioEGameOverJaRodaram || _syncEmAndamento.value) return
        // Chamado automaticamente (init + toda retomada em primeiro plano, ver GameViewModel/
        // NavGraph), SEM try/catch do lado de quem chama -- uma falha da WebView (ex.: bridge.js
        // não carregando) não pode derrubar o app sozinha aqui. Se a checagem falhar, tratamos
        // como "não sei se há conflito": não roda o reset agora (mesma cautela seria aplicada se
        // houvesse um conflito de verdade), mas também não marca `resetDiarioEGameOverJaRodaram`,
        // pra tentar de novo na próxima retomada/abertura.
        val conflitoPendente = try {
            syncBridge.conflitoVitalPendente()
        } catch (e: Exception) {
            Log.e("GameRepository", "Falha ao checar conflito de HP/streak pendente", e)
            return
        }
        if (conflitoPendente != null) {
            _vitalConflict.value = conflitoPendente
            return
        }
        resetDiarioEGameOverJaRodaram = true
        mutex.withLock { resetDiario() }
    }

    /** Laço dia-a-dia de `resetDiario` (script.js:287-374) -- ver plano, Fase 4, pra cada passo. */
    private suspend fun resetDiario() {
        val hoje = hojeIso()
        val ultimaData = vitalPrefs.ultimaData
        if (ultimaData.isEmpty() || runCatching { LocalDate.parse(ultimaData) }.isFailure) {
            vitalPrefs.ultimaData = hoje // 1ª execução / valor legado inválido -- só estampa hoje, sem dano (migração defensiva)
            atualizarVitalSnapshot()
            return
        }
        if (ultimaData == hoje) return // já processado hoje

        var cursor = LocalDate.parse(ultimaData)
        val limite = LocalDate.parse(hoje)
        var hp = vitalPrefs.hp
        var streakAtual = vitalPrefs.streakAtual
        var streakRecorde = vitalPrefs.streakRecorde
        val historico = vitalPrefs.historicoDiario.toMutableList()
        val missoes = missaoDao.listarTodas().toMutableList()
        var diasProcessados = 0

        while (cursor < limite && diasProcessados < MAX_DIAS_RESET_DIARIO) {
            val diaSemanaProcessado = cursor.diaSemanaJs()
            val dataIsoCursor = cursor.toString()
            var danoDoDia = 0
            for (i in missoes.indices) {
                val item = missoes[i]
                if (!ativoNoDia(item, diaSemanaProcessado)) continue
                if (missaoConcluidaNoDia(item, dataIsoCursor, diasProcessados == 0)) {
                    missoes[i] = item.copy(diasSeguidosIncompleta = 0)
                    continue
                }
                val valor = calcularPontosEscalonados(item)
                danoDoDia += valor
                missoes[i] = item.copy(diasSeguidosIncompleta = item.diasSeguidosIncompleta + 1)
                item.chefaoId?.let { regenerarChefao(it, valor) }
            }

            hp = (hp - danoDoDia).coerceAtLeast(0)
            if (hp > 0) {
                streakAtual += 1
                streakRecorde = maxOf(streakRecorde, streakAtual)
            }
            historico.add(HistoricoDiarioEntry(data = dataIsoCursor, hp = hp, xp = stats.pontosAcumulados))
            if (historico.size > 30) historico.removeAt(0)
            if (diasProcessados == 0) {
                for (i in missoes.indices) missoes[i] = missoes[i].copy(feitoHoje = false)
            }
            diasProcessados++
            if (hp <= 0) break
            cursor = cursor.plusDays(1)
        }

        missaoDao.inserirTodas(missoes)
        vitalPrefs.hp = hp
        vitalPrefs.streakAtual = streakAtual
        vitalPrefs.streakRecorde = streakRecorde
        vitalPrefs.historicoDiario = historico
        vitalPrefs.ultimaData = hoje
        atualizarVitalSnapshot()
        if (hp <= 0) _gameOver.value = true
    }

    /**
     * Uma passada de sincronização real: monta `categoriasLocais` (itens/statsOwn/chefoes/vital --
     * a partir da Fase 4, `vital` sempre incluído de verdade), chama SyncBridge, aplica o resultado
     * de volta em Room/StatsPrefs/VitalPrefs. Equivalente nativo de executarSyncTelegram +
     * aplicarItensSincronizados/aplicarChefoesSincronizados; o bloco de vital espelha
     * `vitalSeguroParaAplicar` do site -- nunca aplica durante um conflito pendente/recém-detectado.
     */
    suspend fun sincronizar() = mutex.withLock {
        if (_syncEmAndamento.value) return@withLock
        _syncEmAndamento.value = true
        try {
            val missoesLocais = missaoDao.listarTodas()
            val chefoesLocais = chefaoDao.listarTodos()
            val recompensasLocais = recompensaDao.listarTodas()

            val payload = CategoriasLocaisPayload(
                itens = missoesLocais.map { it.paraSyncPayload() },
                statsOwn = StatsOwnPayload(stats.pontosAcumulados, stats.maestriaAcumulada),
                chefoes = chefoesLocais.map { it.paraSyncPayload() },
                vital = vitalPrefs.paraSyncPayload(),
                recompensas = recompensasLocais.map { it.paraSyncPayload() }
            )
            val resultado = syncBridge.sincronizarProgresso(SyncProgressoRequest(payload, DIAS_RESPAWN_CHEFAO_MS))

            aplicarItensSincronizados(missoesLocais, resultado.itensFinal)
            aplicarChefoesSincronizados(resultado.chefoesContentFinal, resultado.danoChefoesFinal)
            aplicarRecompensasSincronizadas(resultado.recompensasFinal)
            stats.pontosAcumulados = resultado.pontosFinal
            stats.maestriaAcumulada = resultado.maestriaFinal
            atualizarPontosSnapshot()
            atualizarMaestriaSnapshot()
            if (resultado.novasConquistas.isNotEmpty()) {
                conquistaDao.inserirTodas(resultado.novasConquistas.map { Conquista(it.id, it.titulo, it.tipo, it.dataConclusao, it.passos) })
            }
            _vitalConflict.value = resultado.vitalConflict
            val vitalFinal = resultado.vitalFinal
            if (resultado.vitalSeguroParaAplicar && vitalFinal != null) {
                aplicarVitalFinal(vitalFinal)
            }
            _ultimoErroSync.value = null
        } catch (e: Exception) {
            _ultimoErroSync.value = e.message ?: "Falha desconhecida na sincronização."
        } finally {
            _syncEmAndamento.value = false
        }
    }

    /**
     * Resolve um conflito de HP/streak pendente escolhendo um lado -- porta
     * `aplicarEscolhaConflitoVitalTelegram` do site: grava o vencedor de verdade em `VitalPrefs`
     * (diferente da Fase 3, que só limpava o conflito sem aplicar nada), destrava um reset diário
     * que possa ter ficado represado, e publica a escolha pra nuvem. As duas últimas chamadas
     * ficam FORA do `mutex.withLock` de propósito (Mutex não é reentrante).
     */
    suspend fun resolverConflitoVital(escolha: String) {
        val resultado = try {
            syncBridge.resolverConflitoVital(escolha)
        } catch (e: Exception) {
            _ultimoErroSync.value = e.message ?: "Falha ao resolver conflito de HP/streak."
            return
        }
        val vencedor = resultado.vencedor ?: return
        mutex.withLock {
            aplicarVitalFinal(vencedor)
            _vitalConflict.value = null
        }
        resetDiarioEGameOverJaRodaram = false // o site também reavalia resetDiario/gameOver após a escolha
        rodarResetDiarioEGameOverUmaVez()
        sincronizar()
    }

    /** `confirmarGameOver` no site -- zera stats/vital, limpa chefões/conquistas, PRESERVA as
     * missões (só desvincula `chefaoId` e zera `feitoHoje`; `feitoEm`/`diasSeguidosIncompleta`
     * continuam intactos, igual ao site). */
    suspend fun confirmarGameOver() = mutex.withLock {
        val preservadas = missaoDao.listarTodas().map { it.copy(feitoHoje = false, chefaoId = null) }
        missaoDao.inserirTodas(preservadas)
        chefaoDao.limparTodos()
        conquistaDao.limparTodas()
        stats.pontosAcumulados = 0
        stats.maestriaAcumulada = emptyMap()
        atualizarPontosSnapshot()
        atualizarMaestriaSnapshot()
        vitalPrefs.resetar()
        atualizarVitalSnapshot()
        _gameOver.value = false
        resetDiarioEGameOverJaRodaram = false
    }

    /** "Resetar Tudo" no site (`confirmarResetTotal`, script.js:490-496) -- diferente de
     * `confirmarGameOver`: apaga TUDO, inclusive as missões (o site simplesmente descarta
     * `localStorage["dados"]` inteiro e deixa a inicialização recriar os padrões -- aqui o
     * equivalente é limpar as 4 tabelas por completo). Disparado manualmente pelo usuário a
     * qualquer momento (não precisa de HP zerado), com a mesma confirmação "digite CONFIRMAR". */
    suspend fun resetarTudo() = mutex.withLock {
        missaoDao.listarTodas().forEach { missaoDao.remover(it.id) }
        chefaoDao.limparTodos()
        conquistaDao.limparTodas()
        recompensaDao.listarTodas().forEach { recompensaDao.remover(it.id) }
        stats.pontosAcumulados = 0
        stats.maestriaAcumulada = emptyMap()
        atualizarPontosSnapshot()
        atualizarMaestriaSnapshot()
        vitalPrefs.resetar()
        atualizarVitalSnapshot()
        _gameOver.value = false
        resetDiarioEGameOverJaRodaram = false
    }

    private fun aplicarVitalFinal(elemento: JsonElement) {
        val vitalFinal = json.decodeFromJsonElement<VitalPayload>(elemento)
        vitalPrefs.hp = vitalFinal.hp
        vitalPrefs.maxHp = vitalFinal.maxHp
        vitalPrefs.streakAtual = vitalFinal.streakAtual
        vitalPrefs.streakRecorde = vitalFinal.streakRecorde
        vitalPrefs.historicoDiario = vitalFinal.historicoDiario.map { HistoricoDiarioEntry(it.data, it.hp, it.xp) }
        vitalFinal.ultimaData?.let { vitalPrefs.ultimaData = it }
        atualizarVitalSnapshot()
        if (vitalPrefs.hp <= 0) _gameOver.value = true
    }

    private fun atualizarVitalSnapshot() {
        _vital.value = vitalPrefs.paraSnapshot()
    }

    /** `listaAtributos.forEach(attr => dados.maestriaAcumulada[attr] = (...||0)+1)` no site
     * (script.js:alternarItem) -- SEMPRE +1/-1 por atributo, independente de quantos pontos a
     * missão vale. Bug real reportado pelo usuário: aqui incrementava pelo valor em pontos da
     * missão (`pontosConcedidos`) em vez de 1, dando maestria MUITO maior que o site pra missões
     * de muito XP. */
    private fun aplicarDeltaMaestria(atributos: List<String>, incrementar: Boolean) {
        if (atributos.isEmpty()) return
        stats.maestriaAcumulada = stats.maestriaAcumulada.toMutableMap().apply {
            for (atributo in atributos) {
                val atual = this[atributo] ?: 0L
                this[atributo] = if (incrementar) atual + 1 else (atual - 1).coerceAtLeast(0)
            }
        }
        atualizarMaestriaSnapshot()
    }

    /**
     * Aplica dano a um chefão ATIVO -- porta `aplicarDanoChefao` do site (script.js:655-671). Um
     * chefão já selado está fora de combate e não recebe dano (checagem de estado -- antes desta
     * fase, a versão Android não tinha essa checagem nem selava o chefão localmente, dependendo
     * inteiramente de uma sincronização pra isso; corrigido aqui, ver plano Fase 7b). Ao zerar o
     * HP: vira "selado", agenda respawn pra `DIAS_RESPAWN_CHEFAO_MS` à frente, e publica em
     * `chefaoDerrotado` pra UI mostrar o modal de vitória (equivalente a `mostrarModalBossDerrotado`
     * + o registro de conquista em `historicoConquistas`, que no Android só é gravado quando uma
     * sincronização de verdade roda -- `novasConquistas` já cobre isso, ver `sincronizar()`).
     */
    private suspend fun aplicarDanoChefao(chefaoId: Long, valor: Int) {
        val chefao = chefaoDao.buscarPorId(chefaoId) ?: return
        if (chefao.estado != "ativo") return
        val novoHp = (chefao.hp - valor).coerceAtLeast(0)
        if (novoHp == 0) {
            val agora = java.time.Instant.now()
            val atualizado = chefao.copy(
                hp = 0, estado = "selado",
                dataSelado = agora.toString(),
                respawnEm = agora.plusMillis(DIAS_RESPAWN_CHEFAO_MS).toString()
            )
            chefaoDao.upsert(atualizado)
            _chefaoDerrotado.value = atualizado
        } else {
            chefaoDao.upsert(chefao.copy(hp = novoHp))
        }
    }

    /**
     * Reverte o dano de uma missão desfeita/excluída -- porta `reverterDanoChefao` do site
     * (script.js:673-682). Diferente de `aplicarDanoChefao`/`regenerarChefao`: age mesmo se o
     * chefão estiver selado, porque desfazer a missão que o derrotou precisa poder desfazer a
     * derrota também -- se isso trouxer HP de volta acima de 0, o chefão "ressuscita" (volta a
     * ativo, cancela selamento/respawn agendado).
     */
    private suspend fun reverterDanoChefao(chefaoId: Long, valor: Int) {
        val chefao = chefaoDao.buscarPorId(chefaoId) ?: return
        val estavaSelado = chefao.estado == "selado"
        val novoHp = (chefao.hp + valor).coerceAtMost(chefao.maxHp)
        chefaoDao.upsert(
            if (estavaSelado && novoHp > 0) {
                chefao.copy(hp = novoHp, estado = "ativo", dataSelado = null, respawnEm = null)
            } else {
                chefao.copy(hp = novoHp)
            }
        )
    }

    /** Regenera um chefão ATIVO quando uma missão ligada a ele não é cumprida até virar o dia --
     * porta `regenerarChefao` do site (script.js:684-689). Um chefão já selado NÃO regenera por
     * isso -- ele só volta pelo respawn de tempo (`verificarRespawnChefoes`). */
    private suspend fun regenerarChefao(chefaoId: Long, valor: Int) {
        val chefao = chefaoDao.buscarPorId(chefaoId) ?: return
        if (chefao.estado != "ativo") return
        chefaoDao.upsert(chefao.copy(hp = (chefao.hp + valor).coerceAtMost(chefao.maxHp)))
    }

    /** Varre chefões selados e restaura (HP cheio, volta a "ativo") qualquer um cujo prazo de
     * respawn já passou -- porta `verificarRespawnChefoes` do site (script.js:699-712). Chamado a
     * cada retomada em 1º plano (ver GameViewModel/NavGraph), junto de
     * `rodarResetDiarioEGameOverUmaVez` -- sem `setInterval`/WorkManager dedicado: o app não fica
     * necessariamente aberto o tempo todo como uma aba de navegador, então checar a cada retomada
     * (granularidade de "o usuário abriu o app") já é suficiente. */
    suspend fun verificarRespawnChefoes() = mutex.withLock {
        val agora = java.time.Instant.now()
        val chefoes = chefaoDao.listarTodos()
        for (chefao in chefoes) {
            val respawnEm = chefao.respawnEm ?: continue
            if (chefao.estado != "selado") continue
            val prazo = runCatching { java.time.Instant.parse(respawnEm) }.getOrNull() ?: continue
            if (!agora.isBefore(prazo)) {
                chefaoDao.upsert(chefao.copy(hp = chefao.maxHp, estado = "ativo", dataSelado = null, respawnEm = null))
            }
        }
    }

    private suspend fun aplicarItensSincronizados(locaisAntes: List<Missao>, itensFinal: Map<String, com.mooncakecmd.rpghardcore.syncbridge.model.ItemSyncResult>) {
        val porId = locaisAntes.associateBy { it.id }
        for ((_, sincronizado) in itensFinal) {
            if (sincronizado.removido) {
                missaoDao.remover(sincronizado.id)
                continue
            }
            val existente = porId[sincronizado.id]
            val feitoEmConvertido = sincronizado.feitoEm.mapValues { (_, v) -> FeitoEmEntryLocal(v.valor, v.atualizadoEm) }
            val registroHoje = feitoEmConvertido[hojeIso()]
            missaoDao.upsert(
                Missao(
                    id = sincronizado.id,
                    descricao = sincronizado.descricao,
                    pontos = sincronizado.pontos,
                    atributos = sincronizado.atributos.paraListaAtributos(),
                    categoria = sincronizado.categoria,
                    recorrenciaTipo = sincronizado.recorrencia.tipo,
                    diaSemana = sincronizado.recorrencia.diaSemana,
                    chefaoId = sincronizado.chefaoId,
                    feitoEm = feitoEmConvertido,
                    // Antes: `existente?.feitoHoje ?: ...` nunca disparava o fallback pra uma missão
                    // já existente (feitoHoje é Boolean não-nulo), então marcar/desmarcar em outro
                    // aparelho nunca refletia aqui -- só item NOVO usava o valor certo. Mesmo bug
                    // corrigido em script.js (aplicarItensSincronizados, sites main/claude-android-
                    // nativo) -- unifica pra sempre confiar em registroHoje, a mesma fonte "quem mexeu
                    // mais recente" que o merge já resolveu.
                    feitoHoje = registroHoje?.valor == true,
                    diasSeguidosIncompleta = existente?.diasSeguidosIncompleta ?: 0,
                    ultimoValorConcedido = existente?.ultimoValorConcedido,
                    diasAntesDoUltimoCompleto = existente?.diasAntesDoUltimoCompleto,
                    ultimaCuraAplicada = existente?.ultimaCuraAplicada,
                    // Local-only (não vem do sync) -- preservar o que já havia.
                    ultimosAtributosCreditados = existente?.ultimosAtributosCreditados ?: emptyList(),
                    // travadaAte AGORA é sincronizado de verdade (ver sync-engine.js:
                    // CAMPOS_CONTEUDO_ITEM_SYNC) -- bug real reportado pelo usuário: trancar uma
                    // missão num aparelho não bloqueava edição/exclusão dela nos outros. Usa o
                    // valor sincronizado, não mais preserva sempre o local.
                    travadaAte = sincronizado.travadaAte
                )
            )
        }
    }

    private suspend fun aplicarChefoesSincronizados(
        chefoesContentFinal: Map<String, com.mooncakecmd.rpghardcore.syncbridge.model.ChefaoSyncResult>,
        danoChefoesFinal: Map<String, Int>
    ) {
        for ((chave, sincronizado) in chefoesContentFinal) {
            if (sincronizado.removido) {
                chefaoDao.remover(sincronizado.id)
                continue
            }
            val maxHp = sincronizado.maxHp
            val hp = (maxHp - (danoChefoesFinal[chave] ?: 0)).coerceIn(0, maxHp)
            chefaoDao.upsert(
                Chefao(
                    id = sincronizado.id,
                    nome = sincronizado.nome,
                    hp = hp,
                    maxHp = maxHp,
                    estado = sincronizado.estado,
                    dataSelado = sincronizado.dataSelado,
                    respawnEm = sincronizado.respawnEm
                )
            )
        }
    }

    private suspend fun aplicarRecompensasSincronizadas(recompensasFinal: Map<String, RecompensaSyncResult>) {
        for ((_, sincronizado) in recompensasFinal) {
            if (sincronizado.removido) {
                recompensaDao.remover(sincronizado.id)
            } else {
                recompensaDao.upsert(Recompensa(id = sincronizado.id, nome = sincronizado.nome, custo = sincronizado.custo))
            }
        }
    }

    private fun Recompensa.paraSyncPayload() = RecompensaSyncPayload(id = id, nome = nome, custo = custo)

    private fun Missao.paraSyncPayload() = ItemSyncPayload(
        id = id,
        descricao = descricao,
        pontos = pontos,
        atributos = atributos.joinToString(","),
        categoria = categoria,
        recorrencia = RecorrenciaPayload(recorrenciaTipo, diaSemana),
        chefaoId = chefaoId,
        feitoEm = feitoEm.mapValues { (_, v) -> FeitoEmEntry(v.valor, v.atualizadoEm) },
        travadaAte = travadaAte
    )

    /** Mesmo parsing que o site faz de `item.atributos` (script.js:549) -- string separada por
     * vírgula, nunca array; ver nota em ItemSyncPayload/ItemSyncResult (SyncModels.kt). */
    private fun String.paraListaAtributos(): List<String> =
        split(",").map { it.trim() }.filter { it.isNotEmpty() }

    private fun Chefao.paraSyncPayload() = ChefaoSyncPayload(
        id = id, nome = nome, hp = hp, maxHp = maxHp, estado = estado, dataSelado = dataSelado, respawnEm = respawnEm
    )

    private fun VitalPrefs.paraSyncPayload() = VitalPayload(
        hp = hp, maxHp = maxHp, streakAtual = streakAtual, streakRecorde = streakRecorde,
        historicoDiario = historicoDiario.map { HistoricoDiarioEntrySync(it.data, it.hp, it.xp) },
        ultimaData = ultimaData.ifEmpty { null }
    )

    private fun VitalPrefs.paraSnapshot() = VitalSnapshot(hp, maxHp, streakAtual, streakRecorde, historicoDiario)
}
