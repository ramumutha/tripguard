package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
class OfflinePreparationPolicyTest {
    private val hash="a".repeat(64)
    private val manifest=RoutePackManifest("route","fixture",1000,2000,20,hash)
    private fun state(licensed:Boolean=true,reader:Boolean=true,bytes:Long?=20,digest:String?=hash,now:Long=1500,id:String="route")=
        OfflinePreparationPolicy.state(emptyList(),now,manifest,id,bytes,digest,licensed,reader)
    @Test fun qualifiedFiles(){assertEquals(OfflinePreparationState.VERIFIED_FILES,state())}
    @Test fun licenseRequired(){assertEquals(OfflinePreparationState.NOT_AVAILABLE,state(licensed=false))}
    @Test fun readerRequired(){assertEquals(OfflinePreparationState.NOT_AVAILABLE,state(reader=false))}
    @Test fun bytesRequired(){assertEquals(OfflinePreparationState.NOT_AVAILABLE,state(bytes=null))}
    @Test fun hashRequired(){assertEquals(OfflinePreparationState.NOT_AVAILABLE,state(digest="b".repeat(64)))}
    @Test fun expiryRequired(){assertEquals(OfflinePreparationState.NOT_AVAILABLE,state(now=2000))}
    @Test fun routeBinding(){assertEquals(OfflinePreparationState.NOT_AVAILABLE,state(id="other"))}
    @Test fun metadataAloneInsufficient(){assertEquals(OfflinePreparationState.NOT_AVAILABLE,state(bytes=null,digest=null))}
}
