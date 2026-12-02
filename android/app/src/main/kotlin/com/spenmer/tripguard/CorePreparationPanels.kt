package com.spenmer.tripguard

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.spenmer.tripguard.domain.*
import java.time.LocalDate
import kotlinx.coroutines.delay

/** Device-local preview schedules, not manufacturer estimates or verified coverage.
 * Separate from the account workspace and cleared with preview data. */
internal class PreviewServiceDates(context:Context){
    private val prefs=context.getSharedPreferences("preview-service-dates",Context.MODE_PRIVATE)
    fun get(id:String)=prefs.getString(id,"").orEmpty()
    fun set(id:String,date:String):Boolean{
        require(id.isNotBlank()&&VehicleReminderPolicy.validDate(date))
        return if(date.isBlank())prefs.edit().remove(id).commit() else prefs.edit().putString(id,date).commit()
    }
    fun remove(id:String)=prefs.edit().remove(id).commit()
    fun clear()=prefs.edit().clear().commit()
}
internal fun reminderText(result:DateReminder):String=when(result.state){
    ReminderState.NOT_RECORDED->"Not recorded"
    ReminderState.INVALID->"Invalid date — review"
    ReminderState.UPCOMING->"Due in "+result.days+" days"
    ReminderState.DUE_SOON->"Due soon · "+result.days+" days"
    ReminderState.DUE_TODAY->"Due today"
    ReminderState.OVERDUE->"Entered date passed · "+kotlin.math.abs(result.days?:0)+" days"
}

@Composable
internal fun VehicleReminderPanel(vehicle:VehicleRow,today:()->LocalDate={LocalDate.now()}){
    val context=LocalContext.current
    val store=remember(context){PreviewServiceDates(context)}
    var date by remember(vehicle.id){mutableStateOf(store.get(vehicle.id))}
    var draft by remember(vehicle.id){mutableStateOf(date)}
    var editing by remember(vehicle.id){mutableStateOf(false)}
    var error by remember(vehicle.id){mutableStateOf(false)}
    var day by remember{mutableStateOf(today())}
    LaunchedEffect(Unit){while(true){day=today();delay(60000)}}
    Text("Maintenance and renewal reminders",style=MaterialTheme.typography.titleMedium)
    listOf("Insurance renewal" to vehicle.insuranceExpiry,"PUC renewal" to vehicle.pucExpiry,"Fitness renewal" to vehicle.fitnessExpiry,"Next service" to date).forEach{(label,value)->
        val result=VehicleReminderPolicy.evaluate(value,day)
        Text(label+": "+reminderText(result),color=if(result.state in setOf(ReminderState.OVERDUE,ReminderState.DUE_TODAY,ReminderState.INVALID))MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface)
        if(value.isNotBlank())Text(value,style=MaterialTheme.typography.bodySmall)
    }
    TextButton(onClick={draft=date;error=false;editing=true}){Text("Set next service date")}
    Text("Based on dates you entered. Not verified policy coverage or manufacturer service interval. Enable approximate scheduled notifications in App settings.",style=MaterialTheme.typography.bodySmall)
    if(editing)AlertDialog(onDismissRequest={editing=false},title={Text("Next service date")},text={
        Column{OutlinedTextField(draft,{draft=it.take(10)},label={Text("YYYY-MM-DD")},isError=!VehicleReminderPolicy.validDate(draft),singleLine=true)
            Text("Leave blank to remove the reminder.")
            if(error)Text("Could not save date. Try again.")}
    },confirmButton={TextButton(onClick={if(store.set(vehicle.id,draft)){date=draft;PreviewRenewalScheduler(context).updateService(vehicle.id,draft);editing=false}else error=true},enabled=VehicleReminderPolicy.validDate(draft)){Text("Save service date")}},dismissButton={TextButton(onClick={editing=false}){Text("Cancel")}})
}

@Composable
internal fun OfflineJourneyPanel(origin:String,destination:String,stops:List<String>,events:List<TripEventRow>,tripId:String,vehicleId:String,clock:()->Long={System.currentTimeMillis()}){
    var now by remember{mutableLongStateOf(clock())}
    LaunchedEffect(Unit){while(true){now=clock();delay(60000)}}
    val notes=events.filter{it.tripId==tripId&&it.vehicleId==vehicleId}.mapNotNull{it.offlineStop()}
    val summary=OfflineJourneyPolicy.summarize(origin,destination,notes,now)
    OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(6.dp)){
        Text("Offline availability",style=MaterialTheme.typography.titleMedium)
        Text(if(summary.itineraryAvailable)"Saved itinerary: on device." else "Saved itinerary incomplete.")
        if(summary.itineraryAvailable){Text(origin+" → "+destination);stops.forEach{Text("Planned stop: "+it)}}
        Text("Saved personal stop notes: "+summary.noteCount)
        if(summary.reviewCount>0)Text("Notes needing review: "+summary.reviewCount)
        notes.takeLast(5).reversed().forEach{note->Text(note.name+" · "+note.area);if(note.note.isNotBlank())Text(note.note);Text("Personal note — verify before travel.")}
        Text("Map tiles, routing and facility results: not downloaded by TripGuard. Prepare offline maps separately and verify coverage before departure.")
        Text("Keep emergency contacts accessible and verify fuel, charging and rest stops before departure. Do not rely on saved notes as live availability.",style=MaterialTheme.typography.bodySmall)
    }}
}
