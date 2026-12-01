package com.spenmer.tripguard

import com.spenmer.tripguard.domain.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal interface SyncGateway {
    suspend fun send(session:IdentitySession,item:AccountSyncStore.Pending):QueueDecision
    suspend fun page(session:IdentitySession,after:Long):AccountSyncClient.Page
}
internal class SyncLease(val owner:String,val session:IdentitySession)
internal enum class SyncResult { COMPLETE, MORE_PENDING, REAUTHENTICATE, CONFLICT, RETRY, REJECTED }
internal class AccountSyncCoordinator(private val store:AccountSyncStore,private val api:SyncGateway,private val current:()->SyncLease?){
    private val mutex=Mutex()
    private fun valid(lease:SyncLease):Boolean{
        val live=current()
        return live?.owner==lease.owner&&live.session===lease.session
    }
    // Main-thread session check before and after each remote call; storage work is serialized.
    suspend fun synchronize():SyncResult=mutex.withLock {
        val lease=current() ?: return@withLock SyncResult.REAUTHENTICATE
        if(!AccountSyncPolicy.validId(lease.owner))return@withLock SyncResult.REAUTHENTICATE
        try{
            var blocked:SyncResult?=null
            val pending=withContext(Dispatchers.IO){store.pending(lease.owner)}
            for(item in pending){
                if(!valid(lease))return@withLock SyncResult.REAUTHENTICATE
                if(item.state!="PENDING"){blocked=if(item.state=="CONFLICT")SyncResult.CONFLICT else SyncResult.REJECTED;break}
                val decision=api.send(lease.session,item)
                if(!valid(lease))return@withLock SyncResult.REAUTHENTICATE
                withContext(Dispatchers.IO){store.mark(lease.owner,item.key,decision)}
                when(decision){
                    QueueDecision.ACKNOWLEDGE->Unit
                    QueueDecision.REAUTHENTICATE->return@withLock SyncResult.REAUTHENTICATE
                    QueueDecision.RETRY->return@withLock SyncResult.RETRY
                    QueueDecision.CONFLICT->{blocked=SyncResult.CONFLICT;break}
                    QueueDecision.REJECT->{blocked=SyncResult.REJECTED;break}
                }
            }
            repeat(10){
                if(!valid(lease))return@withLock SyncResult.REAUTHENTICATE
                val after=withContext(Dispatchers.IO){store.cursor(lease.owner)}
                val page=api.page(lease.session,after)
                if(!valid(lease))return@withLock SyncResult.REAUTHENTICATE
                withContext(Dispatchers.IO){store.applyPage(lease.owner,after,page.next,page.changes)}
                if(!page.more){
                    if(!valid(lease))return@withLock SyncResult.REAUTHENTICATE
                    val remaining=withContext(Dispatchers.IO){store.pending(lease.owner)}
                    return@withLock blocked ?: if(remaining.isEmpty())SyncResult.COMPLETE else SyncResult.MORE_PENDING
                }
            }
            blocked ?: SyncResult.MORE_PENDING
        }catch(e:CancellationException){throw e}
        catch(e:IdentityFailure){if(e.status in setOf(401,403))SyncResult.REAUTHENTICATE else SyncResult.RETRY}
        catch(_:Exception){SyncResult.RETRY}
    }
}
