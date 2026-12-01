package com.mooncakecmd.rpghardcore.data

import android.content.Context
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** `pontosAcumulados`/`maestriaAcumulada` (dados.pontosAcumulados/maestriaAcumulada no site) --
 * só dois valores escalares/um mapa pequeno, não justificam Room; SharedPreferences chega. */
class StatsPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("rpg_stats", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    var pontosAcumulados: Long
        get() = prefs.getLong("pontosAcumulados", 0L)
        set(valor) = prefs.edit().putLong("pontosAcumulados", valor).apply()

    var maestriaAcumulada: Map<String, Long>
        get() {
            val texto = prefs.getString("maestriaAcumulada", null) ?: return emptyMap()
            return try { json.decodeFromString(texto) } catch (e: Exception) { emptyMap() }
        }
        set(valor) = prefs.edit().putString("maestriaAcumulada", json.encodeToString(valor)).apply()
}
