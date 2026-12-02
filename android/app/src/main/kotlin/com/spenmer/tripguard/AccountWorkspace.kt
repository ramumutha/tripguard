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
    var editingVehicle by remember(lease.owner,lease.session){mutableStateOf<String?>(null)}
    var editingTrip by remember(lease.owner,lease.session){mutableStateOf<String?>(null)}
    var category by remember(lease.owner,lease.session){mutableStateOf("OTHER")}
    var fuel by remember(lease.owner,lease.session){mutableStateOf("OTHER")}
    var make by remember(lease.owner,lease.session){mutableStateOf("")}
    var model by remember(lease.owner,lease.session){mutableStateOf("")}
    var tripFilter by remember(lease.owner,lease.session){mutableStateOf("All")}
    var registration by remember(lease.owner,lease.session){mutableStateOf("")}
    var origin by remember(lease.owner,lease.session){mutableStateOf("")}
    var destination by remember(lease.owner,lease.session){mutableStateOf("")}
    var stopText by remember(lease.owner,lease.session){mutableStateOf("")}
    var vehicleId by remember(lease.owner,lease.session){mutableStateOf("")}
    var confirm by remember(lease.owner,lease.session){mutableStateOf<Pair<String,()->Unit>?>(null)}
    fun valid():Boolean{val current=controller.syncLease();return current?.owner==lease.owner&&current.session===lease.session}
    suspend fun load(kind:SyncKind):List<String>{
        val result=mutableListOf<String>()
        var after=""
        repeat(10){
            val page=store.records(lease.owner,kind,after)
            result.addAll(page)
            if(page.size<100)return result
            after=JSONObject(page.last()).getString("id")
        }
        return result
    }
    suspend fun refresh(){
        if(!valid())return
        val snapshot=withContext(Dispatchers.IO){Triple(load(SyncKind.VEHICLE),load(SyncKind.TRIP),store.pending(lease.owner))}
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
        listOf("Home","Vehicles","Trips","Profile").forEach{label->FilterChip(selected=section==label,onClick={section=label},label={Text(label)},modifier=Modifier.weight(1f))}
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
    if(vehicles.size>=1000||trips.size>=1000)Text("Showing up to 1,000 cached records per category. Additional records may exist.")
    fun blocked(row:JSONObject)=queue.any{it.recordId==row.optString("id")}
    fun resetVehicle(){editingVehicle=null;name="";registration="";make="";model="";category="OTHER";fuel="OTHER"}
    fun resetTrip(){editingTrip=null;origin="";destination="";stopText="";vehicleId=""}
    if(section=="Profile"){AccountPrivacySettings(controller,store,lease,busy){run{refresh()}}}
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
                Text(row.optString("name"));Text(row.optString("registration"));Text(row.optString("category")+" · "+row.optString("fuel"))
                if(AccountSyncPolicy.validId(row.optString("id"))){
                    val settings=LocalAccountSettingsGateway.current
                    if(settings==null)AccountServiceReminder(lease.owner,row.optString("id")) else SyncedVehicleReminders(controller,lease,row.optString("id"),settings)
                }
                TextButton(onClick={editingVehicle=row.toString();name=row.optString("name");registration=row.optString("registration");make=row.optString("make");model=row.optString("model");category=row.optString("category","OTHER");fuel=row.optString("fuel","OTHER")},enabled=!busy&&!blocked(row)){Text("Edit vehicle")}
                TextButton(onClick={confirm=Pair("Queue removal of this vehicle?"){mutate(SyncKind.VEHICLE,row,"DELETE",JSONObject())}},enabled=!busy&&!blocked(row)){Text("Remove vehicle")}
            }}
        }
        OutlinedTextField(name,{name=it.take(80)},label={Text("Vehicle name")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(registration,{registration=it.take(24)},label={Text("Registration")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(make,{make=it.take(80)},label={Text("Make")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(model,{model=it.take(80)},label={Text("Model")},modifier=Modifier.fillMaxWidth())
        WorkspaceChoice("Category",category,listOf("CAR","MOTORCYCLE","COMMERCIAL","OTHER")){category=it}
        WorkspaceChoice("Fuel",fuel,listOf("PETROL","DIESEL","EV","HYBRID","CNG","OTHER")){fuel=it}
        val edit=editingVehicle?.let{JSONObject(it)}
        Button(onClick={
            val payload=JSONObject().put("name",name.trim()).put("registration",registration.trim()).put("make",make.trim()).put("model",model.trim()).put("category",category).put("fuel",fuel)
            if(edit==null)enqueue(SyncKind.VEHICLE,payload) else mutate(SyncKind.VEHICLE,edit,"UPDATE",payload)
        },enabled=!busy&&WorkspacePolicy.validVehicle(name,registration)&&(edit==null||!blocked(edit))){Text(if(edit==null)"Queue vehicle registration" else "Queue vehicle update")}
        if(edit!=null)TextButton(onClick={resetVehicle()},enabled=!busy){Text("Cancel vehicle edit")}
    }
    if(section=="Trips"){
        Text("Account trips",style=MaterialTheme.typography.titleMedium)
        val anotherActive=tripRows.any{it.optString("state")=="ACTIVE"}
        WorkspaceChoice("Trip filter",tripFilter,listOf("All","PLANNED","ACTIVE","COMPLETED","CANCELLED")){tripFilter=it}
        tripRows.filter{tripFilter=="All"||it.optString("state")==tripFilter}.forEach{row->
            OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){
                Text(row.optString("origin")+" → "+row.optString("destination"))
                Text(row.optString("state"))
                if(row.optString("state")=="PLANNED")TextButton(onClick={editingTrip=row.toString();origin=row.optString("origin");destination=row.optString("destination");vehicleId=row.optString("vehicle_id");val stops=row.optJSONArray("stops");stopText=if(stops==null)"" else (0 until stops.length()).joinToString("|"){stops.getString(it)}},enabled=!busy&&!blocked(row)){Text("Edit trip")}
                if(row.optString("state")!="ACTIVE")TextButton(onClick={confirm=Pair("Queue removal of this trip?"){mutate(SyncKind.TRIP,row,"DELETE",JSONObject())}},enabled=!busy&&!blocked(row)){Text("Remove trip")}
                WorkspacePolicy.transitions(row.optString("state"),anotherActive).forEach{next->
                    TextButton(onClick={confirm=Pair("Queue trip state "+next+"?"){mutate(SyncKind.TRIP,row,"TRANSITION",JSONObject().put("state",next))}},enabled=!busy&&!blocked(row)){Text(when(next){"ACTIVE"->"Start trip";"COMPLETED"->"End trip";else->"Cancel trip"})}
                }
            }}
        }
        Text("Plan a trip",style=MaterialTheme.typography.titleMedium)
        vehicleRows.forEach{row->FilterChip(selected=vehicleId==row.optString("id"),onClick={vehicleId=row.optString("id")},label={Text(row.optString("name"))})}
        OutlinedTextField(origin,{origin=it.take(200)},label={Text("Origin")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(destination,{destination=it.take(200)},label={Text("Destination")},modifier=Modifier.fillMaxWidth())
        OutlinedTextField(stopText,{stopText=it.take(602)},label={Text("Stops separated by |")},modifier=Modifier.fillMaxWidth())
        val stops=RouteLinks.stops(stopText)
        val edit=editingTrip?.let{JSONObject(it)}
        Button(onClick={
            val payload=JSONObject().put("vehicle_id",vehicleId).put("origin",origin.trim()).put("destination",destination.trim()).put("stops",JSONArray(stops))
            if(edit==null)enqueue(SyncKind.TRIP,payload) else mutate(SyncKind.TRIP,edit,"UPDATE",payload)
        },enabled=!busy&&vehicleRows.any{it.optString("id")==vehicleId}&&WorkspacePolicy.validTrip(vehicleId,origin,destination,stops)&&(edit==null||!blocked(edit))){Text(if(edit==null)"Queue planned trip" else "Queue trip update")}
        if(edit!=null)TextButton(onClick={resetTrip()},enabled=!busy){Text("Cancel trip edit")}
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

@Composable
internal fun WorkspaceChoice(label:String,value:String,choices:List<String>,select:(String)->Unit){
    var expanded by remember{mutableStateOf(false)}
    Box{
        OutlinedButton(onClick={expanded=true},modifier=Modifier.fillMaxWidth()){Text(label+": "+value)}
        DropdownMenu(expanded,{expanded=false}){choices.forEach{option->DropdownMenuItem(text={Text(option)},onClick={select(option);expanded=false})}}
    }
}
