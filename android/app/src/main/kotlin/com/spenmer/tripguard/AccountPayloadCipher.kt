package com.spenmer.tripguard

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Authenticated encryption of account payloads; key remains in Android Keystore. */
internal class AccountPayloadCipher(private val alias:String="tripguard.account.payload.v1"){
    private fun key(create:Boolean):SecretKey=synchronized(lock){
        val ks=KeyStore.getInstance("AndroidKeyStore").apply{load(null)}
        val existing=ks.getKey(alias,null)
        if(existing!=null)return@synchronized existing as SecretKey
        check(create){"Account encryption key unavailable"}
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,"AndroidKeyStore").apply{
            init(KeyGenParameterSpec.Builder(alias,KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256).setRandomizedEncryptionRequired(true).build())
        }.generateKey()
    }
    fun seal(value:String,scope:String):String{
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE,key(true))
        cipher.updateAAD(scope.toByteArray(Charsets.UTF_8))
        val iv=cipher.iv
        check(iv.size==12)
        return "gcm1:"+Base64.encodeToString(iv+cipher.doFinal(value.toByteArray(Charsets.UTF_8)),Base64.NO_WRAP)
    }
    fun open(value:String,scope:String):String{
        require(value.startsWith("gcm1:"))
        val bytes=Base64.decode(value.removePrefix("gcm1:"),Base64.NO_WRAP)
        require(bytes.size>=28)
        val cipher=Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE,key(false),GCMParameterSpec(128,bytes.copyOfRange(0,12)))
        cipher.updateAAD(scope.toByteArray(Charsets.UTF_8))
        return String(cipher.doFinal(bytes.copyOfRange(12,bytes.size)),Charsets.UTF_8)
    }
    companion object{private val lock=Any()}
}
