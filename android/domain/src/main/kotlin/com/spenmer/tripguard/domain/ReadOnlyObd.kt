package com.spenmer.tripguard.domain

/** Transport-independent, read-only Mode 01 decoder. No device connection or vehicle writes. */
enum class ReadMetric(val pid:Int,val unit:String,val bytes:Int) {
    RPM(0x0C,"rpm",2), SPEED(0x0D,"km/h",1), COOLANT(0x05,"°C",1),
    ENGINE_LOAD(0x04,"%",1), FUEL_LEVEL(0x2F,"%",1), CONTROL_MODULE_VOLTAGE(0x42,"V",2)
}
enum class SampleFreshness { FRESH, STALE, INVALID }
object ReadOnlyObd {
    fun request(metric:ReadMetric):String = "01" + metric.pid.toString(16).uppercase().padStart(2,'0')
    /** Input is an already deframed single ECU response, without CAN header, echo or checksum. */
    fun decode(metric:ReadMetric, response:ByteArray):Double? {
        if(response.size != metric.bytes+2 || (response[0].toInt() and 255)!=0x41 || (response[1].toInt() and 255)!=metric.pid) return null
        val a=response[2].toInt() and 255
        val b=if(metric.bytes==2) response[3].toInt() and 255 else 0
        return when(metric){
            ReadMetric.RPM -> (a*256+b)/4.0
            ReadMetric.SPEED -> a.toDouble()
            ReadMetric.COOLANT -> a-40.0
            ReadMetric.ENGINE_LOAD,ReadMetric.FUEL_LEVEL -> a*100.0/255.0
            ReadMetric.CONTROL_MODULE_VOLTAGE -> (a*256+b)/1000.0
        }
    }
    fun freshness(observedAt:Long,now:Long,maxAgeMs:Long):SampleFreshness {
        if(observedAt<=0 || now<observedAt || maxAgeMs<=0) return SampleFreshness.INVALID
        return if(now-observedAt<=maxAgeMs) SampleFreshness.FRESH else SampleFreshness.STALE
    }
    /** One already deframed two-byte SAE DTC; zero padding is not a fault. */
    fun troubleCode(a:Int,b:Int):String? {
        if(a !in 0..255 || b !in 0..255 || (a==0 && b==0))return null
        return "PCBU"[a shr 6].toString()+((a shr 4) and 3).toString()+
            (a and 15).toString(16).uppercase()+b.toString(16).uppercase().padStart(2,'0')
    }
}
