package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
class ReadOnlyObdTest {
    private fun bytes(vararg n:Int)=ByteArray(n.size){n[it].toByte()}
    @Test fun rpmAndSpeedDecode(){assertEquals(1726.0,ReadOnlyObd.decode(ReadMetric.RPM,bytes(0x41,0x0C,0x1A,0xF8))!!,0.001);assertEquals(80.0,ReadOnlyObd.decode(ReadMetric.SPEED,bytes(0x41,0x0D,80))!!,0.001)}
    @Test fun coolantAndVoltageDecode(){assertEquals(90.0,ReadOnlyObd.decode(ReadMetric.COOLANT,bytes(0x41,5,130))!!,0.001);assertEquals(12.6,ReadOnlyObd.decode(ReadMetric.CONTROL_MODULE_VOLTAGE,bytes(0x41,0x42,0x31,0x38))!!,0.001)}
    @Test fun percentDecode(){assertEquals(100.0,ReadOnlyObd.decode(ReadMetric.FUEL_LEVEL,bytes(0x41,0x2F,255))!!,0.001);assertEquals(0.0,ReadOnlyObd.decode(ReadMetric.ENGINE_LOAD,bytes(0x41,4,0))!!,0.001)}
    @Test fun rejectsMalformedOrWrongPid(){assertNull(ReadOnlyObd.decode(ReadMetric.RPM,bytes(0x41,0x0D,0,0)));assertNull(ReadOnlyObd.decode(ReadMetric.RPM,bytes(0x41,0x0C,1)));assertNull(ReadOnlyObd.decode(ReadMetric.SPEED,bytes(0x7F,0x0D,0)))}
    @Test fun requestsOnlyWhitelistedReadPids(){assertEquals("010C",ReadOnlyObd.request(ReadMetric.RPM));assertTrue(ReadMetric.entries.all{ReadOnlyObd.request(it).matches(Regex("01[0-9A-F]{2}"))})}
    @Test fun freshnessDistinguishesMissingAndStale(){assertEquals(SampleFreshness.FRESH,ReadOnlyObd.freshness(100,110,10));assertEquals(SampleFreshness.STALE,ReadOnlyObd.freshness(100,111,10));assertEquals(SampleFreshness.INVALID,ReadOnlyObd.freshness(120,110,10));assertEquals(SampleFreshness.INVALID,ReadOnlyObd.freshness(0,110,10))}
    @Test fun troubleCodeDecoding(){assertEquals("P0301",ReadOnlyObd.troubleCode(3,1));assertEquals("U0123",ReadOnlyObd.troubleCode(0xC1,0x23));assertNull(ReadOnlyObd.troubleCode(0,0));assertNull(ReadOnlyObd.troubleCode(-1,0))}
}
