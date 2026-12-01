package com.spenmer.tripguard

import androidx.test.platform.app.InstrumentationRegistry
import com.spenmer.tripguard.domain.*
import org.junit.Assert.*
import org.junit.Test

class AccountSyncStoreTest {
    private val a="a".repeat(32)
    private val b="b".repeat(32)
    private val id="c".repeat(32)
    private fun withStore(block:(AccountSyncStore)->Unit){
        // Use a separate temporary database context, never the actual account or preview store.
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="sync-fixture-"+java.util.UUID.randomUUID()+".db"
        try{AccountSyncStore(context,name).use{block(it)}}finally{context.deleteDatabase(name)}
    }
    @Test fun cursorAndRecordsAreAccountScoped()=withStore{
        it.applyPage(a,0,3,listOf(SyncChange(3,SyncKind.VEHICLE,id,1,SyncOperation.UPSERT,"{\"name\":\"Fixture\"}")))
        assertEquals(3L,it.cursor(a));assertEquals(0L,it.cursor(b))
        assertEquals(1,it.records(a,SyncKind.VEHICLE).size);assertTrue(it.records(b,SyncKind.VEHICLE).isEmpty())
    }
    @Test fun tombstoneRemovesRecord()=withStore{
        it.applyPage(a,0,1,listOf(SyncChange(1,SyncKind.VEHICLE,id,1,SyncOperation.UPSERT,"{}")))
        it.applyPage(a,1,2,listOf(SyncChange(2,SyncKind.VEHICLE,id,2,SyncOperation.DELETE,"{}")))
        assertTrue(it.records(a,SyncKind.VEHICLE).isEmpty());assertEquals(2L,it.cursor(a))
    }
    @Test fun invalidPageRollsBack()=withStore{
        try{it.applyPage(a,0,2,listOf(SyncChange(1,SyncKind.VEHICLE,id,1,SyncOperation.UPSERT,"{}"),SyncChange(2,SyncKind.VEHICLE,id,1,SyncOperation.UPSERT,"{}")));fail("Expected rejection")}catch(_:IllegalStateException){}
        assertEquals(0L,it.cursor(a));assertTrue(it.records(a,SyncKind.VEHICLE).isEmpty())
    }
    @Test fun queueRetainsConflictAndAccountScope()=withStore{
        val key="fixture-key-000000"
        it.enqueueCreate(a,key,SyncKind.VEHICLE,"{}");it.enqueueCreate(a,key,SyncKind.VEHICLE,"{}")
        assertEquals(1,it.pending(a).size);assertTrue(it.pending(b).isEmpty())
        it.mark(a,key,QueueDecision.CONFLICT);assertEquals("CONFLICT",it.pending(a).single().state)
    }
}
