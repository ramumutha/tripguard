package com.spenmer.tripguard

import android.content.Intent
import androidx.core.net.toUri
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.spenmer.tripguard.domain.*
import kotlinx.coroutines.launch

@Composable
internal fun RouteExperience(origin:String,destination:String,stopsText:String,preference:String,distance:String,advanceKm:Int,busy:Boolean,events:List<TripEventRow>,saveStop:(OfflineStop,()->Unit)->Unit,tripId:String,vehicleId:String,samples:List<TelemetryRow>,readObd:()->Unit,history:()->Unit,sos:()->Unit,record:(String,String,()->Unit)->Unit){
    val context=LocalContext.current
    val roadGateway=LocalRoadEstimateGateway.current
    val facilityGateway=LocalFacilityGateway.current
    val scope=rememberCoroutineScope()
    var facilityResult by remember(tripId,facilityGateway){mutableStateOf<FacilityResults?>(null)}
    var facilityCategory by remember(tripId,facilityGateway){mutableStateOf<RouteFacility?>(null)}
    var facilityConsent by remember(tripId,facilityGateway){mutableStateOf<Pair<RouteFacility,GeoFix>?>(null)}
    var facilityJob by remember(tripId,facilityGateway){mutableStateOf<kotlinx.coroutines.Job?>(null)}
    var facilityLoading by remember(tripId,facilityGateway){mutableStateOf(false)}
    val stops=RouteLinks.stops(stopsText)
    var section by rememberSaveable{mutableStateOf("Route")}
    var area by rememberSaveable{mutableStateOf(destination)}
    var progress by rememberSaveable{mutableStateOf("")}
    var stopDistance by rememberSaveable{mutableStateOf("")}
    var notice by remember{mutableStateOf("")}
    var pendingUrl by remember{mutableStateOf<String?>(null)}
    var pendingFix by remember{mutableStateOf<GeoFix?>(null)}
    val lifecycle=androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle,tripId,facilityGateway){val observer=androidx.lifecycle.LifecycleEventObserver{_,event->if(event==androidx.lifecycle.Lifecycle.Event.ON_STOP){pendingUrl=null;pendingFix=null;facilityConsent=null;facilityJob?.cancel();facilityResult=null;facilityLoading=false}};lifecycle.addObserver(observer);onDispose{facilityJob?.cancel();lifecycle.removeObserver(observer)}}
    var pendingKind by remember{mutableStateOf("")}
    var pendingDetail by remember{mutableStateOf("")}
    val ahead=PlannedDistanceGuidance.aheadKm(progress.toDoubleOrNull()?:Double.NaN,stopDistance.toDoubleOrNull()?:Double.NaN,advanceKm)
    fun request(url:String?,kind:String,detail:String){
        if(url==null){notice="Route or search cannot be opened with these inputs. Review the saved plan.";return}
        pendingFix=null;pendingUrl=url;pendingKind=kind;pendingDetail=detail
    }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        item{Text("Route and stops",style=MaterialTheme.typography.headlineSmall);Text("Prepare while parked. External navigation is separate from TripGuard.")}
        item{Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){listOf("Route","Stops","Vehicle").forEach{label->FilterChip(selected=section==label,onClick={section=label},label={Text(label)},modifier=Modifier.weight(1f))}}}
        if(section=="Route")item{OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(origin.ifBlank{"Origin unavailable"},style=MaterialTheme.typography.titleMedium)
            stops.forEach{Text("Stop: "+it)}
            Text(destination,style=MaterialTheme.typography.titleLarge)
            if(distance.isNotBlank())Text("User-estimated distance: "+distance+" km")
            Text("Route preference: "+preference)
            IntegratedRoutePanel(RoadRouteRequest(origin,destination,stops,preference=="Avoid tolls"),roadGateway,busy)
            if(preference=="Prefer highways")Text("Highway preference is not automatically applied in the external map.")
            if(stops.size>3)Text("External handoff supports up to three intermediate stops. Your saved plan is retained.")
            Button(onClick={request(GoogleMapHandoff.directions(origin,destination,stops,preference=="Avoid tolls"),"MAP_HANDOFF_REQUESTED","User requested external directions for saved itinerary. Route, navigation and arrival not verified.")},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Open directions in Maps")}
        }}}
        if(section=="Vehicle")item{JourneyDiagnosticPanel(tripId,vehicleId,events,samples,busy,readObd,history,{request(GoogleMapHandoff.area(RouteFacility.GARAGE,area),"FACILITY_SEARCH_REQUESTED","User requested garage area search from diagnostic review. No facility result verified.")},sos)}
        if(section=="Stops"){
        item{Text("Facilities near a planned area",style=MaterialTheme.typography.titleLarge);Text("Search around a named area, not verified places along the route. Opening hours, distance and availability must be checked in Maps.")}
        item{OutlinedTextField(area,{area=it.take(120)},label={Text("Town or planned stop")},singleLine=true,modifier=Modifier.fillMaxWidth())}
        items(RouteFacility.entries){category->OutlinedButton(onClick={request(GoogleMapHandoff.area(category,area),"FACILITY_SEARCH_REQUESTED","User requested external area search: "+category.label+". No facility result verified.")},enabled=area.isNotBlank()&&!busy,modifier=Modifier.fillMaxWidth()){Text(category.label)}}
        item{RouteLocationPanel(busy||facilityLoading){category,fix->
            if(facilityGateway!=null){facilityConsent=Pair(category,fix)}else{
            request(GoogleMapHandoff.nearby(category,fix,android.os.SystemClock.elapsedRealtime()),"FACILITY_SEARCH_REQUESTED","User requested external current-location facility search: "+category.label+". Coordinates not stored in trip evidence.")
            if(pendingUrl!=null)pendingFix=fix
            }
        }}
        if(facilityGateway!=null){
            if(facilityLoading)item{LinearProgressIndicator(Modifier.fillMaxWidth())}
            val found=facilityResult;val category=facilityCategory
            if(found!=null&&category!=null)item{NearbyResultsPanel(category,found)}
        }
        item{OfflineStopPanel(events,busy,saveStop)}
        }
        if(section=="Route"){
        item{OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Manual advance review",style=MaterialTheme.typography.titleMedium)
            Text("Reminder preference: "+advanceKm+" km. Enter distances from the same itinerary origin while parked. This is not GPS or automatic route guidance.")
            OutlinedTextField(progress,{progress=it.take(12)},label={Text("Estimated progress (km)")},singleLine=true,modifier=Modifier.fillMaxWidth())
            OutlinedTextField(stopDistance,{stopDistance=it.take(12)},label={Text("Planned stop at (km)")},singleLine=true,modifier=Modifier.fillMaxWidth())
            Text(if(ahead!=null)"Estimated stop within your reminder window: "+String.format(java.util.Locale.US,"%.1f",ahead)+" km ahead." else "No advance advisory available for the entered distances.")
            Button(onClick={record("MANUAL_ADVANCE_REVIEW","User-entered progress and stop distance indicate "+String.format(java.util.Locale.US,"%.1f",ahead)+" km ahead; not GPS verified."){notice="Manual review recorded."}},enabled=ahead!=null&&!busy){Text("Record manual review")}
        }}}
        if((context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE)!=0)item{AdvisoryPreviewPanel(advanceKm)}
        item{OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(14.dp)){Text("Offline availability",style=MaterialTheme.typography.titleMedium);Text("Saved itinerary: on device. Map tiles, routing and facility results: not downloaded by TripGuard. Prepare offline maps separately and verify coverage before departure.")}}}
        }
        if(notice.isNotBlank())item{Text(notice)}
    }
    facilityConsent?.let{(category,fix)->AlertDialog(onDismissRequest={facilityConsent=null},title={Text("Share current location?")},text={Text("Your current coordinates will be sent to the map provider to search within 5 km. No background tracking.")},confirmButton={
        TextButton(onClick={
            facilityConsent=null
            val gateway=facilityGateway
            if(gateway==null||!NavigationFixPolicy.usable(fix,android.os.SystemClock.elapsedRealtime()))notice="Location or provider unavailable. Request again."
            else{
                facilityResult=null;facilityCategory=category;facilityLoading=true
                facilityJob=scope.launch{
                    try{
                        val found=gateway.nearby(category,fix,5000)
                        if(lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)){
                            facilityResult=found?.takeIf{FacilityResultPolicy.valid(it,category,5000,System.currentTimeMillis())}
                            if(facilityResult==null)notice="Facility results unavailable. Use external Maps."
                        }
                    }catch(e:kotlinx.coroutines.CancellationException){throw e}catch(_:Exception){notice="Facility results unavailable. Use external Maps."}finally{facilityLoading=false}
                }
            }
        }){Text("Search nearby")}},dismissButton={TextButton(onClick={facilityConsent=null}){Text("Cancel")}})}
    pendingUrl?.let{url->AlertDialog(onDismissRequest={pendingUrl=null},title={Text("Open external Maps?")},text={Text("The route, area or current GPS coordinates you selected will be shared with the external map service. TripGuard cannot verify results or offline coverage.")},confirmButton={TextButton(onClick={
        val kind=pendingKind;val detail=pendingDetail;val fix=pendingFix;pendingUrl=null;pendingFix=null
        if(fix!=null&&!NavigationFixPolicy.usable(fix,android.os.SystemClock.elapsedRealtime()))notice="Location expired. Request again."
        else record(kind,detail){if(!lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED))notice="Map handoff cancelled when app left foreground." else if(fix!=null&&!NavigationFixPolicy.usable(fix,android.os.SystemClock.elapsedRealtime()))notice="Location expired. Request again." else try{context.startActivity(Intent(Intent.ACTION_VIEW,url.toUri()))}catch(_:Exception){notice="No available map or browser handler."}}
    },enabled=!busy){Text("Continue")}},dismissButton={TextButton(onClick={pendingUrl=null}){Text("Cancel")}})}
}
