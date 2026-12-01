package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
class AccountSyncPolicyTest {
    private val id="a".repeat(32)
    private fun change(cursor:Long)=SyncChange(cursor,SyncKind.VEHICLE,id,1,SyncOperation.UPSERT,"{}")
    @Test fun acceptsCursorGaps(){assertTrue(AccountSyncPolicy.validPage(1,8,listOf(change(3),change(8))))}
    @Test fun rejectsDuplicateCursor(){assertFalse(AccountSyncPolicy.validPage(1,3,listOf(change(3),change(3))))}
    @Test fun rejectsWrongNext(){assertFalse(AccountSyncPolicy.validPage(1,9,listOf(change(3))))}
    @Test fun acceptsEmptyPage(){assertTrue(AccountSyncPolicy.validPage(8,8,emptyList()))}
    @Test fun rejectsInvalidId(){assertFalse(AccountSyncPolicy.validPage(0,1,listOf(change(1).copy(id="bad"))))}
    @Test fun rejectsInvalidVersion(){assertFalse(AccountSyncPolicy.validPage(0,1,listOf(change(1).copy(version=0))))}
    @Test fun conflictNotRetried(){assertEquals(QueueDecision.CONFLICT,AccountSyncPolicy.decision(409))}
    @Test fun expiredRequiresAuth(){assertEquals(QueueDecision.REAUTHENTICATE,AccountSyncPolicy.decision(401))}
    @Test fun networkRetry(){assertEquals(QueueDecision.RETRY,AccountSyncPolicy.decision(503))}
    @Test fun rejectInvalidRequest(){assertEquals(QueueDecision.REJECT,AccountSyncPolicy.decision(422))}
    @Test fun accountIsolation(){assertFalse(AccountSyncPolicy.allowsAccount(id,"b".repeat(32),AccountStage.VERIFIED));assertFalse(AccountSyncPolicy.allowsAccount(id,id,AccountStage.SIGNED_OUT));assertTrue(AccountSyncPolicy.allowsAccount(id,id,AccountStage.VERIFIED))}
    @Test fun keyValidation(){assertTrue(AccountSyncPolicy.validKey("a".repeat(16)));assertFalse(AccountSyncPolicy.validKey("short"));assertFalse(AccountSyncPolicy.validKey("a".repeat(16)+"/"))}
}
