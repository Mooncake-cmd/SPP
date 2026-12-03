@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mooncakecmd.rpghardcore.ui.missions

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.MenuAnchorType
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mooncakecmd.rpghardcore.data.Chefao
import com.mooncakecmd.rpghardcore.data.Missao
import com.mooncakecmd.rpghardcore.data.Recompensa
import com.mooncakecmd.rpghardcore.data.VitalSnapshot
import com.mooncakecmd.rpghardcore.data.calcularCuraDaMissao
import com.mooncakecmd.rpghardcore.data.calcularNivel
import com.mooncakecmd.rpghardcore.data.calcularPontosEscalonados
import com.mooncakecmd.rpghardcore.data.estaMissaoTravada
import com.mooncakecmd.rpghardcore.data.formatarDataIsoPtBr
import com.mooncakecmd.rpghardcore.ui.status.ConfirmacaoPerigosaDialog
import com.mooncakecmd.rpghardcore.ui.status.LevelUpDialog
import com.mooncakecmd.rpghardcore.ui.status.StatusSection
import kotlinx.coroutines.delay
import java.time.Instant

private val NOMES_DIAS_SEMANA = listOf("Domingo", "Segunda", "Terça", "Quarta", "Quinta", "Sexta", "Sábado")

/** `formatarTempoRestante` no site (script.js:714-721) -- "NNd NNh NNm", ex. "04d 22h 15m". */
private fun formatarTempoRestante(ms: Long): String {
    if (ms <= 0) return "00d 00h 00m"
    val totalMinutos = ms / 60_000
    val dias = totalMinutos / (60 * 24)
    val horas = (totalMinutos % (60 * 24)) / 60
    val minutos = totalMinutos % 60
    return "%02dd %02dh %02dm".format(dias, horas, minutos)
}

/**
 * Status + lista de missões + seção de chefões, todos na MESMA tela (espelha `aba-rpg` no site,
 * que também junta Status+Missões+Chefões, sem abas separadas -- ver plano, Fases 3 e 4).
 */
@Composable
fun MissionsScreen(
    missoes: List<Missao>,
    chefoes: List<Chefao>,
    vital: VitalSnapshot,
    danoPrevistoHoje: Int,
    pontosAcumulados: Long,
    maestriaAcumulada: Map<String, Long>,
    syncEmAndamento: Boolean,
    ultimoErroSync: String?,
    avisoOperacao: String?,
    conflitoVitalPendente: Boolean,
    onAlternarMissao: (Missao) -> Unit,
    onAdicionarMissao: (descricao: String, pontos: Int, atributos: List<String>, categoria: String, recorrenciaTipo: String, diaSemana: Int?, chefaoId: Long?) -> Unit,
    onEditarMissao: (id: String, descricao: String, pontos: Int, atributos: List<String>, categoria: String, recorrenciaTipo: String, diaSemana: Int?, chefaoId: Long?) -> Unit,
    onRemoverMissao: (id: String) -> Unit,
    onTrancarMissao: (id: String, dias: Int) -> Unit,
    onLimparAviso: () -> Unit,
    onAdicionarChefao: (nome: String, maxHp: Int) -> Unit,
    onEditarChefao: (id: Long, nome: String, maxHp: Int) -> Unit,
    onRemoverChefao: (id: Long) -> Unit,
    recompensas: List<Recompensa>,
    onAdicionarRecompensa: (nome: String, custo: Int) -> Unit,
    onResgatarRecompensa: (id: String) -> Unit,
    onRemoverRecompensa: (id: String) -> Unit,
    onComprarPocao: (custo: Int, cura: Int) -> Unit,
    onSincronizar: () -> Unit,
    onAbrirLogin: () -> Unit,
    onAbrirConquistas: () -> Unit,
    onVerificarAtualizacao: () -> Unit,
    onResetarTudo: () -> Unit
) {
    var mostrarDialogoMissao by rememberSaveable { mutableStateOf(false) }
    var mostrarDialogoChefao by rememberSaveable { mutableStateOf(false) }
    var menuOpcoesAberto by remember { mutableStateOf(false) }
    var mostrarConfirmacaoResetTotal by remember { mutableStateOf(false) }
    var missaoEmEdicao by remember { mutableStateOf<Missao?>(null) }
    var missaoParaTrancar by remember { mutableStateOf<Missao?>(null) }
    var missaoParaExcluir by remember { mutableStateOf<Missao?>(null) }
    var chefaoEmEdicao by remember { mutableStateOf<Chefao?>(null) }
    var chefaoParaExcluir by remember { mutableStateOf<Chefao?>(null) }
    var mostrarDialogoRecompensa by rememberSaveable { mutableStateOf(false) }
    var recompensaParaExcluir by remember { mutableStateOf<Recompensa?>(null) }

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(avisoOperacao) {
        if (avisoOperacao != null) {
            snackbarHostState.showSnackbar(avisoOperacao)
            onLimparAviso()
        }
    }

    // `nivelAnterior` no site: comparação só de sessão (nunca persistida) pra saber se o nível
    // ACABOU de subir, em vez de mostrar o modal toda vez que a tela recompõe. -1 = ainda não
    // observamos nenhum nível nesta sessão (não dispara modal na primeira composição).
    var nivelAnterior by rememberSaveable { mutableStateOf(-1) }
    var nivelParaMostrar by remember { mutableStateOf<Int?>(null) }
    val nivelAtual = calcularNivel(pontosAcumulados).nivel
    LaunchedEffect(nivelAtual) {
        if (nivelAnterior != -1 && nivelAtual > nivelAnterior) nivelParaMostrar = nivelAtual
        nivelAnterior = nivelAtual
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) { Snackbar(it) } },
        topBar = {
            TopAppBar(
                title = { Text("RPG HARDCORE") },
                actions = {
                    // Mesma prioridade/mesmos símbolos do indicador ☁ do site (atualizarIndicadorNuvemTelegram
                    // em script.js): conflito > sincronizando > erro > sucesso. Tocar sempre dispara uma
                    // sincronização -- o conflito em si já tem seu próprio dialog bloqueante em outro lugar.
                    val iconeNuvem = when {
                        conflitoVitalPendente -> "☁!"
                        syncEmAndamento -> "☁↑"
                        ultimoErroSync != null -> "☁!"
                        else -> "☁✓"
                    }
                    IconButton(onClick = onSincronizar, enabled = !syncEmAndamento) { Text(iconeNuvem) }
                    TextButton(onClick = onAbrirConquistas) { Text("🏆") }
                    TextButton(onClick = onAbrirLogin) { Text("Telegram") }
                    IconButton(onClick = onVerificarAtualizacao) { Text("⟳") }
                    IconButton(onClick = { menuOpcoesAberto = true }) { Text("⋮") }
                    DropdownMenu(expanded = menuOpcoesAberto, onDismissRequest = { menuOpcoesAberto = false }) {
                        DropdownMenuItem(
                            text = { Text("🗑️ Resetar tudo") },
                            onClick = { menuOpcoesAberto = false; mostrarConfirmacaoResetTotal = true }
                        )
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { mostrarDialogoMissao = true }) { Icon(Icons.Filled.Add, contentDescription = "Adicionar missão") }
        }
    ) { padding ->
        Column(modifier = Modifier.fillMaxSize().padding(padding)) {
            if (ultimoErroSync != null) {
                Text(
                    "⚠️ Sincronização falhou: $ultimoErroSync",
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(8.dp)
                )
            }
            LazyColumn(modifier = Modifier.weight(1f).fillMaxWidth()) {
                item {
                    StatusSection(
                        vital = vital,
                        danoPrevistoHoje = danoPrevistoHoje,
                        pontosAcumulados = pontosAcumulados,
                        maestriaAcumulada = maestriaAcumulada
                    )
                }
                item { HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp)) }
                item { SecaoTitulo("Missões de hoje") }
                // Agrupa por categoria, preservando a ordem de primeira aparição em `missoes` —
                // mesmo critério do site (script.js:6561-6568, `categoriasAgrupadas` como objeto JS).
                val missoesPorCategoria = missoes.groupBy { it.categoria.ifBlank { "Geral" } }
                for ((categoria, missoesDaCategoria) in missoesPorCategoria) {
                    item(key = "cat-$categoria") {
                        Text(
                            categoria,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(16.dp, 8.dp, 16.dp, 0.dp)
                        )
                    }
                    items(missoesDaCategoria, key = { it.id }) { missao ->
                        LinhaMissao(
                            missao = missao,
                            chefaoVinculado = chefoes.find { it.id == missao.chefaoId },
                            onAlternar = onAlternarMissao,
                            onEditar = { missaoEmEdicao = it },
                            onTrancar = { missaoParaTrancar = it },
                            onExcluir = { missaoParaExcluir = it }
                        )
                    }
                }
                item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        SecaoTitulo("⚔️ Chefões")
                        TextButton(onClick = { mostrarDialogoChefao = true }) { Text("+ Chefão") }
                    }
                }
                items(chefoes, key = { it.id }) { chefao ->
                    LinhaChefao(
                        chefao = chefao,
                        onEditar = { chefaoEmEdicao = it },
                        onExcluir = { chefaoParaExcluir = it }
                    )
                }
                item { HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp)) }
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        SecaoTitulo("🛍️ Loja de Recompensas")
                        TextButton(onClick = { mostrarDialogoRecompensa = true }) { Text("+ Recompensa") }
                    }
                }
                items(recompensas, key = { it.id }) { recompensa ->
                    LinhaRecompensa(
                        recompensa = recompensa,
                        podeResgatar = pontosAcumulados >= recompensa.custo,
                        onResgatar = { onResgatarRecompensa(recompensa.id) },
                        onExcluir = { recompensaParaExcluir = recompensa }
                    )
                }
                item { SecaoTitulo("🏥 Enfermaria (Poções)") }
                item { SecaoPocoes(onComprarPocao = onComprarPocao) }
            }
        }
    }

    if (mostrarDialogoMissao) {
        MissaoFormDialog(
            titulo = "Adicionar missão",
            confirmLabel = "Adicionar",
            chefoesSelecionaveis = chefoes.filter { it.estado == "ativo" },
            inicial = null,
            onConfirmar = { descricao, pontos, atributos, categoria, recorrenciaTipo, diaSemana, chefaoId ->
                onAdicionarMissao(descricao, pontos, atributos, categoria, recorrenciaTipo, diaSemana, chefaoId)
                mostrarDialogoMissao = false
            },
            onCancelar = { mostrarDialogoMissao = false }
        )
    }
    missaoEmEdicao?.let { missao ->
        MissaoFormDialog(
            titulo = "Editar missão",
            confirmLabel = "Salvar",
            chefoesSelecionaveis = chefoes,
            inicial = missao,
            onConfirmar = { descricao, pontos, atributos, categoria, recorrenciaTipo, diaSemana, chefaoId ->
                onEditarMissao(missao.id, descricao, pontos, atributos, categoria, recorrenciaTipo, diaSemana, chefaoId)
                missaoEmEdicao = null
            },
            onCancelar = { missaoEmEdicao = null }
        )
    }
    missaoParaTrancar?.let { missao ->
        DialogoTrancarMissao(
            onConfirmar = { dias -> onTrancarMissao(missao.id, dias); missaoParaTrancar = null },
            onCancelar = { missaoParaTrancar = null }
        )
    }
    missaoParaExcluir?.let { missao ->
        AlertDialog(
            onDismissRequest = { missaoParaExcluir = null },
            title = { Text("Excluir missão?") },
            text = { Text("\"${missao.descricao}\" será excluída permanentemente.") },
            confirmButton = {
                Button(onClick = { onRemoverMissao(missao.id); missaoParaExcluir = null }) { Text("Excluir") }
            },
            dismissButton = { TextButton(onClick = { missaoParaExcluir = null }) { Text("Cancelar") } }
        )
    }
    nivelParaMostrar?.let { nivel ->
        LevelUpDialog(novoNivel = nivel, onContinuar = { nivelParaMostrar = null })
    }
    if (mostrarDialogoChefao) {
        ChefaoFormDialog(
            titulo = "Adicionar chefão",
            confirmLabel = "Adicionar",
            inicial = null,
            onConfirmar = { nome, maxHp -> onAdicionarChefao(nome, maxHp); mostrarDialogoChefao = false },
            onCancelar = { mostrarDialogoChefao = false }
        )
    }
    chefaoEmEdicao?.let { chefao ->
        ChefaoFormDialog(
            titulo = "Editar chefão",
            confirmLabel = "Salvar",
            inicial = chefao,
            onConfirmar = { nome, maxHp -> onEditarChefao(chefao.id, nome, maxHp); chefaoEmEdicao = null },
            onCancelar = { chefaoEmEdicao = null }
        )
    }
    chefaoParaExcluir?.let { chefao ->
        AlertDialog(
            onDismissRequest = { chefaoParaExcluir = null },
            title = { Text("Excluir chefão?") },
            text = { Text("\"${chefao.nome}\" será excluído e desvinculado de todas as missões ligadas a ele.") },
            confirmButton = {
                Button(onClick = { onRemoverChefao(chefao.id); chefaoParaExcluir = null }) { Text("Excluir") }
            },
            dismissButton = { TextButton(onClick = { chefaoParaExcluir = null }) { Text("Cancelar") } }
        )
    }
    if (mostrarDialogoRecompensa) {
        DialogoAdicionarRecompensa(
            onConfirmar = { nome, custo -> onAdicionarRecompensa(nome, custo); mostrarDialogoRecompensa = false },
            onCancelar = { mostrarDialogoRecompensa = false }
        )
    }
    recompensaParaExcluir?.let { recompensa ->
        AlertDialog(
            onDismissRequest = { recompensaParaExcluir = null },
            title = { Text("Remover recompensa?") },
            text = { Text("\"${recompensa.nome}\" será removida da loja.") },
            confirmButton = {
                Button(onClick = { onRemoverRecompensa(recompensa.id); recompensaParaExcluir = null }) { Text("Remover") }
            },
            dismissButton = { TextButton(onClick = { recompensaParaExcluir = null }) { Text("Cancelar") } }
        )
    }
    if (mostrarConfirmacaoResetTotal) {
        ConfirmacaoPerigosaDialog(
            titulo = "Resetar tudo",
            mensagem = "Isso vai apagar TODOS os seus dados do RPG (missões, chefões, recompensas, conquistas, HP/streak/XP). Essa ação não pode ser desfeita. Digite CONFIRMAR pra prosseguir.",
            onConfirmar = { mostrarConfirmacaoResetTotal = false; onResetarTudo() },
            onCancelar = { mostrarConfirmacaoResetTotal = false }
        )
    }
}

@Composable
private fun SecaoTitulo(texto: String) {
    Text(texto, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp))
}

@Composable
private fun LinhaMissao(
    missao: Missao,
    chefaoVinculado: Chefao?,
    onAlternar: (Missao) -> Unit,
    onEditar: (Missao) -> Unit,
    onTrancar: (Missao) -> Unit,
    onExcluir: (Missao) -> Unit
) {
    val travada = estaMissaoTravada(missao)
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = missao.feitoHoje, onCheckedChange = { onAlternar(missao) })
        Column(modifier = Modifier.weight(1f)) {
            Text(missao.descricao)
            val sufixoChefao = if (chefaoVinculado != null) " · vs ${chefaoVinculado.nome}" else ""
            // "{pontos} XP / +{cura} HP", ou "{pontos} (hoje: {efetivos} XP) / +{cura} HP" quando
            // atrasada -- mesmo formato da coluna "Pts / ❤️ Cura" do site (script.js:6570-6577).
            val cura = calcularCuraDaMissao(missao)
            val textoPontos = if (missao.diasSeguidosIncompleta > 0) {
                "${missao.pontos} (hoje: ${calcularPontosEscalonados(missao)} XP)"
            } else {
                "${missao.pontos} XP"
            }
            Text("$textoPontos / +$cura HP$sufixoChefao", style = MaterialTheme.typography.bodySmall)
            if (missao.diasSeguidosIncompleta > 0) {
                Text(
                    "🔥 ${missao.diasSeguidosIncompleta}x atrasada",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
        if (travada) {
            Text(
                "🔒 até ${formatarDataIsoPtBr(missao.travadaAte!!)}",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(end = 4.dp)
            )
        } else {
            IconButton(onClick = { onEditar(missao) }) { Text("✏️") }
            IconButton(onClick = { onTrancar(missao) }) { Text("🔒") }
            IconButton(onClick = { onExcluir(missao) }) { Text("🗑️") }
        }
    }
}

@Composable
private fun LinhaChefao(chefao: Chefao, onEditar: (Chefao) -> Unit, onExcluir: (Chefao) -> Unit) {
    // Recomputa o contador de respawn a cada minuto enquanto o chefão estiver selado -- mesma
    // granularidade do `setInterval` do site é desnecessária aqui (não precisamos de segundo a
    // segundo), já que o app não fica necessariamente aberto o tempo todo.
    var agora by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(chefao.id, chefao.estado) {
        while (chefao.estado == "selado") {
            agora = System.currentTimeMillis()
            delay(60_000)
        }
    }

    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(chefao.nome, style = MaterialTheme.typography.titleSmall)
                    Text(if (chefao.estado == "selado") "☠️ Selado" else "${chefao.hp}/${chefao.maxHp} HP")
                }
                IconButton(onClick = { onEditar(chefao) }) { Text("✏️") }
                IconButton(onClick = { onExcluir(chefao) }) { Text("🗑️") }
            }
            if (chefao.estado == "ativo") {
                LinearProgressIndicator(
                    progress = { if (chefao.maxHp > 0) chefao.hp.toFloat() / chefao.maxHp else 0f },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
            } else if (chefao.respawnEm != null) {
                val respawnMillis = runCatching { Instant.parse(chefao.respawnEm).toEpochMilli() }.getOrNull()
                val texto = if (respawnMillis != null) "⛓️ Libertação em: ${formatarTempoRestante(respawnMillis - agora)}" else "⛓️ Em selamento"
                Text(texto, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun MissaoFormDialog(
    titulo: String,
    confirmLabel: String,
    chefoesSelecionaveis: List<Chefao>,
    inicial: Missao?,
    onConfirmar: (descricao: String, pontos: Int, atributos: List<String>, categoria: String, recorrenciaTipo: String, diaSemana: Int?, chefaoId: Long?) -> Unit,
    onCancelar: () -> Unit
) {
    var descricao by rememberSaveable { mutableStateOf(inicial?.descricao ?: "") }
    var pontosTexto by rememberSaveable { mutableStateOf((inicial?.pontos ?: 10).toString()) }
    var atributosTexto by rememberSaveable { mutableStateOf(inicial?.atributos?.joinToString(", ") ?: "") }
    var categoria by rememberSaveable { mutableStateOf(inicial?.categoria ?: "") }
    var semanal by rememberSaveable { mutableStateOf(inicial?.recorrenciaTipo == "semanal") }
    var diaSemanaIndex by rememberSaveable { mutableStateOf(inicial?.diaSemana ?: 0) }
    var chefaoSelecionado by remember { mutableStateOf(chefoesSelecionaveis.find { it.id == inicial?.chefaoId }) }
    var menuChefaoAberto by remember { mutableStateOf(false) }
    var menuDiaAberto by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text(titulo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(descricao, { descricao = it }, label = { Text("Descrição") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(pontosTexto, { pontosTexto = it.filter(Char::isDigit) }, label = { Text("Pontos (XP)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(atributosTexto, { atributosTexto = it }, label = { Text("Atributos (separados por vírgula)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(categoria, { categoria = it }, label = { Text("Categoria (opcional, vira \"Geral\")") }, modifier = Modifier.fillMaxWidth())

                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Recorrência:", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { semanal = false }) { Text(if (!semanal) "● Diária" else "○ Diária") }
                    TextButton(onClick = { semanal = true }) { Text(if (semanal) "● Semanal" else "○ Semanal") }
                }
                if (semanal) {
                    ExposedDropdownMenuBox(expanded = menuDiaAberto, onExpandedChange = { menuDiaAberto = it }) {
                        OutlinedTextField(
                            value = NOMES_DIAS_SEMANA[diaSemanaIndex],
                            onValueChange = {},
                            readOnly = true,
                            label = { Text("Dia da semana") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuDiaAberto) },
                            // Sem isso, o Material3 não registra o toque no campo como "abrir o
                            // menu" -- bug real reportado pelo usuário: o dropdown nunca abria.
                            modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                        )
                        DropdownMenu(expanded = menuDiaAberto, onDismissRequest = { menuDiaAberto = false }) {
                            NOMES_DIAS_SEMANA.forEachIndexed { indice, nome ->
                                DropdownMenuItem(text = { Text(nome) }, onClick = { diaSemanaIndex = indice; menuDiaAberto = false })
                            }
                        }
                    }
                }

                ExposedDropdownMenuBox(expanded = menuChefaoAberto, onExpandedChange = { menuChefaoAberto = it }) {
                    OutlinedTextField(
                        value = chefaoSelecionado?.let { it.nome + if (it.estado != "ativo") " (selado)" else "" } ?: "(nenhum)",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Vincular a chefão (opcional)") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuChefaoAberto) },
                        modifier = Modifier.fillMaxWidth().menuAnchor(MenuAnchorType.PrimaryNotEditable)
                    )
                    DropdownMenu(expanded = menuChefaoAberto, onDismissRequest = { menuChefaoAberto = false }) {
                        DropdownMenuItem(text = { Text("(nenhum)") }, onClick = { chefaoSelecionado = null; menuChefaoAberto = false })
                        for (chefao in chefoesSelecionaveis) {
                            val rotulo = chefao.nome + if (chefao.estado != "ativo") " (selado)" else ""
                            DropdownMenuItem(text = { Text(rotulo) }, onClick = { chefaoSelecionado = chefao; menuChefaoAberto = false })
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = descricao.isNotBlank(),
                onClick = {
                    val atributos = atributosTexto.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    // Categoria é opcional -- igual ao site (adicionarItem, script.js:531-544): se
                    // ficar vazia, vai pra "Geral" no próprio momento de salvar, não só na hora de
                    // agrupar/exibir.
                    onConfirmar(
                        descricao, pontosTexto.toIntOrNull() ?: 10, atributos, categoria.trim().ifBlank { "Geral" },
                        if (semanal) "semanal" else "diaria", if (semanal) diaSemanaIndex else null,
                        chefaoSelecionado?.id
                    )
                }
            ) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar") } }
    )
}

@Composable
private fun DialogoTrancarMissao(onConfirmar: (dias: Int) -> Unit, onCancelar: () -> Unit) {
    var diasTexto by rememberSaveable { mutableStateOf("7") }
    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("Trancar missão") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Nome, pontos, atributos, chefão vinculado e exclusão ficam bloqueados até a data. Concluir/desmarcar continua livre.")
                OutlinedTextField(
                    diasTexto, { diasTexto = it.filter(Char::isDigit) },
                    label = { Text("Por quantos dias?") }, modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { diasTexto.toIntOrNull()?.let { if (it > 0) onConfirmar(it) } }) { Text("Trancar") }
        },
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar") } }
    )
}

@Composable
private fun ChefaoFormDialog(
    titulo: String,
    confirmLabel: String,
    inicial: Chefao?,
    onConfirmar: (nome: String, maxHp: Int) -> Unit,
    onCancelar: () -> Unit
) {
    var nome by rememberSaveable { mutableStateOf(inicial?.nome ?: "") }
    var hpTexto by rememberSaveable { mutableStateOf((inicial?.maxHp ?: 100).toString()) }

    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text(titulo) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(nome, { nome = it }, label = { Text("Nome") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(hpTexto, { hpTexto = it.filter(Char::isDigit) }, label = { Text("HP máximo") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(enabled = nome.isNotBlank(), onClick = { onConfirmar(nome, hpTexto.toIntOrNull() ?: 100) }) { Text(confirmLabel) }
        },
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar") } }
    )
}

@Composable
private fun LinhaRecompensa(recompensa: Recompensa, podeResgatar: Boolean, onResgatar: () -> Unit, onExcluir: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(recompensa.nome)
            Text("${recompensa.custo} XP", style = MaterialTheme.typography.bodySmall)
        }
        TextButton(onClick = onResgatar, enabled = podeResgatar) { Text("Resgatar") }
        IconButton(onClick = onExcluir) { Text("🗑️") }
    }
}

@Composable
private fun DialogoAdicionarRecompensa(onConfirmar: (nome: String, custo: Int) -> Unit, onCancelar: () -> Unit) {
    var nome by rememberSaveable { mutableStateOf("") }
    var custoTexto by rememberSaveable { mutableStateOf("100") }

    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("Adicionar recompensa") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(nome, { nome = it }, label = { Text("Recompensa (ex: Episódio Série)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(custoTexto, { custoTexto = it.filter(Char::isDigit) }, label = { Text("Custo (XP)") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(
                enabled = nome.isNotBlank() && custoTexto.toIntOrNull() != null,
                onClick = { onConfirmar(nome, custoTexto.toIntOrNull() ?: 0) }
            ) { Text("Adicionar") }
        },
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar") } }
    )
}

@Composable
private fun SecaoPocoes(onComprarPocao: (custo: Int, cura: Int) -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        BotaoPocao("🍷 Poção Pequena", custo = 100, cura = 10, onComprarPocao = onComprarPocao)
        BotaoPocao("🧪 Poção Média", custo = 500, cura = 50, onComprarPocao = onComprarPocao)
        BotaoPocao("⚗️ Poção Grande", custo = 900, cura = 90, onComprarPocao = onComprarPocao)
    }
}

@Composable
private fun BotaoPocao(titulo: String, custo: Int, cura: Int, onComprarPocao: (custo: Int, cura: Int) -> Unit) {
    Button(onClick = { onComprarPocao(custo, cura) }, modifier = Modifier.fillMaxWidth()) {
        Text("$titulo — Cura $cura HP ($custo XP)")
    }
}
