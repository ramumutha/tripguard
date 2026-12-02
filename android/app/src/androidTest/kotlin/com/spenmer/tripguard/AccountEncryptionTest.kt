package com.spenmer.tripguard
import androidx.test.platform.app.InstrumentationRegistry
import android.database.sqlite.SQLiteDatabase
import com.spenmer.tripguard.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID
class AccountEncryptionTest{
    private val owner="a".repeat(32)
    @Test fun ciphertextAndContextBinding(){
        val c=AccountPayloadCipher()
        val first=c.seal("fixture private value","fixture-a")
        val second=c.seal("fixture private value","fixture-a")
        assertNotEquals(first,second)
        assertFalse(first.contains("fixture private value"))
        assertEquals("fixture private value",c.open(first,"fixture-a"))
        assertTrue(runCatching{c.open(first,"fixture-b")}.isFailure)
    }
    @Test fun queueEncryptedAndReopen(){
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val name="encrypted-"+UUID.randomUUID()+".db"
        val payload="{\"name\":\"fixture-private-vehicle\"}"
        try{
            AccountSyncStore(ctx,name).use{s->
                s.enqueueCreate(owner,"fixture-key-000001",SyncKind.VEHICLE,payload)
                s.readableDatabase.rawQuery("SELECT payload FROM pending",null).use{c->assertTrue(c.moveToFirst());assertTrue(c.getString(0).startsWith("gcm1:"));assertFalse(c.getString(0).contains("fixture-private"))}
            }
            AccountSyncStore(ctx,name).use{s->assertEquals(payload,s.pending(owner).single().payload)}
        }finally{ctx.deleteDatabase(name)}
    }
    @Test fun migrationPreservesPlaintextQueue(){
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val name="migration-"+UUID.randomUUID()+".db"
        val payload="{\"name\":\"fixture\"}"
        try{
            ctx.openOrCreateDatabase(name,0,null).use{db->
                db.execSQL("CREATE TABLE cursor_state(owner TEXT PRIMARY KEY,cursor INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE cache(owner TEXT NOT NULL,kind TEXT NOT NULL,id TEXT NOT NULL,version INTEGER NOT NULL,deleted INTEGER NOT NULL,payload TEXT NOT NULL,PRIMARY KEY(owner,kind,id))")
                db.execSQL("CREATE TABLE pending(owner TEXT NOT NULL,request_key TEXT NOT NULL,kind TEXT NOT NULL,payload TEXT NOT NULL,state TEXT NOT NULL,action TEXT NOT NULL DEFAULT 'CREATE',record_id TEXT,expected_version INTEGER,PRIMARY KEY(owner,request_key))")
                db.execSQL("INSERT INTO pending(owner,request_key,kind,payload,state) VALUES(?,?,?,?,?)",arrayOf(owner,"fixture-key-000001","VEHICLE",payload,"PENDING"))
                db.version=2
            }
            AccountSyncStore(ctx,name).use{s->
                assertEquals(payload,s.pending(owner).single().payload)
                s.readableDatabase.rawQuery("SELECT payload FROM pending",null).use{c->assertTrue(c.moveToFirst());assertTrue(c.getString(0).startsWith("gcm1:"))}
            }
        }finally{ctx.deleteDatabase(name)}
    }
}
