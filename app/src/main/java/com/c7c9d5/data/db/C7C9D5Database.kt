package com.c7c9d5.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.c7c9d5.data.entity.IncomingDropEntity
import com.c7c9d5.data.entity.PairedHubEntity
import com.c7c9d5.data.entity.SyncProfileEntity
import com.c7c9d5.data.entity.SyncedFileRecordEntity
import com.c7c9d5.data.entity.TransferLogEntity

@Database(
    entities = [
        SyncProfileEntity::class,
        PairedHubEntity::class,
        SyncedFileRecordEntity::class,
        TransferLogEntity::class,
        IncomingDropEntity::class
    ],
    version = 1,
    exportSchema = true
)
@TypeConverters(C7C9D5TypeConverters::class)
abstract class C7C9D5Database : RoomDatabase() {
    abstract fun syncProfileDao(): SyncProfileDao
    abstract fun pairedHubDao(): PairedHubDao
    abstract fun syncedFileRecordDao(): SyncedFileRecordDao
    abstract fun transferLogDao(): TransferLogDao
    abstract fun incomingDropDao(): IncomingDropDao

    companion object {
        const val DB_NAME = "c7c9d5_sync.db"

        fun create(context: Context): C7C9D5Database =
            Room.databaseBuilder(
                context.applicationContext,
                C7C9D5Database::class.java,
                DB_NAME
            )
                .fallbackToDestructiveMigrationOnDowngrade()
                .build()
    }
}
