package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
class AccountAccessPolicyTest {
    private val id="a".repeat(32)
    @Test fun firstTime(){assertEquals(AccountStage.ONBOARDING,AccountAccessPolicy.stage(id,null,true,1100,1000))}
    @Test fun returning(){assertEquals(AccountStage.VERIFIED,AccountAccessPolicy.stage(id,"Fixture",false,1100,1000))}
    @Test fun expired(){assertEquals(AccountStage.SIGNED_OUT,AccountAccessPolicy.stage(id,"Fixture",false,1000,1000))}
    @Test fun invalidAccount(){assertEquals(AccountStage.SIGNED_OUT,AccountAccessPolicy.stage("other","Fixture",false,1100,1000))}
    @Test fun malformedProfile(){assertEquals(AccountStage.UNAVAILABLE,AccountAccessPolicy.stage(id,"",false,1100,1000))}
    @Test fun explicitConsent(){assertFalse(AccountAccessPolicy.consentAllowed("Fixture",false));assertFalse(AccountAccessPolicy.consentAllowed(" ",true));assertTrue(AccountAccessPolicy.consentAllowed("Fixture",true))}
    @Test fun debugPreviewOnly(){assertTrue(AccountAccessPolicy.previewAllowed(true,true,AccountStage.SIGNED_OUT));assertFalse(AccountAccessPolicy.previewAllowed(false,true,AccountStage.SIGNED_OUT));assertFalse(AccountAccessPolicy.previewAllowed(true,false,AccountStage.SIGNED_OUT))}
    @Test fun accountNeverOpensPreview(){for(stage in AccountStage.entries.filter{it!=AccountStage.SIGNED_OUT})assertFalse(AccountAccessPolicy.previewAllowed(true,true,stage))}
}
