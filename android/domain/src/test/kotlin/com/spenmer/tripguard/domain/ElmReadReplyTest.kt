package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
class ElmReadReplyTest {
    @Test fun acceptsSingleReplyWithEcho(){assertEquals(80.0,ElmReadReply.measurement(ReadMetric.SPEED,"010D\r41 0D 50\r>")!!,0.001)}
    @Test fun acceptsCompactLowercase(){assertEquals(90.0,ElmReadReply.measurement(ReadMetric.COOLANT,"410582")!!,0.001)}
    @Test fun rejectsNoDataAndErrors(){listOf("NO DATA","STOPPED","?","UNABLE TO CONNECT","SEARCHING...\r410D50").forEach{assertNull(ElmReadReply.measurement(ReadMetric.SPEED,it))}}
    @Test fun rejectsAmbiguousEcus(){assertNull(ElmReadReply.measurement(ReadMetric.SPEED,"410D50\r410D51"));assertNull(ElmReadReply.measurement(ReadMetric.SPEED,"7E8 03 41 0D 50"))}
    @Test fun rejectsWrongPidAndTruncated(){assertNull(ElmReadReply.measurement(ReadMetric.SPEED,"410C50"));assertNull(ElmReadReply.measurement(ReadMetric.SPEED,"410D"))}
}
