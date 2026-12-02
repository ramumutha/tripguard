package com.spenmer.tripguard

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color

@Composable
internal fun TripCentre(plans:List<PlannedTripRow>,active:JourneyRow?,completed:List<CompletedJourneyRow>,vehicles:List<VehicleRow>,busy:Boolean,newTrip:()->Unit,begin:(PlannedTripRow)->Unit,delete:(String)->Unit,end:()->Unit,inspect:(String?,String,String)->Unit,evidence:(String)->Unit,sos:()->Unit,offline:(String)->Unit,obd:(String)->Unit,route:(String)->Unit,experimental:Boolean=true) {
    var filter by rememberSaveable{mutableStateOf("All")}
    var pendingStart by remember{mutableStateOf<PlannedTripRow?>(null)}
    var pendingDelete by remember{mutableStateOf<PlannedTripRow?>(null)}
    var confirmEnd by remember{mutableStateOf(false)}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        item{Row{Text("My trips",style=MaterialTheme.typography.headlineSmall,modifier=Modifier.weight(1f));Button(onClick=newTrip){Text("+ New trip")}}}
        item{Row(horizontalArrangement=Arrangement.spacedBy(4.dp)){listOf("All","Planned","Active","Past").forEach{value->FilterChip(selected=filter==value,onClick={filter=value},label={Text(value)},modifier=Modifier.weight(1f))}}}
        item{Text(when(filter){"Planned"->"Prepare upcoming journeys";"Active"->"Manage the current journey";"Past"->"Review completed journeys and evidence";else->"Your planned, active and completed journeys"},style=MaterialTheme.typography.bodyMedium,color=MaterialTheme.colorScheme.onSurfaceVariant)}
        if(filter=="All"||filter=="Active"){
            item{Text("Current trip",style=MaterialTheme.typography.titleMedium)}
            if(active==null)item{Text("No active trip",style=MaterialTheme.typography.bodySmall)}
            else item{TripPanel{
                Text(active.destination,style=MaterialTheme.typography.headlineSmall);Text(active.origin+" → "+active.destination);Text(active.vehicleName)
                Text("Local journey · Live monitoring unavailable",color=MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick={route(active.tripId)},enabled=active.tripId.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text("Route and stops")}
                Text("Rest-stop checks",style=MaterialTheme.typography.titleMedium)
                if(experimental)TextButton(onClick={obd(active.tripId)},enabled=active.tripId.isNotBlank()){Text("Read OBD at rest stop")}
                TextButton(onClick={inspect(active.vehicleId.takeIf{it.isNotBlank()},active.tripId,"DURING")}){Text("Rest-stop vehicle check")}
                TextButton(onClick={evidence(active.tripId)}){Text("Trip evidence")}
                TextButton(onClick=sos){Text("Roadside assistance")}
                TextButton(onClick={offline(active.tripId)},enabled=active.tripId.isNotBlank()){Text("Offline safety")}
                OutlinedButton(onClick={confirmEnd=true},enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("End trip")}
            }}
        }
        if(filter=="All"||filter=="Planned"){
            item{Text("Planned trips",style=MaterialTheme.typography.titleMedium)}
            if(plans.isEmpty())item{Text("No trips planned yet.")}
            items(plans,key={it.id}){plan->TripPanel{
                Text(plan.destination,style=MaterialTheme.typography.titleLarge);Text(plan.origin+" → "+plan.destination);Text(plan.vehicleName+" · "+plan.departure.ifBlank{"Date not set"})
                Button(onClick={route(plan.id)},modifier=Modifier.fillMaxWidth()){Text("Review route and stops")}
                Text("Preparation",style=MaterialTheme.typography.titleMedium)
                vehicles.firstOrNull{it.id==plan.vehicleId}?.let{v->
                    com.spenmer.tripguard.domain.JourneyPreparationRules.advise(plan.distanceKm,plan.terrain,v.kind,v.propulsion,v.insuranceExpiry,v.pucExpiry,v.fitnessExpiry,java.time.LocalDate.now()).forEach{Text("• "+it.message,style=MaterialTheme.typography.bodySmall)}
                }
                Text("On-device preparation rules · Not a safety certification.",style=MaterialTheme.typography.labelSmall)
                Text("Vehicle / passenger travel insurance: review coverage independently. No booking or quote connected.")
                TextButton(onClick={inspect(plan.vehicleId,plan.id,"BEFORE")},enabled=vehicles.any{it.id==plan.vehicleId}){Text("Pre-trip vehicle check")}
                TextButton(onClick={evidence(plan.id)}){Text("Preparation evidence")}
                if(experimental)TextButton(onClick={obd(plan.id)}){Text("Read pre-trip OBD snapshot")}
                TextButton(onClick={offline(plan.id)}){Text("Review offline safety")}
                Button(onClick={pendingStart=plan},enabled=active==null&&!busy&&vehicles.any{it.id==plan.vehicleId},modifier=Modifier.fillMaxWidth()){Text("Start trip")}
                TextButton(onClick={pendingDelete=plan},enabled=!busy){Text("Remove plan")}
            }}
        }
        if(filter=="All"||filter=="Past"){
            item{Text("Completed trips",style=MaterialTheme.typography.titleMedium)}
            if(completed.isEmpty())item{Text("No completed trips yet.")}
            items(completed,key={it.id}){row->TripPanel{
                Text(row.destination,style=MaterialTheme.typography.titleLarge);Text(row.vehicleName.ifBlank{"Legacy vehicle not linked"})
                Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(row.endedAt)))
                Text("Local record · arrival not verified",style=MaterialTheme.typography.bodySmall)
                TextButton(onClick={evidence(row.tripId)},enabled=row.tripId.isNotBlank()){Text("View trip evidence")}
            }}
        }
    }
    pendingStart?.let{plan->AlertDialog(onDismissRequest={pendingStart=null},title={Text("Start this trip?")},text={Text("Review applicable checks and route precautions first. This records a local trip; it does not establish vehicle safety or start live navigation.")},confirmButton={TextButton(onClick={pendingStart=null;begin(plan)}){Text("Start local trip")}},dismissButton={TextButton(onClick={pendingStart=null}){Text("Cancel")}})}
    pendingDelete?.let{plan->AlertDialog(onDismissRequest={pendingDelete=null},title={Text("Remove planned trip?")},text={Text("The plan is removed. Previously recorded observations remain in vehicle records until local data is cleared.")},confirmButton={TextButton(onClick={pendingDelete=null;delete(plan.id)}){Text("Remove")}},dismissButton={TextButton(onClick={pendingDelete=null}){Text("Cancel")}})}
    if(confirmEnd)AlertDialog(onDismissRequest={confirmEnd=false},title={Text("End this trip?")},text={Text("Archive the local trip. No arrival notification is sent.")},confirmButton={TextButton(onClick={confirmEnd=false;end()}){Text("End trip")}},dismissButton={TextButton(onClick={confirmEnd=false}){Text("Cancel")}})
}
@Composable
private fun TripPanel(content:@Composable ColumnScope.()->Unit){OutlinedCard(Modifier.fillMaxWidth(),colors=CardDefaults.outlinedCardColors(containerColor=Color.White)){Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)}}
@Composable
internal fun TripEvidence(tripId:String,history:List<InspectionPreview>,events:List<TripEventRow>,samples:List<TelemetryRow>){
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        item{Text("Trip evidence",style=MaterialTheme.typography.headlineSmall);Text("Local observations, not certified diagnostics.")}
        if(tripId.isBlank())item{Text("Legacy trip has no unique evidence link.")}
        else for(phase in listOf("BEFORE","DURING")){
            item{Text(if(phase=="BEFORE")"Before departure" else "During trip",style=MaterialTheme.typography.titleMedium)}
            val records=history.filter{it.tripId==tripId&&it.phase==phase}
            if(records.isEmpty())item{Text("No observations recorded.")}
            items(records){r->TripPanel{Text(r.vehicle,style=MaterialTheme.typography.titleMedium);Text(r.finding.name.replace('_',' '));Text("${r.completed} / ${r.total} checks observed");Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(r.recordedAt)))}}
        }
        item{Text("Trip activity and guidance",style=MaterialTheme.typography.titleMedium)}
        items(events,key={it.id}){event->TripPanel{Text(event.kind.replace('_',' '),style=MaterialTheme.typography.titleMedium);Text(event.phase+" · "+event.source);Text(event.detail);Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(event.recordedAt)))}}
        item{Text("Recorded OBD snapshots",style=MaterialTheme.typography.titleMedium);Text(if(samples.isEmpty())"No telemetry samples recorded." else "Historical measurements · user-selected adapter, compatibility not independently verified.")}
        items(samples,key={it.id}){sample->TripPanel{Text(sample.metric.replace('_',' '),style=MaterialTheme.typography.titleMedium);Text("${sample.value} ${sample.unit}");Text(sample.phase+" · "+java.text.DateFormat.getDateTimeInstance().format(java.util.Date(sample.recordedAt)));Text("Historical reading · not live data.",style=MaterialTheme.typography.bodySmall)}}
    }
}
@Composable
internal fun SubscriptionPreview(){Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){Text("Your plan",style=MaterialTheme.typography.headlineSmall);TripPanel{Text("Essential safety");Text("Manual checks and emergency guidance remain accessible.");Text("No paid plan activated.")};TripPanel{Text("AI guidance and connected diagnostics");Text("Requires qualified integrations and future subscription entitlement.");Button(onClick={},enabled=false){Text("Not available yet")}}}}
@Composable
internal fun AccessoryPreview(){Column(Modifier.fillMaxSize().padding(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){Text("Travel essentials",style=MaterialTheme.typography.headlineSmall);TripPanel{Text("Tyre pressure equipment");Text("Choose equipment compatible with your vehicle.")};TripPanel{Text("Emergency kit and first aid");Text("Review manufacturer guidance and applicable requirements.")};TripPanel{Text("Connected diagnostic devices");Text("Compatibility and purchase integrations not yet verified.")}}}

@Composable
internal fun OfflineSafety(tripId:String,busy:Boolean,review:()->Unit,sos:()->Unit){
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        item{Text("Offline safety",style=MaterialTheme.typography.headlineSmall);Text("Available on this device without internet.")}
        item{TripPanel{Text("Before departure",style=MaterialTheme.typography.titleMedium);Text("Save destination and emergency contacts. Check manufacturer guidance, fuel or charging and vehicle documents. Arrange route maps independently before leaving coverage.")}}
        item{TripPanel{Text("If assistance is needed",style=MaterialTheme.typography.titleMedium);Text("Stop in a safe place. Use hazard lights when appropriate. Do not attempt unsafe repairs. Emergency calls require an available network; no automatic dispatch.");TextButton(onClick=sos){Text("Open emergency assistance")}}}
        item{TripPanel{Text("Offline availability",style=MaterialTheme.typography.titleMedium);Text("Local trip records and manual guidance: available. Downloaded navigation, restaurant and garage packs: not connected. Live vehicle telemetry: not connected.")}}
        item{Button(onClick=review,enabled=tripId.isNotBlank()&&!busy,modifier=Modifier.fillMaxWidth()){Text("Record guidance reviewed")};Text("Records your review, not a verified safety or offline readiness result.")}
    }
}
