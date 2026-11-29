package com.spenmer.tripguard.domain

/** Conservative ELM text parser: accepts a single unambiguous headerless response. */
object ElmReadReply {
    fun measurement(metric:ReadMetric,reply:String):Double? {
        if(reply.length>4096)return null
        val lines=reply.replace(">", "").lineSequence().map{it.trim().uppercase()}.filter{it.isNotEmpty() && it!=ReadOnlyObd.request(metric)}.toList()
        if(lines.size!=1)return null
        val hex=lines.single().replace(" ","").replace("\t","")
        if(hex.length!=(metric.bytes+2)*2 || !hex.matches(Regex("[0-9A-F]+")))return null
        val bytes=ByteArray(hex.length/2){hex.substring(it*2,it*2+2).toInt(16).toByte()}
        return ReadOnlyObd.decode(metric,bytes)
    }
}
