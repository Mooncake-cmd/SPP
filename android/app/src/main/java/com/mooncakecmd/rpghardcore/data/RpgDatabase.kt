package com.mooncakecmd.rpghardcore.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters

@Database(entities = [Missao::class, Chefao::class, Conquista::class], version = 1, exportSchema = false)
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
                    .build()
                    .also { instance = it }
            }
    }
}
