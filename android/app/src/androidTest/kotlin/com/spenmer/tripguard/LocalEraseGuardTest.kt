package com.spenmer.tripguard
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
class LocalEraseGuardTest {
    @Test fun activeTripPreservedUntilEnded(){runBlocking<Unit>{
        val db=Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,LocalDatabase::class.java).build()
        try{
            val dao=db.dao()
            dao.saveVehicle(VehicleRow("guard-fixture","Fixture","CAR","PETROL"))
            dao.start(JourneyRow(destination="Fixture destination",startedAt=1000,vehicleId="guard-fixture",tripId="guard-trip"))
            assertTrue(runCatching{dao.clearInactiveLocalRecords()}.isFailure)
            assertNotNull(dao.journey().first())
            assertEquals(1,dao.vehicles().first().size)
            dao.end(2000)
            dao.clearInactiveLocalRecords()
            assertTrue(dao.vehicles().first().isEmpty())
            assertTrue(dao.completedJourneys().first().isEmpty())
        }finally{db.close()}
    }}
}
