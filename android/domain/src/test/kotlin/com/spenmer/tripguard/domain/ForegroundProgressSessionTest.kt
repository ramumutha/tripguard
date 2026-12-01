package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
class ForegroundProgressSessionTest {
    private val route=RouteGeometry("fixture","fixture",(0..12).map{RoutePoint(0.0,it*0.005)},100,10000)
    private fun fix(lon:Double,time:Long)=GeoFix(0.0,lon,5.0,time)
    @Test fun firstFixNotAdvancing(){assertFalse(ForegroundProgressSession(route,5).update(fix(0.0,1000),1000,200).advancing)}
    @Test fun twoFixesAdvance(){
        val s=ForegroundProgressSession(route,5);s.update(fix(0.0,1000),1000,200)
        assertTrue(s.update(fix(0.0025,21000),21000,200).advancing)
    }
    @Test fun duplicateFixUnavailable(){
        val s=ForegroundProgressSession(route,5);s.update(fix(0.0,1000),1000,200)
        assertEquals(RouteMatchState.UNAVAILABLE,s.update(fix(0.0,1000),1000,200).match.state)
    }
    @Test fun expiredRouteUnavailable(){assertEquals(RouteMatchState.UNAVAILABLE,ForegroundProgressSession(route,5).update(fix(0.0,1000),1000,10000).match.state)}
    @Test fun noStopsNoAlert(){
        val s=ForegroundProgressSession(route,5);s.update(fix(0.0,1000),1000,200)
        assertNull(s.update(fix(0.0025,21000),21000,200).advisory)
    }
    @Test fun offRouteResets(){
        val s=ForegroundProgressSession(route,5);s.update(fix(0.0,1000),1000,200)
        assertEquals(RouteMatchState.OFF_ROUTE,s.update(GeoFix(1.0,0.0,5.0,2000),2000,200).match.state)
        assertFalse(s.update(fix(0.0025,21000),21000,200).advancing)
    }
    @Test fun trustedStopAdvisoryOnce(){
        val s=ForegroundProgressSession(route,5)
        val stops=listOf(RouteAdvisoryStop("fixture-stop","fixture",1000.0,RouteFacility.REST_AREA))
        s.update(fix(0.0,1000),1000,200,stops)
        assertNotNull(s.update(fix(0.0025,21000),21000,200,stops).advisory)
        assertNull(s.update(fix(0.003,41000),41000,200,stops).advisory)
    }
    @Test fun staleFixRejected(){assertEquals(RouteMatchState.UNAVAILABLE,ForegroundProgressSession(route,5).update(fix(0.0,1000),12000,200).match.state)}
}
