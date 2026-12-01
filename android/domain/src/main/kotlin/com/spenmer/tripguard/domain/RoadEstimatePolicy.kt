package com.spenmer.tripguard.domain

/** Provider-neutral road result. No straight-line fallback or synthetic ETA. */
data class RoadRouteRequest(val origin:String,val destination:String,val stops:List<String>,val avoidTolls:Boolean)
data class RoadRouteEstimate(val geometry:RouteGeometry,val distanceMetres:Long,val durationSeconds:Long)
enum class RoadRouteState { NOT_CONFIGURED, CONSENT_REQUIRED, UNAVAILABLE, INVALID_RESPONSE, AVAILABLE }
data class RoadRouteResult(val state:RoadRouteState,val estimate:RoadRouteEstimate?=null)
interface RoadEstimateGateway {
    suspend fun estimate(request:RoadRouteRequest):RoadRouteEstimate?
}
object RoadEstimatePolicy {
    fun validRequest(request:RoadRouteRequest):Boolean =
        listOf(request.origin,request.destination).all{it.isNotBlank()&&it.length<=200} &&
        request.origin.trim()!=request.destination.trim() &&
        request.stops.size<=3 && request.stops.all{it.isNotBlank()&&it.length<=200}
    fun validEstimate(estimate:RoadRouteEstimate,now:Long):Boolean =
        estimate.distanceMetres in 1..20_000_000 &&
        estimate.durationSeconds in 1..2_592_000 &&
        estimate.geometry.expiresAtMs>estimate.geometry.obtainedAtMs &&
        estimate.geometry.expiresAtMs-estimate.geometry.obtainedAtMs<=900_000 &&
        RouteProgressEngine.validGeometry(estimate.geometry,now)
    suspend fun obtain(gateway:RoadEstimateGateway?,request:RoadRouteRequest,consent:Boolean,clock:()->Long):RoadRouteResult {
        if(!consent)return RoadRouteResult(RoadRouteState.CONSENT_REQUIRED)
        if(!validRequest(request))return RoadRouteResult(RoadRouteState.INVALID_RESPONSE)
        if(gateway==null)return RoadRouteResult(RoadRouteState.NOT_CONFIGURED)
        val estimate=gateway.estimate(request)?:return RoadRouteResult(RoadRouteState.UNAVAILABLE)
        return if(validEstimate(estimate,clock()))RoadRouteResult(RoadRouteState.AVAILABLE,estimate)
        else RoadRouteResult(RoadRouteState.INVALID_RESPONSE)
    }
}
