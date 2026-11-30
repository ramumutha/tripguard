package com.spenmer.tripguard

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.spenmer.tripguard.domain.*
import org.json.JSONObject
import kotlinx.coroutines.delay

internal fun TripEventRow.offlineStop():OfflineStop? {
    if(kind!="OFFLINE_STOP_NOTE"||source!="USER")return null
    return runCatching{
        val data=JSONObject(detail)
        OfflineStop(RouteFacility.valueOf(data.getString("category")),data.getString("name"),data.getString("area"),data.getString("note"),recordedAt)
    }.getOrNull()?.takeIf{OfflineNotePolicy.valid(it)}
}

@Composable
internal fun OfflineStopPanel(events:List<TripEventRow>,busy:Boolean,save:(OfflineStop,()->Unit)->Unit){
    var category by rememberSaveable{mutableStateOf(RouteFacility.REST_AREA.name)}
    var expanded by remember{mutableStateOf(false)}
    var name by rememberSaveable{mutableStateOf("")}
    var area by rememberSaveable{mutableStateOf("")}
    var note by rememberSaveable{mutableStateOf("")}
    var now by remember{mutableLongStateOf(System.currentTimeMillis())}
    LaunchedEffect(Unit){while(true){now=System.currentTimeMillis();delay(60_000)}}
    val draft=OfflineStop(RouteFacility.valueOf(category),name.trim(),area.trim(),note.trim(),now)
    val saved=events.mapNotNull{it.offlineStop()}.asReversed()
    OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("Offline stop notebook",style=MaterialTheme.typography.titleMedium)
        Text("Save your own planned facilities for use without internet. These are personal notes, not verified listings, directions or availability.")
        Box{OutlinedButton(onClick={expanded=true}){Text(draft.category.label)};DropdownMenu(expanded,{expanded=false}){RouteFacility.entries.forEach{item->DropdownMenuItem(text={Text(item.label)},onClick={category=item.name;expanded=false})}}}
        OutlinedTextField(name,{name=it.take(120)},label={Text("Facility name")},modifier=Modifier.fillMaxWidth(),singleLine=true)
        OutlinedTextField(area,{area=it.take(120)},label={Text("Town / area")},modifier=Modifier.fillMaxWidth(),singleLine=true)
        OutlinedTextField(note,{note=it.take(240)},label={Text("Address or personal note (optional)")},modifier=Modifier.fillMaxWidth())
        Button(onClick={save(draft.copy(savedAt=System.currentTimeMillis())){name="";area="";note=""}},enabled=!busy&&OfflineNotePolicy.valid(draft)){Text("Save offline stop")}
        Text("Saved notes ("+saved.size+")",style=MaterialTheme.typography.titleMedium)
        if(saved.isEmpty())Text("No offline stop notes saved.")
        saved.take(20).forEach{stop->
            HorizontalDivider()
            Text(stop.name+" · "+stop.category.label,style=MaterialTheme.typography.titleSmall)
            Text(stop.area)
            if(stop.note.isNotBlank())Text(stop.note)
            Text("Saved "+java.text.DateFormat.getDateTimeInstance().format(java.util.Date(stop.savedAt)),style=MaterialTheme.typography.bodySmall)
            Text(if(OfflineNotePolicy.state(stop,now)==OfflineNoteState.CURRENT)"User note · verify before travel" else "Review required · timestamp stale or invalid")
        }
        if(saved.size>20)Text("Latest 20 shown. Earlier entries remain in trip evidence.")
    }}
}
