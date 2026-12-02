package com.spenmer.tripguard

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import java.time.LocalDate

@Composable
internal fun JourneyPlanner(vehicles: List<VehicleRow>, defaultVehicleId: String?, active: JourneyRow?, completed: List<CompletedJourneyRow>, busy: Boolean,
    start: (JourneyRow) -> Unit, end: () -> Unit, addVehicle: () -> Unit, inspect: (String?) -> Unit, planId: String, savePlan: (PlannedTripRow) -> Unit) {
    var origin by rememberSaveable { mutableStateOf("") }
    var destination by rememberSaveable { mutableStateOf("") }
    var stops by rememberSaveable { mutableStateOf("") }
    var vehicleId by rememberSaveable { mutableStateOf(defaultVehicleId.orEmpty()) }
    LaunchedEffect(vehicles) { if (vehicleId.isBlank() && vehicles.size == 1) vehicleId=vehicles.single().id }
    var departure by rememberSaveable { mutableStateOf("") }
    var terrain by rememberSaveable { mutableStateOf("City / highway") }
    var distance by rememberSaveable { mutableStateOf("") }
    var preference by rememberSaveable { mutableStateOf("No preference") }
    var advanced by rememberSaveable { mutableStateOf(false) }
    var review by rememberSaveable { mutableStateOf(false) }
    var confirmEnd by rememberSaveable { mutableStateOf(false) }
    val vehicle = vehicles.firstOrNull { it.id == vehicleId }
    val valid = origin.isNotBlank() && destination.isNotBlank() &&
        !origin.trim().equals(destination.trim(), ignoreCase=true) &&
        (departure.isBlank() || runCatching { !LocalDate.parse(departure).isBefore(LocalDate.now()) }.getOrDefault(false)) &&
        (distance.isBlank() || distance.toIntOrNull()?.let { it > 0 } == true)
    LazyColumn(Modifier.fillMaxSize(), contentPadding=PaddingValues(16.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
        if (active == null) {
            item { Text("Plan a journey", style=MaterialTheme.typography.headlineSmall); Text("Prepare your vehicle and route before you leave.") }
            item { Text("Vehicle", style=MaterialTheme.typography.titleMedium)
                if (vehicles.isEmpty()) TextButton(onClick=addVehicle) { Text("Add a vehicle") }
                else { TripChoice(vehicle?.name ?: "Select vehicle", vehicles.map { it.id to it.name }) { vehicleId=it; review=false }; TextButton(onClick=addVehicle){Text("Register another vehicle")} }
            }
            item { TripField("Origin", origin, { origin=it; review=false }) }
            item { TripField("Destination", destination, { destination=it; review=false }) }
            item { RouteSchematic(origin, destination) }
            item { TextButton(onClick={advanced=!advanced}) { Text(if(advanced) "Hide trip options" else "Stops, departure and route options") } }
            if(advanced) {
            item { TripField("Stops separated by | (optional)", stops, { stops=it; review=false }, 500) }
            item { TripField("Departure date (YYYY-MM-DD, optional)", departure, { departure=it; review=false }, 10) }
            item { TripField("Estimated distance in km (optional)", distance, { distance=it; review=false }, 8) }
            item { Text("Terrain"); TripChoice(terrain, listOf("City / highway","Hills / ghats","Mixed").map { it to it }) { terrain=it; review=false } }
            item { Text("Route preference"); TripChoice(preference,listOf("No preference","Prefer highways","Avoid tolls").map { it to it }) { preference=it; review=false } }
            }
            item { Text("Manual plan. After saving, review the route in an external map app. No in-app route calculation, weather or live tracking.", style=MaterialTheme.typography.bodySmall) }
            item { Button(onClick={review=true}, enabled=valid && vehicle != null && !busy, modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text("Review journey") } }
        } else {
            item { Text("Journey recorded", style=MaterialTheme.typography.headlineSmall); Text("Local record only • No live tracking") }
            item { OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp), verticalArrangement=Arrangement.spacedBy(6.dp)) {
                Text(active.destination, style=MaterialTheme.typography.titleLarge)
                if(active.origin.isNotBlank()) Text("From: "+active.origin)
                if(active.vehicleName.isNotBlank()) Text("Vehicle: "+active.vehicleName)
                if(active.stops.isNotBlank()) Text("Stops: "+active.stops)
                if(active.distanceKm.isNotBlank()) Text("Estimated distance: "+active.distanceKm+" km")
                Text("Started: "+java.text.DateFormat.getDateTimeInstance().format(java.util.Date(active.startedAt)))
            } } }
            item { Text("Use the app only when safely parked. Stop safely and seek assistance for critical concerns.") }
            item { OutlinedButton(onClick={inspect(active.vehicleId.takeIf { it.isNotBlank() })}, modifier=Modifier.fillMaxWidth()) { Text("Review rest-stop checks") } }
            item { Button(onClick={confirmEnd=true}, enabled=!busy, modifier=Modifier.fillMaxWidth()) { Text("End journey preview") } }
        }
        item { Text("Completed journeys", style=MaterialTheme.typography.titleLarge) }
        if(completed.isEmpty()) item { Text("No completed journeys yet.") }
        items(completed,key={it.id}) { record -> OutlinedCard(Modifier.fillMaxWidth()) { Column(Modifier.padding(16.dp)) {
            Text(record.destination,style=MaterialTheme.typography.titleMedium)
            if(record.origin.isNotBlank()) Text("From: "+record.origin)
            if(record.vehicleName.isNotBlank()) Text("Vehicle: "+record.vehicleName)
            Text("Ended: "+java.text.DateFormat.getDateTimeInstance().format(java.util.Date(record.endedAt)))
            Text("Arrival not independently verified.",style=MaterialTheme.typography.bodySmall)
        } } }
    }
    if(review && active == null && valid && vehicle != null) AlertDialog(onDismissRequest={review=false},
        title={Text("Review your journey")},
        text={Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()),verticalArrangement=Arrangement.spacedBy(8.dp)) {
            Text(origin.trim()+" → "+destination.trim())
            Text(vehicle.name+" • "+terrain)
            if(stops.isNotBlank()) Text("Stops: "+stops)
            if(departure.isNotBlank()) Text("Departure: "+departure)
            if(distance.isNotBlank()) Text("Estimated distance: "+distance+" km")
            Text("Preparation recommendations",style=MaterialTheme.typography.titleMedium)
            com.spenmer.tripguard.domain.JourneyPreparationRules.advise(distance,terrain,vehicle.kind,vehicle.propulsion,vehicle.insuranceExpiry,vehicle.pucExpiry,vehicle.fitnessExpiry,LocalDate.now()).forEach{Text("• "+it.message)}
            Text("On-device rules, not a vehicle safety certification. Review coverage separately.",style=MaterialTheme.typography.bodySmall)
            TextButton(onClick={review=false; inspect(vehicle.id)}) { Text("Open vehicle inspection") }
        }},
        confirmButton={TextButton(onClick={review=false; savePlan(PlannedTripRow(planId,origin.trim(),destination.trim(),vehicle.id,vehicle.name,departure,stops.trim(),terrain,distance,preference))},enabled=!busy) { Text("Save planned trip") }},
        dismissButton={TextButton(onClick={review=false}) { Text("Edit plan") }})
    if(confirmEnd && active!=null) AlertDialog(onDismissRequest={confirmEnd=false},title={Text("End this journey?")},text={Text("Record the end locally. No arrival verification or notification.")},confirmButton={TextButton(onClick={confirmEnd=false;end()}) {Text("End journey")}},dismissButton={TextButton(onClick={confirmEnd=false}){Text("Cancel")}})
}

@Composable
private fun TripField(label:String,value:String,change:(String)->Unit,limit:Int=120) {
    OutlinedTextField(value,{change(it.take(limit))},label={Text(label)},singleLine=true,modifier=Modifier.fillMaxWidth())
}

@Composable
private fun TripChoice(value:String,choices:List<Pair<String,String>>,select:(String)->Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick={expanded=true},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) {Text(value)}
        DropdownMenu(expanded,{expanded=false}) {choices.forEach {(id,label)-> DropdownMenuItem(text={Text(label)},onClick={select(id);expanded=false})}}
    }
}
