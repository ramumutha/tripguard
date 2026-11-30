package com.spenmer.tripguard

import android.speech.tts.TextToSpeech
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.spenmer.tripguard.domain.AdvisorySimulation
import com.spenmer.tripguard.domain.AdvanceAdvisory
import java.util.Locale

@Composable
internal fun AdvisoryPreviewPanel(advanceKm:Int){
    val context=LocalContext.current
    val lifecycle=LocalLifecycleOwner.current.lifecycle
    var result by remember(advanceKm){mutableStateOf<List<AdvanceAdvisory>?>(null)}
    var engine by remember{mutableStateOf<TextToSpeech?>(null)}
    var ready by remember{mutableStateOf(false)}
    var status by remember{mutableStateOf("Voice not initialized.")}
    DisposableEffect(context,lifecycle){
        var active=true
        val tts=TextToSpeech(context.applicationContext){code->
            if(active){ready=code==TextToSpeech.SUCCESS;status=if(ready)"Voice engine initialized. Local voice availability will be checked before playback." else "Voice engine unavailable."}
        }
        engine=tts
        val observer=LifecycleEventObserver{_,event->if(event==Lifecycle.Event.ON_STOP)tts.stop()}
        lifecycle.addObserver(observer)
        onDispose{active=false;lifecycle.removeObserver(observer);tts.stop();tts.shutdown();engine=null;ready=false}
    }
    OutlinedCard(Modifier.fillMaxWidth()){Column(Modifier.padding(14.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
        Text("Advance advisory simulation",style=MaterialTheme.typography.titleMedium)
        Text("Synthetic journey only. No actual road, GPS or facility data. Automatic driving alerts are disabled.")
        Text("Reminder window: "+advanceKm+" km")
        Button(onClick={result=AdvisorySimulation.run(advanceKm)}){Text("Run simulated journey")}
        result?.let{entries->
            Text("Simulated advisories: "+entries.size)
            entries.forEach{entry->Text("Sample rest stop · "+String.format(Locale.US,"%.1f",entry.aheadMetres/1000)+" km ahead")}
            if(entries.isNotEmpty())OutlinedButton(enabled=ready,onClick={
                val tts=engine
                if(tts==null){status="Voice unavailable.";return@OutlinedButton}
                try{
                    val voice=tts.voices.orEmpty().firstOrNull{!it.isNetworkConnectionRequired&&it.locale.language=="en"&&!it.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED)}
                    if(voice==null||tts.setVoice(voice)!=TextToSpeech.SUCCESS){status="Installed offline English voice unavailable.";return@OutlinedButton}
                    val text="Simulation only. A sample rest stop is approaching. Review your planned stop when safely parked."
                    status=if(tts.speak(text,TextToSpeech.QUEUE_FLUSH,null,"tripguard-simulation")==TextToSpeech.SUCCESS)"Voice preview queued; playback not verified." else "Voice preview rejected."
                }catch(_:Exception){status="Local voice unavailable."}
            }){Text("Play sample voice guidance")}
        }
        Text(status,style=MaterialTheme.typography.bodySmall)
        Text("Simulation results are not recorded as real trip evidence.",style=MaterialTheme.typography.bodySmall)
    }}
}
