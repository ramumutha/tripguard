package com.spenmer.tripguard

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.spenmer.tripguard.domain.AccountStage
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class AccountLifecycleTest {
    @get:Rule val rule=createComposeRule()
    private val id="a".repeat(32)
    private class FixtureGateway(var result:VerifiedProfile):AccountGateway{
        var completions=0
        var logouts=0
        var fail=false
        var failLogout=false
        override suspend fun exchange(provider:String,proof:String):IdentitySession{
            if(fail)throw IdentityFailure(401)
            return IdentitySession("a".repeat(43),1900)
        }
        override suspend fun profile(session:IdentitySession)=result
        override suspend fun completeProfile(session:IdentitySession,name:String):VerifiedProfile{
            completions++
            return result.copy(name=name,onboardingRequired=false)
        }
        override suspend fun logout(session:IdentitySession){
            logouts++
            if(failLogout)throw IdentityFailure(503)
        }
    }
    private fun show(controller:AccountController){
        rule.setContent{TripGuardTheme{Surface(Modifier.fillMaxSize()){VerifiedAccountPanel(controller)}}}
    }
    private fun signIn(controller:AccountController){
        rule.runOnIdle{controller.signIn("google","fixture-proof")}
        rule.waitForIdle()
    }
    @Test fun consentRequiredBeforeCompletion(){
        val api=FixtureGateway(VerifiedProfile(id,null,true))
        val controller=AccountController(api){1000}
        show(controller);signIn(controller)
        rule.onNodeWithText("Complete your profile").assertExists()
        rule.onNodeWithText("Name").performTextInput("Fixture name")
        rule.onNodeWithText("Complete profile").assertIsNotEnabled()
        rule.onNode(isToggleable()).performClick()
        rule.onNodeWithText("Complete profile").performClick()
        rule.onNodeWithText("Verified account").assertExists()
        rule.runOnIdle{assertEquals(1,api.completions);assertEquals(AccountStage.VERIFIED,controller.stage);controller.logout()}
    }
    @Test fun returningProfileIsolated(){
        val api=FixtureGateway(VerifiedProfile(id,"Fixture returning",false))
        val controller=AccountController(api){1000}
        show(controller);signIn(controller)
        rule.onNodeWithText("Fixture returning").assertExists()
        rule.onNodeWithText("Account trip and vehicle storage is not connected yet. Your local preview records remain separate.").assertExists()
        rule.onNodeWithText("Complete profile").assertDoesNotExist()
        rule.onNodeWithText("Sign out").performClick()
        rule.runOnIdle{assertEquals(1,api.logouts);assertNull(controller.profile);assertEquals(AccountStage.SIGNED_OUT,controller.stage)}
    }
    @Test fun failedVerificationDoesNotCreateUiSession(){
        val api=FixtureGateway(VerifiedProfile(id,"Fixture",false)).apply{fail=true}
        val controller=AccountController(api){1000}
        show(controller);signIn(controller)
        rule.runOnIdle{assertEquals(AccountStage.SIGNED_OUT,controller.stage);assertNull(controller.profile)}
        rule.onNodeWithText("Account verification unavailable. Sign in again.").assertExists()
    }
    @Test fun expiredSessionClearsProfile(){
        var now=1000L
        val controller=AccountController(FixtureGateway(VerifiedProfile(id,"Fixture",false))){now}
        show(controller);signIn(controller)
        rule.runOnIdle{now=1900;controller.recheck();assertEquals(AccountStage.SIGNED_OUT,controller.stage);assertNull(controller.profile)}
        rule.onNodeWithText("Session expired. Sign in again.").assertExists()
    }
    @Test fun logoutFailureStillClearsLocalAccount(){
        val api=FixtureGateway(VerifiedProfile(id,"Fixture",false)).apply{failLogout=true}
        val controller=AccountController(api){1000}
        show(controller);signIn(controller)
        rule.onNodeWithText("Sign out").performClick()
        rule.runOnIdle{assertNull(controller.profile);assertEquals(AccountStage.SIGNED_OUT,controller.stage)}
        rule.onNodeWithText("Signed out locally. Server revocation could not be confirmed.").assertExists()
    }
    @Test fun unconfiguredGatewayFailsClosed(){
        val controller=AccountController(null)
        show(controller);signIn(controller)
        rule.runOnIdle{assertFalse(controller.configured);assertNull(controller.profile);assertEquals(AccountStage.SIGNED_OUT,controller.stage)}
        rule.onNodeWithText("Sign-in provider is not configured.").assertExists()
    }
}
