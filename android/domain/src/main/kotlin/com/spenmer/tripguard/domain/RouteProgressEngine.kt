package com.spenmer.tripguard.domain

import kotlin.math.*

data class RoutePoint(val latitude:Double,val longitude:Double) {
    fun valid()=latitude.isFinite()&&longitude.isFinite()&&latitude in -85.0..85.0&&longitude in -180.0..180.0
}
data class RouteGeometry(val id:String,val source:String,val points:List<RoutePoint>,val obtainedAtMs:Long,val expiresAtMs:Long)
enum class RouteMatchState { UNAVAILABLE, OFF_ROUTE, AMBIGUOUS, MATCHED }
data class RouteMatch(val state:RouteMatchState,val travelledMetres:Double?=null,val remainingMetres:Double?=null,val offsetMetres:Double?=null)
interface RoadRouteProvider {
    suspend fun route(origin:String,destination:String,stops:List<String>):RouteGeometry?
}
/** Approximation along supplied dense road geometry, not a road graph or route calculator. */
object RouteProgressEngine {
    private const val R=6371000.0
    private fun deltaLon(a:Double,b:Double)=((a-b+540.0)%360.0)-180.0
    private fun distance(a:RoutePoint,b:RoutePoint):Double {
        val lat=Math.toRadians(b.latitude-a.latitude)
        val lon=Math.toRadians(deltaLon(b.longitude,a.longitude))
        val h=sin(lat/2).pow(2)+cos(Math.toRadians(a.latitude))*cos(Math.toRadians(b.latitude))*sin(lon/2).pow(2)
        return 2*R*asin(sqrt(h.coerceIn(0.0,1.0)))
    }
    fun validGeometry(route:RouteGeometry,wallNow:Long):Boolean =
        route.id.isNotBlank()&&route.source.isNotBlank()&&route.obtainedAtMs>0&&wallNow>=route.obtainedAtMs&&wallNow<route.expiresAtMs&&
        route.points.size in 2..20000&&route.points.all{it.valid()}&&route.points.zipWithNext().all{(a,b)->distance(a,b) in 0.1..2000.0}
    private data class Candidate(val progress:Double,val offset:Double)
    fun match(route:RouteGeometry,fix:GeoFix,elapsedNow:Long,wallNow:Long):RouteMatch {
        if(!validGeometry(route,wallNow)||!NavigationFixPolicy.usable(fix,elapsedNow)||fix.accuracyMetres>30.0)return RouteMatch(RouteMatchState.UNAVAILABLE)
        val candidates=mutableListOf<Candidate>()
        var total=0.0
        for((a,b) in route.points.zipWithNext()){
            val scale=cos(Math.toRadians(a.latitude))
            val bx=R*Math.toRadians(deltaLon(b.longitude,a.longitude))*scale
            val by=R*Math.toRadians(b.latitude-a.latitude)
            val fx=R*Math.toRadians(deltaLon(fix.longitude,a.longitude))*scale
            val fy=R*Math.toRadians(fix.latitude-a.latitude)
            val len=distance(a,b)
            val t=((fx*bx+fy*by)/(bx*bx+by*by)).coerceIn(0.0,1.0)
            candidates.add(Candidate(total+t*len,hypot(fx-t*bx,fy-t*by)))
            total+=len
        }
        val best=candidates.minByOrNull{it.offset}?:return RouteMatch(RouteMatchState.UNAVAILABLE)
        if(best.offset>50.0+fix.accuracyMetres)return RouteMatch(RouteMatchState.OFF_ROUTE,offsetMetres=best.offset)
        if(candidates.any{abs(it.progress-best.progress)>100.0&&it.offset<=best.offset+fix.accuracyMetres+10.0})return RouteMatch(RouteMatchState.AMBIGUOUS)
        return RouteMatch(RouteMatchState.MATCHED,best.progress,(total-best.progress).coerceAtLeast(0.0),best.offset)
    }
    /** Two distinct fixes on the same route, forward progress only. No automatic alerts yet. */
    fun advancing(previous:RouteMatch,current:RouteMatch,previousElapsed:Long,currentElapsed:Long):Boolean {
        if(previous.state!=RouteMatchState.MATCHED||current.state!=RouteMatchState.MATCHED||previousElapsed<=0||currentElapsed<=previousElapsed||currentElapsed-previousElapsed>60_000)return false
        val a=previous.travelledMetres?:return false
        val b=current.travelledMetres?:return false
        val change=b-a
        return change>=10.0&&change<=((currentElapsed-previousElapsed)/1000.0)*60.0
    }
}
