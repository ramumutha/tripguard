package com.spenmer.tripguard
import androidx.test.platform.app.InstrumentationRegistry
import com.spenmer.tripguard.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class WorkspaceStoreTest {
    private val owner="a".repeat(32)
    private val other="b".repeat(32)
    private val key="fixture-request-12345"
    private fun fixture(block:(AccountSyncStore)->Unit){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="workspace-"+UUID.randomUUID()+".db"
        try{AccountSyncStore(context,name).use(block)}finally{context.deleteDatabase(name)}
    }
    @Test fun discardConflictOnly(){fixture{store->
        store.enqueueCreate(owner,key,SyncKind.VEHICLE,"{}")
        store.mark(owner,key,QueueDecision.CONFLICT)
        store.discardBlocked(owner,key)
        assertTrue(store.pending(owner).isEmpty())
    }}
    @Test fun pendingCannotBeDiscarded(){fixture{store->
        store.enqueueCreate(owner,key,SyncKind.VEHICLE,"{}")
        assertTrue(runCatching{store.discardBlocked(owner,key)}.isFailure)
        assertEquals(1,store.pending(owner).size)
    }}
    @Test fun otherAccountCannotDiscard(){fixture{store->
        store.enqueueCreate(owner,key,SyncKind.VEHICLE,"{}")
        store.mark(owner,key,QueueDecision.REJECT)
        assertTrue(runCatching{store.discardBlocked(other,key)}.isFailure)
        assertEquals(1,store.pending(owner).size)
    }}
}
