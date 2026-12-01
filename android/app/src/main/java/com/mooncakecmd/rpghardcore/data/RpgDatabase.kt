package com.mooncakecmd.rpghardcore.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

// v1 -> v2 (Fase 4): Missao.diaSemana/ultimoValorConcedido/diasAntesDoUltimoCompleto,
// Conquista.passos. fallbackToDestructiveMigration é aceitável -- app ainda pré-release
// (0.1.0-dev), sem instalações reais a preservar (ver plano, Fase 4).
@Database(entities = [Missao::class, Chefao::class, Conquista::class], version = 2, exportSchema = false)
@TypeConverters(Converters::class)
abstract class RpgDatabase : RoomDatabase() {
    abstract fun missaoDao(): MissaoDao
    abstract fun chefaoDao(): ChefaoDao
    abstract fun conquistaDao(): ConquistaDao

    companion object {
        @Volatile private var instance: RpgDatabase? = null

        fun get(context: Context): RpgDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(context.applicationContext, RpgDatabase::class.java, "rpg_hardcore.db")
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
