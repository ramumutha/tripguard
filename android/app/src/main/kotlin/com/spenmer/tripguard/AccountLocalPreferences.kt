package com.spenmer.tripguard
import android.content.Context
import com.spenmer.tripguard.domain.AccountSyncPolicy
import com.spenmer.tripguard.domain.VehicleReminderPolicy

/** Owner-local preferences; never a paid entitlement or a server sync receipt. */
internal class AccountLocalPreferences(context:Context){
    private val prefs=context.getSharedPreferences("verified-account-preferences",Context.MODE_PRIVATE)
    private fun prefix(owner:String):String{require(AccountSyncPolicy.validId(owner));return owner+":"}
    fun advance(owner:String)=prefs.getInt(prefix(owner)+"advance",5).takeIf{it in listOf(3,5,10)}?:5
    fun setAdvance(owner:String,km:Int):Boolean{require(km in listOf(3,5,10));return prefs.edit().putInt(prefix(owner)+"advance",km).commit()}
    fun ai(owner:String)=prefs.getBoolean(prefix(owner)+"ai",false)
    fun setAi(owner:String,value:Boolean)=prefs.edit().putBoolean(prefix(owner)+"ai",value).commit()
    fun service(owner:String,vehicle:String):String{require(AccountSyncPolicy.validId(vehicle));return prefs.getString(prefix(owner)+"service:"+vehicle,"").orEmpty()}
    fun setService(owner:String,vehicle:String,date:String):Boolean{
        require(AccountSyncPolicy.validId(vehicle)&&VehicleReminderPolicy.validDate(date))
        val key=prefix(owner)+"service:"+vehicle
        return if(date.isBlank())prefs.edit().remove(key).commit() else prefs.edit().putString(key,date).commit()
    }
    fun clear(owner:String):Boolean{
        val prefix=prefix(owner)
        val edit=prefs.edit()
        prefs.all.keys.filter{it.startsWith(prefix)}.forEach{edit.remove(it)}
        return edit.commit()
    }
}
