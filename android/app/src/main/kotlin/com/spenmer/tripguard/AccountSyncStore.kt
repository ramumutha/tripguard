package com.spenmer.tripguard

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.spenmer.tripguard.domain.*
import org.json.JSONObject

// Separate private database: never imports, modifies or opens legacy preview records.
// Caller must provide a currently verified account; no bearer token is persisted.
internal class AccountSyncStore(context:Context,databaseName:String="verified-account-sync.db"):SQLiteOpenHelper(context,databaseName,null,3){
    private val crypto=AccountPayloadCipher()
    private fun scope(table:String,owner:String,kind:String,id:String)="$table:$owner:$kind:$id"
    override fun onConfigure(db:SQLiteDatabase){super.onConfigure(db);db.rawQuery("PRAGMA secure_delete=ON",null).use{check(it.moveToFirst()&&it.getInt(0)==1){"Secure deletion unavailable"}}}
    override fun onCreate(db:SQLiteDatabase){
        db.execSQL("CREATE TABLE cursor_state(owner TEXT PRIMARY KEY,cursor INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE cache(owner TEXT NOT NULL,kind TEXT NOT NULL,id TEXT NOT NULL,version INTEGER NOT NULL,deleted INTEGER NOT NULL,payload TEXT NOT NULL,PRIMARY KEY(owner,kind,id))")
        db.execSQL("CREATE TABLE pending(owner TEXT NOT NULL,request_key TEXT NOT NULL,kind TEXT NOT NULL,payload TEXT NOT NULL,state TEXT NOT NULL,action TEXT NOT NULL DEFAULT 'CREATE',record_id TEXT,expected_version INTEGER,PRIMARY KEY(owner,request_key))")
    }
    override fun onUpgrade(db:SQLiteDatabase,oldVersion:Int,newVersion:Int){
        check(oldVersion in 1..2&&newVersion==3)
        if(oldVersion==1){
            db.execSQL("ALTER TABLE pending ADD COLUMN action TEXT NOT NULL DEFAULT 'CREATE'")
            db.execSQL("ALTER TABLE pending ADD COLUMN record_id TEXT")
            db.execSQL("ALTER TABLE pending ADD COLUMN expected_version INTEGER")
        }
        for((table,idColumn) in listOf("cache" to "id","pending" to "request_key")){
            // SQLiteOpenHelper wraps upgrade in a transaction; no destructive fallback.
            var last=0L
            while(true){
                val rows=db.rawQuery("SELECT rowid,owner,kind,$idColumn,payload FROM $table WHERE rowid>? ORDER BY rowid LIMIT 100",arrayOf(last.toString())).use{c->
                    buildList{while(c.moveToNext())add(Triple(c.getLong(0),scope(table,c.getString(1),c.getString(2),c.getString(3)),c.getString(4)))}
                }
                if(rows.isEmpty())break
                for((row,associated,plain) in rows){
                    val values=ContentValues().apply{put("payload",crypto.seal(plain,associated))}
                    check(db.update(table,values,"rowid=?",arrayOf(row.toString()))==1)
                    last=row
                }
            }
        }
    }
    private fun checkOwner(owner:String){require(AccountSyncPolicy.validId(owner))}
    private fun readCursor(db:SQLiteDatabase,owner:String):Long=
        db.rawQuery("SELECT cursor FROM cursor_state WHERE owner=?",arrayOf(owner)).use{if(it.moveToFirst())it.getLong(0) else 0L}
    /** Explicit owner-only local purge. Pending writes require separate confirmation. */
    @Synchronized fun purgeOwner(owner:String,allowPending:Boolean=false){
        checkOwner(owner)
        val db=writableDatabase
        db.beginTransaction()
        try{
            if(!allowPending)check(db.rawQuery("SELECT 1 FROM pending WHERE owner=? AND state!='ACKNOWLEDGED' LIMIT 1",arrayOf(owner)).use{!it.moveToFirst()}){"Unsynchronized changes"}
            for(table in listOf("pending","cache","cursor_state"))db.delete(table,"owner=?",arrayOf(owner))
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
    }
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
                    put("deleted",if(change.operation==SyncOperation.DELETE)1 else 0);put("payload",crypto.seal(change.payload,scope("cache",owner,kind,change.id)))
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
        val row=ContentValues().apply{put("owner",owner);put("request_key",key);put("kind",kind.name);put("payload",crypto.seal(payload,scope("pending",owner,kind.name,key)));put("state","PENDING")}
        db.insertWithOnConflict("pending",null,row,SQLiteDatabase.CONFLICT_IGNORE)
        db.rawQuery("SELECT kind,payload,action FROM pending WHERE owner=? AND request_key=?",arrayOf(owner,key)).use{
            check(it.moveToFirst()&&it.getString(0)==kind.name&&crypto.open(it.getString(1),scope("pending",owner,kind.name,key))==payload&&it.getString(2)=="CREATE"){"Idempotency key conflict"}
        }
    }
    internal data class Pending(val key:String,val kind:SyncKind,val payload:String,val state:String,val action:String="CREATE",val recordId:String?=null,val expectedVersion:Int?=null)
    @Synchronized fun enqueueMutation(owner:String,key:String,kind:SyncKind,id:String,version:Int,action:String,payload:String){
        checkOwner(owner)
        require(AccountSyncPolicy.validKey(key)&&AccountSyncPolicy.validId(id)&&version in 1..2147483646)
        require(action in setOf("UPDATE","DELETE","TRANSITION")&&(action!="TRANSITION"||kind==SyncKind.TRIP))
        require(payload.length<=8192)
        val value=JSONObject(payload)
        require(!value.has("owner")&&!value.has("account_id")&&!value.has("id")&&!value.has("version"))
        if(action=="DELETE")require(value.length()==0)
        if(action=="TRANSITION")require(value.length()==1&&value.optString("state") in setOf("ACTIVE","COMPLETED","CANCELLED"))
        val db=writableDatabase
        db.beginTransaction()
        try{
            val exists=db.rawQuery("SELECT kind,payload,action,record_id,expected_version FROM pending WHERE owner=? AND request_key=?",arrayOf(owner,key)).use{
                if(!it.moveToFirst())false else {
                    check(it.getString(0)==kind.name&&crypto.open(it.getString(1),scope("pending",owner,kind.name,key))==payload&&it.getString(2)==action&&it.getString(3)==id&&it.getInt(4)==version){"Idempotency key conflict"}
                    true
                }
            }
            if(!exists){
                check(db.rawQuery("SELECT version FROM cache WHERE owner=? AND kind=? AND id=? AND deleted=0",arrayOf(owner,kind.name,id)).use{it.moveToFirst()&&it.getInt(0)==version}){"Cached record unavailable or changed"}
                val row=ContentValues().apply{put("owner",owner);put("request_key",key);put("kind",kind.name);put("payload",crypto.seal(payload,scope("pending",owner,kind.name,key)));put("state","PENDING");put("action",action);put("record_id",id);put("expected_version",version)}
                check(db.insertOrThrow("pending",null,row)!=-1L)
            }
            db.setTransactionSuccessful()
        }finally{db.endTransaction()}
    }
    @Synchronized fun pending(owner:String):List<Pending>{
        checkOwner(owner)
        return readableDatabase.rawQuery("SELECT request_key,kind,payload,state,action,record_id,expected_version FROM pending WHERE owner=? AND state!='ACKNOWLEDGED' ORDER BY rowid LIMIT 100",arrayOf(owner)).use{
            buildList{while(it.moveToNext())add(Pending(it.getString(0),SyncKind.valueOf(it.getString(1)),crypto.open(it.getString(2),scope("pending",owner,it.getString(1),it.getString(0))),it.getString(3),it.getString(4),if(it.isNull(5))null else it.getString(5),if(it.isNull(6))null else it.getInt(6)))}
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
    @Synchronized fun discardBlocked(owner:String,key:String){
        checkOwner(owner);require(AccountSyncPolicy.validKey(key))
        check(writableDatabase.delete("pending","owner=? AND request_key=? AND state IN ('CONFLICT','REJECTED')",arrayOf(owner,key))==1)
    }
    @Synchronized fun records(owner:String,kind:SyncKind,after:String="",limit:Int=100):List<String>{
        checkOwner(owner)
        require((after.isEmpty()||AccountSyncPolicy.validId(after))&&limit in 1..100)
        return readableDatabase.rawQuery("SELECT id,version,payload FROM cache WHERE owner=? AND kind=? AND deleted=0 AND id>? ORDER BY id LIMIT ?",arrayOf(owner,kind.name,after,limit.toString())).use{
            buildList{while(it.moveToNext())add(JSONObject(crypto.open(it.getString(2),scope("cache",owner,kind.name,it.getString(0)))).put("id",it.getString(0)).put("version",it.getInt(1)).toString())}
        }
    }
}
