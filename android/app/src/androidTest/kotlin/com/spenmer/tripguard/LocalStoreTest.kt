package com.spenmer.tripguard

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class LocalStoreTest {
    private suspend fun withDatabase(db: LocalDatabase, action: suspend (LocalDatabase) -> Unit) {
        try { action(db) } finally { db.close() }
    }

    @Test fun persistsAcrossDatabaseReopen() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "test-" + UUID.randomUUID() + ".db"
        fun open() = Room.databaseBuilder(context, LocalDatabase::class.java, name).build()
        try {
            withDatabase(open()) { db ->
                db.dao().saveVehicle(VehicleRow("v1", "Test car", "CAR", "PETROL"))
                db.dao().record(InspectionRow(vehicle = "Test car", finding = "CRITICAL", completed = 1, total = 6, recordedAt = 100))
                db.dao().start(JourneyRow(destination = "Test destination", startedAt = 100))
            }
            withDatabase(open()) { db ->
                assertEquals("v1", db.dao().vehicles().first().single().id)
                assertEquals("CRITICAL", db.dao().inspections().first().single().finding)
                assertEquals("Test destination", db.dao().journey().first()?.destination)
                assertEquals(-1L, db.dao().start(JourneyRow(destination = "Duplicate", startedAt = 200)))
                assertEquals("Test destination", db.dao().journey().first()?.destination)
                db.dao().clearAll()
                assertTrue(db.dao().vehicles().first().isEmpty())
                assertTrue(db.dao().inspections().first().isEmpty())
                assertNull(db.dao().journey().first())
            }
        } finally { context.deleteDatabase(name) }
        Unit
    }

    @Test fun migratesVersionOneAndArchivesJourney() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val name = "migration-" + UUID.randomUUID() + ".db"
        try {
            val old = context.openOrCreateDatabase(name, 0, null)
            try {
                old.execSQL("CREATE TABLE vehicles (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, kind TEXT NOT NULL, propulsion TEXT NOT NULL)")
                old.execSQL("CREATE TABLE inspections (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, vehicle TEXT NOT NULL, finding TEXT NOT NULL, completed INTEGER NOT NULL, total INTEGER NOT NULL, recordedAt INTEGER NOT NULL)")
                old.execSQL("CREATE TABLE journeys (slot INTEGER NOT NULL PRIMARY KEY, destination TEXT NOT NULL, startedAt INTEGER NOT NULL)")
                old.execSQL("CREATE TABLE room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)")
                old.execSQL("INSERT INTO room_master_table VALUES (42, '1c6e326a609c53e1d4e3777816b74318')")
                old.execSQL("INSERT INTO vehicles VALUES ('v1','Existing car','CAR','PETROL')")
                old.execSQL("INSERT INTO inspections (vehicle,finding,completed,total,recordedAt) VALUES ('Existing car','CRITICAL',1,6,100)")
                old.execSQL("INSERT INTO journeys VALUES (1,'Existing destination',100)")
                old.version = 1
            } finally { old.close() }
            withDatabase(Room.databaseBuilder(context, LocalDatabase::class.java, name)
                .addMigrations(LocalDatabase.MIGRATION_1_2, LocalDatabase.MIGRATION_2_3, LocalDatabase.MIGRATION_3_4, LocalDatabase.MIGRATION_4_5, LocalDatabase.MIGRATION_5_6, LocalDatabase.MIGRATION_6_7).build()) { db ->
                val dao = db.dao()
                assertEquals("Existing car", dao.vehicles().first().single().name)
                assertEquals("", dao.vehicles().first().single().registration)
                assertEquals("CRITICAL", dao.inspections().first().single().finding)
                assertEquals("Existing destination", dao.journey().first()?.destination)
                assertEquals("", dao.journey().first()?.origin)
                dao.end(200)
                dao.end(300)
                assertNull(dao.journey().first())
                assertEquals(200L, dao.completedJourneys().first().single().endedAt)
                dao.saveContact(TrustedContactRow("c1", "Test contact", "9876543210"))
                assertEquals("Test contact", dao.contacts().first().single().name)
                dao.clearAll()
                assertTrue(dao.contacts().first().isEmpty())
                assertTrue(dao.completedJourneys().first().isEmpty())
                assertTrue(dao.vehicles().first().isEmpty())
                assertTrue(dao.inspections().first().isEmpty())
            }
        } finally { context.deleteDatabase(name) }
        Unit
    }

    @Test fun offlineStopNotesRetainTripHistory() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        withDatabase(Room.inMemoryDatabaseBuilder(context,LocalDatabase::class.java).build()){db->
            val dao=db.dao()
            val plan=PlannedTripRow("offline-trip","Origin","Destination","v1","Test car","","","Mixed","","No preference")
            dao.savePlanWithEvidence(plan,10)
            val note=com.spenmer.tripguard.domain.OfflineStop(com.spenmer.tripguard.domain.RouteFacility.GARAGE,"Test garage","Test area","User note",20)
            dao.saveOfflineStop(plan.id,note)
            dao.beginPlan(plan,30)
            dao.end(40)
            val event=dao.tripEvents(plan.id).first().single{it.kind=="OFFLINE_STOP_NOTE"}
            assertEquals(note,event.offlineStop())
            assertTrue(runCatching{dao.saveOfflineStop(plan.id,note)}.isFailure)
            dao.clearAll()
            assertTrue(dao.tripEvents(plan.id).first().isEmpty())
        }
        Unit
    }
    @Test fun offlineStopRejectsInvalidInput() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        withDatabase(Room.inMemoryDatabaseBuilder(context,LocalDatabase::class.java).build()){db->
            val dao=db.dao()
            val plan=PlannedTripRow("offline-trip","Origin","Destination","v1","Test car","","","Mixed","","No preference")
            dao.savePlanWithEvidence(plan,10)
            val note=com.spenmer.tripguard.domain.OfflineStop(com.spenmer.tripguard.domain.RouteFacility.GARAGE,"","Test area","",20)
            assertTrue(runCatching{dao.saveOfflineStop(plan.id,note)}.isFailure)
            assertEquals(1,dao.tripEvents(plan.id).first().size)
        }
        Unit
    }
    @Test fun routeActionsRetainPhaseAndArchive() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        withDatabase(Room.inMemoryDatabaseBuilder(context,LocalDatabase::class.java).build()){db->
            val dao=db.dao()
            val plan=PlannedTripRow("route-trip","Origin","Destination","v1","Test car","","","Mixed","","No preference")
            dao.savePlanWithEvidence(plan,10)
            dao.recordRouteAction(plan.id,"MAP_HANDOFF_REQUESTED","Requested directions",20)
            dao.beginPlan(plan,30)
            dao.recordRouteAction(plan.id,"FACILITY_SEARCH_REQUESTED","Requested area search",40)
            dao.end(50)
            val events=dao.tripEvents(plan.id).first()
            assertEquals("BEFORE",events.single{it.kind=="MAP_HANDOFF_REQUESTED"}.phase)
            assertEquals("DURING",events.single{it.kind=="FACILITY_SEARCH_REQUESTED"}.phase)
            assertTrue(runCatching{dao.recordRouteAction(plan.id,"MAP_HANDOFF_REQUESTED","After end",60)}.isFailure)
        }
        Unit
    }
    @Test fun routeActionRejectsInventedEvents() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        withDatabase(Room.inMemoryDatabaseBuilder(context,LocalDatabase::class.java).build()){db->
            val dao=db.dao()
            val plan=PlannedTripRow("route-trip","Origin","Destination","v1","Test car","","","Mixed","","No preference")
            dao.savePlanWithEvidence(plan,10)
            assertTrue(runCatching{dao.recordRouteAction(plan.id,"ARRIVAL_VERIFIED","Invented",20)}.isFailure)
            assertTrue(runCatching{dao.recordRouteAction("missing","MAP_HANDOFF_REQUESTED","Requested",20)}.isFailure)
            assertEquals(1,dao.tripEvents(plan.id).first().size)
        }
        Unit
    }
    @Test fun diagnosticAttemptPersistsWithoutInventingReadings() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        withDatabase(Room.inMemoryDatabaseBuilder(context,LocalDatabase::class.java).build()){db->
            val dao=db.dao()
            val plan=PlannedTripRow("dtc-trip","Origin","Destination","v1","Test car","","","Mixed","","No preference")
            dao.savePlanWithEvidence(plan,10)
            dao.recordDiagnosticSnapshot(emptyList(),plan.id,"v1","BEFORE",com.spenmer.tripguard.domain.DiagnosticSnapshotPolicy.storedCodes("NO DATA"),20)
            assertTrue(dao.telemetry(plan.id).first().isEmpty())
            assertTrue(dao.tripEvents(plan.id).first().last().detail.startsWith("Unavailable"))
            dao.beginPlan(plan,30)
            dao.recordDiagnosticSnapshot(emptyList(),plan.id,"v1","DURING",com.spenmer.tripguard.domain.DiagnosticSnapshotPolicy.storedCodes("43 01 03 01"),40)
            dao.end(50)
            assertEquals(2,dao.tripEvents(plan.id).first().count{it.kind=="OBD_STORED_CODES"})
            assertTrue(dao.tripEvents(plan.id).first().any{it.detail.startsWith("P0301")})
        }
        Unit
    }
    @Test fun diagnosticSnapshotRejectsWrongVehicle() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        withDatabase(Room.inMemoryDatabaseBuilder(context,LocalDatabase::class.java).build()){db->
            val dao=db.dao()
            val plan=PlannedTripRow("dtc-trip","Origin","Destination","v1","Test car","","","Mixed","","No preference")
            dao.savePlanWithEvidence(plan,10)
            assertTrue(runCatching{dao.recordDiagnosticSnapshot(emptyList(),plan.id,"v2","BEFORE",com.spenmer.tripguard.domain.DiagnosticSnapshotPolicy.storedCodes("43 00"),20)}.isFailure)
            assertEquals(1,dao.tripEvents(plan.id).first().size)
        }
        Unit
    }
    @Test fun telemetryPersistsAcrossTripArchive() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        withDatabase(Room.inMemoryDatabaseBuilder(context,LocalDatabase::class.java).build()){db->
            val dao=db.dao()
            val plan=PlannedTripRow("obd-trip","Origin","Destination","v1","Test car","","","Mixed","","No preference")
            dao.savePlanWithEvidence(plan,10)
            val sample=TelemetryRow(tripId=plan.id,vehicleId="v1",phase="BEFORE",metric="SPEED",value=0.0,unit="km/h",recordedAt=20,source="OBD_SPP_UNVERIFIED")
            dao.recordTelemetry(listOf(sample))
            dao.beginPlan(plan,30)
            dao.recordTelemetry(listOf(sample.copy(phase="DURING",recordedAt=40)))
            dao.end(50)
            assertEquals(2,dao.telemetry(plan.id).first().size)
            assertEquals(2,dao.tripEvents(plan.id).first().count{it.kind=="OBD_SNAPSHOT"})
            assertTrue(runCatching{dao.recordTelemetry(listOf(sample.copy(phase="DURING")))}.isFailure)
            dao.clearAll()
            assertTrue(dao.telemetry(plan.id).first().isEmpty())
        }
        Unit
    }
    @Test fun telemetryRejectsWrongVehicleAndInvalidValues() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        withDatabase(Room.inMemoryDatabaseBuilder(context,LocalDatabase::class.java).build()){db->
            val dao=db.dao()
            val plan=PlannedTripRow("obd-trip","Origin","Destination","v1","Test car","","","Mixed","","No preference")
            dao.savePlanWithEvidence(plan,10)
            val sample=TelemetryRow(tripId=plan.id,vehicleId="v1",phase="BEFORE",metric="SPEED",value=0.0,unit="km/h",recordedAt=20,source="OBD_SPP_UNVERIFIED")
            assertTrue(runCatching{dao.recordTelemetry(listOf(sample.copy(vehicleId="v2")))}.isFailure)
            assertTrue(runCatching{dao.recordTelemetry(listOf(sample.copy(value=Double.NaN)))}.isFailure)
            assertTrue(dao.telemetry(plan.id).first().isEmpty())
        }
        Unit
    }
    @Test fun tripEventsSurviveArchiveAndClear() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        withDatabase(Room.inMemoryDatabaseBuilder(context,LocalDatabase::class.java).build()){db->
            val dao=db.dao()
            val plan=PlannedTripRow("event-trip","Origin","Destination","v1","Test car","","","Mixed","","No preference")
            dao.savePlanWithEvidence(plan,10)
            dao.recordOfflineReview(plan.id,20)
            dao.recordTripCheck(InspectionRow(vehicle="Test car",finding="UNABLE_TO_ASSESS",completed=0,total=6,recordedAt=30,vehicleId="v1",tripId=plan.id,phase="BEFORE"))
            dao.beginPlan(plan,40)
            dao.end(50)
            assertEquals(listOf("PLAN_SAVED","OFFLINE_GUIDANCE_REVIEWED","CHECK_RECORDED","TRIP_STARTED","TRIP_ENDED"),dao.tripEvents(plan.id).first().map{it.kind})
            dao.clearAll()
            assertTrue(dao.tripEvents(plan.id).first().isEmpty())
        }
        Unit
    }
    @Test fun wrongVehicleCannotWriteTripEvidence() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        withDatabase(Room.inMemoryDatabaseBuilder(context,LocalDatabase::class.java).build()){db->
            val dao=db.dao()
            val plan=PlannedTripRow("event-trip","Origin","Destination","v1","Test car","","","Mixed","","No preference")
            dao.savePlanWithEvidence(plan,10)
            val rejected=runCatching{dao.recordTripCheck(InspectionRow(vehicle="Other",finding="UNABLE_TO_ASSESS",completed=0,total=6,recordedAt=20,vehicleId="v2",tripId=plan.id,phase="BEFORE"))}
            assertTrue(rejected.isFailure)
            assertTrue(dao.inspections().first().isEmpty())
            assertEquals(1,dao.tripEvents(plan.id).first().size)
        }
        Unit
    }
    @Test fun plannedTripAndEvidenceKeepStableIdentity() = runBlocking {
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        withDatabase(Room.inMemoryDatabaseBuilder(context,LocalDatabase::class.java).build()){db->
            val dao=db.dao()
            val p=PlannedTripRow("trip-1","Origin","Destination","vehicle-1","Test car","","","Mixed","","No preference")
            dao.savePlan(p)
            assertEquals(p,dao.plannedTrips().first().single())
            dao.record(InspectionRow(vehicle="Test car",finding="UNABLE_TO_ASSESS",completed=0,total=6,recordedAt=10,vehicleId="vehicle-1",tripId=p.id,phase="BEFORE"))
            dao.beginPlan(p,20)
            assertTrue(dao.plannedTrips().first().isEmpty())
            assertEquals(p.id,dao.journey().first()?.tripId)
            dao.end(30)
            assertEquals(p.id,dao.completedJourneys().first().single().tripId)
            assertEquals(p.id,dao.inspections().first().single().tripId)
            dao.clearAll()
            assertTrue(dao.plannedTrips().first().isEmpty())
        }
        Unit
    }
    @Test fun journeyPlanIsArchivedWithDetails() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        withDatabase(Room.inMemoryDatabaseBuilder(context, LocalDatabase::class.java).build()) { db ->
            val dao = db.dao()
            val plan = JourneyRow(destination="Test destination", startedAt=100, origin="Test origin", stops="Test stop", vehicleId="v1", vehicleName="Test car", departure="2027-01-01", terrain="Hills", distanceKm="220", routePreference="Prefer highways")
            dao.start(plan)
            assertEquals(plan, dao.journey().first())
            dao.end(200)
            val archived=dao.completedJourneys().first().single()
            assertEquals(plan.origin, archived.origin)
            assertEquals(plan.vehicleId, archived.vehicleId)
            assertEquals(plan.stops, archived.stops)
            assertEquals(plan.distanceKm, archived.distanceKm)
            assertNull(dao.journey().first())
            dao.clearAll()
            assertTrue(dao.completedJourneys().first().isEmpty())
        }
        Unit
    }

    @Test fun vehiclePassportPersistsAndClears() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        withDatabase(Room.inMemoryDatabaseBuilder(context, LocalDatabase::class.java).build()) { db ->
            val row = VehicleRow("v1", "Test car", "CAR", "PETROL", registration="TEST123", make="Test", model="Example", insuranceExpiry="2028-01-01")
            db.dao().saveVehicle(row)
            assertEquals(row, db.dao().vehicles().first().single())
            db.dao().saveVehicle(row.copy(odometer="12000"))
            assertEquals("12000", db.dao().vehicles().first().single().odometer)
            db.dao().clearAll()
            assertTrue(db.dao().vehicles().first().isEmpty())
        }
        Unit
    }

    @Test fun updatesAndDeletesVehicleWithoutErasingHistory() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        withDatabase(Room.inMemoryDatabaseBuilder(context, LocalDatabase::class.java).build()) { db ->
            val dao = db.dao()
            dao.saveVehicle(VehicleRow("v1", "Old", "CAR", "PETROL"))
            dao.saveVehicle(VehicleRow("v1", "New", "CAR", "PETROL"))
            assertEquals("New", dao.vehicles().first().single().name)
            dao.record(InspectionRow(vehicle = "New", finding = "UNABLE_TO_ASSESS", completed = 0, total = 6, recordedAt = 100))
            dao.deleteVehicle("v1")
            assertTrue(dao.vehicles().first().isEmpty())
            assertEquals(1, dao.inspections().first().size)
        }
        Unit
    }
}
