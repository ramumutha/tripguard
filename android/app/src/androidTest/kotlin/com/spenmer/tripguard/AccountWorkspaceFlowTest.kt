package com.spenmer.tripguard

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import com.spenmer.tripguard.domain.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID

class AccountWorkspaceFlowTest {
    @get:Rule val rule=createComposeRule()
    @Test fun verifiedWorkspacePullsOwnerRecordsAndHidesOnLogout(){
        val owner="a".repeat(32)
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val db="workflow-"+UUID.randomUUID()+".db"
        val store=AccountSyncStore(context,db)
        val auth=object:AccountGateway{
            override suspend fun exchange(provider:String,proof:String)=IdentitySession("a".repeat(43),1900)
            override suspend fun profile(session:IdentitySession)=VerifiedProfile(owner,"Fixture",false)
            override suspend fun completeProfile(session:IdentitySession,name:String)=VerifiedProfile(owner,name,false)
            override suspend fun logout(session:IdentitySession){}
        }
        val sync=object:SyncGateway{
            override suspend fun send(session:IdentitySession,item:AccountSyncStore.Pending)=QueueDecision.ACKNOWLEDGE
            override suspend fun page(session:IdentitySession,after:Long)=if(after==0L)AccountSyncClient.Page(1,listOf(SyncChange(1,SyncKind.TRIP,"b".repeat(32),1,SyncOperation.UPSERT,"{\"destination\":\"Fixture destination\",\"state\":\"PLANNED\"}")),false) else AccountSyncClient.Page(after,emptyList(),false)
        }
        val controller=AccountController(auth){1000}
        try{
            rule.setContent{MaterialTheme{CompositionLocalProvider(LocalAccountSyncGateway provides sync,LocalAccountWorkspaceStore provides store){VerifiedAccountPanel(controller)}}}
            rule.runOnIdle{controller.signIn("google","fixture")}
            rule.onNodeWithText("Account workspace").assertExists()
            rule.onNodeWithText("Synchronize account").performScrollTo().performClick()
            rule.waitUntil(10000){rule.onAllNodesWithText("Fixture destination · PLANNED").fetchSemanticsNodes().isNotEmpty()}
            rule.onNodeWithText("Synchronization complete.").assertExists()
            rule.runOnIdle{controller.logout()}
            rule.onNodeWithText("Account workspace").assertDoesNotExist()
            rule.onNodeWithText("Fixture destination · PLANNED").assertDoesNotExist()
        }finally{rule.runOnIdle{controller.logout()};store.close();context.deleteDatabase(db)}
    }
}
