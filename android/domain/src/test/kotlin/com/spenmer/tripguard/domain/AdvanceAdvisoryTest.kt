package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
class AdvanceAdvisoryTest {
    private val route=RouteGeometry("r","fixture",(0..12).map{RoutePoint(0.0,it*0.005)},100,10000)
    private val stop=RouteAdvisoryStop("s","r",6000.0,RouteFacility.REST_AREA)
    private fun fix(lon:Double,t:Long,lat:Double=0.0)=GeoFix(lat,lon,5.0,t)
    private fun eval(s:AdvanceAdvisorySession,lon:Double,t:Long,stops:List<RouteAdvisoryStop> = listOf(stop),lat:Double=0.0,now:Long=t)=s.evaluate(fix(lon,t,lat),now,200,stops)
    @Test fun simulationProducesOneAdvisoryPerWindow(){for(km in listOf(3,5,10)){val r=AdvisorySimulation.run(km);assertEquals(1,r.size);assertTrue(r.single().aheadMetres<=km*1000)}}
    @Test fun requiresTwoForwardFixes(){val s=AdvanceAdvisorySession(route,5);assertNull(eval(s,0.01,1000));assertNotNull(eval(s,0.011,11000));assertNull(eval(s,0.012,21000))}
    @Test fun rejectsBackwardMovement(){val s=AdvanceAdvisorySession(route,5);eval(s,0.012,1000);assertNull(eval(s,0.011,11000))}
    @Test fun ignoresOtherRoute(){val s=AdvanceAdvisorySession(route,5);eval(s,0.01,1000);assertNull(eval(s,0.011,11000,listOf(stop.copy(routeId="other"))))}
    @Test fun passedStopSuppressed(){val s=AdvanceAdvisorySession(route,5);eval(s,0.055,1000);assertNull(eval(s,0.056,11000))}
    @Test fun staleFixBreaksSequence(){val s=AdvanceAdvisorySession(route,5);eval(s,0.01,1000);assertNull(eval(s,0.011,11000,now=22000));assertNull(eval(s,0.012,21000))}
    @Test fun offRouteBreaksSequence(){val s=AdvanceAdvisorySession(route,5);eval(s,0.01,1000);assertNull(eval(s,0.011,11000,lat=0.01));assertNull(eval(s,0.012,21000))}
    @Test fun invalidWindowSuppresses(){assertTrue(AdvisorySimulation.run(4).isEmpty())}
    @Test fun stopBeyondRouteRejected(){val s=AdvanceAdvisorySession(route,10);eval(s,0.01,1000);assertNull(eval(s,0.011,11000,listOf(stop.copy(chainageMetres=9000.0))))}
    @Test fun repeatedFixNotCounted(){val s=AdvanceAdvisorySession(route,5);eval(s,0.01,1000);assertNull(eval(s,0.011,1000))}
}
