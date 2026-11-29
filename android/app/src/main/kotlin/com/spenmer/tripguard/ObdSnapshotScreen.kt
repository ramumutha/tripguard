package com.spenmer.tripguard

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import com.spenmer.tripguard.domain.DiagnosticSnapshotPolicy
import com.spenmer.tripguard.domain.DtcReadState
import kotlinx.coroutines.delay

@Composable
@SuppressLint("MissingPermission")
internal fun ObdSnapshotScreen(tripId:String,vehicleId:String,phase:String,vehicleName:String,busy:Boolean,save:(ObdSnapshot)->Unit){
    val context=LocalContext.current
    val adapter=remember{context.getSystemService(BluetoothManager::class.java)?.adapter}
    val scope=rememberCoroutineScope()
    var devices by remember{mutableStateOf(emptyList<BluetoothDevice>())}
    var message by remember{mutableStateOf("Select a previously paired, compatible classic Bluetooth OBD adapter.")}
    var running by remember{mutableStateOf(false)}
    var selected by remember{mutableStateOf<BluetoothDevice?>(null)}
    var snapshot by remember{mutableStateOf<ObdSnapshot?>(null)}
    var now by remember{mutableLongStateOf(System.currentTimeMillis())}
    LaunchedEffect(snapshot){while(snapshot!=null){now=System.currentTimeMillis();delay(1000)}}
    val readings=snapshot?.readings.orEmpty()
    val fresh=snapshot?.let{DiagnosticSnapshotPolicy.freshForReview(it.dtcAt,now)&&it.readings.all{r->DiagnosticSnapshotPolicy.freshForReview(r.recordedAt,now)}}==true
    fun refresh(){
        try{
            if(adapter==null){message="Bluetooth hardware unavailable.";return}
            if(!adapter.isEnabled){message="Enable Bluetooth in Android settings.";return}
            devices=adapter.bondedDevices.toList()
            selected=null
            snapshot=null
            message=if(devices.isEmpty())"No paired devices. Pair your adapter in Android settings." else "Confirm the adapter belongs to this vehicle."
        }catch(_:SecurityException){message="Bluetooth permission required."}
    }
    val permission=rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()){granted->if(granted)refresh() else message="Bluetooth permission denied. Manual safety checks remain available."}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)){
        item{Text("Vehicle diagnostics",style=MaterialTheme.typography.headlineSmall);Text(vehicleName);Text("Experimental read-only snapshot · "+if(phase=="BEFORE")"Before trip" else "Rest stop")}
        item{Text("Only use when safely parked. Confirm the selected adapter is installed in this vehicle. Compatibility and ECU identity are not independently verified.")}
        item{OutlinedButton(onClick={if(Build.VERSION.SDK_INT>=31 && context.checkSelfPermission(Manifest.permission.BLUETOOTH_CONNECT)!=PackageManager.PERMISSION_GRANTED)permission.launch(Manifest.permission.BLUETOOTH_CONNECT) else refresh()},enabled=!running){Text("Find paired adapters")};Text(message)}
        items(devices){device->Row{RadioButton(selected=selected==device,onClick={selected=device;snapshot=null},enabled=!running);Text(runCatching{device.name}.getOrNull() ?: "Unnamed paired device",Modifier.padding(top=12.dp))}}
        item{Button(onClick={
            val device=selected ?: return@Button
            running=true;snapshot=null;message="Reading supported parameters…"
            scope.launch{
                try{snapshot=readObdSnapshot(device);now=System.currentTimeMillis();message="Snapshot attempt complete. Review received and unavailable results before saving."}
                catch(e:CancellationException){throw e}
                catch(_:Exception){message="Connection or response failed. Check the adapter and retry while parked."}
                finally{running=false}
            }
        },enabled=selected!=null&&!running&&!busy&&tripId.isNotBlank()&&vehicleId.isNotBlank(),modifier=Modifier.fillMaxWidth()){Text(if(running)"Reading…" else "Read stationary snapshot")}}
        items(readings){r->OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp)){Text(r.metric.name.replace('_',' '),style=MaterialTheme.typography.titleMedium);Text("${r.value} ${r.metric.unit}");Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(r.recordedAt)),style=MaterialTheme.typography.bodySmall)}}}
        snapshot?.let{result->item{OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){Text("Stored diagnostic codes",style=MaterialTheme.typography.titleMedium);Text(if(result.dtc.state==DtcReadState.UNAVAILABLE)"Unavailable" else result.dtc.codes.joinToString(", ").ifBlank{"None reported"});Text(DiagnosticSnapshotPolicy.guidance(result.dtc));Text(if(fresh)"Recent snapshot · not live monitoring" else "Snapshot stale · read again before saving")}};Button(onClick={if(DiagnosticSnapshotPolicy.freshForReview(result.dtcAt,System.currentTimeMillis())&&result.readings.all{DiagnosticSnapshotPolicy.freshForReview(it.recordedAt,System.currentTimeMillis())})save(result)},enabled=fresh&&!busy&&!running,modifier=Modifier.fillMaxWidth()){Text("Save snapshot to trip")}}}
    }
}
