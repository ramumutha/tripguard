package com.spenmer.tripguard
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject
import java.time.LocalDate
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

internal val LocalAccountPrivacyGateway=staticCompositionLocalOf<AccountPrivacyGateway?>{null}

@Composable
internal fun AccountPrivacySettings(controller:AccountController,store:AccountSyncStore,lease:SyncLease,busy:Boolean,refresh:()->Unit){
    val gateway=LocalAccountPrivacyGateway.current
    val context=LocalContext.current
    val prefs=remember(context){AccountLocalPreferences(context)}
    val scope=rememberCoroutineScope()
    var advance by remember(lease.owner){mutableIntStateOf(prefs.advance(lease.owner))}
    var ai by remember(lease.owner){mutableStateOf(prefs.ai(lease.owner))}
    var working by remember(lease.session){mutableStateOf(false)}
    var notice by remember(lease.session){mutableStateOf("")}
    var confirm by remember(lease.session){mutableStateOf("")}
    var typed by remember(lease.session){mutableStateOf("")}
    var exportText by remember(lease.session){mutableStateOf<String?>(null)}
    fun valid():Boolean{val current=controller.syncLease();return current?.owner==lease.owner&&current.session===lease.session}
    val save=rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")){uri->
        val data=exportText
        exportText=null
        if(uri!=null&&data!=null&&valid()){
            working=true
            scope.launch{
                try{
                    withContext(Dispatchers.IO){context.contentResolver.openOutputStream(uri)?.use{it.write(data.toByteArray(Charsets.UTF_8))}?:error("Output unavailable")}
                    if(valid())notice="Current account records exported."
                }catch(e:CancellationException){throw e}catch(_:Exception){notice="Export could not be saved."}finally{working=false}
            }
        }
    }
    Text("Account preferences",style=MaterialTheme.typography.titleMedium)
    val server=LocalAccountSettingsGateway.current
    if(server!=null)SyncedAccountSettings(controller,lease,server)
    else {
    WorkspaceChoice("Advance reminder",advance.toString(),listOf("3","5","10")){if(valid()&&prefs.setAdvance(lease.owner,it.toInt()))advance=it.toInt()}
    Row{Switch(ai,{if(valid()&&prefs.setAi(lease.owner,it))ai=it});Text("Request advanced AI support",Modifier.padding(top=12.dp,start=8.dp))}
    Text("Preferences are device-local. No paid entitlement verified.")
    }
    Text("Account privacy",style=MaterialTheme.typography.titleMedium)
    Text("Export includes current server records, not all revisions or device notes. Local cache removal does not delete the server account.")
    OutlinedButton(enabled=!busy&&!working&&gateway!=null,onClick={
        working=true
        scope.launch{
            try{
                val data=gateway?.export(lease.session)?:error("Unavailable")
                if(!valid())return@launch
                val parsed=JSONObject(data)
                require(parsed.getJSONObject("profile").getString("id")==lease.owner&&parsed.getInt("format_version")==1)
                exportText=data;save.launch("tripguard-account.json")
            }catch(e:CancellationException){throw e}catch(_:Exception){notice="Account export unavailable."}finally{working=false}
        }
    }){Text("Export current account records")}
    OutlinedButton(enabled=!busy&&!working,onClick={confirm="cache"}){Text("Clear local account cache")}
    // Erasure remains intentionally gated until fresh provider reauthentication is available.
    Text("Permanent server account deletion requires fresh identity verification. Not enabled in this client.")
    if(notice.isNotBlank())Text(notice)
    if(confirm=="cache")AlertDialog(onDismissRequest={confirm="";typed=""},title={Text("Clear local account data?")},text={
        Column{Text("Removes cached records, queued unsynchronized changes and local account preferences for this account only. Server records remain. Type CLEAR to confirm.")
            OutlinedTextField(typed,{typed=it.take(5)},label={Text("Confirmation")})}
    },confirmButton={TextButton(enabled=typed=="CLEAR"&&!working&&!busy,onClick={
        confirm="";typed="";working=true
        scope.launch{
            try{
                if(!valid())return@launch
                withContext(Dispatchers.IO){store.purgeOwner(lease.owner,true);check(prefs.clear(lease.owner))}
                if(valid()){advance=5;ai=false;notice="Local account data cleared. Synchronize to reload server records.";refresh()}
            }catch(e:CancellationException){throw e}catch(_:Exception){notice="Local cleanup incomplete. Review and retry."}finally{working=false}
        }
    }){Text("Clear local data")}},dismissButton={TextButton(onClick={confirm="";typed=""}){Text("Cancel")}})
}

@Composable
internal fun AccountServiceReminder(owner:String,vehicle:String){
    val context=LocalContext.current
    val prefs=remember(context){AccountLocalPreferences(context)}
    var date by remember(owner,vehicle){mutableStateOf(prefs.service(owner,vehicle))}
    var draft by remember(owner,vehicle){mutableStateOf(date)}
    var edit by remember(owner,vehicle){mutableStateOf(false)}
    Text("Next service: "+reminderText(com.spenmer.tripguard.domain.VehicleReminderPolicy.evaluate(date,LocalDate.now())))
    TextButton(onClick={draft=date;edit=true}){Text("Set account service date")}
    Text("Saved on this device only; not synchronized.",style=MaterialTheme.typography.bodySmall)
    if(edit)AlertDialog(onDismissRequest={edit=false},title={Text("Next service date")},text={OutlinedTextField(draft,{draft=it.take(10)},label={Text("YYYY-MM-DD; blank removes")})},confirmButton={
        TextButton(enabled=com.spenmer.tripguard.domain.VehicleReminderPolicy.validDate(draft),onClick={if(prefs.setService(owner,vehicle,draft)){date=draft;edit=false}}){Text("Save")}
    },dismissButton={TextButton(onClick={edit=false}){Text("Cancel")}})
}
