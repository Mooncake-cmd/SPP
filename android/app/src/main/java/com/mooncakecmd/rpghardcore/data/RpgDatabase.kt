package com.mooncakecmd.rpghardcore.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

// v1 -> v2 (Fase 4): Missao.diaSemana/ultimoValorConcedido/diasAntesDoUltimoCompleto,
// Conquista.passos. fallbackToDestructiveMigration era aceitável então -- app ainda pré-release
// (0.1.0-dev), sem instalações reais a preservar (ver plano, Fase 4).
//
// v2 -> v3 (Fase 7a): Missao.travadaAte (trava local de edição). A PARTIR DAQUI o app já está em
// uso real (ver plano, Fase 7) -- uma migração destrutiva apagaria missões/chefões/conquistas
// locais do usuário (alguns campos, como feitoHoje de hoje ainda não sincronizado, não têm como
// ser recuperados de volta via sync). Migração real e não-destrutiva obrigatória a partir de agora.
private val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE missoes ADD COLUMN travadaAte TEXT")
    }
}

@Database(entities = [Missao::class, Chefao::class, Conquista::class], version = 3, exportSchema = false)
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
                    .addMigrations(MIGRATION_2_3)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
