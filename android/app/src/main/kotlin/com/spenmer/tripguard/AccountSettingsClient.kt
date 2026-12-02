package com.spenmer.tripguard

import com.spenmer.tripguard.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URI
import javax.net.ssl.HttpsURLConnection

internal data class ServerSettings(val version:Int,val advance:Int,val ai:Boolean)
internal data class ServerReminders(val version:Int,val service:String,val insurance:String)
internal interface AccountSettingsGateway{
    suspend fun settings(session:IdentitySession):ServerSettings
    suspend fun saveSettings(session:IdentitySession,value:ServerSettings):ServerSettings
    suspend fun reminders(session:IdentitySession,vehicle:String):ServerReminders
    suspend fun saveReminders(session:IdentitySession,vehicle:String,value:ServerReminders):ServerReminders
}
internal class AccountSettingsClient(base:String,private val clock:()->Long={System.currentTimeMillis()/1000}):AccountSettingsGateway{
    private val origin=IdentityTransportPolicy.endpoint(base,"profile")
    private suspend fun call(session:IdentitySession,path:String,payload:JSONObject?=null):JSONObject=withContext(Dispatchers.IO){
        if(!IdentityTransportPolicy.validSession(session.token,session.expiresAt,clock()))throw IdentityFailure(401)
        val conn=URI("https",null,origin.host,origin.port,path,null,null).toURL().openConnection() as HttpsURLConnection
        try{
            conn.instanceFollowRedirects=false;conn.connectTimeout=8000;conn.readTimeout=8000;conn.useCaches=false
            conn.requestMethod=if(payload==null)"GET" else "PUT"
            conn.setRequestProperty("Authorization","Bearer "+session.token)
            conn.setRequestProperty("Cache-Control","no-store");conn.setRequestProperty("Accept","application/json")
            if(payload!=null){
                val bytes=payload.toString().toByteArray(Charsets.UTF_8)
                conn.doOutput=true;conn.setRequestProperty("Content-Type","application/json");conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use{it.write(bytes)}
            }
            if(conn.responseCode!=200)throw IdentityFailure(conn.responseCode)
            val bytes=conn.inputStream.use{stream->
                val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(1024)
                while(true){val n=stream.read(buffer);if(n<0)break;if(out.size()+n>16384)throw IdentityFailure(502);out.write(buffer,0,n)}
                out.toByteArray()
            }
            JSONObject(String(bytes,Charsets.UTF_8))
        }finally{conn.disconnect()}
    }
    private fun settingsValue(j:JSONObject)=ServerSettings(j.getInt("version"),j.getInt("advance_km"),j.getBoolean("ai_requested")).also{require(it.version>=0&&it.advance in listOf(3,5,10))}
    private fun reminderValue(j:JSONObject)=ServerReminders(j.getInt("version"),j.getString("service_date"),j.getString("insurance_date")).also{require(it.version>=0&&VehicleReminderPolicy.validDate(it.service)&&VehicleReminderPolicy.validDate(it.insurance))}
    private fun path(vehicle:String):String{require(AccountSyncPolicy.validId(vehicle));return "/api/v2/vehicles/"+vehicle+"/reminders"}
    override suspend fun settings(session:IdentitySession)=settingsValue(call(session,"/api/v2/settings"))
    override suspend fun saveSettings(session:IdentitySession,value:ServerSettings)=settingsValue(call(session,"/api/v2/settings",JSONObject().put("expected_version",value.version).put("advance_km",value.advance).put("ai_requested",value.ai))).also{require(it.version==value.version+1)}
    override suspend fun reminders(session:IdentitySession,vehicle:String)=reminderValue(call(session,path(vehicle)))
    override suspend fun saveReminders(session:IdentitySession,vehicle:String,value:ServerReminders)=reminderValue(call(session,path(vehicle),JSONObject().put("expected_version",value.version).put("service_date",value.service).put("insurance_date",value.insurance))).also{require(it.version==value.version+1)}
}
