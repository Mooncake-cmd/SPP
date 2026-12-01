package com.mooncakecmd.rpghardcore.syncbridge

import android.content.Context

/**
 * Singleton escopado ao processo (ver plano §2.1): mantém UMA WebView viva pelo tempo de vida do
 * app, criada preferencialmente com `applicationContext` (nunca com uma Activity que pode morrer
 * antes da WebView -- risco documentado no plano, a verificar concretamente num emulador real).
 * Nunca destruída explicitamente enquanto o processo vive -- uma sincronização pode estar em voo
 * quando o usuário navega entre telas, e recriar a WebView a cada tela perderia esse estado.
 */
object SyncBridgeHolder {
    @Volatile
    private var instance: SyncBridge? = null

    fun get(context: Context): SyncBridge =
        instance ?: synchronized(this) {
            instance ?: SyncBridge(context.applicationContext).also { instance = it }
        }
}
