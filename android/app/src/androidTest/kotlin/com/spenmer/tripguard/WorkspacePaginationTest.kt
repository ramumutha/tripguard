package com.spenmer.tripguard
import androidx.test.platform.app.InstrumentationRegistry
import com.spenmer.tripguard.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class WorkspacePaginationTest {
    private val owner="a".repeat(32)
    private fun fixture(block:(AccountSyncStore)->Unit){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val name="workspace-page-"+UUID.randomUUID()+".db"
        try{AccountSyncStore(context,name).use(block)}finally{context.deleteDatabase(name)}
    }
    @Test fun cursorPagination(){fixture{store->
        val ids=(1..3).map{it.toString(16).padStart(32,'0')}
        store.applyPage(owner,0,3,ids.mapIndexed{i,id->SyncChange((i+1).toLong(),SyncKind.VEHICLE,id,1,SyncOperation.UPSERT,"{}")})
        assertEquals(2,store.records(owner,SyncKind.VEHICLE,limit=2).size)
        assertEquals(1,store.records(owner,SyncKind.VEHICLE,ids[1],2).size)
        assertTrue(store.records(owner,SyncKind.VEHICLE,ids[2],2).isEmpty())
    }}
    @Test fun cursorCannotLeakOtherOwner(){fixture{store->
        val id="c".repeat(32)
        store.applyPage(owner,0,1,listOf(SyncChange(1,SyncKind.VEHICLE,id,1,SyncOperation.UPSERT,"{}")))
        assertTrue(store.records("b".repeat(32),SyncKind.VEHICLE).isEmpty())
    }}
    @Test fun invalidLimitRejected(){fixture{store->assertTrue(runCatching{store.records(owner,SyncKind.VEHICLE,limit=101)}.isFailure)}}
}
