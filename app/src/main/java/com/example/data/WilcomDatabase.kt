package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(entities = [DesignEntity::class], version = 1, exportSchema = false)
abstract class WilcomDatabase : RoomDatabase() {
    abstract fun designDao(): DesignDao

    companion object {
        @Volatile
        private var instance: WilcomDatabase? = null

        fun getInstance(context: Context): WilcomDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    WilcomDatabase::class.java,
                    "wilcom_studio.db"
                ).fallbackToDestructiveMigration(true).build().also { instance = it }
            }
        }
    }
}
