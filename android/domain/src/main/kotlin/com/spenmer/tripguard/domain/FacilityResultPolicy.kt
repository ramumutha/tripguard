package com.spenmer.tripguard.domain

data class NearbyFacility(val id:String,val name:String,val category:RouteFacility,val latitude:Double,val longitude:Double,val straightLineMetres:Int)
data class FacilityResults(val source:String,val obtainedAt:Long,val expiresAt:Long,val items:List<NearbyFacility>)
object FacilityResultPolicy {
    fun categoryCode(category:RouteFacility)=if(category==RouteFacility.REST_AREA)"REST" else category.name
    fun valid(result:FacilityResults,category:RouteFacility,radius:Int,now:Long):Boolean =
        radius in 100..20000&&result.source.isNotBlank()&&result.source.length<=80&&result.obtainedAt>0&&
        now>=result.obtainedAt&&now<result.expiresAt&&result.expiresAt-result.obtainedAt<=900000&&
        result.items.size<=50&&result.items.map{it.id}.distinct().size==result.items.size&&result.items.all{
            it.id.isNotBlank()&&it.id.length<=200&&it.name.isNotBlank()&&it.name.length<=200&&it.category==category&&
            it.latitude.isFinite()&&it.latitude in -90.0..90.0&&it.longitude.isFinite()&&it.longitude in -180.0..180.0&&it.straightLineMetres in 0..radius
        }
}
interface FacilityGateway {
    suspend fun nearby(category:RouteFacility,fix:GeoFix,radius:Int):FacilityResults?
}
