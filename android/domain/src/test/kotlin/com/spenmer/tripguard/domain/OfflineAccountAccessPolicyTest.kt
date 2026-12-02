package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
class OfflineAccountAccessPolicyTest{
    private val owner="a".repeat(32)
    @Test fun verifiedLease(){assertTrue(OfflineAccountAccessPolicy.allowed(owner,owner,true,1900,1000))}
    @Test fun expired(){assertFalse(OfflineAccountAccessPolicy.allowed(owner,owner,true,1000,1000))}
    @Test fun noSession(){assertFalse(OfflineAccountAccessPolicy.allowed(owner,null,true,1900,1000))}
    @Test fun unverified(){assertFalse(OfflineAccountAccessPolicy.allowed(owner,owner,false,1900,1000))}
    @Test fun wrongOwner(){assertFalse(OfflineAccountAccessPolicy.allowed(owner,"b".repeat(32),true,1900,1000))}
    @Test fun excessiveLifetime(){assertFalse(OfflineAccountAccessPolicy.allowed(owner,owner,true,1901,1000))}
}
