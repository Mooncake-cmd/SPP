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
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.mooncakecmd.rpghardcore.data.Chefao
import com.mooncakecmd.rpghardcore.data.Missao
import com.mooncakecmd.rpghardcore.data.VitalSnapshot
import com.mooncakecmd.rpghardcore.ui.status.StatusSection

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
    syncEmAndamento: Boolean,
    ultimoErroSync: String?,
    conflitoVitalPendente: Boolean,
    onAlternarMissao: (Missao) -> Unit,
    onAdicionarMissao: (descricao: String, pontos: Int, atributos: List<String>, categoria: String, chefaoId: Long?) -> Unit,
    onAdicionarChefao: (nome: String, maxHp: Int) -> Unit,
    onSincronizar: () -> Unit,
    onAbrirLogin: () -> Unit,
    onAbrirConquistas: () -> Unit,
    onVerificarAtualizacao: () -> Unit
) {
    var mostrarDialogoMissao by rememberSaveable { mutableStateOf(false) }
    var mostrarDialogoChefao by rememberSaveable { mutableStateOf(false) }

    Scaffold(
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
                item { StatusSection(vital = vital, danoPrevistoHoje = danoPrevistoHoje) }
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
                        LinhaMissao(missao, chefoes.find { it.id == missao.chefaoId }, onAlternarMissao)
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
                items(chefoes, key = { it.id }) { chefao -> LinhaChefao(chefao) }
            }
        }
    }

    if (mostrarDialogoMissao) {
        DialogoAdicionarMissao(
            chefoesAtivos = chefoes.filter { it.estado == "ativo" },
            onConfirmar = { descricao, pontos, atributos, categoria, chefaoId ->
                onAdicionarMissao(descricao, pontos, atributos, categoria, chefaoId)
                mostrarDialogoMissao = false
            },
            onCancelar = { mostrarDialogoMissao = false }
        )
    }
    if (mostrarDialogoChefao) {
        DialogoAdicionarChefao(
            onConfirmar = { nome, maxHp -> onAdicionarChefao(nome, maxHp); mostrarDialogoChefao = false },
            onCancelar = { mostrarDialogoChefao = false }
        )
    }
}

@Composable
private fun SecaoTitulo(texto: String) {
    Text(texto, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(16.dp, 12.dp, 16.dp, 4.dp))
}

@Composable
private fun LinhaMissao(missao: Missao, chefaoVinculado: Chefao?, onAlternar: (Missao) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
    ) {
        Checkbox(checked = missao.feitoHoje, onCheckedChange = { onAlternar(missao) })
        Column(modifier = Modifier.weight(1f)) {
            Text(missao.descricao)
            val sufixoChefao = if (chefaoVinculado != null) " · vs ${chefaoVinculado.nome}" else ""
            Text("${missao.pontos} XP$sufixoChefao", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun LinhaChefao(chefao: Chefao) {
    Card(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text(chefao.nome, style = MaterialTheme.typography.titleSmall)
                Text(if (chefao.estado == "selado") "☠️ Selado" else "${chefao.hp}/${chefao.maxHp} HP")
            }
            if (chefao.estado == "ativo") {
                LinearProgressIndicator(
                    progress = { if (chefao.maxHp > 0) chefao.hp.toFloat() / chefao.maxHp else 0f },
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
                )
            } else if (chefao.respawnEm != null) {
                Text("Respawn em: ${chefao.respawnEm}", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun DialogoAdicionarMissao(
    chefoesAtivos: List<Chefao>,
    onConfirmar: (descricao: String, pontos: Int, atributos: List<String>, categoria: String, chefaoId: Long?) -> Unit,
    onCancelar: () -> Unit
) {
    var descricao by rememberSaveable { mutableStateOf("") }
    var pontosTexto by rememberSaveable { mutableStateOf("10") }
    var atributosTexto by rememberSaveable { mutableStateOf("") }
    var categoria by rememberSaveable { mutableStateOf("") }
    var chefaoSelecionado by remember { mutableStateOf<Chefao?>(null) }
    var menuChefaoAberto by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("Adicionar missão") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(descricao, { descricao = it }, label = { Text("Descrição") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(pontosTexto, { pontosTexto = it.filter(Char::isDigit) }, label = { Text("Pontos (XP)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(atributosTexto, { atributosTexto = it }, label = { Text("Atributos (separados por vírgula)") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(categoria, { categoria = it }, label = { Text("Categoria") }, modifier = Modifier.fillMaxWidth())
                ExposedDropdownMenuBox(expanded = menuChefaoAberto, onExpandedChange = { menuChefaoAberto = it }) {
                    OutlinedTextField(
                        value = chefaoSelecionado?.nome ?: "(nenhum)",
                        onValueChange = {},
                        readOnly = true,
                        label = { Text("Vincular a chefão (opcional)") },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = menuChefaoAberto) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    DropdownMenu(expanded = menuChefaoAberto, onDismissRequest = { menuChefaoAberto = false }) {
                        DropdownMenuItem(text = { Text("(nenhum)") }, onClick = { chefaoSelecionado = null; menuChefaoAberto = false })
                        for (chefao in chefoesAtivos) {
                            DropdownMenuItem(text = { Text(chefao.nome) }, onClick = { chefaoSelecionado = chefao; menuChefaoAberto = false })
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = descricao.isNotBlank() && categoria.isNotBlank(),
                onClick = {
                    val atributos = atributosTexto.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                    onConfirmar(descricao, pontosTexto.toIntOrNull() ?: 10, atributos, categoria, chefaoSelecionado?.id)
                }
            ) { Text("Adicionar") }
        },
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar") } }
    )
}

@Composable
private fun DialogoAdicionarChefao(onConfirmar: (nome: String, maxHp: Int) -> Unit, onCancelar: () -> Unit) {
    var nome by rememberSaveable { mutableStateOf("") }
    var hpTexto by rememberSaveable { mutableStateOf("100") }

    AlertDialog(
        onDismissRequest = onCancelar,
        title = { Text("Adicionar chefão") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(nome, { nome = it }, label = { Text("Nome") }, modifier = Modifier.fillMaxWidth())
                OutlinedTextField(hpTexto, { hpTexto = it.filter(Char::isDigit) }, label = { Text("HP máximo") }, modifier = Modifier.fillMaxWidth())
            }
        },
        confirmButton = {
            Button(enabled = nome.isNotBlank(), onClick = { onConfirmar(nome, hpTexto.toIntOrNull() ?: 100) }) { Text("Adicionar") }
        },
        dismissButton = { TextButton(onClick = onCancelar) { Text("Cancelar") } }
    )
}
