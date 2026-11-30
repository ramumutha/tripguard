package com.spenmer.tripguard.domain

enum class AccountStage { SIGNED_OUT, VERIFYING, ONBOARDING, VERIFIED, UNAVAILABLE }
object AccountAccessPolicy {
    fun stage(accountId:String?,name:String?,onboardingRequired:Boolean,expiresAt:Long,now:Long):AccountStage {
        if(accountId==null||!accountId.matches(Regex("[a-f0-9]{32}"))||now<0||expiresAt<=now||expiresAt-now>900)return AccountStage.SIGNED_OUT
        if(onboardingRequired)return AccountStage.ONBOARDING
        if(name.isNullOrBlank()||name.length>80)return AccountStage.UNAVAILABLE
        return AccountStage.VERIFIED
    }
    fun consentAllowed(name:String,accepted:Boolean):Boolean=accepted&&name.isNotBlank()&&name.trim().length<=80
    // Verified profiles must never implicitly open the unowned preview database.
    fun previewAllowed(debug:Boolean,explicitPreview:Boolean,stage:AccountStage):Boolean=
        debug&&explicitPreview&&stage==AccountStage.SIGNED_OUT
}
