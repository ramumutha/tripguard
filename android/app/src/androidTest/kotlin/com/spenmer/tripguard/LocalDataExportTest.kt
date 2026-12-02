package com.spenmer.tripguard
import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
class LocalDataExportTest{
    @Test fun exportEmptyAndPopulatedRecords(){ runBlocking<Unit>{
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val db=Room.inMemoryDatabaseBuilder(ctx,LocalDatabase::class.java).build()
        try{
            val empty=JSONObject(LocalDataExport.snapshot(ctx,db,1000))
            assertEquals(1,empty.getInt("format_version"))
            assertEquals(0,empty.getJSONObject("records").getJSONArray("vehicles").length())
            db.dao().saveVehicle(VehicleRow("export-fixture","Fixture vehicle","CAR","PETROL"))
            db.dao().saveContact(TrustedContactRow("export-contact","Fixture contact","0000000000"))
            val populated=JSONObject(LocalDataExport.snapshot(ctx,db,2000))
            val records=populated.getJSONObject("records")
            assertEquals("export-fixture",records.getJSONArray("vehicles").getJSONObject(0).getString("id"))
            assertEquals("export-contact",records.getJSONArray("trusted_contacts").getJSONObject(0).getString("id"))
            assertFalse(populated.has("access_token"))
            db.dao().clearAll()
            assertEquals(0,JSONObject(LocalDataExport.snapshot(ctx,db)).getJSONObject("records").getJSONArray("vehicles").length())
        }finally{db.close()}
    } }
}
