package com.spenmer.tripguard
import androidx.test.platform.app.InstrumentationRegistry
import com.spenmer.tripguard.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID
class AccountPrivacyLocalTest{
    private val a="a".repeat(32)
    private val b="b".repeat(32)
    private fun fixture(block:(AccountSyncStore)->Unit){
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val db="privacy-"+UUID.randomUUID()+".db"
        try{AccountSyncStore(ctx,db).use(block)}finally{ctx.deleteDatabase(db)}
    }
    @Test fun purgeRequiresPendingConfirmation(){fixture{s->
        s.enqueueCreate(a,"fixture-key-000001",SyncKind.VEHICLE,"{}")
        assertTrue(runCatching{s.purgeOwner(a)}.isFailure)
        assertEquals(1,s.pending(a).size)
    }}
    @Test fun purgeOwnerOnly(){fixture{s->
        s.enqueueCreate(a,"fixture-key-000001",SyncKind.VEHICLE,"{}")
        s.enqueueCreate(b,"fixture-key-000001",SyncKind.VEHICLE,"{}")
        s.applyPage(a,0,1,listOf(SyncChange(1,SyncKind.VEHICLE,"c".repeat(32),1,SyncOperation.UPSERT,"{}")))
        s.purgeOwner(a,true)
        assertEquals(0L,s.cursor(a));assertTrue(s.records(a,SyncKind.VEHICLE).isEmpty());assertTrue(s.pending(a).isEmpty());assertEquals(1,s.pending(b).size)
    }}
    @Test fun localPreferencesIsolated(){
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val p=AccountLocalPreferences(ctx)
        val owner=UUID.randomUUID().toString().replace("-","")
        val other=UUID.randomUUID().toString().replace("-","")
        try{
            assertTrue(p.setAdvance(owner,10));assertTrue(p.setAi(owner,true));assertTrue(p.setService(owner,a,"2026-12-10"))
            assertEquals(5,p.advance(other));assertFalse(p.ai(other));assertEquals("",p.service(other,a))
            assertTrue(p.clear(owner));assertEquals(5,p.advance(owner));assertFalse(p.ai(owner));assertEquals("",p.service(owner,a))
        }finally{p.clear(owner);p.clear(other)}
    }
}
