package com.mooncakecmd.rpghardcore

import android.app.Application

/**
 * Ponto de entrada do processo. A WebView escondida do motor de sincronização (SyncBridgeHolder,
 * módulo :sync-bridge) é criada sob demanda (lazy), não aqui -- carregar a página-host eagerly no
 * onCreate() custaria tempo de inicialização do app sem necessidade antes da 1ª tela real precisar
 * sincronizar algo.
 */
class RpgHardcoreApplication : Application()
