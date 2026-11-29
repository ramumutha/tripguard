package com.spenmer.tripguard.domain

enum class DtcReadState { RECEIVED, UNAVAILABLE }
data class DtcReadResult(val state:DtcReadState,val codes:List<String> = emptyList())
object DiagnosticSnapshotPolicy {
    const val VERSION = "stationary-review-v1"
    /** Single headerless CAN Mode 03 response: 43, count, count*2 DTC bytes, optional zero padding.
     * Other protocols, multi-ECU or multiline replies are deliberately unavailable.
     */
    fun storedCodes(reply:String):DtcReadResult {
        val unavailable=DtcReadResult(DtcReadState.UNAVAILABLE)
        if(reply.length>4096)return unavailable
        val lines=reply.replace(">", "").lineSequence().map{it.trim().uppercase()}.filter{it.isNotEmpty()&&it!="03"}.toList()
        if(lines.size!=1)return unavailable
        val hex=lines.single().replace(" ","").replace("\t","")
        if(hex.length<4||hex.length%2!=0||!hex.matches(Regex("[0-9A-F]+")))return unavailable
        val bytes=hex.chunked(2).map{it.toInt(16)}
        if(bytes[0]!=0x43)return unavailable
        val count=bytes[1]
        if(count>32||bytes.size<2+count*2||bytes.drop(2+count*2).any{it!=0})return unavailable
        val codes=(0 until count).map{index->ReadOnlyObd.troubleCode(bytes[2+index*2],bytes[3+index*2])?:return unavailable}
        return DtcReadResult(DtcReadState.RECEIVED,codes.distinct())
    }
    fun guidance(result:DtcReadResult):String = when {
        result.state!=DtcReadState.RECEIVED -> "Stored codes could not be read reliably. Do not infer vehicle condition from missing data. Review dashboard warnings and seek qualified assistance if needed."
        result.codes.isEmpty() -> "No stored codes reported by this response. Pending, permanent and manufacturer-specific faults are not assessed. This does not certify vehicle safety."
        else -> "Stored diagnostic codes reported. Consult the vehicle handbook and arrange qualified diagnosis. If a critical warning or unsafe symptoms are present, stop safely and seek assistance."
    }
    fun freshForReview(observedAt:Long,now:Long)=ReadOnlyObd.freshness(observedAt,now,120_000)==SampleFreshness.FRESH
}
