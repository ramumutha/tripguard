package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
class OfflineNotePolicyTest {
    private val note=OfflineStop(RouteFacility.REST_AREA,"Test stop","Test area","User note",100)
    private val pack=RoutePackManifest("route","fixture",100,1000,128,"a".repeat(64))
    @Test fun validNotes(){assertTrue(OfflineNotePolicy.valid(note));assertEquals(OfflineNoteState.CURRENT,OfflineNotePolicy.state(note,100))}
    @Test fun notesRequireNameAndArea(){assertFalse(OfflineNotePolicy.valid(note.copy(name=" ")));assertFalse(OfflineNotePolicy.valid(note.copy(area="")))}
    @Test fun boundsNoteSize(){assertFalse(OfflineNotePolicy.valid(note.copy(note="x".repeat(241))))}
    @Test fun oldNotesRequireReview(){assertEquals(OfflineNoteState.REVIEW_REQUIRED,OfflineNotePolicy.state(note,100+OfflineNotePolicy.REVIEW_AFTER_MS))}
    @Test fun futureNotesInvalid(){assertEquals(OfflineNoteState.INVALID,OfflineNotePolicy.state(note,99))}
    @Test fun manifestMatchesRouteAndTime(){assertTrue(RoutePackPolicy.validMetadata(pack,"route",200));assertFalse(RoutePackPolicy.validMetadata(pack,"other",200));assertFalse(RoutePackPolicy.validMetadata(pack,"route",1000))}
    @Test fun rejectsInvalidManifest(){assertFalse(RoutePackPolicy.validMetadata(pack.copy(expectedBytes=0),"route",200));assertFalse(RoutePackPolicy.validMetadata(pack.copy(sha256="bad"),"route",200))}
    @Test fun integrityMismatchRejected(){assertTrue(RoutePackPolicy.verifiedBytes(pack,128,"A".repeat(64)));assertFalse(RoutePackPolicy.verifiedBytes(pack,127,"a".repeat(64)));assertFalse(RoutePackPolicy.verifiedBytes(pack,128,"b".repeat(64)))}
}
