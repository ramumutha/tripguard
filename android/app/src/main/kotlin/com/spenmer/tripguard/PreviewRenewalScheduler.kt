package com.spenmer.tripguard

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.spenmer.tripguard.domain.*
import java.time.LocalDate
import java.time.ZonedDateTime
import org.json.JSONObject

/** Opt-in preview reminders. No personal data appears in notification content. */
internal class PreviewRenewalScheduler(private val context:Context){
    private val prefs=context.getSharedPreferences("preview-renewal-schedule",Context.MODE_PRIVATE)
    private val alarms=context.getSystemService(AlarmManager::class.java)
    private val notifications=context.getSystemService(NotificationManager::class.java)
    fun enabled()=prefs.getBoolean("enabled",false)
    fun permitted()=notifications.areNotificationsEnabled()&&(Build.VERSION.SDK_INT<33||ContextCompat.checkSelfPermission(context,Manifest.permission.POST_NOTIFICATIONS)==PackageManager.PERMISSION_GRANTED)
    private fun pending()=PendingIntent.getBroadcast(context,7231,Intent(context,PreviewRenewalReceiver::class.java).setAction("com.spenmer.tripguard.RENEWAL_REVIEW"),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    fun enable(value:Boolean){
        prefs.edit().putBoolean("enabled",value).commit()
        if(value&&permitted())deliver() else cancel()
    }
    fun update(vehicles:List<VehicleRow>){
        val dates=JSONObject()
        vehicles.forEach{v->
            dates.put(v.id+":insurance",v.insuranceExpiry)
            dates.put(v.id+":puc",v.pucExpiry)
            dates.put(v.id+":fitness",v.fitnessExpiry)
            dates.put(v.id+":service",PreviewServiceDates(context).get(v.id))
        }
        replaceDates(dates)
        if(enabled()&&permitted())schedule()
    }
    fun updateService(id:String,date:String){
        val dates=JSONObject(prefs.getString("dates","{}")?:"{}")
        dates.put(id+":service",date)
        replaceDates(dates)
        if(enabled()&&permitted())schedule()
    }
    fun removeVehicle(id:String){
        val dates=JSONObject(prefs.getString("dates","{}")?:"{}")
        dates.keys().asSequence().filter{it.startsWith(id+":")}.toList().forEach{dates.remove(it)}
        replaceDates(dates)
        notifications.cancel(7231)
    }
    private fun replaceDates(dates:JSONObject){
        val old=JSONObject(prefs.getString("dates","{}")?:"{}")
        val delivered=JSONObject(prefs.getString("delivered","{}")?:"{}")
        delivered.keys().asSequence().toList().forEach{key->if(!dates.has(key)||old.optString(key)!=dates.optString(key))delivered.remove(key)}
        check(prefs.edit().putString("dates",dates.toString()).putString("delivered",delivered.toString()).commit())
    }
    fun clear(){cancel();prefs.edit().clear().commit()}
    private fun cancel(){alarms.cancel(pending());notifications.cancel(7231)}
    fun schedule(){
        if(!enabled()||!permitted())return
        val next=ReminderSchedule.next(ZonedDateTime.now())
        alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP,next.toInstant().toEpochMilli(),pending())
    }
    fun due(today:LocalDate):Map<String,String>{
        val dates=JSONObject(prefs.getString("dates","{}")?:"{}")
        val delivered=JSONObject(prefs.getString("delivered","{}")?:"{}")
        return dates.keys().asSequence().mapNotNull{key->
            val stage=RenewalNotificationPolicy.key(dates.optString(key),today)
            if(stage==null||delivered.optString(key)==stage)null else key to stage
        }.toMap()
    }
    @android.annotation.SuppressLint("MissingPermission")
    fun deliver(){
        if(!enabled()||!permitted())return
        val due=due(LocalDate.now())
        if(due.isNotEmpty()){
            notifications.createNotificationChannel(NotificationChannel("vehicle-renewals","Vehicle renewal reminders",NotificationManager.IMPORTANCE_DEFAULT))
            val open=PendingIntent.getActivity(context,7232,Intent(context,MainActivity::class.java),PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            val message=Notification.Builder(context,"vehicle-renewals").setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("TripGuard vehicle reminder").setContentText("Review your saved maintenance and renewal dates.")
                .setVisibility(Notification.VISIBILITY_PRIVATE).setContentIntent(open).setAutoCancel(true).build()
            notifications.notify(7231,message)
            val delivered=JSONObject(prefs.getString("delivered","{}")?:"{}")
            due.forEach{(key,value)->delivered.put(key,value)}
            prefs.edit().putString("delivered",delivered.toString()).commit()
        }
        schedule()
    }
}
class PreviewRenewalReceiver:BroadcastReceiver(){
    override fun onReceive(context:Context,intent:Intent){
        if(intent.action=="com.spenmer.tripguard.RENEWAL_REVIEW")runCatching{PreviewRenewalScheduler(context).deliver()}
        else if(intent.action in setOf(Intent.ACTION_BOOT_COMPLETED,Intent.ACTION_TIME_CHANGED,Intent.ACTION_TIMEZONE_CHANGED,Intent.ACTION_MY_PACKAGE_REPLACED))runCatching{PreviewRenewalScheduler(context).schedule()}
    }
}

@Composable
internal fun RenewalNotificationSettings(vehicles:List<VehicleRow>){
    val context=LocalContext.current
    val scheduler=remember(context){PreviewRenewalScheduler(context)}
    var enabled by remember{mutableStateOf(scheduler.enabled()&&scheduler.permitted())}
    val request=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->
        enabled=granted&&scheduler.permitted()
        scheduler.update(vehicles);scheduler.enable(enabled)
    }
    Text("Vehicle renewal notifications",style=MaterialTheme.typography.titleMedium)
    Row{Switch(checked=enabled,onCheckedChange={value->
        if(!value){scheduler.enable(false);enabled=false}
        else if(Build.VERSION.SDK_INT>=33&&!scheduler.permitted())request.launch(Manifest.permission.POST_NOTIFICATIONS)
        else{enabled=scheduler.permitted();scheduler.update(vehicles);scheduler.enable(enabled)}
    });Text("Enable reminders",Modifier.padding(start=12.dp,top=12.dp))}
    Text("On-device reminders. Daily approximate scheduling, subject to Android notification permission and battery restrictions. No guaranteed delivery.",style=MaterialTheme.typography.bodySmall)
    if(!scheduler.permitted())Text("Notifications are disabled in Android settings.")
}
@Composable
internal fun SubscriptionPreferences(profile:ConsumerProfile,save:(ConsumerProfile)->Unit){
    Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        Text("Subscription and features",style=MaterialTheme.typography.headlineSmall)
        Text("Essential trip preparation and emergency assistance remain available.")
        Text("Advanced AI support",style=MaterialTheme.typography.titleMedium)
        Row{Switch(profile.aiRequested,{save(profile.copy(aiRequested=it))});Text("Request advanced AI support",Modifier.padding(start=12.dp,top=12.dp))}
        Text(if(profile.aiRequested)"Preference saved. Verified entitlement and AI service required." else "Advanced AI preference off.")
        Text("No active paid subscription verified. Billing is not connected. No charges or premium access are initiated by this switch.")
    }
}
