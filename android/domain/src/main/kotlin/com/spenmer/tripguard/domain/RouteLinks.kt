package com.spenmer.tripguard.domain

import java.net.URLEncoder
import java.nio.charset.StandardCharsets

enum class RouteFacility(val label:String,val query:String) {
    RESTAURANT("Restaurants","restaurants"), REST_AREA("Rest areas","rest areas"),
    FUEL("Fuel stations","petrol stations"), CHARGING("EV charging","EV charging stations"),
    GARAGE("Garages","vehicle repair garages"), HOSPITAL("Hospitals","hospitals")
}
object RouteLinks {
    private fun encode(value:String)=URLEncoder.encode(value,StandardCharsets.UTF_8.name())
    fun stops(text:String):List<String> = text.split('|').map{it.trim()}.filter{it.isNotEmpty()}
    fun directions(origin:String,destination:String,stops:List<String>,avoidTolls:Boolean):String? {
        if(origin.isBlank()||destination.isBlank()||stops.size>3||stops.any{it.isBlank()||it.contains('|')})return null
        val url="https://www.google.com/maps/dir/?api=1&origin="+encode(origin.trim())+"&destination="+encode(destination.trim())+"&travelmode=driving"+
            (if(stops.isEmpty())"" else "&waypoints="+encode(stops.joinToString("|")))+
            (if(avoidTolls)"&avoid=tolls" else "")
        return url.takeIf{it.length<=2048}
    }
    fun facility(category:RouteFacility,area:String):String? {
        if(area.isBlank())return null
        return ("https://www.google.com/maps/search/?api=1&query="+encode(category.query+" near "+area.trim())).takeIf{it.length<=2048}
    }
}
/** Manual, explicitly unverified progress relative to user-entered itinerary, not GPS/map matching. */
object PlannedDistanceGuidance {
    fun aheadKm(progressKm:Double,stopKm:Double,advanceKm:Int):Double? {
        if(!progressKm.isFinite()||!stopKm.isFinite()||progressKm<0||stopKm<0||advanceKm !in 1..20)return null
        val gap=stopKm-progressKm
        return gap.takeIf{it>0&&it<=advanceKm}
    }
}
