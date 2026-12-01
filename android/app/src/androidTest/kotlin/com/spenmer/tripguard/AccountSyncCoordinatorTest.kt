package com.spenmer.tripguard

import androidx.test.platform.app.InstrumentationRegistry
import com.spenmer.tripguard.domain.*
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class AccountSyncCoordinatorTest {
    private val owner="a".repeat(32)
    private val id="b".repeat(32)
    private val key="fixture-mutation-0001"
    private val session=IdentitySession("a".repeat(43),1900)
    private fun withStore(block:(AccountSyncStore)->Unit){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="sync-coordinator-"+java.util.UUID.randomUUID()+".db"
        try{AccountSyncStore(context,name).use{block(it)}}finally{context.deleteDatabase(name)}
    }
    private class Gateway:SyncGateway{
        var decision=QueueDecision.ACKNOWLEDGE
        var sends=0
        var afterSend:()->Unit={}
        override suspend fun send(session:IdentitySession,item:AccountSyncStore.Pending):QueueDecision{ sends++;afterSend();return decision }
        override suspend fun page(session:IdentitySession,after:Long)=AccountSyncClient.Page(after,emptyList(),false)
    }
    @Test fun persistentMutationVersion()=withStore{store->
        store.applyPage(owner,0,1,listOf(SyncChange(1,SyncKind.VEHICLE,id,1,SyncOperation.UPSERT,"{}")))
        store.enqueueMutation(owner,key,SyncKind.VEHICLE,id,1,"UPDATE","{\"name\":\"Fixture\"}")
        val item=store.pending(owner).single()
        assertEquals("UPDATE",item.action);assertEquals(id,item.recordId);assertEquals(1,item.expectedVersion)
    }
    @Test fun acknowledgedCreateClearsQueue()=withStore{store->
        store.enqueueCreate(owner,key,SyncKind.VEHICLE,"{}")
        val gateway=Gateway()
        val coordinator=AccountSyncCoordinator(store,gateway){SyncLease(owner,session)}
        assertEquals(SyncResult.COMPLETE,runBlocking{coordinator.synchronize()})
        assertTrue(store.pending(owner).isEmpty())
    }
    @Test fun conflictRemainsAndStopsReplay()=withStore{store->
        store.enqueueCreate(owner,key,SyncKind.VEHICLE,"{}")
        val gateway=Gateway().apply{decision=QueueDecision.CONFLICT}
        val coordinator=AccountSyncCoordinator(store,gateway){SyncLease(owner,session)}
        assertEquals(SyncResult.CONFLICT,runBlocking{coordinator.synchronize()})
        assertEquals(SyncResult.CONFLICT,runBlocking{coordinator.synchronize()})
        assertEquals(1,gateway.sends);assertEquals("CONFLICT",store.pending(owner).single().state)
    }
    @Test fun sessionSwitchDiscardsResponse()=withStore{store->
        store.enqueueCreate(owner,key,SyncKind.VEHICLE,"{}")
        var lease:SyncLease?=SyncLease(owner,session)
        val gateway=Gateway().apply{afterSend={lease=null}}
        val coordinator=AccountSyncCoordinator(store,gateway){lease}
        assertEquals(SyncResult.REAUTHENTICATE,runBlocking{coordinator.synchronize()})
        assertEquals("PENDING",store.pending(owner).single().state)
    }
}
