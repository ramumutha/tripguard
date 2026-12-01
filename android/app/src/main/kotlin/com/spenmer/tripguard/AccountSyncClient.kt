package com.spenmer.tripguard

import com.spenmer.tripguard.domain.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URI
import javax.net.ssl.HttpsURLConnection

internal class AccountSyncClient(private val base:String,private val clock:()->Long={System.currentTimeMillis()/1000}):SyncGateway{
    private val origin=IdentityTransportPolicy.endpoint(base,"profile")
    private suspend fun call(path:String,query:String?,method:String,session:IdentitySession,payload:String?=null,key:String?=null):Pair<Int, JSONObject?> = withContext(Dispatchers.IO){
        if(!IdentityTransportPolicy.validSession(session.token,session.expiresAt,clock()))throw IdentityFailure(401)
        val url=URI("https",null,origin.host,origin.port,path,query,null).toURL()
        val conn=url.openConnection() as HttpsURLConnection
        try{
            conn.instanceFollowRedirects=false;conn.connectTimeout=8000;conn.readTimeout=8000;conn.useCaches=false
            conn.requestMethod=method
            conn.setRequestProperty("Authorization","Bearer "+session.token)
            conn.setRequestProperty("Accept","application/json")
            conn.setRequestProperty("Cache-Control","no-store")
            if(key!=null)conn.setRequestProperty("Idempotency-Key",key)
            if(payload!=null){
                val bytes=payload.toByteArray(Charsets.UTF_8)
                conn.doOutput=true;conn.setRequestProperty("Content-Type","application/json")
                conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use{it.write(bytes)}
            }
            val status=conn.responseCode
            if(status !in 200..299)return@withContext Pair(status,null)
            val bytes=conn.inputStream.use{stream->
                val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(4096)
                while(true){val n=stream.read(buffer);if(n<0)break;if(out.size()+n>1048576)throw IdentityFailure(502);out.write(buffer,0,n)}
                out.toByteArray()
            }
            Pair(status,JSONObject(String(bytes,Charsets.UTF_8)))
        }finally{conn.disconnect()}
    }
    private suspend fun create(session:IdentitySession,item:AccountSyncStore.Pending):QueueDecision{
        require(AccountSyncPolicy.validKey(item.key)&&item.state=="PENDING")
        val path=if(item.kind==SyncKind.VEHICLE)"/api/v2/vehicles" else "/api/v2/trips"
        val (status,result)=call(path,null,"POST",session,item.payload,item.key)
        if(status in 200..299&&(!AccountSyncPolicy.validId(result?.optString("id").orEmpty())||result?.optInt("version")!=1))return QueueDecision.RETRY
        return AccountSyncPolicy.decision(status)
    }
    override suspend fun send(session:IdentitySession,item:AccountSyncStore.Pending):QueueDecision{
        if(item.action=="CREATE")return create(session,item)
        val id=checkNotNull(item.recordId)
        val version=checkNotNull(item.expectedVersion)
        require(AccountSyncPolicy.validId(id)&&version in 1..2147483646&&item.state=="PENDING")
        val path=(if(item.kind==SyncKind.VEHICLE)"/api/v2/vehicles/" else "/api/v2/trips/")+id
        val value=JSONObject(item.payload)
        val (status,result)=when(item.action){
            "UPDATE"->call(path,null,"PUT",session,JSONObject().put("expected_version",version).put("value",value).toString())
            "DELETE"->call(path,"expected_version="+version,"DELETE",session)
            "TRANSITION"->call(path+"/transition",null,"POST",session,JSONObject().put("expected_version",version).put("state",value.getString("state")).toString())
            else->error("Unknown operation")
        }
        if(status in 200..299&&(result?.optString("id")!=id||result.optInt("version")!=version+1))return QueueDecision.CONFLICT
        return AccountSyncPolicy.decision(status)
    }
    internal data class Page(val next:Long,val changes:List<SyncChange>,val more:Boolean)
    override suspend fun page(session:IdentitySession,after:Long):Page{
        require(after>=0)
        val (status,result)=call("/api/v2/sync/changes","after="+after+"&limit=50","GET",session)
        if(status!=200||result==null)throw IdentityFailure(status)
        val array=result.getJSONArray("items")
        require(array.length()<=50)
        val changes=(0 until array.length()).map{i->
            val row=array.getJSONObject(i)
            SyncChange(row.getLong("cursor"),SyncKind.valueOf(row.getString("kind").uppercase(java.util.Locale.ROOT)),row.getString("id"),row.getInt("version"),SyncOperation.valueOf(row.getString("operation")),row.getJSONObject("value").toString())
        }
        val next=result.getLong("next_cursor")
        require(AccountSyncPolicy.validPage(after,next,changes))
        val more=result.getBoolean("has_more")
        require(!more||changes.isNotEmpty())
        return Page(next,changes,more)
    }
}
