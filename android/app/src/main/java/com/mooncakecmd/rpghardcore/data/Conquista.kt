package com.mooncakecmd.rpghardcore.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Agora exibida na Galeria de Conquistas (Fase 4). `passos` é sempre `[]` pra conquistas de
 * chefão derrotado, mas pode vir preenchido (textos dos marcos) pra conquistas de objetivo
 * arquivado sincronizadas do site -- o Android nunca GERA esse segundo tipo, só precisa exibir
 * corretamente se vier sincronizado (ver plano, Fase 4). */
@Entity(tableName = "conquistas")
data class Conquista(
    @PrimaryKey val id: String,
    val titulo: String,
    val tipo: String,
    val dataConclusao: String,
    val passos: List<String> = emptyList()
)
