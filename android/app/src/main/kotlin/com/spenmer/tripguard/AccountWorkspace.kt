package com.spenmer.tripguard

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.spenmer.tripguard.domain.*
import kotlinx.coroutines.*
import org.json.JSONObject
import org.json.JSONArray
import java.util.UUID

internal val LocalAccountSyncGateway=staticCompositionLocalOf<SyncGateway?>{null}
internal val LocalAccountWorkspaceStore=staticCompositionLocalOf<AccountSyncStore?>{null}

/** Only mounted for a current verified session. Never imports preview records. */
@Composable
internal fun AccountWorkspace(controller:AccountController,gateway:SyncGateway){
    val lease=controller.syncLease() ?: return
    val context=LocalContext.current
    val supplied=LocalAccountWorkspaceStore.current
    val store=remember(supplied,context){supplied?:AccountSyncStore(context.applicationContext)}
    DisposableEffect(store){onDispose{if(supplied==null)store.close()}}
    val coordinator=remember(store,gateway,lease.owner,lease.session){AccountSyncCoordinator(store,gateway,controller::syncLease)}
    val scope=rememberCoroutineScope()
    var vehicles by remember(lease.owner,lease.session){mutableStateOf<List<String>>(emptyList())}
    var trips by remember(lease.owner,lease.session){mutableStateOf<List<String>>(emptyList())}
    var queue by remember(lease.owner,lease.session){mutableStateOf<List<AccountSyncStore.Pending>>(emptyList())}
    var busy by remember(lease.owner,lease.session){mutableStateOf(false)}
    var status by remember(lease.owner,lease.session){mutableStateOf("Loading saved records")}
    var section by remember(lease.owner,lease.session){mutableStateOf("Home")}
    var name by remember(lease.owner,lease.session){mutableStateOf("")}
    var registration by remember(lease.owner,lease.session){mutableStateOf("")}
    var origin by remember(lease.owner,lease.session){mutableStateOf("")}
    var destination by remember(lease.owner,lease.session){mutableStateOf("")}
    var stopText by remember(lease.owner,lease.session){mutableStateOf("")}
    var vehicleId by remember(lease.owner,lease.session){mutableStateOf("")}
    var confirm by remember(lease.owner,lease.session){mutableStateOf<Pair<String,()->Unit>?>(null)}
    fun valid():Boolean{val current=controller.syncLease();return current?.owner==lease.owner&&current.session===lease.session}
    suspend fun refresh(){
        if(!valid())return
        val snapshot=withContext(Dispatchers.IO){Triple(store.records(lease.owner,SyncKind.VEHICLE),store.records(lease.owner,SyncKind.TRIP),store.pending(lease.owner))}
        if(valid()){vehicles=snapshot.first;trips=snapshot.second;queue=snapshot.third}
    }
    fun run(action:suspend ()->Unit){
        if(busy||!valid())return
        busy=true
        scope.launch{
            try{action();refresh()}catch(e:CancellationException){throw e}catch(_:Exception){if(valid())status="Operation unavailable. Review saved records and try again."}finally{busy=false}
        }
    }
    fun enqueue(kind:SyncKind,payload:JSONObject){
        run{
            if(!valid())return@run
            withContext(Dispatchers.IO){store.enqueueCreate(lease.owner,UUID.randomUUID().toString(),kind,payload.toString())}
            if(valid())status="Saved in queue. Synchronize to confirm with server."
        }
    }
    fun mutate(kind:SyncKind,row:JSONObject,action:String,payload:JSONObject){
        run{
            if(!valid())return@run
            withContext(Dispatchers.IO){store.enqueueMutation(lease.owner,UUID.randomUUID().toString(),kind,row.getString("id"),row.getInt("version"),action,payload.toString())}
            if(valid())status="Change queued. Server confirmation pending."
        }
    }
    LaunchedEffect(coordinator){
        try{refresh();if(valid())status="Saved account records. Synchronize to refresh."}
        catch(e:CancellationException){throw e}catch(_:Exception){if(valid())status="Saved account records unavailable."}
    }
    if(!valid())return
    Text("Account workspace",style=MaterialTheme.typography.titleLarge)
    Text("Saved records may be out of date. Local preview records remain separate.")
    Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){
        listOf("Home","Vehicles","Trips").forEach{label->FilterChip(selected=section==label,onClick={section=label},label={Text(label)},modifier=Modifier.weight(1f))}
    }
    Text(status)
    Text("Pending changes: "+queue.size+(if(queue.size==100)" or more" else ""))
    Button(onClick={run{
        val result=coordinator.synchronize()
        if(valid())status=when(result){
            SyncResult.COMPLETE->"Synchronization complete."
            SyncResult.MORE_PENDING->"More changes remain. Synchronize again."
            SyncResult.REAUTHENTICATE->"Sign in again to synchronize."
            SyncResult.CONFLICT->"Conflict detected. Review pending changes."
            SyncResult.REJECTED->"Server rejected a change. Review pending changes."
            SyncResult.RETRY->"Sync unavailable. Saved changes retained."
        }
    }},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Synchronize account")}
    if(busy)LinearProgressIndicator(Modifier.fillMaxWidth())
    val vehicleRows=vehicles.map{JSONObject(it)}
    val tripRows=trips.map{JSONObject(it)}
    if(section=="Home"){
        Text("Current and upcoming trips",style=MaterialTheme.typography.titleMedium)
        val active=tripRows.filter{it.optString("state") in setOf("ACTIVE","PLANNED")}
        if(active.isEmpty())Text("No saved current or planned trips.")
        active.forEach{Text(it.optString("destination")+" · "+it.optString("state"))}
    }
    if(section=="Vehicles"){
        Text("Registered vehicles",style=MaterialTheme.typography.titleMedium)
        if(vehicleRows.isEmpty())Text("No synchronized vehicles.")
        vehicleRows.forEach{row->
            OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
                Text(row.optString("name"));Text(row.optString("registration"))
                TextButton(onClick={confirm=Pair("Queue removal of this vehicle?"){mutate(SyncKind.VEHICLE,row,"DELETE",JSONObject())}},enabled=!busy){Text("Remove vehicle")}
            }}
        }
        OutlinedTextField(name,{name=it.take(80)},label={Text("Vehicle name")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(registration,{registration=it.take(24)},label={Text("Registration")},modifier=Modifier.fillMaxWidth())
        Button(onClick={enqueue(SyncKind.VEHICLE,JSONObject().put("name",name.trim()).put("registration",registration.trim()).put("category","OTHER").put("fuel","OTHER"))},enabled=!busy&&WorkspacePolicy.validVehicle(name,registration)){Text("Queue vehicle registration")}
        Text("Vehicle type and fuel are recorded as unspecified (OTHER) in this form.")
    }
    if(section=="Trips"){
        Text("Account trips",style=MaterialTheme.typography.titleMedium)
        val anotherActive=tripRows.any{it.optString("state")=="ACTIVE"}
        tripRows.forEach{row->
            OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
                Text(row.optString("origin")+" → "+row.optString("destination"))
                Text(row.optString("state"))
                WorkspacePolicy.transitions(row.optString("state"),anotherActive).forEach{next->
                    TextButton(onClick={confirm=Pair("Queue trip state "+next+"?"){mutate(SyncKind.TRIP,row,"TRANSITION",JSONObject().put("state",next))}},enabled=!busy){Text(when(next){"ACTIVE"->"Start trip";"COMPLETED"->"End trip";else->"Cancel trip"})}
                }
            }}
        }
        Text("Plan a trip",style=MaterialTheme.typography.titleMedium)
        vehicleRows.forEach{row->FilterChip(selected=vehicleId==row.optString("id"),onClick={vehicleId=row.optString("id")},label={Text(row.optString("name"))})}
        OutlinedTextField(origin,{origin=it.take(200)},label={Text("Origin")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(destination,{destination=it.take(200)},label={Text("Destination")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(stopText,{stopText=it.take(602)},label={Text("Stops separated by |")},modifier=Modifier.fillMaxWidth())
        val stops=RouteLinks.stops(stopText)
        Button(onClick={enqueue(SyncKind.TRIP,JSONObject().put("vehicle_id",vehicleId).put("origin",origin.trim()).put("destination",destination.trim()).put("stops",JSONArray(stops)))},enabled=!busy&&vehicleRows.any{it.optString("id")==vehicleId}&&WorkspacePolicy.validTrip(vehicleId,origin,destination,stops)){Text("Queue planned trip")}
    }
    if(queue.isNotEmpty()){
        Text("Pending account changes",style=MaterialTheme.typography.titleMedium)
        queue.forEach{item->
            Text(item.kind.name+" · "+item.action+" · "+item.state)
            if(item.state in setOf("CONFLICT","REJECTED")){
                TextButton(onClick={confirm=Pair("Discard this blocked local change? Server records will not be deleted."){run{
                    if(valid())withContext(Dispatchers.IO){store.discardBlocked(lease.owner,item.key)}
                    if(valid())status="Blocked change discarded locally. Synchronize to refresh."
                }}},enabled=!busy){Text("Discard blocked change")}
            }
        }
    }
    confirm?.let{(message,action)->AlertDialog(onDismissRequest={confirm=null},title={Text("Confirm change")},text={Text(message)},confirmButton={TextButton(onClick={confirm=null;if(valid())action()}){Text("Confirm")}},dismissButton={TextButton(onClick={confirm=null}){Text("Cancel")}})}
}
