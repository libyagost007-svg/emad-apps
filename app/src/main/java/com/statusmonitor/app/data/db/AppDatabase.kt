package com.statusmonitor.app.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration

@Database(
    entities = [MonitoredServiceEntity::class, StatusEventEntity::class],
    version = 1,
    exportSchema = false,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun serviceDao(): ServiceDao
    abstract fun statusEventDao(): StatusEventDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        /**
         * Schema migrations. Empty at v1. When the schema changes, bump the
         * @Database version and add a Migration(from, to) here — NEVER rely on a
         * destructive fallback, so user history is preserved across app updates.
         *
         * Example for a future v1 -> v2 that adds a column:
         *   val MIGRATION_1_2 = object : Migration(1, 2) {
         *     override fun migrate(db: SupportSQLiteDatabase) {
         *       db.execSQL("ALTER TABLE services ADD COLUMN note TEXT")
         *     }
         *   }
         */
        private val MIGRATIONS: Array<Migration> = emptyArray()

        fun get(context: Context): AppDatabase =
            INSTANCE ?: synchronized(this) {
                INSTANCE ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "status_monitor.db",
                ).addMigrations(*MIGRATIONS).build().also { INSTANCE = it }
            }
    }
}
