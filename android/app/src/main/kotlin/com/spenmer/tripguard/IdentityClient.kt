package com.spenmer.tripguard

import com.spenmer.tripguard.domain.IdentityTransportPolicy
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import javax.net.ssl.HttpsURLConnection

// No token or proof is persisted, logged, placed in URLs or exposed as a data-class string.
internal class IdentitySession internal constructor(internal val token:String, val expiresAt:Long){
    override fun toString()="IdentitySession(redacted)"
}
internal data class VerifiedProfile(val id:String,val name:String?,val onboardingRequired:Boolean)
internal class IdentityFailure(val status:Int):Exception("Identity request failed: "+status)
internal class IdentityClient(private val base:String,private val clock:()->Long={System.currentTimeMillis()/1000}):AccountGateway{
    init{IdentityTransportPolicy.endpoint(base,"profile")}
    private fun checked(session:IdentitySession):String{
        if(!IdentityTransportPolicy.validSession(session.token,session.expiresAt,clock()))throw IdentityFailure(401)
        return session.token
    }
    private suspend fun request(operation:String,method:String,body:JSONObject?=null,token:String?=null):JSONObject=withContext(Dispatchers.IO){
        val connection=IdentityTransportPolicy.endpoint(base,operation).toURL().openConnection() as HttpsURLConnection
        try{
            connection.instanceFollowRedirects=false
            connection.connectTimeout=8000
            connection.readTimeout=8000
            connection.useCaches=false
            connection.requestMethod=method
            connection.setRequestProperty("Accept","application/json")
            connection.setRequestProperty("Cache-Control","no-store")
            if(token!=null)connection.setRequestProperty("Authorization","Bearer "+token)
            if(body!=null){
                val bytes=body.toString().toByteArray(Charsets.UTF_8)
                connection.doOutput=true
                connection.setRequestProperty("Content-Type","application/json")
                connection.setFixedLengthStreamingMode(bytes.size)
                connection.outputStream.use{it.write(bytes)}
            }
            val status=connection.responseCode
            if(status !in 200..299)throw IdentityFailure(status)
            if(status==204)return@withContext JSONObject()
            val bytes=connection.inputStream.use{stream->
                val out=java.io.ByteArrayOutputStream()
                val buffer=ByteArray(4096)
                while(true){
                    val count=stream.read(buffer)
                    if(count<0)break
                    if(out.size()+count>32768)throw IdentityFailure(502)
                    out.write(buffer,0,count)
                }
                out.toByteArray()
            }
            try{JSONObject(String(bytes,Charsets.UTF_8))}catch(_:org.json.JSONException){throw IdentityFailure(502)}
        }finally{connection.disconnect()}
    }
    override suspend fun exchange(provider:String,proof:String):IdentitySession{
        require(provider in setOf("google","mobile","email","linkedin","facebook"))
        require(proof.isNotBlank()&&proof.length<=8192)
        val result=request("exchange","POST",JSONObject().put("provider",provider).put("proof",proof))
        val token=result.optString("access_token")
        val expires=result.optLong("expires_at",-1)
        if(result.optString("token_type")!="bearer"||!IdentityTransportPolicy.validSession(token,expires,clock()))throw IdentityFailure(502)
        return IdentitySession(token,expires)
    }
    private fun profileFrom(result:JSONObject):VerifiedProfile{
        val id=result.optString("id")
        if(!id.matches(Regex("[a-f0-9]{32}"))||result.opt("onboarding_required") !is Boolean)throw IdentityFailure(502)
        return VerifiedProfile(id,if(result.isNull("name"))null else result.optString("name"),result.getBoolean("onboarding_required"))
    }
    override suspend fun profile(session:IdentitySession):VerifiedProfile=profileFrom(request("profile","GET",token=checked(session)))
    override suspend fun completeProfile(session:IdentitySession,name:String):VerifiedProfile{
        require(name.isNotBlank()&&name.length<=80)
        return profileFrom(request("profile","PUT",JSONObject().put("name",name.trim()).put("consent_version","v1"),checked(session)))
    }
    override suspend fun logout(session:IdentitySession){request("logout","POST",token=checked(session))}
}
