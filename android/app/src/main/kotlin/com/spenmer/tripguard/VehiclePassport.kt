package com.spenmer.tripguard

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Alignment
import com.spenmer.tripguard.domain.*
import java.util.UUID
import java.time.LocalDate

private fun dateValid(value: String): Boolean = value.isBlank() || runCatching { LocalDate.parse(value); true }.getOrDefault(false)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun VehicleForm(existing: VehicleRow?, save: (VehicleRow) -> Unit, remove: (String) -> Unit, cancel: () -> Unit) {
    var name by rememberSaveable(existing?.id) { mutableStateOf(existing?.name.orEmpty()) }
    var kind by rememberSaveable(existing?.id) { mutableStateOf(existing?.domain()?.kind ?: VehicleClass.CAR) }
    var propulsion by rememberSaveable(existing?.id) { mutableStateOf(existing?.domain()?.propulsion ?: Propulsion.PETROL) }
    var registration by rememberSaveable(existing?.id) { mutableStateOf(existing?.registration.orEmpty()) }
    var make by rememberSaveable(existing?.id) { mutableStateOf(existing?.make.orEmpty()) }
    var model by rememberSaveable(existing?.id) { mutableStateOf(existing?.model.orEmpty()) }
    var variant by rememberSaveable(existing?.id) { mutableStateOf(existing?.variant.orEmpty()) }
    var year by rememberSaveable(existing?.id) { mutableStateOf(existing?.year.orEmpty()) }
    var odometer by rememberSaveable(existing?.id) { mutableStateOf(existing?.odometer.orEmpty()) }
    var insuranceExpiry by rememberSaveable(existing?.id) { mutableStateOf(existing?.insuranceExpiry.orEmpty()) }
    var pucExpiry by rememberSaveable(existing?.id) { mutableStateOf(existing?.pucExpiry.orEmpty()) }
    var fitnessExpiry by rememberSaveable(existing?.id) { mutableStateOf(existing?.fitnessExpiry.orEmpty()) }
    var serviceNotes by rememberSaveable(existing?.id) { mutableStateOf(existing?.serviceNotes.orEmpty()) }
    var confirmDelete by remember { mutableStateOf(false) }
    val valid = name.isNotBlank() && (year.isBlank() || (year.toIntOrNull()?.let { it in 1886..(LocalDate.now().year+1) } == true)) &&
        (odometer.isBlank() || (odometer.toLongOrNull()?.let { it >= 0 } == true)) &&
        listOf(insuranceExpiry, pucExpiry, fitnessExpiry).all(::dateValid)
    LazyColumn(Modifier.fillMaxSize(), contentPadding=PaddingValues(16.dp), verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item { Text("Vehicle passport", style=MaterialTheme.typography.headlineSmall); Text("Enter confirmed details for a vehicle you own or are authorized to manage. Not registry verified.") }
        item { PassportField("Vehicle nickname", name, { name=it.take(80) }) }
        item { PassportField("Registration number", registration, { registration=it.take(80) }) }
        item { PassportField("Make", make, { make=it.take(80) }) }
        item { PassportField("Model", model, { model=it.take(80) }) }
        item { PassportField("Variant", variant, { variant=it.take(80) }) }
        item { PassportField("Manufacturing year", year, { year=it.take(4) }, year.isNotBlank() && (year.toIntOrNull()?.let { it in 1886..(LocalDate.now().year+1) } != true)) }
        item { PassportField("Odometer (km)", odometer, { odometer=it.take(12) }, odometer.isNotBlank() && odometer.toLongOrNull()?.let { it >= 0 } != true) }
        item { Text("Vehicle class", style=MaterialTheme.typography.titleMedium); ChoiceField(kind.label, VehicleClass.entries.map { it.label }) { label -> kind=VehicleClass.entries.first { it.label==label } } }
        item { Text("Powertrain", style=MaterialTheme.typography.titleMedium); ChoiceField(propulsion.name, Propulsion.entries.map { it.name }) { label -> propulsion=Propulsion.valueOf(label) } }
        item { Text("Documents and maintenance", style=MaterialTheme.typography.titleLarge); Text("Optional dates, manually entered. No official validity verification.") }
        item { PassportField("Insurance expiry (YYYY-MM-DD)", insuranceExpiry, { insuranceExpiry=it.take(10) }, !dateValid(insuranceExpiry)); if (dateValid(insuranceExpiry) && insuranceExpiry.isNotBlank()) Text(if (LocalDate.parse(insuranceExpiry).isBefore(LocalDate.now())) "Expired (entered date)" else "Expiry recorded", color=if (LocalDate.parse(insuranceExpiry).isBefore(LocalDate.now())) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
        item { PassportField("PUC expiry (YYYY-MM-DD)", pucExpiry, { pucExpiry=it.take(10) }, !dateValid(pucExpiry)); if (dateValid(pucExpiry) && pucExpiry.isNotBlank()) Text(if (LocalDate.parse(pucExpiry).isBefore(LocalDate.now())) "Expired (entered date)" else "Expiry recorded", color=if (LocalDate.parse(pucExpiry).isBefore(LocalDate.now())) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
        item { PassportField("Fitness expiry (YYYY-MM-DD)", fitnessExpiry, { fitnessExpiry=it.take(10) }, !dateValid(fitnessExpiry)); if (dateValid(fitnessExpiry) && fitnessExpiry.isNotBlank()) Text(if (LocalDate.parse(fitnessExpiry).isBefore(LocalDate.now())) "Expired (entered date)" else "Expiry recorded", color=if (LocalDate.parse(fitnessExpiry).isBefore(LocalDate.now())) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant) }
        item { PassportField("Service / repair notes", serviceNotes, { serviceNotes=it.take(500) }) }
        item { Button(onClick={ save(VehicleRow(existing?.id ?: UUID.randomUUID().toString(), name.trim(), kind.name, propulsion.name, registration=registration.trim(), make=make.trim(), model=model.trim(), variant=variant.trim(), year=year.trim(), odometer=odometer.trim(), insuranceExpiry=insuranceExpiry.trim(), pucExpiry=pucExpiry.trim(), fitnessExpiry=fitnessExpiry.trim(), serviceNotes=serviceNotes.trim())) }, enabled=valid, modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text("Save vehicle") } }
        if (existing != null) item { OutlinedButton(onClick={confirmDelete=true}, modifier=Modifier.fillMaxWidth()) { Text("Delete vehicle") } }
        item { TextButton(onClick=cancel) { Text("Cancel") } }
    }
    if (confirmDelete && existing != null) AlertDialog(onDismissRequest={confirmDelete=false}, title={Text("Delete this vehicle?")}, text={Text("The passport will be removed. Historical inspection summaries remain until local data is cleared.")}, confirmButton={TextButton(onClick={confirmDelete=false; remove(existing.id)}) {Text("Delete")}}, dismissButton={TextButton(onClick={confirmDelete=false}) {Text("Cancel")}})
}

@Composable
private fun PassportField(label:String, value:String, change:(String)->Unit, error:Boolean=false) {
    OutlinedTextField(value, change, label={Text(label)}, singleLine=label!="Service / repair notes", isError=error, modifier=Modifier.fillMaxWidth())
}

@Composable
private fun ChoiceField(value:String, choices:List<String>, select:(String)->Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        OutlinedButton(onClick={expanded=true}, modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)) { Text(value) }
        DropdownMenu(expanded, {expanded=false}) { choices.forEach { choice -> DropdownMenuItem(text={Text(choice)}, onClick={select(choice); expanded=false}) } }
    }
}
