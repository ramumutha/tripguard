package com.spenmer.tripguard

import android.database.Cursor
import android.os.Looper
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Copies a quiescent Room V7 source into a separately opened encrypted Room V7 database.
 * Both handles must be exclusively owned by the caller until verification finishes.
 * Does not delete, rename, or activate either file. Never call on the main thread.
 */
internal object LocalDatabaseMigration {
    internal val tables=listOf("vehicles","inspections","journeys","trusted_contacts",
        "completed_journeys","planned_trips","trip_events","telemetry_samples")
    private val sequences=listOf("inspections","completed_journeys","trip_events","telemetry_samples")
    private fun quote(name:String)="\"" + name.replace("\"","\"\"") + "\""
    private fun value(c:Cursor,i:Int):Any?=when(c.getType(i)){
        Cursor.FIELD_TYPE_NULL->null
        Cursor.FIELD_TYPE_INTEGER->c.getLong(i)
        Cursor.FIELD_TYPE_FLOAT->c.getDouble(i)
        Cursor.FIELD_TYPE_STRING->c.getString(i)
        Cursor.FIELD_TYPE_BLOB->c.getBlob(i)
        else->error("Unknown column type")
    }
    private fun same(a:Any?,b:Any?):Boolean=
        if(a is ByteArray && b is ByteArray)a.contentEquals(b) else a==b
    private fun integrity(db:SupportSQLiteDatabase){
        db.query("PRAGMA integrity_check").use{c->
            check(c.moveToFirst()&&c.getString(0)=="ok"&&!c.moveToNext()){"Database integrity check failed"}
        }
        db.query("PRAGMA foreign_key_check").use{check(!it.moveToFirst()){"Foreign key check failed"}}
        check(db.version==7){"Unexpected schema version"}
    }
    private fun compareTable(source:SupportSQLiteDatabase,target:SupportSQLiteDatabase,table:String):Long{
        var count=0L
        source.query("SELECT * FROM "+quote(table)+" ORDER BY rowid").use{a->
            target.query("SELECT * FROM "+quote(table)+" ORDER BY rowid").use{b->
                check(a.columnNames.contentEquals(b.columnNames)){"Column mismatch"}
                while(a.moveToNext()){
                    check(b.moveToNext()){"Missing migrated row"}
                    for(i in 0 until a.columnCount)check(same(value(a,i),value(b,i))){"Migrated value mismatch"}
                    count++
                }
                check(!b.moveToNext()){"Unexpected migrated row"}
            }
        }
        return count
    }
    private fun sequence(db:SupportSQLiteDatabase,table:String):Long?=
        db.query(androidx.sqlite.db.SimpleSQLiteQuery("SELECT seq FROM sqlite_sequence WHERE name=?",arrayOf(table))).use{
            if(it.moveToFirst())it.getLong(0) else null
        }

    /** Copies rows atomically; an exception, including the fixture hook, rolls back the target. */
    fun copy(source:SupportSQLiteDatabase,target:SupportSQLiteDatabase,afterTable:(String)->Unit={}):Map<String,Long>{
        check(Looper.myLooper()!=Looper.getMainLooper()){"Worker thread required"}
        require(source!==target)
        source.beginTransaction()
        try{
            integrity(source)
            target.beginTransaction()
            try{
                integrity(target)
                for(table in tables){
                    target.query("SELECT COUNT(*) FROM "+quote(table)).use{
                        check(it.moveToFirst()&&it.getLong(0)==0L){"Destination is not empty"}
                    }
                }
                for(table in tables){
                    source.query("SELECT * FROM "+quote(table)+" ORDER BY rowid").use{c->
                        val columns=c.columnNames.joinToString(","){quote(it)}
                        val placeholders=c.columnNames.joinToString(","){"?"}
                        val statement=target.compileStatement("INSERT INTO "+quote(table)+" ("+columns+") VALUES ("+placeholders+")")
                        try{
                            while(c.moveToNext()){
                                statement.clearBindings()
                                for(i in 0 until c.columnCount){
                                    when(val v=value(c,i)){
                                        null->statement.bindNull(i+1)
                                        is Long->statement.bindLong(i+1,v)
                                        is Double->statement.bindDouble(i+1,v)
                                        is String->statement.bindString(i+1,v)
                                        is ByteArray->statement.bindBlob(i+1,v)
                                        else->error("Unsupported value")
                                    }
                                }
                                statement.executeInsert()
                            }
                        }finally{statement.close()}
                    }
                    afterTable(table)
                }
                for(table in sequences){
                    target.execSQL("DELETE FROM sqlite_sequence WHERE name=?",arrayOf<Any>(table))
                    sequence(source,table)?.let{target.execSQL("INSERT INTO sqlite_sequence(name,seq) VALUES(?,?)",arrayOf<Any>(table,it))}
                }
                val receipt=verify(source,target)
                target.setTransactionSuccessful()
                return receipt
            }finally{target.endTransaction()}
        }finally{source.endTransaction()}
    }

    /** Caller must keep source quiescent; may be used after closing and reopening destination. */
    fun verify(source:SupportSQLiteDatabase,target:SupportSQLiteDatabase):Map<String,Long>{
        check(Looper.myLooper()!=Looper.getMainLooper()){"Worker thread required"}
        integrity(source);integrity(target)
        for(table in sequences)check(sequence(source,table)==sequence(target,table)){"Sequence mismatch"}
        return tables.associateWith{compareTable(source,target,it)}
    }
}
