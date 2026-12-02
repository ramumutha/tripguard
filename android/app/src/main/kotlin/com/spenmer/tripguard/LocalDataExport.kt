package com.spenmer.tripguard

import android.content.Context
import androidx.room.withTransaction
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Logical export of local records only. Never exports cloud sessions or account caches. */
internal object LocalDataExport {
    private const val MAX_ROWS=10000
    private const val MAX_BYTES=8*1024*1024
    private val tables=listOf("vehicles","inspections","journeys","trusted_contacts","completed_journeys","planned_trips","trip_events","telemetry_samples")
    suspend fun snapshot(context:Context,database:LocalDatabase,now:Long=System.currentTimeMillis()):String=withContext(Dispatchers.IO){
        database.withTransaction {
            val root=JSONObject().put("format_version",1).put("exported_at_ms",now)
                .put("scope","Device-local records only; no cloud account or verified coverage.")
            val records=JSONObject()
            var total=0
            var bytes=0L
            for(table in tables){
                val array=JSONArray()
                database.openHelper.readableDatabase.query("SELECT * FROM "+table+" ORDER BY rowid LIMIT 10001").use{cursor->
                    while(cursor.moveToNext()){
                        check(++total<=MAX_ROWS){"Export row limit exceeded"}
                        val row=JSONObject()
                        for(i in 0 until cursor.columnCount){
                            val value:Any=when(cursor.getType(i)){
                                android.database.Cursor.FIELD_TYPE_NULL->JSONObject.NULL
                                android.database.Cursor.FIELD_TYPE_INTEGER->cursor.getLong(i)
                                android.database.Cursor.FIELD_TYPE_FLOAT->cursor.getDouble(i)
                                android.database.Cursor.FIELD_TYPE_STRING->cursor.getString(i)
                                else->error("Unexpected record type")
                            }
                            row.put(cursor.getColumnName(i),value)
                        }
                        bytes+=row.toString().toByteArray(Charsets.UTF_8).size
                        check(bytes<=MAX_BYTES){"Export size limit exceeded"}
                        array.put(row)
                    }
                }
                records.put(table,array)
            }
            val profile=ConsumerPreferences(context).read()
            val service=JSONObject()
            val vehicles=records.getJSONArray("vehicles")
            for(i in 0 until vehicles.length()){
                val id=vehicles.getJSONObject(i).getString("id")
                service.put(id,PreviewServiceDates(context).get(id))
            }
            root.put("records",records).put("profile",JSONObject().put("name",profile.name).put("phone",profile.phone).put("email",profile.email).put("default_vehicle_id",profile.defaultVehicleId).put("advance_km",profile.advanceKm))
                .put("service_dates",service).put("renewal_notifications_enabled",PreviewRenewalScheduler(context).enabled())
            root.toString().also{check(it.toByteArray(Charsets.UTF_8).size<=MAX_BYTES){"Export size limit exceeded"}}
        }
    }
}
