package com.spenmer.tripguard.domain

data class GeoFix(val latitude:Double,val longitude:Double,val accuracyMetres:Double,val elapsedMs:Long)
object NavigationFixPolicy {
    fun usable(fix:GeoFix,nowMs:Long):Boolean =
        fix.latitude.isFinite() && fix.latitude in -90.0..90.0 &&
        fix.longitude.isFinite() && fix.longitude in -180.0..180.0 &&
        fix.accuracyMetres.isFinite() && fix.accuracyMetres in 0.0..100.0 &&
        fix.elapsedMs>0 && nowMs>=fix.elapsedMs && nowMs-fix.elapsedMs<=60_000
}
interface NavigationHandoff {
    fun directions(origin:String,destination:String,stops:List<String>,avoidTolls:Boolean):String?
    fun nearby(category:RouteFacility,fix:GeoFix,nowMs:Long):String?
    fun area(category:RouteFacility,area:String):String?
}
object GoogleMapHandoff:NavigationHandoff {
    override fun directions(origin:String,destination:String,stops:List<String>,avoidTolls:Boolean)=RouteLinks.directions(origin,destination,stops,avoidTolls)
    override fun area(category:RouteFacility,area:String)=RouteLinks.facility(category,area)
    override fun nearby(category:RouteFacility,fix:GeoFix,nowMs:Long):String? =
        if(NavigationFixPolicy.usable(fix,nowMs)) area(category,java.lang.String.format(java.util.Locale.US,"%.5f,%.5f",fix.latitude,fix.longitude)) else null
}
