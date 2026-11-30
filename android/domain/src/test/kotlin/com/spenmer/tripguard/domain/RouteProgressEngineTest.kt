package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
class RouteProgressEngineTest {
    private val route=RouteGeometry("test","synthetic test fixture",listOf(RoutePoint(0.0,0.0),RoutePoint(0.0,0.01),RoutePoint(0.0,0.02)),100,10000)
    private fun fix(lat:Double=0.0,lon:Double=0.005,accuracy:Double=5.0)=GeoFix(lat,lon,accuracy,1000)
    private fun match(f:GeoFix=fix(),r:RouteGeometry=route)=RouteProgressEngine.match(r,f,1000,200)
    @Test fun midpointProgress(){val m=match();assertEquals(RouteMatchState.MATCHED,m.state);assertEquals(556.0,m.travelledMetres!!,2.0);assertEquals(1668.0,m.remainingMetres!!,3.0)}
    @Test fun outsideCorridor(){assertEquals(RouteMatchState.OFF_ROUTE,match(fix(lat=0.01)).state)}
    @Test fun rejectsPoorAccuracy(){assertEquals(RouteMatchState.UNAVAILABLE,match(fix(accuracy=31.0)).state)}
    @Test fun expiredGeometry(){assertEquals(RouteMatchState.UNAVAILABLE,match(r=route.copy(expiresAtMs=200)).state)}
    @Test fun rejectsSparseGeometry(){assertFalse(RouteProgressEngine.validGeometry(route.copy(points=listOf(RoutePoint(0.0,0.0),RoutePoint(0.0,1.0))),200))}
    @Test fun rejectsDuplicatePoints(){assertFalse(RouteProgressEngine.validGeometry(route.copy(points=listOf(RoutePoint(0.0,0.0),RoutePoint(0.0,0.0))),200))}
    @Test fun overlappingRouteIsAmbiguous(){assertEquals(RouteMatchState.AMBIGUOUS,match(r=route.copy(points=route.points+route.points.reversed().drop(1))).state)}
    @Test fun forwardProgressOnly(){val a=match();val b=match(fix(lon=0.006));assertTrue(RouteProgressEngine.advancing(a,b,1000,11000));assertFalse(RouteProgressEngine.advancing(b,a,1000,11000));assertFalse(RouteProgressEngine.advancing(a,b,1000,1000))}
    @Test fun impossibleJumpRejected(){assertFalse(RouteProgressEngine.advancing(match(),match(fix(lon=0.019)),1000,2000))}
    @Test fun rejectsInvalidGeometry(){assertFalse(RouteProgressEngine.validGeometry(route.copy(points=listOf(RoutePoint(Double.NaN,0.0),RoutePoint(0.0,0.01))),200))}
}
