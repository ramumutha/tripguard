package com.spenmer.tripguard.domain

import org.junit.Assert.*
import org.junit.Test

class RoadEstimatePolicyTest {
    private val request=RoadRouteRequest("Fixture A","Fixture B",emptyList(),false)
    private val geometry=RouteGeometry("fixture","fixture",listOf(RoutePoint(12.0,77.0),RoutePoint(12.001,77.0)),1000,901000)
    private val estimate=RoadRouteEstimate(geometry,120,30)
    @Test fun validRequest(){assertTrue(RoadEstimatePolicy.validRequest(request))}
    @Test fun rejectsBlank(){assertFalse(RoadEstimatePolicy.validRequest(request.copy(origin=" ")))}
    @Test fun rejectsSameEndpoints(){assertFalse(RoadEstimatePolicy.validRequest(request.copy(destination=request.origin)))}
    @Test fun rejectsExcessStops(){assertFalse(RoadEstimatePolicy.validRequest(request.copy(stops=listOf("A","B","C","D"))))}
    @Test fun validEstimate(){assertTrue(RoadEstimatePolicy.validEstimate(estimate,2000))}
    @Test fun rejectsExpired(){assertFalse(RoadEstimatePolicy.validEstimate(estimate,901000))}
    @Test fun rejectsFuture(){assertFalse(RoadEstimatePolicy.validEstimate(estimate,999))}
    @Test fun rejectsZeroDistance(){assertFalse(RoadEstimatePolicy.validEstimate(estimate.copy(distanceMetres=0),2000))}
    @Test fun rejectsZeroDuration(){assertFalse(RoadEstimatePolicy.validEstimate(estimate.copy(durationSeconds=0),2000))}
    @Test fun rejectsExcessLifetime(){assertFalse(RoadEstimatePolicy.validEstimate(estimate.copy(geometry=geometry.copy(expiresAtMs=901001)),2000))}
    @Test fun rejectsSparseGeometry(){assertFalse(RoadEstimatePolicy.validEstimate(estimate.copy(geometry=geometry.copy(points=listOf(RoutePoint(12.0,77.0),RoutePoint(13.0,77.0)))),2000))}
    @Test fun rejectsInvalidCoordinate(){assertFalse(RoadEstimatePolicy.validEstimate(estimate.copy(geometry=geometry.copy(points=listOf(RoutePoint(12.0,77.0),RoutePoint(Double.NaN,77.0)))),2000))}
}
