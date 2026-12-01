package com.spenmer.tripguard.domain

data class ProgressUpdate(val match:RouteMatch,val advancing:Boolean,val advisory:AdvanceAdvisory?)
class ForegroundProgressSession(private val route:RouteGeometry,advanceKm:Int){
    private var previous:Pair<GeoFix,RouteMatch>?=null
    private val advisory=AdvanceAdvisorySession(route,advanceKm)
    fun update(fix:GeoFix,elapsedNow:Long,wallNow:Long,stops:List<RouteAdvisoryStop> = emptyList()):ProgressUpdate{
        val match=RouteProgressEngine.match(route,fix,elapsedNow,wallNow)
        val before=previous
        if(before!=null&&fix.elapsedMs<=before.first.elapsedMs)return ProgressUpdate(RouteMatch(RouteMatchState.UNAVAILABLE),false,null)
        if(match.state!=RouteMatchState.MATCHED||elapsedNow-fix.elapsedMs>10000){
            previous=null
            advisory.evaluate(fix,elapsedNow,wallNow,emptyList())
            return ProgressUpdate(if(match.state==RouteMatchState.MATCHED)RouteMatch(RouteMatchState.UNAVAILABLE) else match,false,null)
        }
        previous=fix to match
        val advancing=before!=null&&RouteProgressEngine.advancing(before.second,match,before.first.elapsedMs,fix.elapsedMs)
        val alert=advisory.evaluate(fix,elapsedNow,wallNow,stops)
        return ProgressUpdate(match,advancing,if(advancing)alert else null)
    }
}
