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

// v3 -> v4 (Fase 7e): tabela nova `recompensas` (Loja de Recompensas customizadas).
private val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS `recompensas` (`id` INTEGER NOT NULL, `nome` TEXT NOT NULL, `custo` INTEGER NOT NULL, PRIMARY KEY(`id`))")
    }
}

// v4 -> v5 (Fase 7f): Missao.ultimaCuraAplicada -- corrige perda de HP ao desmarcar uma missão
// concluída com vida cheia (ver GameRepository.alternarMissao).
private val MIGRATION_4_5 = object : Migration(4, 5) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE missoes ADD COLUMN ultimaCuraAplicada INTEGER")
    }
}

// v5 -> v6 (Fase 7h): Missao.id e Recompensa.id passam de Long pra String. Bug real reportado pelo
// usuário: o site atribui ids compostos com underscore (`Date.now() + "_" + idx + "_" + random`,
// script.js:118-124) a itens/recompensas antigos migrados de antes do campo `id` existir -- um
// `Long` nunca representa isso, e a sincronização inteira quebrava ao tentar desserializar essa
// string como número (`Conquista.id` já era String desde a Fase 4 por essa mesma razão). SQLite
// não suporta ALTER COLUMN de tipo, então recria as duas tabelas (CREATE+INSERT+DROP+RENAME,
// preservando todas as linhas existentes via CAST(id AS TEXT) -- ids antigos, sempre numéricos no
// Android até aqui, viram a representação textual exata do mesmo número).
private val MIGRATION_5_6 = object : Migration(5, 6) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS `missoes_new` (
                `id` TEXT NOT NULL, `descricao` TEXT NOT NULL, `pontos` INTEGER NOT NULL,
                `atributos` TEXT NOT NULL, `categoria` TEXT NOT NULL, `recorrenciaTipo` TEXT NOT NULL,
                `diaSemana` INTEGER, `chefaoId` INTEGER, `feitoEm` TEXT NOT NULL,
                `feitoHoje` INTEGER NOT NULL, `diasSeguidosIncompleta` INTEGER NOT NULL,
                `ultimoValorConcedido` INTEGER, `diasAntesDoUltimoCompleto` INTEGER,
                `ultimaCuraAplicada` INTEGER, `travadaAte` TEXT, PRIMARY KEY(`id`))"""
        )
        db.execSQL(
            """INSERT INTO missoes_new (id, descricao, pontos, atributos, categoria, recorrenciaTipo,
                diaSemana, chefaoId, feitoEm, feitoHoje, diasSeguidosIncompleta, ultimoValorConcedido,
                diasAntesDoUltimoCompleto, ultimaCuraAplicada, travadaAte)
               SELECT CAST(id AS TEXT), descricao, pontos, atributos, categoria, recorrenciaTipo,
                diaSemana, chefaoId, feitoEm, feitoHoje, diasSeguidosIncompleta, ultimoValorConcedido,
                diasAntesDoUltimoCompleto, ultimaCuraAplicada, travadaAte
               FROM missoes"""
        )
        db.execSQL("DROP TABLE missoes")
        db.execSQL("ALTER TABLE missoes_new RENAME TO missoes")

        db.execSQL("CREATE TABLE IF NOT EXISTS `recompensas_new` (`id` TEXT NOT NULL, `nome` TEXT NOT NULL, `custo` INTEGER NOT NULL, PRIMARY KEY(`id`))")
        db.execSQL("INSERT INTO recompensas_new (id, nome, custo) SELECT CAST(id AS TEXT), nome, custo FROM recompensas")
        db.execSQL("DROP TABLE recompensas")
        db.execSQL("ALTER TABLE recompensas_new RENAME TO recompensas")
    }
}

// v6 -> v7 (Fase 7j): Missao.ultimosAtributosCreditados -- corrige maestria presa/descontada do
// atributo errado quando a missão é editada depois de concluída (ver GameRepository.kt). DEFAULT
// '[]' bate com o que o Converters.atributosParaTexto(emptyList()) produziria, pra linhas antigas
// migrarem num estado equivalente a "nunca gravado" (cai no fallback `.ifEmpty { missao.atributos }`).
private val MIGRATION_6_7 = object : Migration(6, 7) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE missoes ADD COLUMN ultimosAtributosCreditados TEXT NOT NULL DEFAULT '[]'")
    }
}

@Database(entities = [Missao::class, Chefao::class, Conquista::class, Recompensa::class], version = 7, exportSchema = false)
@TypeConverters(Converters::class)
abstract class RpgDatabase : RoomDatabase() {
    abstract fun missaoDao(): MissaoDao
    abstract fun chefaoDao(): ChefaoDao
    abstract fun conquistaDao(): ConquistaDao
    abstract fun recompensaDao(): RecompensaDao

    companion object {
        @Volatile private var instance: RpgDatabase? = null

        fun get(context: Context): RpgDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(context.applicationContext, RpgDatabase::class.java, "rpg_hardcore.db")
                    .addMigrations(MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5, MIGRATION_5_6, MIGRATION_6_7)
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
