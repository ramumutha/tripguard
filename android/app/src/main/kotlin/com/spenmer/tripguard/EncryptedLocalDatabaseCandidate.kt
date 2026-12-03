package com.spenmer.tripguard

import android.content.Context
import androidx.room.Room
import net.zetetic.database.sqlcipher.SupportOpenHelperFactory

/**
 * Isolated encrypted Room candidate. Never selects or alters the existing production database.
 * Caller must open on a worker thread and retain one instance per file.
 */
internal object EncryptedLocalDatabaseCandidate {
    fun open(context:Context,name:String,keyName:String):LocalDatabase{
        require(name.startsWith("tg-encrypted-")&&name.endsWith(".db")&&!name.contains('/')&&!name.contains('\\'))
        System.loadLibrary("sqlcipher")
        val key=LocalDatabaseKey(context,keyName).loadOrCreate(context.getDatabasePath(name).exists())
        // Factory owns a copy for connection reopening; clear only the caller's buffer.
        val factory=try{SupportOpenHelperFactory(key.copyOf())}finally{key.fill(0)}
        return Room.databaseBuilder(context.applicationContext,LocalDatabase::class.java,name)
            .openHelperFactory(factory)
            .addMigrations(LocalDatabase.MIGRATION_1_2,LocalDatabase.MIGRATION_2_3,LocalDatabase.MIGRATION_3_4,LocalDatabase.MIGRATION_4_5,LocalDatabase.MIGRATION_5_6,LocalDatabase.MIGRATION_6_7)
            .build()
    }
}
