package com.spenmer.tripguard

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

internal class LocalOnboarding(context:Context){
    private val prefs=context.getSharedPreferences("tripguard-local-onboarding",Context.MODE_PRIVATE)
    fun accepted()=prefs.getInt("notice_version",0)==1
    fun accept()=prefs.edit().putInt("notice_version",1).commit()
    fun reset()=prefs.edit().clear().commit()
}

@Composable
internal fun LocalWelcome(enter:()->Boolean){
    var checked by remember{mutableStateOf(false)}
    var failed by remember{mutableStateOf(false)}
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),verticalArrangement=Arrangement.spacedBy(16.dp)){
        Text("TripGuard",style=MaterialTheme.typography.headlineLarge)
        Text("Prepare smarter. Travel confidently.",style=MaterialTheme.typography.titleMedium)
        Text("Plan journeys, manage vehicles and keep essential trip information on this device.")
        Text("No account or internet required for saved records. Anyone with access to this unlocked app can view your local information. External map searches and emergency calls use other apps or networks. No live monitoring, automatic dispatch or verified safety assessment.")
        Row{Checkbox(checked,{checked=it});Text("I understand how local records and external services work.",Modifier.padding(top=12.dp))}
        Button(onClick={failed=!enter()},enabled=checked,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Get started")}
        if(failed)Text("Could not save your preference. Please retry.")
        Text("You can manage or remove local records in Profile. This is not a verified account.",style=MaterialTheme.typography.bodySmall)
    }
}
