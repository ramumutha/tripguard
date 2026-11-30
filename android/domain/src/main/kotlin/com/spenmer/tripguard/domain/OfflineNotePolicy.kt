package com.spenmer.tripguard.domain

/** User-authored offline stop notes, never provider-verified facilities. */
data class OfflineStop(val category:RouteFacility,val name:String,val area:String,val note:String,val savedAt:Long)
enum class OfflineNoteState { CURRENT, REVIEW_REQUIRED, INVALID }
object OfflineNotePolicy {
    const val REVIEW_AFTER_MS=7L*24*60*60*1000
    fun valid(note:OfflineStop):Boolean =
        note.name.isNotBlank()&&note.name.length<=120&&note.area.isNotBlank()&&note.area.length<=120&&note.note.length<=240&&note.savedAt>0
    fun state(note:OfflineStop,now:Long):OfflineNoteState {
        if(!valid(note)||now<note.savedAt)return OfflineNoteState.INVALID
        return if(now-note.savedAt>=REVIEW_AFTER_MS)OfflineNoteState.REVIEW_REQUIRED else OfflineNoteState.CURRENT
    }
}
/** Provider pack metadata gate only: metadata cannot establish that map files exist or are licensed. */
data class RoutePackManifest(val routeId:String,val provider:String,val obtainedAt:Long,val expiresAt:Long,val expectedBytes:Long,val sha256:String)
object RoutePackPolicy {
    fun validMetadata(pack:RoutePackManifest,routeId:String,now:Long):Boolean =
        routeId.isNotBlank()&&pack.routeId==routeId&&pack.provider.isNotBlank()&&pack.obtainedAt>0&&now>=pack.obtainedAt&&now<pack.expiresAt&&pack.expectedBytes in 1..536870912L&&pack.sha256.matches(Regex("[0-9a-fA-F]{64}"))
    fun verifiedBytes(pack:RoutePackManifest,actualBytes:Long,actualSha256:String):Boolean =
        pack.expectedBytes>0&&actualBytes==pack.expectedBytes&&pack.sha256.matches(Regex("[0-9a-fA-F]{64}"))&&pack.sha256.equals(actualSha256,true)
}
