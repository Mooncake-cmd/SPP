package com.mooncakecmd.rpghardcore.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** Espelha `dados.recompensas` do site (Loja de Recompensas customizadas, script.js:511-522) --
 * resgate é só um "deduz XP e confirma", sem efeito automático nenhum (o usuário se recompensa
 * por fora). Categoria sincronizada de verdade (ver `CategoriasLocaisPayload.recompensas`). */
@Entity(tableName = "recompensas")
@Serializable
data class Recompensa(
    @PrimaryKey val id: Long,
    val nome: String,
    val custo: Int
)
