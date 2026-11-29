package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
class DiagnosticSnapshotPolicyTest {
    @Test fun parsesCountPrefixedStoredCodes(){assertEquals(listOf("P0301","U0123"),DiagnosticSnapshotPolicy.storedCodes("03\r43 02 03 01 C1 23\r>").codes)}
    @Test fun zeroCodesIsNotMissingData(){val r=DiagnosticSnapshotPolicy.storedCodes("43 00");assertEquals(DtcReadState.RECEIVED,r.state);assertTrue(r.codes.isEmpty());assertTrue(DiagnosticSnapshotPolicy.guidance(r).contains("does not certify"))}
    @Test fun acceptsZeroPadding(){assertEquals(listOf("P0301"),DiagnosticSnapshotPolicy.storedCodes("43 01 03 01 00 00").codes)}
    @Test fun rejectsAmbiguousReplies(){listOf("NO DATA","43 01 03","43 01 00 00","43 00 01","43 00\r43 00","7E8 43 00","43 03 01 02").forEach{assertEquals(DtcReadState.UNAVAILABLE,DiagnosticSnapshotPolicy.storedCodes(it).state)}}
    @Test fun guidanceDoesNotCertifySafety(){assertTrue(DiagnosticSnapshotPolicy.guidance(DtcReadResult(DtcReadState.UNAVAILABLE)).contains("Do not infer"));assertTrue(DiagnosticSnapshotPolicy.guidance(DiagnosticSnapshotPolicy.storedCodes("43 01 03 01")).contains("qualified diagnosis"))}
    @Test fun reviewFreshness(){assertTrue(DiagnosticSnapshotPolicy.freshForReview(1000,121000));assertFalse(DiagnosticSnapshotPolicy.freshForReview(1000,121001));assertFalse(DiagnosticSnapshotPolicy.freshForReview(2000,1000))}
}
