package com.spenmer.tripguard.domain

/** Session-local advisory evaluation. Caller supplies a qualified, unchanged route and trusted stop chainage.
 * No delivery side effects. Do not enable live alerts until route and facility provenance is qualified.
 */
data class RouteAdvisoryStop(val id:String,val routeId:String,val chainageMetres:Double,val category:RouteFacility)
data class AdvanceAdvisory(val stopId:String,val category:RouteFacility,val aheadMetres:Double)
class AdvanceAdvisorySession(private val route:RouteGeometry,private val advanceKm:Int){
    private var previous:Pair<GeoFix,RouteMatch>?=null
    private val announced=mutableSetOf<String>()
    fun evaluate(fix:GeoFix,elapsedNow:Long,wallNow:Long,stops:List<RouteAdvisoryStop>):AdvanceAdvisory? {
        val match=RouteProgressEngine.match(route,fix,elapsedNow,wallNow)
        val before=previous
        if(before!=null && fix.elapsedMs<=before.first.elapsedMs)return null
        if(match.state!=RouteMatchState.MATCHED||elapsedNow-fix.elapsedMs>10_000||advanceKm !in listOf(3,5,10)){
            previous=null
            return null
        }
        previous=fix to match
        if(before==null||!RouteProgressEngine.advancing(before.second,match,before.first.elapsedMs,fix.elapsedMs))return null
        val progress=match.travelledMetres?:return null
        val total=progress+(match.remainingMetres?:return null)
        val stop=stops.asSequence().filter{it.routeId==route.id&&it.id.isNotBlank()&&it.id !in announced&&it.chainageMetres.isFinite()&&it.chainageMetres<=total}
            .filter{it.chainageMetres-progress>maxOf(50.0,fix.accuracyMetres*2)&&it.chainageMetres-progress<=advanceKm*1000.0}
            .minByOrNull{it.chainageMetres}?:return null
        announced.add(stop.id)
        return AdvanceAdvisory(stop.id,stop.category,stop.chainageMetres-progress)
    }
}
/** Explicit synthetic replay; never a live location, road route or production facility. */
object AdvisorySimulation {
    fun run(advanceKm:Int):List<AdvanceAdvisory>{
        val route=RouteGeometry("simulation","synthetic fixture",(0..12).map{RoutePoint(0.0,it*0.005)},100,10000)
        val session=AdvanceAdvisorySession(route,advanceKm)
        val stop=RouteAdvisoryStop("sample-stop",route.id,6000.0,RouteFacility.REST_AREA)
        return (0..24).mapNotNull{i->
            val time=1000L+i*20_000L
            session.evaluate(GeoFix(0.0,i*0.0025,5.0,time),time,200,listOf(stop))
        }
    }
}
