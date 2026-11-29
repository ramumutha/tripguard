package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
class RouteLinksTest {
    @Test fun directionsEncodesUserInput(){val url=RouteLinks.directions("A & B","C#D",listOf("E F"),true)!!;assertTrue(url.contains("origin=A+%26+B"));assertTrue(url.contains("destination=C%23D"));assertTrue(url.contains("waypoints=E+F"));assertTrue(url.endsWith("&avoid=tolls"))}
    @Test fun missingEndpointsRejected(){assertNull(RouteLinks.directions("","B",emptyList(),false));assertNull(RouteLinks.directions("A"," ",emptyList(),false))}
    @Test fun stopsPreserveOrderAndRejectOverflow(){assertEquals(listOf("A","B","C"),RouteLinks.stops(" A | B || C "));assertNull(RouteLinks.directions("A","B",listOf("1","2","3","4"),false))}
    @Test fun facilityIsAreaSearchNotRouteResult(){assertTrue(RouteLinks.facility(RouteFacility.CHARGING,"Mysuru")!!.contains("query=EV+charging+stations+near+Mysuru"));assertNull(RouteLinks.facility(RouteFacility.GARAGE," "))}
    @Test fun rejectsOversizeLinks(){assertNull(RouteLinks.directions("A".repeat(3000),"B",emptyList(),false))}
    @Test fun manualAdvanceWindow(){assertEquals(5.0,PlannedDistanceGuidance.aheadKm(10.0,15.0,5)!!,0.001);assertNull(PlannedDistanceGuidance.aheadKm(10.0,16.0,5));assertNull(PlannedDistanceGuidance.aheadKm(10.0,9.0,5))}
    @Test fun invalidProgressNeverAdvises(){assertNull(PlannedDistanceGuidance.aheadKm(Double.NaN,15.0,5));assertNull(PlannedDistanceGuidance.aheadKm(-1.0,1.0,5));assertNull(PlannedDistanceGuidance.aheadKm(1.0,2.0,0))}
}
