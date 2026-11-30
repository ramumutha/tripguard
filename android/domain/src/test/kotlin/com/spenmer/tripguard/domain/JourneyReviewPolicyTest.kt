package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
class JourneyReviewPolicyTest {
    private val b=JourneyReading("t","v","BEFORE",ReadMetric.COOLANT,80.0,"°C",100,JourneyReviewPolicy.SOURCE)
    private val d=b.copy(phase="DURING",value=90.0,recordedAt=200)
    private fun compare(vararg rows:JourneyReading)=JourneyReviewPolicy.compare(rows.toList(),"t","v",300)
    @Test fun beforeAndDuring(){val r=compare(b,d).single();assertEquals(b,r.before);assertEquals(d,r.during)}
    @Test fun latestSampleSelected(){assertEquals(d,compare(b,d,d.copy(recordedAt=150)).single().during)}
    @Test fun wrongTripOrVehicleExcluded(){assertTrue(compare(b.copy(tripId="other"),d.copy(vehicleId="other")).isEmpty())}
    @Test fun rejectsSyntheticSource(){assertTrue(compare(b.copy(source="SIMULATION")).isEmpty())}
    @Test fun rejectsInvalidUnitsAndValues(){assertTrue(compare(b.copy(unit="V"),d.copy(value=Double.NaN),d.copy(value=216.0)).isEmpty())}
    @Test fun futureSamplesExcluded(){assertTrue(compare(d.copy(recordedAt=301)).isEmpty())}
    @Test fun missingBeforeNotInvented(){assertNull(compare(d).single().before)}
    @Test fun chronologicalMismatchSuppressesBefore(){assertNull(compare(b.copy(recordedAt=250),d).single().before)}
}
