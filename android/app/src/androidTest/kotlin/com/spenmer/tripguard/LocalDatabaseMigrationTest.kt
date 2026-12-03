package com.spenmer.tripguard

import androidx.room.Room
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class LocalDatabaseMigrationTest {
    private fun fixture(block:(LocalDatabase,LocalDatabase,()->LocalDatabase)->Unit)=runBlocking<Unit>{
        withContext(Dispatchers.IO){
            val context=InstrumentationRegistry.getInstrumentation().targetContext
            val id=UUID.randomUUID().toString()
            val name="tg-encrypted-migration-"+id+".db"
            val key="tg-migration-key-"+id
            val source=Room.inMemoryDatabaseBuilder(context,LocalDatabase::class.java).build()
            val target=EncryptedLocalDatabaseCandidate.open(context,name,key)
            try{
                val db=source.openHelper.writableDatabase
                db.execSQL("INSERT INTO vehicles(id,name,kind,propulsion) VALUES('v','Fixture','CAR','PETROL')")
                db.execSQL("INSERT INTO inspections(id,vehicle,finding,completed,total,recordedAt) VALUES(11,'Fixture','SAFE',1,1,100)")
                db.execSQL("INSERT INTO journeys(slot,destination,startedAt) VALUES(1,'Active',101)")
                db.execSQL("INSERT INTO trusted_contacts(id,name,phone) VALUES('c','Fixture contact','0000000000')")
                db.execSQL("INSERT INTO completed_journeys(id,destination,startedAt,endedAt) VALUES(12,'Done',100,102)")
                db.execSQL("INSERT INTO planned_trips VALUES('p','Origin','Destination','v','Fixture','','','FLAT','100','')")
                db.execSQL("INSERT INTO trip_events VALUES(13,'p','v','BEFORE','NOTE','USER',100,'fixture note')")
                db.execSQL("INSERT INTO telemetry_samples VALUES(14,'p','v','BEFORE','RPM',123.5,'rpm',100,'FIXTURE')")
                db.execSQL("UPDATE sqlite_sequence SET seq=100 WHERE name='trip_events'")
                block(source,target){EncryptedLocalDatabaseCandidate.open(context,name,key)}
            }finally{
                source.close();target.close()
                context.deleteDatabase(name)
                context.getSharedPreferences(key,android.content.Context.MODE_PRIVATE).edit().clear().commit()
            }
        }
    }
    @Test fun allEightTablesSurviveEncryptedReopen()=fixture{source,target,reopen->
        val receipt=LocalDatabaseMigration.copy(source.openHelper.writableDatabase,target.openHelper.writableDatabase)
        assertEquals(8,receipt.size)
        assertTrue(receipt.values.all{it==1L})
        target.close()
        val opened=reopen()
        try{assertEquals(receipt,LocalDatabaseMigration.verify(source.openHelper.writableDatabase,opened.openHelper.writableDatabase))}
        finally{opened.close()}
    }
    @Test fun interruptedCopyRollsBackAndCanRetry()=fixture{source,target,_->
        val a=source.openHelper.writableDatabase
        val b=target.openHelper.writableDatabase
        assertTrue(runCatching{LocalDatabaseMigration.copy(a,b){if(it=="journeys")error("Fixture interruption")}}.isFailure)
        for(table in LocalDatabaseMigration.tables){
            b.query("SELECT COUNT(*) FROM "+table).use{assertTrue(it.moveToFirst());assertEquals(0L,it.getLong(0))}
            a.query("SELECT COUNT(*) FROM "+table).use{assertTrue(it.moveToFirst());assertEquals(1L,it.getLong(0))}
        }
        assertEquals(8,LocalDatabaseMigration.copy(a,b).size)
    }
    @Test fun refusesNonemptyDestination()=fixture{source,target,_->
        val a=source.openHelper.writableDatabase
        val b=target.openHelper.writableDatabase
        b.execSQL("INSERT INTO trusted_contacts VALUES('existing','Preserve','0000000000')")
        assertTrue(runCatching{LocalDatabaseMigration.copy(a,b)}.isFailure)
        b.query("SELECT name FROM trusted_contacts").use{assertTrue(it.moveToFirst());assertEquals("Preserve",it.getString(0));assertFalse(it.moveToNext())}
    }
}
