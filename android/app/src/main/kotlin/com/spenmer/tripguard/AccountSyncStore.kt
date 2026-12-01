package com.spenmer.tripguard

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.spenmer.tripguard.domain.*
import org.json.JSONObject

// Separate private database: never imports, modifies or opens legacy preview records.
// Caller must provide a currently verified account; no bearer token is persisted.
internal class AccountSyncStore(context:Context,databaseName:String="verified-account-sync.db"):SQLiteOpenHelper(context,databaseName,null,1){
    override fun onCreate(db:SQLiteDatabase){
        db.execSQL("CREATE TABLE cursor_state(owner TEXT PRIMARY KEY,cursor INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE cache(owner TEXT NOT NULL,kind TEXT NOT NULL,id TEXT NOT NULL,version INTEGER NOT NULL,deleted INTEGER NOT NULL,payload TEXT NOT NULL,PRIMARY KEY(owner,kind,id))")
        db.execSQL("CREATE TABLE pending(owner TEXT NOT NULL,request_key TEXT NOT NULL,kind TEXT NOT NULL,payload TEXT NOT NULL,state TEXT NOT NULL,PRIMARY KEY(owner,request_key))")
    }
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int){error("Explicit account sync migration required")}
    private fun checkOwner(owner:String){require(AccountSyncPolicy.validId(owner))}
    private fun readCursor(db:SQLiteDatabase,owner:String):Long=
        db.rawQuery("SELECT cursor FROM cursor_state WHERE owner=?",arrayOf(owner)).use{if(it.moveToFirst())it.getLong(0) else 0L}
    @Synchronized fun cursor(owner:String):Long{checkOwner(owner);return readCursor(readableDatabase,owner)}
    @Synchronized fun applyPage(owner:String,after:Long,next:Long,changes:List<SyncChange>){
        checkOwner(owner);require(AccountSyncPolicy.validPage(after,next,changes))
        val db=writableDatabase
        db.beginTransaction()
        try{
            check(readCursor(db,owner)==after){"Stale page"}
            for(change in changes){
                val kind=change.kind.name
                val previous=db.rawQuery("SELECT version FROM cache WHERE owner=? AND kind=? AND id=?",arrayOf(owner,kind,change.id)).use{if(it.moveToFirst())it.getInt(0) else 0}
                check(change.version>previous){"Non-advancing record version"}
                val value=JSONObject(change.payload)
                require(!value.has("owner")&&!value.has("account_id")&&!value.has("id")&&!value.has("version"))
                if(change.operation==SyncOperation.DELETE)require(value.length()==0)
                val row=ContentValues().apply{
                    put("owner",owner);put("kind",kind);put("id",change.id);put("version",change.version)
                    put("deleted",if(change.operation==SyncOperation.DELETE)1 else 0);put("payload",change.payload)
                }
                check(db.insertWithOnConflict("cache",null,row,SQLiteDatabase.CONFLICT_REPLACE)!=-1L)
            }
            val cursor=ContentValues().apply{put("owner",owner);put("cursor",next)}
            check(db.insertWithOnConflict("cursor_state",null,cursor,SQLiteDatabase.CONFLICT_REPLACE)!=-1L)
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
    }
    @Synchronized fun enqueueCreate(owner:String,key:String,kind:SyncKind,payload:String){
        checkOwner(owner);require(AccountSyncPolicy.validKey(key)&&payload.length<=8192)
        val value=JSONObject(payload)
        require(!value.has("owner")&&!value.has("account_id")&&!value.has("id")&&!value.has("version"))
        val db=writableDatabase
        val row=ContentValues().apply{put("owner",owner);put("request_key",key);put("kind",kind.name);put("payload",payload);put("state","PENDING")}
        db.insertWithOnConflict("pending",null,row,SQLiteDatabase.CONFLICT_IGNORE)
        db.rawQuery("SELECT kind,payload FROM pending WHERE owner=? AND request_key=?",arrayOf(owner,key)).use{
            check(it.moveToFirst()&&it.getString(0)==kind.name&&it.getString(1)==payload){"Idempotency key conflict"}
        }
    }
    internal data class Pending(val key:String,val kind:SyncKind,val payload:String,val state:String)
    @Synchronized fun pending(owner:String):List<Pending>{
        checkOwner(owner)
        return readableDatabase.rawQuery("SELECT request_key,kind,payload,state FROM pending WHERE owner=? AND state!='ACKNOWLEDGED' ORDER BY rowid LIMIT 100",arrayOf(owner)).use{
            buildList{while(it.moveToNext())add(Pending(it.getString(0),SyncKind.valueOf(it.getString(1)),it.getString(2),it.getString(3)))}
        }
    }
    @Synchronized fun mark(owner:String,key:String,decision:QueueDecision){
        checkOwner(owner);require(AccountSyncPolicy.validKey(key))
        val state=when(decision){
            QueueDecision.ACKNOWLEDGE->"ACKNOWLEDGED"
            QueueDecision.CONFLICT->"CONFLICT"
            QueueDecision.REJECT->"REJECTED"
            QueueDecision.RETRY,QueueDecision.REAUTHENTICATE->"PENDING"
        }
        val row=ContentValues().apply{put("state",state)}
        check(writableDatabase.update("pending",row,"owner=? AND request_key=? AND state='PENDING'",arrayOf(owner,key))==1)
    }
    @Synchronized fun records(owner:String,kind:SyncKind):List<String>{
        checkOwner(owner)
        return readableDatabase.rawQuery("SELECT id,version,payload FROM cache WHERE owner=? AND kind=? AND deleted=0 ORDER BY id LIMIT 100",arrayOf(owner,kind.name)).use{
            buildList{while(it.moveToNext())add(JSONObject(it.getString(2)).put("id",it.getString(0)).put("version",it.getInt(1)).toString())}
        }
    }
}
