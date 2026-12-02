@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.mooncakecmd.rpghardcore.ui.sync

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mooncakecmd.rpghardcore.ui.missions.GameViewModel
import kotlinx.coroutines.launch

private enum class EtapaLogin { VERIFICANDO, CREDENCIAIS, TELEFONE, CODIGO, SENHA, CARREGANDO, CONECTADO }

/**
 * Login em etapas do Telegram (mesmo fluxo de script.js: telegramLoginEnviarCodigo/
 * ConfirmarCodigo/ConfirmarSenha/finalizarLoginTelegram, só que via SyncBridge em vez de onclick
 * direto num modal). api_id/api_hash vêm de my.telegram.org -- nunca saem deste aparelho (ficam
 * no localStorage DENTRO da WebView escondida -- ver sync-engine.js/plano §2.4).
 */
@Composable
fun TelegramLoginScreen(viewModel: GameViewModel, onVoltar: () -> Unit, onAbrirDiagnosticoWebView: () -> Unit) {
    var etapa by remember { mutableStateOf(EtapaLogin.VERIFICANDO) }
    var erro by remember { mutableStateOf<String?>(null) }
    var apiId by remember { mutableStateOf("") }
    var apiHash by remember { mutableStateOf("") }
    var telefone by remember { mutableStateOf("") }
    var codigo by remember { mutableStateOf("") }
    var senha by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    // A tela abria sempre no formulário em branco, mesmo quando já existia uma sessão salva (o
    // usuário via "pedindo login de novo" e achava que tinha desconectado, quando na real a sessão
    // podia estar intacta -- a tela que nunca checava). Verifica de verdade antes de decidir o que
    // mostrar.
    LaunchedEffect(Unit) {
        try {
            val estado = viewModel.estadoLogin()
            etapa = if (estado.temSessao) EtapaLogin.CONECTADO else EtapaLogin.CREDENCIAIS
        } catch (e: Exception) {
            erro = e.message
            etapa = EtapaLogin.CREDENCIAIS
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("Conectar Telegram") }) }) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (erro != null) {
                Text(erro!!, color = MaterialTheme.colorScheme.error)
                // Diagnóstico temporário (ver histórico do bug de login travando sem erro visível):
                // mostra a MESMA página numa WebView visível, pra ver com os próprios olhos o que o
                // Chromium realmente exibe.
                TextButton(onClick = onAbrirDiagnosticoWebView) { Text("Ver diagnóstico visual") }
            }

            when (etapa) {
                EtapaLogin.VERIFICANDO -> CircularProgressIndicator()
                EtapaLogin.CREDENCIAIS -> {
                    Text("Crie api_id/api_hash em my.telegram.org (uma vez só).")
                    OutlinedTextField(
                        apiId,
                        { apiId = it.filter(Char::isDigit) },
                        label = { Text("api_id") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    OutlinedTextField(
                        apiHash,
                        { apiHash = it },
                        label = { Text("api_hash") },
                        visualTransformation = PasswordVisualTransformation()
                    )
                    Button(onClick = {
                        scope.launch {
                            erro = null
                            etapa = EtapaLogin.CARREGANDO
                            try {
                                viewModel.salvarCredenciais(apiId.toInt(), apiHash)
                                etapa = EtapaLogin.TELEFONE
                            } catch (e: Exception) { erro = e.message; etapa = EtapaLogin.CREDENCIAIS }
                        }
                    }) { Text("Continuar") }
                }
                EtapaLogin.TELEFONE -> {
                    OutlinedTextField(
                        telefone,
                        { telefone = it },
                        label = { Text("Telefone (+55...)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                    )
                    Button(onClick = {
                        scope.launch {
                            erro = null
                            etapa = EtapaLogin.CARREGANDO
                            try {
                                viewModel.loginEnviarCodigo(telefone)
                                etapa = EtapaLogin.CODIGO
                            } catch (e: Exception) { erro = e.message; etapa = EtapaLogin.TELEFONE }
                        }
                    }) { Text("Enviar código") }
                }
                EtapaLogin.CODIGO -> {
                    OutlinedTextField(
                        codigo,
                        { codigo = it.filter(Char::isDigit) },
                        label = { Text("Código recebido") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                    )
                    Button(onClick = {
                        scope.launch {
                            erro = null
                            etapa = EtapaLogin.CARREGANDO
                            try {
                                val resultado = viewModel.loginConfirmarCodigo(codigo)
                                if (resultado.resultado == "senha") {
                                    etapa = EtapaLogin.SENHA
                                } else {
                                    viewModel.loginFinalizar()
                                    etapa = EtapaLogin.CONECTADO
                                }
                            } catch (e: Exception) { erro = e.message; etapa = EtapaLogin.CODIGO }
                        }
                    }) { Text("Confirmar") }
                }
                EtapaLogin.SENHA -> {
                    OutlinedTextField(
                        senha,
                        { senha = it },
                        label = { Text("Senha de duas etapas") },
                        visualTransformation = PasswordVisualTransformation()
                    )
                    Button(onClick = {
                        scope.launch {
                            erro = null
                            etapa = EtapaLogin.CARREGANDO
                            try {
                                viewModel.loginConfirmarSenha(senha)
                                viewModel.loginFinalizar()
                                etapa = EtapaLogin.CONECTADO
                            } catch (e: Exception) { erro = e.message; etapa = EtapaLogin.SENHA }
                        }
                    }) { Text("Entrar") }
                }
                EtapaLogin.CARREGANDO -> CircularProgressIndicator()
                EtapaLogin.CONECTADO -> {
                    Text("✅ Conectado ao Telegram. A sincronização já roda normalmente.")
                    Button(onClick = onVoltar) { Text("Voltar") }
                    TextButton(onClick = {
                        scope.launch {
                            erro = null
                            etapa = EtapaLogin.CARREGANDO
                            try {
                                viewModel.desconectarTelegram()
                                etapa = EtapaLogin.CREDENCIAIS
                            } catch (e: Exception) { erro = e.message; etapa = EtapaLogin.CONECTADO }
                        }
                    }) { Text("Desconectar") }
                }
            }

            TextButton(onClick = onVoltar) { Text("Cancelar") }
        }
    }
}
