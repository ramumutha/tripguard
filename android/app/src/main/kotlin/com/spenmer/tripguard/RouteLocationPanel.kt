package com.spenmer.tripguard

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.CancellationSignal
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.spenmer.tripguard.domain.*
import kotlinx.coroutines.delay

@SuppressLint("MissingPermission")
@Composable
internal fun RouteLocationPanel(busy:Boolean,request:(RouteFacility,GeoFix)->Unit){
    val context=LocalContext.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    val manager=context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
    var fix by remember{mutableStateOf<GeoFix?>(null)}
    var status by remember{mutableStateOf("Location not requested.")}
    var pending by remember{mutableStateOf(false)}
    var generation by remember{mutableIntStateOf(0)}
    var now by remember{mutableLongStateOf(SystemClock.elapsedRealtime())}
    LaunchedEffect(Unit){while(true){now=SystemClock.elapsedRealtime();delay(1000)}}
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()){result->
        if(result[Manifest.permission.ACCESS_FINE_LOCATION]==true)generation++ else status="Precise location unavailable. Use named-area search instead."
    }
    DisposableEffect(generation,lifecycle){
        val signal=CancellationSignal()
        var valid=true
        val observer=LifecycleEventObserver{_,event->
            if(event==Lifecycle.Event.ON_STOP){valid=false;signal.cancel();fix=null;pending=false;status="Location cleared when leaving the app."}
        }
        lifecycle.addObserver(observer)
        if(generation>0){
            fix=null
            try{
                if(!manager.isProviderEnabled(LocationManager.GPS_PROVIDER)){status="GPS disabled. Use named-area search.";pending=false}
                else{
                    pending=true;status="Requesting a foreground GPS fix."
                    LocationManagerCompat.getCurrentLocation(manager,LocationManager.GPS_PROVIDER,signal,ContextCompat.getMainExecutor(context)){location->
                        if(valid){
                            pending=false;now=SystemClock.elapsedRealtime()
                            fix=location?.let{GeoFix(it.latitude,it.longitude,if(it.hasAccuracy())it.accuracy.toDouble() else Double.NaN,it.elapsedRealtimeNanos/1_000_000)}
                            status=if(fix==null)"No GPS fix received." else "Location obtained locally. Nothing shared."
                        }
                    }
                }
            }catch(_:Exception){pending=false;status="GPS unavailable. Use named-area search."}
        }
        onDispose{valid=false;signal.cancel();lifecycle.removeObserver(observer)}
    }
    LaunchedEffect(generation,pending){
        if(pending){delay(30_000);if(pending){generation=0;pending=false;fix=null;status="GPS request timed out. Use named-area search."}}
    }
    val current=fix
    val usable=current!=null&&NavigationFixPolicy.usable(current,now)
    OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("Facilities near me",style=MaterialTheme.typography.titleMedium)
        Text("While parked, optionally request GPS. A fresh fix within 100 m estimated accuracy is needed. No background tracking.")
        Text(status)
        Button(onClick={
            if(ContextCompat.checkSelfPermission(context,Manifest.permission.ACCESS_FINE_LOCATION)==PackageManager.PERMISSION_GRANTED)generation++
            else permission.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION,Manifest.permission.ACCESS_COARSE_LOCATION))
        },enabled=!pending&&!busy){Text("Get current location")}
        if(current!=null)Text(if(usable)"Fresh location available · estimated accuracy "+current.accuracyMetres.toInt()+" m" else "Location stale or insufficiently accurate. Request again.")
        if(usable&&current!=null)RouteFacility.entries.forEach{category->
            TextButton(onClick={if(NavigationFixPolicy.usable(current,SystemClock.elapsedRealtime()))request(category,current)},enabled=!busy){Text("Find "+category.label.lowercase())}
        }
    }}
}
