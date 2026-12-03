package com.mooncakecmd.rpghardcore.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Dao
interface MissaoDao {
    @Query("SELECT * FROM missoes ORDER BY id DESC")
    fun observarTodas(): Flow<List<Missao>>

    @Query("SELECT * FROM missoes")
    suspend fun listarTodas(): List<Missao>

    @Query("SELECT * FROM missoes WHERE id = :id")
    suspend fun buscarPorId(id: String): Missao?

    @Upsert
    suspend fun upsert(missao: Missao)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun inserirTodas(missoes: List<Missao>)

    @Query("DELETE FROM missoes WHERE id = :id")
    suspend fun remover(id: String)
}

@Dao
interface ChefaoDao {
    @Query("SELECT * FROM chefoes ORDER BY id DESC")
    fun observarTodos(): Flow<List<Chefao>>

    @Query("SELECT * FROM chefoes")
    suspend fun listarTodos(): List<Chefao>

    @Query("SELECT * FROM chefoes WHERE id = :id")
    suspend fun buscarPorId(id: Long): Chefao?

    @Upsert
    suspend fun upsert(chefao: Chefao)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun inserirTodos(chefoes: List<Chefao>)

    @Query("DELETE FROM chefoes WHERE id = :id")
    suspend fun remover(id: Long)

    @Query("DELETE FROM chefoes")
    suspend fun limparTodos()
}

@Dao
interface RecompensaDao {
    @Query("SELECT * FROM recompensas ORDER BY id DESC")
    fun observarTodas(): Flow<List<Recompensa>>

    @Query("SELECT * FROM recompensas")
    suspend fun listarTodas(): List<Recompensa>

    @Query("SELECT * FROM recompensas WHERE id = :id")
    suspend fun buscarPorId(id: String): Recompensa?

    @Upsert
    suspend fun upsert(recompensa: Recompensa)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun inserirTodas(recompensas: List<Recompensa>)

    @Query("DELETE FROM recompensas WHERE id = :id")
    suspend fun remover(id: String)
}

@Dao
interface ConquistaDao {
    @Query("SELECT * FROM conquistas")
    suspend fun listarTodas(): List<Conquista>

    // ORDER BY id DESC funciona cronologicamente porque todo id hoje é "agora_chefao_chave" ou
    // um Date.now() puro -- em ambos os casos começa com um prefixo de 13 dígitos (epoch ms),
    // então ordem lexicográfica == ordem cronológica até o ano 2286 (mesmo truque do sync-engine.js).
    @Query("SELECT * FROM conquistas ORDER BY id DESC")
    fun observarTodas(): Flow<List<Conquista>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun inserirTodas(conquistas: List<Conquista>)

    @Query("DELETE FROM conquistas")
    suspend fun limparTodas()
}
