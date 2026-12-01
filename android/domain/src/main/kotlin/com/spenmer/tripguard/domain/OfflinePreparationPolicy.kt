package com.spenmer.tripguard.domain

enum class OfflinePreparationState { NOT_AVAILABLE, REVIEW_REQUIRED, NOTES_ONLY, VERIFIED_FILES }
object OfflinePreparationPolicy {
    fun state(notes:List<OfflineStop>,now:Long,manifest:RoutePackManifest?,routeId:String,actualBytes:Long?,actualSha256:String?,licenseConfirmed:Boolean,readerQualified:Boolean):OfflinePreparationState {
        if(manifest!=null&&licenseConfirmed&&readerQualified&&actualBytes!=null&&actualSha256!=null&&
            RoutePackPolicy.validMetadata(manifest,routeId,now)&&RoutePackPolicy.verifiedBytes(manifest,actualBytes,actualSha256))
            return OfflinePreparationState.VERIFIED_FILES
        if(notes.any{OfflineNotePolicy.state(it,now)==OfflineNoteState.REVIEW_REQUIRED})return OfflinePreparationState.REVIEW_REQUIRED
        if(notes.any{OfflineNotePolicy.state(it,now)==OfflineNoteState.CURRENT})return OfflinePreparationState.NOTES_ONLY
        return OfflinePreparationState.NOT_AVAILABLE
    }
}
