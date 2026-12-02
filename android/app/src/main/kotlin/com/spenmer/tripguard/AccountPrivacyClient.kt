package com.spenmer.tripguard
import com.spenmer.tripguard.domain.IdentityTransportPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.URI
import javax.net.ssl.HttpsURLConnection

internal interface AccountPrivacyGateway{
    suspend fun export(session:IdentitySession):String
    suspend fun erase(session:IdentitySession)
}
internal class AccountPrivacyClient(base:String,private val clock:()->Long={System.currentTimeMillis()/1000}):AccountPrivacyGateway{
    private val origin=IdentityTransportPolicy.endpoint(base,"profile")
    private suspend fun call(session:IdentitySession,erase:Boolean):String=withContext(Dispatchers.IO){
        if(!IdentityTransportPolicy.validSession(session.token,session.expiresAt,clock()))throw IdentityFailure(401)
        val path=if(erase)"/api/v2/privacy/erase" else "/api/v2/privacy/export"
        val conn=URI("https",null,origin.host,origin.port,path,null,null).toURL().openConnection() as HttpsURLConnection
        try{
            conn.instanceFollowRedirects=false;conn.connectTimeout=8000;conn.readTimeout=8000;conn.useCaches=false
            conn.requestMethod=if(erase)"POST" else "GET"
            conn.setRequestProperty("Authorization","Bearer "+session.token)
            conn.setRequestProperty("Cache-Control","no-store")
            conn.setRequestProperty("Accept","application/json")
            if(erase){
                val bytes=JSONObject().put("confirmation","DELETE MY ACCOUNT").toString().toByteArray(Charsets.UTF_8)
                conn.doOutput=true;conn.setRequestProperty("Content-Type","application/json");conn.setFixedLengthStreamingMode(bytes.size)
                conn.outputStream.use{it.write(bytes)}
            }
            val code=conn.responseCode
            if(code!=(if(erase)204 else 200))throw IdentityFailure(code)
            if(erase)return@withContext ""
            conn.inputStream.use{stream->
                val out=java.io.ByteArrayOutputStream();val buffer=ByteArray(4096)
                while(true){val n=stream.read(buffer);if(n<0)break;if(out.size()+n>8*1024*1024)throw IdentityFailure(502);out.write(buffer,0,n)}
                out.toString("UTF-8")
            }
        }finally{conn.disconnect()}
    }
    override suspend fun export(session:IdentitySession)=call(session,false)
    override suspend fun erase(session:IdentitySession){call(session,true)}
}
