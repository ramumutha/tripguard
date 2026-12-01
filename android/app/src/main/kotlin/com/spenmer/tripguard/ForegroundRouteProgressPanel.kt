package com.spenmer.tripguard

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Looper
import android.os.SystemClock
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.spenmer.tripguard.domain.*
import kotlinx.coroutines.delay
import java.util.Locale

@SuppressLint("MissingPermission")
@Composable
internal fun ForegroundRouteProgressPanel(estimate:RoadRouteEstimate,advanceKm:Int,clock:()->Long={System.currentTimeMillis()}){
    val context=LocalContext.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val manager=context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    var enabled by remember(estimate){mutableStateOf(false)}
    var voice by remember(estimate){mutableStateOf(false)}
    var ready by remember{mutableStateOf(false)}
    var engine by remember{mutableStateOf<TextToSpeech?>(null)}
    var status by remember(estimate){mutableStateOf("Route progress not started.")}
    var match by remember(estimate){mutableStateOf<RouteMatch?>(null)}
    var lastFix by remember(estimate){mutableLongStateOf(0)}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){result->
        if(result[Manifest.permission.ACCESS_FINE_LOCATION]==true&&lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))enabled=true
        else status="Precise location unavailable."
    }
    DisposableEffect(context,lifecycle){
        var active=true
        val tts=TextToSpeech(context.applicationContext){code->if(active)ready=code==TextToSpeech.SUCCESS}
        engine=tts
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_STOP){enabled=false;voice=false;match=null;tts.stop()}}
        lifecycle.addObserver(observer)
        onDispose{active=false;lifecycle.removeObserver(observer);tts.stop();tts.shutdown()}
    }
    LaunchedEffect(enabled,estimate){
        while(enabled){
            if(!RoadEstimatePolicy.validEstimate(estimate,clock())){enabled=false;match=null;status="Route expired. Calculate again.";break}
            if(lastFix>0&&SystemClock.elapsedRealtime()-lastFix>10000){match=null;status="Fresh GPS fix unavailable."}
            delay(1000)
        }
    }
    DisposableEffect(enabled,estimate,advanceKm,lifecycle){
        val session=ForegroundProgressSession(estimate.geometry,advanceKm)
        var active=true
        var registered=false
        var previousState:RouteMatchState?=null
        fun speak(text:String){
            if(!voice||!ready)return
            val tts=engine?:return
            try{
                val local=tts.voices.orEmpty().firstOrNull{!it.isNetworkConnectionRequired&&it.locale.language=="en"&&!it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)}
                if(local!=null&&tts.setVoice(local)==TextToSpeech.SUCCESS)tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,"tripguard-route-progress")
            }catch(_:Exception){/* Visual status remains available. */}
        }
        val listener=object:LocationListener{
            override fun onLocationChanged(location:Location){
                if(!active||!enabled||!lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))return
                val now=SystemClock.elapsedRealtime()
                val fix=GeoFix(location.latitude,location.longitude,if(location.hasAccuracy())location.accuracy.toDouble() else Double.NaN,location.elapsedRealtimeNanos/1000000)
                val update=session.update(fix,now,clock())
                lastFix=fix.elapsedMs
                match=update.match.takeIf{it.state==RouteMatchState.MATCHED}
                status=when(update.match.state){
                    RouteMatchState.MATCHED->if(update.advancing)"Forward progress observed." else "Route matched; forward progress not confirmed."
                    RouteMatchState.OFF_ROUTE->"Location outside route corridor. Review when parked."
                    RouteMatchState.AMBIGUOUS->"Route match ambiguous. Progress unavailable."
                    RouteMatchState.UNAVAILABLE->"Route or location unavailable."
                }
                if(update.match.state==RouteMatchState.OFF_ROUTE&&previousState==RouteMatchState.MATCHED)speak("Route match lost. Review directions when safely parked.")
                previousState=update.match.state
            }
            override fun onProviderDisabled(provider:String){match=null;status="GPS disabled.";enabled=false}
        }
        if(enabled){
            try{
                if(!manager.isProviderEnabled(LocationManager.GPS_PROVIDER)){enabled=false;status="GPS disabled."}
                else{manager.requestLocationUpdates(LocationManager.GPS_PROVIDER,2000L,5f,listener,Looper.getMainLooper());registered=true;status="Waiting for a foreground GPS fix."}
            }catch(_:Exception){enabled=false;status="Location unavailable."}
        }
        onDispose{active=false;if(registered)manager.removeUpdates(listener);engine?.stop()}
    }
    OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Text("Foreground route progress",style=MaterialTheme.typography.titleMedium)
        Text("Enable while parked. Approximate position along route geometry only; not turn-by-turn navigation. No coordinates stored or shared by this panel.")
        Row{Checkbox(voice,{voice=it});Text("Local voice for route match loss",Modifier.padding(top=12.dp))}
        if(voice&&!ready)Text("Voice engine not ready; visual guidance remains available.")
        Button(onClick={
            if(enabled){enabled=false;match=null;status="Route progress stopped."}
            else if(!RoadEstimatePolicy.validEstimate(estimate,clock()))status="Route expired. Calculate again."
            else if(ContextCompat.checkSelfPermission(context,Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)enabled=true
            else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION))
        }){Text(if(enabled)"Stop route progress" else "Start route progress")}
        Text(status)
        match?.remainingMetres?.let{Text(String.format(Locale.US,"Approximate route geometry remaining: %.1f km",it/1000))}
        Text("Automatic stop advisories unavailable without qualified route-linked stops.",style=MaterialTheme.typography.bodySmall)
    }}
}
