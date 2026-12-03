package com.spenmer.tripguard

import android.content.Context
import android.util.Base64
import java.security.SecureRandom

/** Separate wrapped random database passphrase; never regenerate when an encrypted file exists. */
internal class LocalDatabaseKey(context:Context,private val name:String="tripguard-db-key-v1"){
    private val prefs=context.getSharedPreferences(name,Context.MODE_PRIVATE)
    private val cipher=AccountPayloadCipher("tripguard.local.database.wrap.v1")
    fun loadOrCreate(existingEncrypted:Boolean):ByteArray=synchronized(lock){
        val stored=prefs.getString("wrapped",null)
        if(stored!=null){
            val decoded=Base64.decode(cipher.open(stored,"database-key:"+name),Base64.NO_WRAP)
            check(decoded.size==32){"Invalid database key"}
            return@synchronized decoded
        }
        check(!existingEncrypted){"Database key unavailable"}
        val bytes=ByteArray(32).also{SecureRandom().nextBytes(it)}
        try{
            val wrapped=cipher.seal(Base64.encodeToString(bytes,Base64.NO_WRAP),"database-key:"+name)
            check(prefs.edit().putString("wrapped",wrapped).commit()){"Database key could not be stored"}
            bytes
        }catch(e:Exception){bytes.fill(0);throw e}
    }
    companion object{private val lock=Any()}
}
