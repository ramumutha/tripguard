package com.spenmer.tripguard

import com.spenmer.tripguard.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URI
import javax.net.ssl.HttpsURLConnection

/** HTTPS adapter for a qualified TripGuard route broker, not a public routing service.
 *  No endpoint or credentials are embedded; not activated in the consumer build. */
internal class RoadEstimateClient(base:String,private val session:()->IdentitySession?,private val clock:()->Long={System.currentTimeMillis()}):RoadEstimateGateway {
    private val origin=IdentityTransportPolicy.endpoint(base,"profile")
    override suspend fun estimate(request:RoadRouteRequest):RoadRouteEstimate? = withContext(Dispatchers.IO){
        require(RoadEstimatePolicy.validRequest(request))
        val active=session() ?: return@withContext null
        if(!IdentityTransportPolicy.validSession(active.token,active.expiresAt,clock()/1000))return@withContext null
        val conn=URI("https",null,origin.host,origin.port,"/api/v2/maps/route",null,null).toURL().openConnection() as HttpsURLConnection
        try{
            conn.instanceFollowRedirects=false
            conn.connectTimeout=8000
            conn.readTimeout=12000
            conn.useCaches=false
            conn.requestMethod="POST"
            conn.setRequestProperty("Authorization","Bearer "+active.token)
            conn.setRequestProperty("Content-Type","application/json")
            conn.setRequestProperty("Accept","application/json")
            conn.setRequestProperty("Cache-Control","no-store")
            val body=JSONObject().put("origin",request.origin).put("destination",request.destination)
                .put("stops",org.json.JSONArray(request.stops)).put("avoid_tolls",request.avoidTolls).put("consent",true)
                .toString().toByteArray(Charsets.UTF_8)
            conn.doOutput=true
            conn.setFixedLengthStreamingMode(body.size)
            conn.outputStream.use{it.write(body)}
            if(conn.responseCode!=200)return@withContext null
            val bytes=conn.inputStream.use{stream->
                val out=java.io.ByteArrayOutputStream()
                val buffer=ByteArray(4096)
                while(true){val n=stream.read(buffer);if(n<0)break;if(out.size()+n>2097152)return@withContext null;out.write(buffer,0,n)}
                out.toByteArray()
            }
            val json=JSONObject(String(bytes,Charsets.UTF_8))
            val points=json.getJSONArray("points")
            if(points.length() !in 2..20000)return@withContext null
            val geometry=RouteGeometry(json.getString("id"),json.getString("source"),
                (0 until points.length()).map{i->val pair=points.getJSONArray(i);require(pair.length()==2);RoutePoint(pair.getDouble(0),pair.getDouble(1))},
                json.getLong("obtained_at_ms"),json.getLong("expires_at_ms"))
            val estimate=RoadRouteEstimate(geometry,json.getLong("distance_metres"),json.getLong("duration_seconds"))
            if(session()===active&&RoadEstimatePolicy.validEstimate(estimate,clock()))estimate else null
        }catch(e:kotlinx.coroutines.CancellationException){throw e}
        catch(_:Exception){null}
        finally{conn.disconnect()}
    }
}
