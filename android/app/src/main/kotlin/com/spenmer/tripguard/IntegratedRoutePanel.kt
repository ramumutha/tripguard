package com.spenmer.tripguard

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.spenmer.tripguard.domain.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay

@Composable
internal fun IntegratedRoutePanel(request:RoadRouteRequest,gateway:RoadEstimateGateway?,busy:Boolean,clock:()->Long={System.currentTimeMillis()}){
    val scope=rememberCoroutineScope()
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var result by remember(request,gateway){mutableStateOf<RoadRouteEstimate?>(null)}
    var notice by remember(request,gateway){mutableStateOf("")}
    var consent by remember(request,gateway){mutableStateOf(false)}
    var job by remember(request,gateway){mutableStateOf<Job?>(null)}
    var loading by remember(request,gateway){mutableStateOf(false)}
    DisposableEffect(request,gateway,lifecycle){
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_STOP){job?.cancel();result=null;consent=false;loading=false}}
        lifecycle.addObserver(observer)
        onDispose{job?.cancel();lifecycle.removeObserver(observer)}
    }
    if(gateway==null){
        Text("In-app road distance and ETA: provider not connected. External Maps can calculate directions; TripGuard has not verified a route.",style=MaterialTheme.typography.bodySmall)
        return
    }
    OutlinedButton(onClick={consent=true},enabled=!busy&&!loading&&RoadEstimatePolicy.validRequest(request),modifier=Modifier.fillMaxWidth()){Text("Calculate road route")}
    if(loading)LinearProgressIndicator(Modifier.fillMaxWidth())
    if(notice.isNotBlank())Text(notice)
    result?.let{RoadEstimatePanel(it,clock);ForegroundRouteProgressPanel(it,5,clock)}
    if(consent)AlertDialog(onDismissRequest={consent=false},title={Text("Share itinerary with map provider?")},text={Text("Your origin, destination and stops will be sent to calculate a road route. No background tracking.")},confirmButton={
        TextButton(onClick={
            consent=false;result=null;notice="";loading=true
            job=scope.launch{
                try{
                    val response=RoadEstimatePolicy.obtain(gateway,request,true,clock)
                    if(lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)){
                        result=response.estimate
                        if(result==null)notice="Road route unavailable. Use external Maps."
                    }
                }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){notice="Road route unavailable. Use external Maps."}finally{loading=false}
            }
        }){Text("Calculate")}},dismissButton={TextButton(onClick={consent=false}){Text("Cancel")}})
}

@Composable
internal fun NearbyResultsPanel(category:RouteFacility,results:FacilityResults,clock:()->Long={System.currentTimeMillis()}){
    var now by remember(results){mutableLongStateOf(clock())}
    LaunchedEffect(results){while(true){now=clock();delay(1000)}}
    if(!FacilityResultPolicy.valid(results,category,5000,now)){Text("Facility results expired. Search again.");return}
    OutlinedCard(Modifier.fillMaxWidth()){
        Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
            Text(category.label,style=MaterialTheme.typography.titleMedium)
            Text("Source: "+results.source)
            Text("Straight-line distances only. Confirm access, hours and availability separately.")
            if(results.items.isEmpty())Text("No results returned by this provider.")
            results.items.sortedBy{it.straightLineMetres}.take(20).forEach{item->
                Text(item.name+" · "+String.format(java.util.Locale.US,"%.1f km",item.straightLineMetres/1000.0))
            }
        }
    }
}
