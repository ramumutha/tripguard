package com.spenmer.tripguard
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.spenmer.tripguard.domain.VehicleReminderPolicy
import kotlinx.coroutines.*
import java.time.LocalDate

internal val LocalAccountSettingsGateway=staticCompositionLocalOf<AccountSettingsGateway?>{null}
private fun current(controller:AccountController,lease:SyncLease):Boolean{
    val now=controller.syncLease()
    return now?.owner==lease.owner&&now.session===lease.session
}
private fun settingsError(e:Exception)=if(e is IdentityFailure&&e.status==409)"Server version changed. Reload before saving; no automatic overwrite." else "Server operation unavailable. No confirmation received."
@Composable
internal fun SyncedAccountSettings(controller:AccountController,lease:SyncLease,gateway:AccountSettingsGateway){
    var value by remember(lease.session){mutableStateOf<ServerSettings?>(null)}
    var notice by remember(lease.session){mutableStateOf("Load server preferences to edit.")}
    var busy by remember(lease.session){mutableStateOf(false)}
    val scope=rememberCoroutineScope()
    fun run(action:suspend ()->ServerSettings){
        if(busy||!current(controller,lease))return
        busy=true
        scope.launch{
            try{val response=action();if(current(controller,lease)){value=response;notice="Server preferences confirmed."}}
            catch(e:CancellationException){throw e}catch(e:Exception){if(current(controller,lease))notice=settingsError(e)}
            finally{busy=false}
        }
    }
    OutlinedButton(enabled=!busy,onClick={run{gateway.settings(lease.session)}}){Text("Load server preferences")}
    value?.let{v->
        WorkspaceChoice("Server advance reminder",v.advance.toString(),listOf("3","5","10")){if(!busy)value=v.copy(advance=it.toInt())}
        Row{Switch(v.ai,{value=v.copy(ai=it)},enabled=!busy);Text("Request advanced AI support",Modifier.padding(top=12.dp))}
        Button(enabled=!busy,onClick={run{gateway.saveSettings(lease.session,v)}}){Text("Save server preferences")}
    }
    Text(notice)
    Text("Draft changes require Save. AI preference does not grant a paid entitlement.")
}
@Composable
internal fun SyncedVehicleReminders(controller:AccountController,lease:SyncLease,vehicle:String,gateway:AccountSettingsGateway){
    var value by remember(lease.session,vehicle){mutableStateOf<ServerReminders?>(null)}
    var busy by remember(lease.session,vehicle){mutableStateOf(false)}
    var notice by remember(lease.session,vehicle){mutableStateOf("Load server renewal dates.")}
    val scope=rememberCoroutineScope()
    fun run(action:suspend ()->ServerReminders){
        if(busy||!current(controller,lease))return
        busy=true
        scope.launch{
            try{val response=action();if(current(controller,lease)){value=response;notice="Server reminder dates confirmed."}}
            catch(e:CancellationException){throw e}catch(e:Exception){if(current(controller,lease))notice=settingsError(e)}
            finally{busy=false}
        }
    }
    OutlinedButton(enabled=!busy,onClick={run{gateway.reminders(lease.session,vehicle)}}){Text("Load server reminders")}
    value?.let{v->
        OutlinedTextField(v.service,{value=v.copy(service=it.take(10))},label={Text("Next service (YYYY-MM-DD)")},enabled=!busy,modifier=Modifier.fillMaxWidth())
        OutlinedTextField(v.insurance,{value=v.copy(insurance=it.take(10))},label={Text("Insurance renewal (YYYY-MM-DD)")},enabled=!busy,modifier=Modifier.fillMaxWidth())
        Text("Service: "+reminderText(VehicleReminderPolicy.evaluate(v.service,LocalDate.now())))
        Text("Insurance: "+reminderText(VehicleReminderPolicy.evaluate(v.insurance,LocalDate.now())))
        Button(enabled=!busy&&VehicleReminderPolicy.validDate(v.service)&&VehicleReminderPolicy.validDate(v.insurance),onClick={run{gateway.saveReminders(lease.session,vehicle,v)}}){Text("Save server reminders")}
    }
    Text(notice)
    Text("User-entered dates. No verified coverage or scheduled account notifications.")
}
