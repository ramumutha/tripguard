package com.spenmer.tripguard

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import com.spenmer.tripguard.domain.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** All fixtures confined to a test database. No real GPS, adapter, network, dialer or user data. */
class IntegratedJourneyTest {
    private suspend fun scenario(action:suspend (LocalDao,PlannedTripRow)->Unit){
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val db=Room.inMemoryDatabaseBuilder(context,LocalDatabase::class.java).build()
        try{
            val dao=db.dao()
            dao.saveVehicle(VehicleRow("v1","Fixture car","CAR","PETROL"))
            val plan=PlannedTripRow("fixture-trip","Origin","Destination","v1","Fixture car","","","Mixed","","No preference")
            dao.savePlanWithEvidence(plan,100)
            action(dao,plan)
        }finally{db.close()}
    }
    private fun sample(p:PlannedTripRow,phase:String,time:Long,raw:Int):TelemetryRow{
        val value=ReadOnlyObd.decode(ReadMetric.COOLANT,byteArrayOf(0x41,0x05,raw.toByte()))!!
        return TelemetryRow(tripId=p.id,vehicleId=p.vehicleId,phase=phase,metric="COOLANT",value=value,unit="°C",recordedAt=time,source=JourneyReviewPolicy.SOURCE)
    }
    @Test fun preparationTravelAndArchive()=runBlocking{
        scenario{dao,p->
            val note=OfflineStop(RouteFacility.REST_AREA,"Fixture stop","Fixture area","Personal note",200)
            dao.saveOfflineStop(p.id,note)
            dao.recordOfflineReview(p.id,300)
            dao.recordRouteAction(p.id,"MAP_HANDOFF_REQUESTED","Fixture external directions request",400)
            dao.recordDiagnosticSnapshot(listOf(sample(p,"BEFORE",500,120)),p.id,p.vehicleId,"BEFORE",DiagnosticSnapshotPolicy.storedCodes("43 00"),500)
            dao.beginPlan(p,600)
            assertEquals(p.id,dao.journey().first()?.tripId)
            assertEquals(1,AdvisorySimulation.run(5).size)
            dao.recordDiagnosticSnapshot(listOf(sample(p,"DURING",700,130)),p.id,p.vehicleId,"DURING",DiagnosticSnapshotPolicy.storedCodes("43 01 03 01"),700)
            dao.recordRouteAction(p.id,"FACILITY_SEARCH_REQUESTED","Fixture garage search request",800)
            dao.end(900)
            val events=dao.tripEvents(p.id).first()
            assertEquals(p.id,dao.completedJourneys().first().single().tripId)
            assertNull(dao.journey().first())
            assertTrue(dao.plannedTrips().first().isEmpty())
            assertEquals(note,events.single{it.kind=="OFFLINE_STOP_NOTE"}.offlineStop())
            assertEquals(listOf("BEFORE","DURING"),events.filter{it.kind=="OBD_STORED_CODES"}.map{it.phase})
            assertEquals("AFTER",events.last().phase)
            assertTrue(events.all{it.tripId==p.id&&it.vehicleId==p.vehicleId})
            val rows=dao.telemetry(p.id).first().map{JourneyReading(it.tripId,it.vehicleId,it.phase,ReadMetric.valueOf(it.metric),it.value,it.unit,it.recordedAt,it.source)}
            val comparison=JourneyReviewPolicy.compare(rows,p.id,p.vehicleId,900).single()
            assertEquals(80.0,comparison.before!!.value,0.0)
            assertEquals(90.0,comparison.during!!.value,0.0)
            assertFalse(events.any{it.kind.contains("SIMULATION")})
        };Unit
    }
    @Test fun unavailableInputsDoNotInventEvidence()=runBlocking{
        scenario{dao,p->
            dao.recordDiagnosticSnapshot(emptyList(),p.id,p.vehicleId,"BEFORE",DiagnosticSnapshotPolicy.storedCodes("NO DATA"),200)
            dao.recordOfflineReview(p.id,300)
            assertTrue(dao.telemetry(p.id).first().isEmpty())
            assertTrue(dao.tripEvents(p.id).first().single{it.kind=="OBD_STORED_CODES"}.detail.startsWith("Unavailable"))
            assertFalse(RoutePackPolicy.validMetadata(RoutePackManifest("r","fixture",100,200,100,"a".repeat(64)),"r",300))
            assertTrue(runCatching{dao.recordRouteAction(p.id,"ARRIVAL_VERIFIED","Invalid claim",400)}.isFailure)
            assertEquals(3,dao.tripEvents(p.id).first().size)
        };Unit
    }
    @Test fun tripIsolationAndClear()=runBlocking{
        scenario{dao,p->
            val second=p.copy(id="second-trip")
            dao.savePlanWithEvidence(second,200)
            dao.beginPlan(p,300)
            assertTrue(runCatching{dao.beginPlan(second,400)}.isFailure)
            assertEquals(p.id,dao.journey().first()?.tripId)
            assertTrue(runCatching{dao.recordTelemetry(listOf(sample(second,"DURING",500,120)))}.isFailure)
            dao.recordTelemetry(listOf(sample(p,"DURING",500,120)))
            assertTrue(dao.telemetry(second.id).first().isEmpty())
            dao.end(600)
            assertTrue(runCatching{dao.recordTelemetry(listOf(sample(p,"DURING",700,120)))}.isFailure)
            dao.clearAll()
            assertTrue(dao.telemetry(p.id).first().isEmpty())
            assertTrue(dao.tripEvents(p.id).first().isEmpty())
            assertTrue(dao.tripEvents(second.id).first().isEmpty())
            assertTrue(dao.completedJourneys().first().isEmpty())
        };Unit
    }
}
