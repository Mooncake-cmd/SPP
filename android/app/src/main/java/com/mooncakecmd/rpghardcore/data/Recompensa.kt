package com.mooncakecmd.rpghardcore.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** Espelha `dados.recompensas` do site (Loja de Recompensas customizadas, script.js:511-522) --
 * resgate é só um "deduz XP e confirma", sem efeito automático nenhum (o usuário se recompensa
 * por fora). Categoria sincronizada de verdade (ver `CategoriasLocaisPayload.recompensas`).
 *
 * `id` é STRING pelo mesmo motivo de `Missao.id`: o site atribui ids compostos com underscore
 * (`Date.now() + "_" + idx + "_" + random`, script.js:124) a recompensas antigas migradas de
 * antes do campo `id` existir. */
@Entity(tableName = "recompensas")
@Serializable
data class Recompensa(
    @PrimaryKey val id: String,
    val nome: String,
    val custo: Int
)
