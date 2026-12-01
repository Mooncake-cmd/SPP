package com.mooncakecmd.rpghardcore.syncbridge.model

import kotlinx.serialization.Serializable

/**
 * Shape mínima pra exercitar mergerPorChaveMaisRecente (sync-engine.js) na Fase 2 -- qualquer
 * item com um `atualizadoEm` explícito funciona com essa primitiva; `valor` é só um payload de
 * exemplo pro teste, não tem significado de domínio aqui.
 */
@Serializable
data class ItemComTimestamp(val valor: String, val atualizadoEm: Long)

@Serializable
data class CheckTeleprotoResult(val temTelegramClient: Boolean, val temStringSession: Boolean)

@Serializable
data class SyncBridgeErrorPayload(val message: String)
