package com.mooncakecmd.rpghardcore.update

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.mooncakecmd.rpghardcore.BuildConfig
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

sealed interface UpdateState {
    data object Idle : UpdateState
    data object Checking : UpdateState
    /** Só aparece depois de uma checagem MANUAL (forcar=true) sem nenhuma versão mais nova --
     * uma checagem automática silenciosa não deve gerar esse aviso (seria ruído toda vez que o
     * app abre). `versionName` é a versão instalada agora, pra confirmar qual é. */
    data class JaAtualizado(val versionName: String) : UpdateState
    data class Available(val info: UpdateInfo) : UpdateState
    data class Downloading(val progresso: Float) : UpdateState
    data class ProntoParaInstalar(val apkFile: File, val info: UpdateInfo) : UpdateState
    data class Erro(val mensagem: String) : UpdateState
}

/** Checagem de atualização + download + handoff pro instalador do sistema (ver plano, Fase 5).
 * Nunca deve travar/quebrar o app -- toda falha de rede vira UpdateState.Erro, silenciosamente
 * ignorável pela UI (a barra simplesmente não aparece). */
class UpdateViewModel(application: Application) : AndroidViewModel(application) {
    private val checker = UpdateChecker()
    private val downloader = UpdateDownloader(application)
    private val prefs = application.getSharedPreferences("update_prefs", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    val state: StateFlow<UpdateState> = _state.asStateFlow()

    fun verificarAtualizacao(forcar: Boolean = false) {
        // Já tem uma atualização pronta/baixando -- não reinicia o fluxo por baixo do usuário.
        if (_state.value is UpdateState.Downloading || _state.value is UpdateState.ProntoParaInstalar) return

        val agora = System.currentTimeMillis()
        val ultimaChecagem = prefs.getLong("ultima_checagem", 0L)
        if (!forcar && agora - ultimaChecagem < INTERVALO_MINIMO_MS) return

        viewModelScope.launch {
            _state.value = UpdateState.Checking
            runCatching { checker.checkForUpdate(BuildConfig.VERSION_CODE) }
                .onSuccess { info ->
                    prefs.edit().putLong("ultima_checagem", agora).apply()
                    _state.value = when {
                        info != null -> UpdateState.Available(info)
                        forcar -> UpdateState.JaAtualizado(BuildConfig.VERSION_NAME)
                        else -> UpdateState.Idle
                    }
                }
                .onFailure { e -> _state.value = UpdateState.Erro(e.message ?: "falha ao verificar") }
        }
    }

    fun baixar(info: UpdateInfo) {
        viewModelScope.launch {
            runCatching {
                downloader.download(info.apkDownloadUrl) { p -> _state.value = UpdateState.Downloading(p) }
            }.onSuccess { arquivo -> _state.value = UpdateState.ProntoParaInstalar(arquivo, info) }
                .onFailure { e -> _state.value = UpdateState.Erro(e.message ?: "falha no download") }
        }
    }

    fun dispensar() {
        _state.value = UpdateState.Idle
    }

    fun canInstallUnknownApps(): Boolean = downloader.canInstallUnknownApps()
    fun intentPermissaoInstalacao() = downloader.intentPermissaoInstalacao()
    fun intentInstalar(apkFile: File) = downloader.intentInstalar(apkFile)

    companion object {
        private const val INTERVALO_MINIMO_MS = 6 * 60 * 60 * 1000L // 6h entre checagens automáticas
    }
}
