package com.spenmer.tripguard

import com.spenmer.tripguard.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URI
import javax.net.ssl.HttpsURLConnection

internal class FacilityClient(base:String,private val session:()->IdentitySession?):FacilityGateway {
    private val origin=IdentityTransportPolicy.endpoint(base,"profile")
    override suspend fun nearby(category:RouteFacility,fix:GeoFix,radius:Int):FacilityResults? = withContext(Dispatchers.IO){
        if(radius !in 100..20000||!NavigationFixPolicy.usable(fix,android.os.SystemClock.elapsedRealtime()))return@withContext null
        val active=session() ?: return@withContext null
        if(!IdentityTransportPolicy.validSession(active.token,active.expiresAt,System.currentTimeMillis()/1000))return@withContext null
        val conn=URI("https",null,origin.host,origin.port,"/api/v2/maps/facilities",null,null).toURL().openConnection() as HttpsURLConnection
        try{
            conn.instanceFollowRedirects=false;conn.connectTimeout=8000;conn.readTimeout=12000;conn.useCaches=false
            conn.requestMethod="POST"
            conn.setRequestProperty("Authorization","Bearer "+active.token)
            conn.setRequestProperty("Content-Type","application/json")
            conn.setRequestProperty("Accept","application/json")
            conn.setRequestProperty("Cache-Control","no-store")
            val body=JSONObject().put("category",FacilityResultPolicy.categoryCode(category)).put("latitude",fix.latitude)
                .put("longitude",fix.longitude).put("radius_metres",radius).put("consent",true).toString().toByteArray(Charsets.UTF_8)
            conn.doOutput=true;conn.setFixedLengthStreamingMode(body.size);conn.outputStream.use{it.write(body)}
            if(conn.responseCode!=200)return@withContext null
            val bytes=conn.inputStream.use{stream->
                val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(4096)
                while(true){val n=stream.read(buffer);if(n<0)break;if(out.size()+n>262144)return@withContext null;out.write(buffer,0,n)}
                out.toByteArray()
            }
            val json=JSONObject(String(bytes,Charsets.UTF_8));val items=json.getJSONArray("items")
            if(items.length()>50)return@withContext null
            val result=FacilityResults(json.getString("source"),json.getLong("obtained_at_ms"),json.getLong("expires_at_ms"),(0 until items.length()).map{i->
                val item=items.getJSONObject(i)
                require(item.getString("category")==FacilityResultPolicy.categoryCode(category))
                NearbyFacility(item.getString("id"),item.getString("name"),category,item.getDouble("latitude"),item.getDouble("longitude"),item.getInt("straight_line_metres"))
            })
            if(session()===active&&IdentityTransportPolicy.validSession(active.token,active.expiresAt,System.currentTimeMillis()/1000)&&FacilityResultPolicy.valid(result,category,radius,System.currentTimeMillis()))result else null
        }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){null}finally{conn.disconnect()}
    }
}
