package com.spenmer.tripguard
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.spenmer.tripguard.domain.AccountStage
import com.spenmer.tripguard.domain.AccountAccessPolicy

@Composable
internal fun VerifiedAccountPanel(controller:AccountController){
    var name by remember(controller.profile?.id){mutableStateOf(controller.profile?.name.orEmpty())}
    var accepted by remember(controller.profile?.id){mutableStateOf(false)}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
        when(controller.stage){
            AccountStage.VERIFYING->Text("Verifying account…")
            AccountStage.ONBOARDING->{
                Text("Complete your profile",style=MaterialTheme.typography.headlineSmall)
                OutlinedTextField(name,{name=it.take(80)},label={Text("Name")},singleLine=true,modifier=Modifier.fillMaxWidth())
                Text("Your name and consent are saved to your verified account. Local preview records are not imported.")
                Row{Checkbox(accepted,{accepted=it});Text("I consent to saving my account profile (v1).",Modifier.padding(top=12.dp))}
                Button(onClick={controller.complete(name,accepted)},enabled=!controller.busy&&AccountAccessPolicy.consentAllowed(name,accepted)){Text("Complete profile")}
            }
            AccountStage.VERIFIED->{
                Text("Verified account",style=MaterialTheme.typography.headlineSmall)
                Text(controller.profile?.name.orEmpty())
                val syncGateway=LocalAccountSyncGateway.current
                if(syncGateway==null)Text("Account trip and vehicle storage is not connected yet. Your local preview records remain separate.")
                else AccountWorkspace(controller,syncGateway)
            }
            else->Text("Account access unavailable.")
        }
        if(controller.busy)LinearProgressIndicator(Modifier.fillMaxWidth())
        controller.notice?.let{Text(it)}
        TextButton(onClick=controller::logout){Text("Sign out")}
    }
}
