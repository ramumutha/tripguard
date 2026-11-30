package com.spenmer.tripguard

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.spenmer.tripguard.domain.*
import java.text.DateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

@Composable
internal fun JourneyDiagnosticPanel(tripId:String,vehicleId:String,events:List<TripEventRow>,samples:List<TelemetryRow>,busy:Boolean,read:()->Unit,history:()->Unit,garage:()->Unit,sos:()->Unit){
    var now by remember{mutableLongStateOf(System.currentTimeMillis())}
    LaunchedEffect(Unit){while(true){now=System.currentTimeMillis();delay(1000)}}
    val readings=samples.mapNotNull{r->ReadMetric.entries.firstOrNull{it.name==r.metric}?.let{JourneyReading(r.tripId,r.vehicleId,r.phase,it,r.value,r.unit,r.recordedAt,r.source)}}
    val comparisons=JourneyReviewPolicy.compare(readings,tripId,vehicleId,now)
    val latest=events.filter{it.tripId==tripId&&it.vehicleId==vehicleId&&it.phase in setOf("BEFORE","DURING")&&it.kind=="OBD_STORED_CODES"&&it.source==JourneyReviewPolicy.SOURCE&&it.recordedAt in 1..now}.maxByOrNull{it.recordedAt}
    fun stamp(time:Long)=DateFormat.getDateTimeInstance().format(Date(time))
    fun value(r:JourneyReading?):String=if(r==null)"Not recorded" else String.format(Locale.US,"%.1f %s",r.value,r.unit)+" · "+stamp(r.recordedAt)
    OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("Vehicle and journey",style=MaterialTheme.typography.titleMedium)
        Text("Recorded stationary snapshots only. No live monitoring or vehicle safety certification. Adapter and vehicle identity are not independently verified.")
        if(comparisons.isEmpty())Text("No matching recorded readings.")
        comparisons.forEach{row->
            HorizontalDivider()
            Text(row.metric.name.replace('_',' ').lowercase().replaceFirstChar{it.uppercase()},style=MaterialTheme.typography.titleSmall)
            Text("Before: "+value(row.before))
            Text("During: "+value(row.during))
        }
        if(latest==null)Text("Stored diagnostic codes unavailable.")
        else {
            Text("Latest stored code review · "+latest.phase+" · "+stamp(latest.recordedAt),style=MaterialTheme.typography.titleSmall)
            Text(if(DiagnosticSnapshotPolicy.freshForReview(latest.recordedAt,now))"Recent saved review; not a live reading." else "Historical review; request another stationary snapshot if needed.")
            Text(latest.detail)
        }
        Text("If critical dashboard warnings or unsafe symptoms occur, stop safely and seek qualified assistance. Do not rely on missing or historical data.")
        Button(onClick=read,enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Read stationary OBD snapshot")}
        OutlinedButton(onClick=garage,enabled=!busy,modifier=Modifier.fillMaxWidth()){Text("Find garage near selected area")}
        TextButton(onClick=history){Text("View trip evidence")}
        TextButton(onClick=sos){Text("Emergency assistance")}
    }}
}
