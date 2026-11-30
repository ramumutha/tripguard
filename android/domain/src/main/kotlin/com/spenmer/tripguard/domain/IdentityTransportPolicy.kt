package com.spenmer.tripguard.domain

import java.net.URI

object IdentityTransportPolicy {
    fun endpoint(base: String, operation: String): URI {
        require(operation in setOf("exchange","profile","logout"))
        val uri=URI(base)
        require(uri.scheme=="https" && !uri.host.isNullOrBlank())
        require(uri.userInfo==null && uri.query==null && uri.fragment==null)
        require(uri.path.isNullOrEmpty() || uri.path=="/")
        require(uri.port==-1 || uri.port==443)
        return URI("https",null,uri.host,uri.port,"/api/v2/identity/"+operation,null,null)
    }
    fun validSession(token:String,expiresAt:Long,now:Long):Boolean =
        token.matches(Regex("[A-Za-z0-9_-]{32,128}")) &&
            now>=0 && expiresAt>now && expiresAt-now<=900
}
