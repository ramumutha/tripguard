package com.spenmer.tripguard.domain

data class JourneyReading(val tripId:String,val vehicleId:String,val phase:String,val metric:ReadMetric,val value:Double,val unit:String,val recordedAt:Long,val source:String)
data class ReadingComparison(val metric:ReadMetric,val before:JourneyReading?,val during:JourneyReading?)
object JourneyReviewPolicy {
    const val SOURCE="OBD_SPP_UNVERIFIED"
    fun valid(r:JourneyReading,trip:String,vehicle:String,now:Long):Boolean =
        trip.isNotBlank()&&vehicle.isNotBlank()&&r.tripId==trip&&r.vehicleId==vehicle&&r.phase in setOf("BEFORE","DURING")&&r.unit==r.metric.unit&&r.source==SOURCE&&r.recordedAt>0&&r.recordedAt<=now&&r.value.isFinite()&&when(r.metric){
            ReadMetric.RPM->r.value in 0.0..16383.75
            ReadMetric.SPEED->r.value in 0.0..255.0
            ReadMetric.COOLANT->r.value in -40.0..215.0
            ReadMetric.ENGINE_LOAD,ReadMetric.FUEL_LEVEL->r.value in 0.0..100.0
            ReadMetric.CONTROL_MODULE_VOLTAGE->r.value in 0.0..65.535
        }
    fun compare(rows:List<JourneyReading>,trip:String,vehicle:String,now:Long):List<ReadingComparison>{
        val accepted=rows.filter{valid(it,trip,vehicle,now)}
        return ReadMetric.entries.mapNotNull{metric->
            val b=accepted.filter{it.metric==metric&&it.phase=="BEFORE"}.maxByOrNull{it.recordedAt}
            val d=accepted.filter{it.metric==metric&&it.phase=="DURING"}.maxByOrNull{it.recordedAt}
            val before=b?.takeIf{d==null||it.recordedAt<=d.recordedAt}
            if(before==null&&d==null)null else ReadingComparison(metric,before,d)
        }
    }
}
