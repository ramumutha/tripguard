package com.spenmer.tripguard
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
class LocalSecurityTest{
    @Test fun legacyProfileMigratesAndReopens(){
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val name="fixture-local-profile-security"
        val raw=ctx.getSharedPreferences(name,android.content.Context.MODE_PRIVATE)
        try{
            assertTrue(raw.edit().clear().putString("name","Fixture private name").putString("phone","0000000000").putString("defaultVehicle","fixture").commit())
            val prefs=ConsumerPreferences(ctx,name)
            val p=prefs.read()
            assertEquals("Fixture private name",p.name)
            assertFalse(raw.contains("name"))
            assertFalse(raw.contains("phone"))
            assertTrue(raw.getString("protected_profile","")!!.startsWith("gcm1:"))
            assertFalse(raw.getString("protected_profile","")!!.contains(p.name))
            assertEquals(p,ConsumerPreferences(ctx,name).read())
            prefs.write(p.copy(email="fixture@example.invalid"))
            assertEquals("fixture@example.invalid",ConsumerPreferences(ctx,name).read().email)
            prefs.clear()
            assertEquals(ConsumerProfile(),prefs.read())
        }finally{raw.edit().clear().commit()}
    }
    @Test fun corruptProfileIsNotOverwritten(){
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val name="fixture-local-profile-corrupt"
        val raw=ctx.getSharedPreferences(name,android.content.Context.MODE_PRIVATE)
        try{
            raw.edit().clear().putString("protected_profile","gcm1:invalid").commit()
            assertTrue(runCatching{ConsumerPreferences(ctx,name).read()}.isFailure)
            assertEquals("gcm1:invalid",raw.getString("protected_profile",null))
        }finally{raw.edit().clear().commit()}
    }
    @Test fun completedHistoryPreservesIndependentRecords(){runBlocking<Unit>{
        val db=Room.inMemoryDatabaseBuilder(InstrumentationRegistry.getInstrumentation().targetContext,LocalDatabase::class.java).build()
        try{
            val dao=db.dao()
            dao.saveVehicle(VehicleRow("v","Fixture","CAR","PETROL"))
            val plan=PlannedTripRow("done","A","B","v","Fixture","","","Mixed","200","")
            dao.savePlanWithEvidence(plan,1000)
            dao.beginPlan(plan,2000)
            assertTrue(runCatching{dao.clearCompletedHistory()}.isFailure)
            dao.end(3000)
            dao.savePlanWithEvidence(plan.copy(id="future"),4000)
            dao.record(InspectionRow(vehicle="Fixture",finding="UNKNOWN",completed=0,total=1,recordedAt=5000,vehicleId="v"))
            dao.clearCompletedHistory()
            assertTrue(dao.completedJourneys().first().isEmpty())
            assertTrue(dao.tripEvents("done").first().isEmpty())
            assertEquals(1,dao.tripEvents("future").first().size)
            assertEquals(1,dao.plannedTrips().first().size)
            assertEquals(1,dao.vehicles().first().size)
            assertEquals(1,dao.inspections().first().size)
        }finally{db.close()}
    }}
}
