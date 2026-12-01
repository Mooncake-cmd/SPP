package com.mooncakecmd.rpghardcore.data

import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/** Espelha `dados.chefoes` do site. `hp` é local (recomputado a cada sincronização a partir de
 * `danoChefoesFinal` -- ver GameRepository -- nunca confiado do merge em si, mesmo princípio de
 * aplicarChefoesSincronizados em script.js). */
@Entity(tableName = "chefoes")
@Serializable
data class Chefao(
    @PrimaryKey val id: Long,
    val nome: String,
    val hp: Int,
    val maxHp: Int,
    val estado: String = "ativo", // "ativo" | "selado"
    val dataSelado: String? = null,
    val respawnEm: String? = null
)
