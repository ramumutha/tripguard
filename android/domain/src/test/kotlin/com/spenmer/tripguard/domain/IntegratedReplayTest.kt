package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test

class IntegratedReplayTest {
    private val route=RouteGeometry("r","synthetic fixture",(0..12).map{RoutePoint(0.0,it*0.005)},100,10000)
    private val stop=RouteAdvisoryStop("s","r",6000.0,RouteFacility.REST_AREA)
    @Test fun deviationRecoveryRequiresTwoNewFixes(){
        val s=AdvanceAdvisorySession(route,5)
        fun step(lat:Double,lon:Double,t:Long)=s.evaluate(GeoFix(lat,lon,5.0,t),t,200,listOf(stop))
        assertNull(step(0.0,0.01,1000))
        assertNull(step(0.01,0.011,11000))
        assertNull(step(0.0,0.012,21000))
        assertNotNull(step(0.0,0.013,31000))
        assertNull(step(0.0,0.014,41000))
    }
    @Test fun expiredRouteCannotProduceAdvisory(){
        val s=AdvanceAdvisorySession(route,5)
        assertNull(s.evaluate(GeoFix(0.0,0.01,5.0,1000),1000,200,listOf(stop)))
        assertNull(s.evaluate(GeoFix(0.0,0.011,5.0,11000),11000,10000,listOf(stop)))
    }
    @Test fun unavailableObdDoesNotBecomeZero(){
        assertEquals(DtcReadState.UNAVAILABLE,DiagnosticSnapshotPolicy.storedCodes("NO DATA").state)
        assertNull(ReadOnlyObd.decode(ReadMetric.FUEL_LEVEL,byteArrayOf()))
        assertTrue(JourneyReviewPolicy.compare(emptyList(),"t","v",1000).isEmpty())
    }
    @Test fun staleNotebookAndInvalidPackRemainDistinct(){
        val note=OfflineStop(RouteFacility.GARAGE,"Fixture garage","Fixture area","",100)
        assertEquals(OfflineNoteState.REVIEW_REQUIRED,OfflineNotePolicy.state(note,100+OfflineNotePolicy.REVIEW_AFTER_MS))
        val pack=RoutePackManifest("r","fixture",100,1000,128,"a".repeat(64))
        assertTrue(RoutePackPolicy.validMetadata(pack,"r",200))
        assertFalse(RoutePackPolicy.verifiedBytes(pack,128,"b".repeat(64)))
    }
}
