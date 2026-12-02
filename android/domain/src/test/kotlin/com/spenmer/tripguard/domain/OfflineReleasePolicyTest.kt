package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
class OfflineReleasePolicyTest {
    @Test fun localRequiresAcknowledgement(){assertFalse(OfflineReleasePolicy.localAllowed(false,AccountStage.SIGNED_OUT))}
    @Test fun localDoesNotRequireAccount(){assertTrue(OfflineReleasePolicy.localAllowed(true,AccountStage.SIGNED_OUT))}
    @Test fun verifiedAccountIsolated(){assertFalse(OfflineReleasePolicy.localAllowed(true,AccountStage.VERIFIED))}
    @Test fun experimentalNotPublic(){assertFalse(OfflineReleasePolicy.experimentalAllowed(false))}
    private fun codes(distance:String="",terrain:String="City / highway",kind:String="CAR",fuel:String="PETROL",insurance:String="")=JourneyPreparationRules.advise(distance,terrain,kind,fuel,insurance,"","",LocalDate.parse("2026-12-02")).map{it.code}
    @Test fun missingDistance(){assertTrue("DISTANCE" in codes())}
    @Test fun distanceThreshold(){assertFalse("REST" in codes("199"));assertTrue("REST" in codes("200"))}
    @Test fun terrainAdvice(){assertTrue("TERRAIN" in codes(terrain="Hills / ghats"))}
    @Test fun evAdvice(){assertTrue("CHARGING" in codes(fuel="ELECTRIC"));assertFalse("CHARGING" in codes())}
    @Test fun motorcycleAdvice(){assertTrue("RIDER" in codes(kind="MOTORCYCLE"))}
    @Test fun overdueInsurance(){assertTrue("INSURANCE" in codes(insurance="2026-12-01"))}
}
