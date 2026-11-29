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

@Composable
internal fun RouteExperience(origin:String,destination:String,stopsText:String,preference:String,distance:String,advanceKm:Int,busy:Boolean,record:(String,String,()->Unit)->Unit){
    val context=LocalContext.current
    val stops=RouteLinks.stops(stopsText)
    var area by rememberSaveable{mutableStateOf(destination)}
    var progress by rememberSaveable{mutableStateOf("")}
    var stopDistance by rememberSaveable{mutableStateOf("")}
    var notice by remember{mutableStateOf("")}
    var pendingUrl by remember{mutableStateOf<String?>(null)}
    var pendingKind by remember{mutableStateOf("")}
    var pendingDetail by remember{mutableStateOf("")}
    val ahead=PlannedDistanceGuidance.aheadKm(progress.toDoubleOrNull()?:Double.NaN,stopDistance.toDoubleOrNull()?:Double.NaN,advanceKm)
    fun request(url:String?,kind:String,detail:String){
        if(url==null){notice="Route or search cannot be opened with these inputs. Review the saved plan.";return}
        pendingUrl=url;pendingKind=kind;pendingDetail=detail
    }
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        item{Text("Route and stops",style=MaterialTheme.typography.headlineSmall);Text("Prepare while parked. External navigation is separate from TripGuard.")}
        item{OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text(origin.ifBlank{"Origin unavailable"},style=MaterialTheme.typography.titleMedium)
            stops.forEach{Text("Stop: "+it)}
            Text(destination,style=MaterialTheme.typography.titleLarge)
            if(distance.isNotBlank())Text("User-estimated distance: "+distance+" km")
            Text("Route preference: "+preference)
            if(preference=="Prefer highways")Text("Highway preference is not automatically applied in the external map.")
            if(stops.size>3)Text("External handoff supports up to three intermediate stops. Your saved plan is retained.")
            Button(onClick={request(RouteLinks.directions(origin,destination,stops,preference=="Avoid tolls"),"MAP_HANDOFF_REQUESTED","User requested external directions for saved itinerary. Route, navigation and arrival not verified.")},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Open directions in Maps")}
        }}}
        item{Text("Facilities near a planned area",style=MaterialTheme.typography.titleLarge);Text("Search around a named area, not verified places along the route. Opening hours, distance and availability must be checked in Maps.")}
        item{OutlinedTextField(area,{area=it.take(120)},label={Text("Town or planned stop")},singleLine=true,modifier=Modifier.fillMaxWidth())}
        items(RouteFacility.entries){category->OutlinedButton(onClick={request(RouteLinks.facility(category,area),"FACILITY_SEARCH_REQUESTED","User requested external area search: "+category.label+". No facility result verified.")},enabled=area.isNotBlank()&&!busy,modifier=Modifier.fillMaxWidth()){Text(category.label)}}
        item{OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
            Text("Manual advance review",style=MaterialTheme.typography.titleMedium)
            Text("Reminder preference: "+advanceKm+" km. Enter distances from the same itinerary origin while parked. This is not GPS or automatic route guidance.")
            OutlinedTextField(progress,{progress=it.take(12)},label={Text("Estimated progress (km)")},singleLine=true,modifier=Modifier.fillMaxWidth())
            OutlinedTextField(stopDistance,{stopDistance=it.take(12)},label={Text("Planned stop at (km)")},singleLine=true,modifier=Modifier.fillMaxWidth())
            Text(if(ahead!=null)"Estimated stop within your reminder window: "+String.format(java.util.Locale.US,"%.1f",ahead)+" km ahead." else "No advance advisory available for the entered distances.")
            Button(onClick={record("MANUAL_ADVANCE_REVIEW","User-entered progress and stop distance indicate "+String.format(java.util.Locale.US,"%.1f",ahead)+" km ahead; not GPS verified."){notice="Manual review recorded."}},enabled=ahead!=null&&!busy){Text("Record manual review")}
        }}}
        item{OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(14.dp)){Text("Offline availability",style=MaterialTheme.typography.titleMedium);Text("Saved itinerary: on device. Map tiles, routing and facility results: not downloaded by TripGuard. Prepare offline maps separately and verify coverage before departure.")}}}
        if(notice.isNotBlank())item{Text(notice)}
    }
    pendingUrl?.let{url->AlertDialog(onDismissRequest={pendingUrl=null},title={Text("Open external Maps?")},text={Text("The route or area you entered will be shared with the external map service. TripGuard cannot verify results or offline coverage.")},confirmButton={TextButton(onClick={
        val kind=pendingKind;val detail=pendingDetail;pendingUrl=null
        record(kind,detail){try{context.startActivity(Intent(Intent.ACTION_VIEW,url.toUri()))}catch(_:Exception){notice="No available map or browser handler."}}
    },enabled=!busy){Text("Continue")}},dismissButton={TextButton(onClick={pendingUrl=null}){Text("Cancel")}})}
}
