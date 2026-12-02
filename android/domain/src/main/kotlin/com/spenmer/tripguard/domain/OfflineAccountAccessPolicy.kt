package com.spenmer.tripguard.domain

/** A cached account is not a credential. No restart-resumable offline identity. */
object OfflineAccountAccessPolicy{
    fun allowed(owner:String?,sessionOwner:String?,verified:Boolean,expiresAt:Long,now:Long):Boolean =
        verified&&!owner.isNullOrBlank()&&owner==sessionOwner&&AccountSyncPolicy.validId(owner)&&now>=0&&expiresAt>now&&expiresAt-now<=900
}
