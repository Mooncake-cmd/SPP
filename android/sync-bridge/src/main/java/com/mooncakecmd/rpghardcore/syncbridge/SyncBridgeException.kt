package com.mooncakecmd.rpghardcore.syncbridge

/** Erro vindo do lado JS (window.AndroidSync.onSyncError) -- `message` é o que sync-engine.js/
 * bridge.js reportou (ex: erroTelegram traduzido, ou uma exceção JS qualquer convertida pra texto). */
class SyncBridgeException(message: String) : Exception(message)
