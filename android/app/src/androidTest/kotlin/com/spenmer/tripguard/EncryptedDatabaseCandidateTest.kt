package com.spenmer.tripguard

import android.content.Context
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.first
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class EncryptedDatabaseCandidateTest{
    @Test fun encryptedRoomReopensAndRejectsPlaintextReader(){runBlocking<Unit>{
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val id=UUID.randomUUID().toString()
        val name="tg-encrypted-"+id+".db"
        val keyName="tg-fixture-key-"+id
        try{
            val db=EncryptedLocalDatabaseCandidate.open(ctx,name,keyName)
            try{
                db.dao().saveVehicle(VehicleRow("fixture","Private fixture vehicle","CAR","PETROL"))
                db.dao().saveContact(TrustedContactRow("contact","Private fixture contact","0000000000"))
            }finally{db.close()}
            val file=ctx.getDatabasePath(name)
            assertTrue(file.exists())
            val header=ByteArray(16)
            file.inputStream().use{assertEquals(16,it.read(header))}
            assertFalse(header.contentEquals("SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)))
            assertTrue(runCatching{
                val plain=android.database.sqlite.SQLiteDatabase.openDatabase(file.path,null,android.database.sqlite.SQLiteDatabase.OPEN_READONLY)
                try{plain.rawQuery("SELECT name FROM vehicles",null).use{it.moveToFirst()}}finally{plain.close()}
            }.isFailure)
            val reopened=EncryptedLocalDatabaseCandidate.open(ctx,name,keyName)
            try{
                assertEquals("Private fixture vehicle",reopened.dao().vehicles().first().single().name)
                assertEquals("Private fixture contact",reopened.dao().contacts().first().single().name)
            }finally{reopened.close()}
        }finally{
            ctx.deleteDatabase(name)
            ctx.getSharedPreferences(keyName,Context.MODE_PRIVATE).edit().clear().commit()
        }
    }}
    @Test fun missingWrappedKeyDoesNotRegenerate(){
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val name="tg-missing-key-"+UUID.randomUUID()
        val prefs=ctx.getSharedPreferences(name,Context.MODE_PRIVATE)
        try{
            assertTrue(runCatching{LocalDatabaseKey(ctx,name).loadOrCreate(true)}.isFailure)
            assertFalse(prefs.contains("wrapped"))
        }finally{prefs.edit().clear().commit()}
    }
}
