package com.mooncakecmd.rpghardcore.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Conquistas são só PERSISTIDAS nesta fase, nunca exibidas (sem tela de conquistas ainda -- ver
 * plano, Fase 3 "fora do escopo"). Guardá-las já evita perdê-las quando um chefão selado a partir
 * do Android gera uma conquista nova (ver completarTransicaoChefoes/novasConquistas). */
@Entity(tableName = "conquistas")
data class Conquista(
    @PrimaryKey val id: String,
    val titulo: String,
    val tipo: String,
    val dataConclusao: String
)
