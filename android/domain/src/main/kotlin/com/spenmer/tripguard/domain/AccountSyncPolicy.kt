package com.spenmer.tripguard.domain

enum class SyncKind { VEHICLE, TRIP }
enum class SyncOperation { UPSERT, DELETE }
enum class QueueDecision { ACKNOWLEDGE, RETRY, REAUTHENTICATE, CONFLICT, REJECT }
data class SyncChange(val cursor:Long,val kind:SyncKind,val id:String,val version:Int,val operation:SyncOperation,val payload:String)
object AccountSyncPolicy {
    fun validId(id:String)=id.matches(Regex("[a-f0-9]{32}"))
    fun validKey(key:String)=key.matches(Regex("[A-Za-z0-9_-]{16,128}"))
    fun validPage(after:Long,next:Long,changes:List<SyncChange>):Boolean {
        if(after<0||next<after||changes.size>100)return false
        var previous=after
        for(change in changes){
            if(change.cursor<=previous||!validId(change.id)||change.version<1||change.payload.length>8192)return false
            previous=change.cursor
        }
        return next==previous
    }
    fun decision(status:Int):QueueDecision=when(status){
        in 200..299->QueueDecision.ACKNOWLEDGE
        401,403->QueueDecision.REAUTHENTICATE
        409,404->QueueDecision.CONFLICT
        408,429,in 500..599->QueueDecision.RETRY
        else->QueueDecision.REJECT
    }
    fun allowsAccount(expected:String,actual:String,stage:AccountStage)=validId(expected)&&expected==actual&&stage==AccountStage.VERIFIED
}
