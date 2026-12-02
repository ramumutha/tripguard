package com.spenmer.tripguard.domain
import java.time.LocalDate

enum class PremiumAccess { DISABLED, VERIFICATION_REQUIRED, AVAILABLE }
data class VerifiedEntitlement(val owner:String,val expiresAtSeconds:Long,val aiAllowed:Boolean)
object FeatureAccessPolicy {
    fun premium(requested:Boolean,owner:String?,entitlement:VerifiedEntitlement?,nowSeconds:Long):PremiumAccess {
        if(!requested)return PremiumAccess.DISABLED
        if(owner.isNullOrBlank()||entitlement==null||entitlement.owner!=owner||nowSeconds<=0||
            entitlement.expiresAtSeconds<=nowSeconds||!entitlement.aiAllowed)return PremiumAccess.VERIFICATION_REQUIRED
        return PremiumAccess.AVAILABLE
    }
    fun essentialSafetyAllowed()=true
}
object RenewalNotificationPolicy {
    fun eligible(date:String,today:LocalDate):Boolean =
        VehicleReminderPolicy.evaluate(date,today).state in setOf(ReminderState.DUE_SOON,ReminderState.DUE_TODAY,ReminderState.OVERDUE)
    fun key(date:String,today:LocalDate):String?{
        if(!eligible(date,today))return null
        val result=VehicleReminderPolicy.evaluate(date,today)
        return date+":"+when(result.state){
            ReminderState.DUE_SOON->"advance"
            ReminderState.DUE_TODAY->"today"
            else->"overdue"
        }
    }
}
