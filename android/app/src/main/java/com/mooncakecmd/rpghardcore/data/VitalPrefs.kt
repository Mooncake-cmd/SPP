package com.mooncakecmd.rpghardcore.data

import android.content.Context
import kotlinx.serialization.Serializable
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/** Uma entrada do histórico de 30 dias (ver resetDiario/dados.historicoDiario no site). Campos
 * NESTA ORDEM -- importa porque sync-engine.js compara snapshots de `vital` via
 * `JSON.stringify` (vitalIguais), então a ordem de serialização do Kotlin precisa bater com a
 * ordem usada por `vitalAtual()` no site pro merge continuar fazendo sentido. `data` é ISO
 * (`LocalDate.toString()`), não o `toLocaleDateString()` do site -- confirmado que esse campo só
 * é usado como texto de exibição, nunca re-parseado como data, então essa simplificação é segura. */
@Serializable
data class HistoricoDiarioEntry(val data: String, val hp: Int, val xp: Long)

/** `dados.hp`/`maxHp`/`streakAtual`/`streakRecorde`/`historicoDiario`/`ultimaData` do site --
 * mesmo padrão de StatsPrefs: um blob atômico pequeno, sem necessidade de query/join, não
 * justifica Room (ver plano, Fase 4). */
class VitalPrefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("rpg_vital", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    var hp: Int
        get() = prefs.getInt("hp", 300)
        set(valor) = prefs.edit().putInt("hp", valor).apply()

    var maxHp: Int
        get() = prefs.getInt("maxHp", 300)
        set(valor) = prefs.edit().putInt("maxHp", valor).apply()

    var streakAtual: Int
        get() = prefs.getInt("streakAtual", 0)
        set(valor) = prefs.edit().putInt("streakAtual", valor).apply()

    var streakRecorde: Int
        get() = prefs.getInt("streakRecorde", 0)
        set(valor) = prefs.edit().putInt("streakRecorde", valor).apply()

    /** "" = nunca rodou resetDiario ainda (mesmo sentinel de dados.ultimaData === "" no site --
     * 1ª execução, não aplica dano nenhum). */
    var ultimaData: String
        get() = prefs.getString("ultimaData", "") ?: ""
        set(valor) = prefs.edit().putString("ultimaData", valor).apply()

    var historicoDiario: List<HistoricoDiarioEntry>
        get() {
            val texto = prefs.getString("historicoDiario", null) ?: return emptyList()
            return try { json.decodeFromString(texto) } catch (e: Exception) { emptyList() }
        }
        set(valor) = prefs.edit().putString("historicoDiario", json.encodeToString(valor)).apply()

    /** Mesmo efeito de confirmarGameOver() no site sobre os campos vitais. */
    fun resetar() {
        hp = 300; maxHp = 300; streakAtual = 0; streakRecorde = 0
        historicoDiario = emptyList(); ultimaData = ""
    }
}
