package com.spenmer.tripguard

import android.content.Context
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.unit.dp

data class ConsumerProfile(val name:String="",val phone:String="",val email:String="",val defaultVehicleId:String="",val advanceKm:Int=5,val aiRequested:Boolean=false)

internal class ConsumerPreferences(context:Context,private val storageName:String="tripguard-consumer-preview") {
    private val store=context.getSharedPreferences(storageName,Context.MODE_PRIVATE)
    private val cipher=AccountPayloadCipher("tripguard.local.profile.v1")
    private val scope="local-profile:"+storageName+":v1"
    fun read():ConsumerProfile=synchronized(lock){
        val payload=store.getString("protected_profile",null)
        if(payload!=null){
            val json=org.json.JSONObject(cipher.open(payload,scope))
            return@synchronized ConsumerProfile(json.getString("name"),json.getString("phone"),json.getString("email"),json.getString("defaultVehicle"),json.getInt("advanceKm"),json.getBoolean("aiRequested"))
        }
        val legacy=ConsumerProfile(store.getString("name","").orEmpty(),store.getString("phone","").orEmpty(),store.getString("email","").orEmpty(),store.getString("defaultVehicle","").orEmpty(),store.getInt("advanceKm",5),store.getBoolean("aiRequested",false))
        if(store.all.isNotEmpty())write(legacy)
        legacy
    }
    fun write(p:ConsumerProfile):Unit=synchronized(lock){
        val json=org.json.JSONObject().put("name",p.name).put("phone",p.phone).put("email",p.email).put("defaultVehicle",p.defaultVehicleId).put("advanceKm",p.advanceKm).put("aiRequested",p.aiRequested)
        val sealed=cipher.seal(json.toString(),scope)
        check(store.edit().clear().putString("protected_profile",sealed).commit()){"Local profile could not be saved"}
    }
    fun clear():Unit=synchronized(lock){check(store.edit().clear().commit()){"Local profile could not be cleared"}}
    companion object{private val lock=Any()}
}

@Composable
private fun WhitePanel(content:@Composable ColumnScope.()->Unit) {
    OutlinedCard(Modifier.fillMaxWidth(),shape=RoundedCornerShape(10.dp),colors=CardDefaults.outlinedCardColors(containerColor=Color.White)) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
    }
}

@Composable
internal fun ConsumerHome(profile:ConsumerProfile,vehicle:VehicleRow?,active:JourneyRow?,history:List<CompletedJourneyRow>,navigate:(Page)->Unit,inspect:()->Unit,plans:List<PlannedTripRow>,newTrip:()->Unit,openRoute:(String)->Unit) {
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(12.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        item { Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(12.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF1E293B))) {
            Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Text(if(active==null) "YOUR NEXT ADVENTURE" else "CURRENT TRIP · LOCAL RECORD",color=Color(0xFFC7D2FE),style=MaterialTheme.typography.labelMedium)
                Text(active?.destination ?: "Where are we going?",color=Color.White,style=MaterialTheme.typography.headlineSmall)
                Text(if(active==null) "Plan your route, review precautions and prepare for departure." else "From "+active.origin.ifBlank{"Unknown origin"},color=Color(0xFFE2E8F0))
                Button(onClick={if(active==null)newTrip() else navigate(Page.JOURNEY)},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp),shape=RoundedCornerShape(8.dp)){Text(if(active==null)"Plan a new trip" else "View current trip")}
                if(active!=null&&active.tripId.isNotBlank())OutlinedButton(onClick={openRoute(active.tripId)},modifier=Modifier.fillMaxWidth(),colors=ButtonDefaults.outlinedButtonColors(contentColor=Color.White)){Text("Route and stops")}
                Text("Navigation and live telemetry not connected",color=Color(0xFFC7D2FE),style=MaterialTheme.typography.labelSmall)
            }
        } }
        if(active==null && plans.isNotEmpty())item{WhitePanel{Text("Upcoming trip",style=MaterialTheme.typography.titleMedium);Text(plans.first().destination);Text(plans.first().departure.ifBlank{"Departure not set"});TextButton(onClick={navigate(Page.JOURNEY)}){Text("View planned trips")}}}
        item { WhitePanel {
            Row(verticalAlignment=Alignment.CenterVertically) {
                TripNavIcon(Page.GARAGE); Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {Text(vehicle?.registration?.takeIf{it.isNotBlank()} ?: vehicle?.name ?: "No selected vehicle",style=MaterialTheme.typography.titleMedium);Text(vehicle?.let{it.name+" · "+it.propulsion} ?: "Register a vehicle for your trip",style=MaterialTheme.typography.bodySmall)}
                TextButton(onClick={navigate(Page.GARAGE)}){Text("Manage vehicles")}
            }
        } }
        item { Text("Travel essentials",style=MaterialTheme.typography.titleLarge) }
        item { Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedCard(modifier=Modifier.weight(1f),onClick=inspect){Column(Modifier.padding(12.dp)){TripNavIcon(Page.HISTORY);Text("Pre-trip check",style=MaterialTheme.typography.titleMedium);Text("Manual safety observations",style=MaterialTheme.typography.bodySmall)}}
            OutlinedCard(modifier=Modifier.weight(1f),onClick={navigate(Page.RESCUE)}){Column(Modifier.padding(12.dp)){Text("SOS",color=MaterialTheme.colorScheme.error,style=MaterialTheme.typography.titleMedium);Text("Roadside help",style=MaterialTheme.typography.titleMedium);Text("Emergency guidance",style=MaterialTheme.typography.bodySmall)}}
        } }
        item { WhitePanel {Text("Discover your next trip",style=MaterialTheme.typography.titleMedium);Text(history.firstOrNull()?.let{"Revisit "+it.destination+" or discover a new destination."} ?: "Find ideas for your next journey in Explore.");TextButton(onClick={navigate(Page.EXPLORE)}){Text("Explore travel ideas →")} } }
        item { WhitePanel {Text("Offline safety",style=MaterialTheme.typography.titleMedium);Text("Local emergency guidance available. Offline map pack not installed.");TextButton(onClick={navigate(Page.RESCUE)}){Text("View safety guidance")} } }
    }
}

@Composable
internal fun ConsumerVehicles(vehicles:List<VehicleRow>,defaultId:String?,setDefault:(String)->Unit,add:()->Unit,capture:()->Unit,edit:(VehicleRow)->Unit,inspect:(VehicleRow)->Unit,history:(VehicleRow)->Unit,experimental:Boolean=true) {
    var filter by rememberSaveable{mutableStateOf("All")}
    var search by rememberSaveable{mutableStateOf("")}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item { Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("My vehicles",style=MaterialTheme.typography.headlineSmall);Text("${vehicles.size} registered on this device")};Button(onClick=add){Text("+ Add")} } }
        item { Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){listOf("All","2W","4W","CV").forEach{value->FilterChip(selected=filter==value,onClick={filter=value},label={Text(value)},modifier=Modifier.weight(1f))}} }
        if(vehicles.isNotEmpty())item{OutlinedTextField(search,{search=it.take(80)},label={Text("Search vehicles")},singleLine=true,modifier=Modifier.fillMaxWidth())}
        item { WhitePanel {Text("Register a vehicle",style=MaterialTheme.typography.titleMedium);Text(if(experimental)"Enter vehicle details or use an optional RC image preview." else "Enter vehicle details manually.");Button(onClick=add,modifier=Modifier.fillMaxWidth()){Text("Add vehicle")};if(experimental)TextButton(onClick=capture){Text("Optional RC capture")} } }
        val visible=vehicles.filter{(filter=="All" || (filter=="2W"&&it.kind=="TWO_WHEELER") || (filter=="4W"&&it.kind=="CAR") || (filter=="CV"&&it.kind=="COMMERCIAL"))&&(search.isBlank()||listOf(it.name,it.registration,it.make,it.model).any{field->field.contains(search.trim(),ignoreCase=true)})}
        if(visible.isEmpty())item{WhitePanel{Text(if(vehicles.isEmpty())"No vehicles registered" else "No matching vehicles");Text(if(vehicles.isEmpty())"Add a vehicle to prepare your first journey." else "Try another category or search.")}}
        items(visible,key={it.id}){v->WhitePanel {
            Row(verticalAlignment=Alignment.CenterVertically){TripNavIcon(Page.GARAGE);Spacer(Modifier.width(12.dp));Column(Modifier.weight(1f)){Text(v.name,style=MaterialTheme.typography.titleLarge);Text(v.registration.ifBlank{v.domain().kind.label}+" · "+v.propulsion)}}
            if(v.id==defaultId)Text("Default trip vehicle",color=MaterialTheme.colorScheme.primary) else Text("Registered vehicle",style=MaterialTheme.typography.labelSmall)
            OutlinedButton(onClick={edit(v)},modifier=Modifier.fillMaxWidth()){Text("Vehicle passport")}
            if(v.id!=defaultId)TextButton(onClick={setDefault(v.id)}){Text("Set as default trip vehicle")}
            VehicleReminderPanel(v)
            Row {TextButton(onClick={inspect(v)}){Text("Vehicle check")};TextButton(onClick={history(v)}){Text("Inspection records")}}
        }}
    }
}

@Composable
internal fun ConsumerProfileScreen(profile:ConsumerProfile,navigate:(Page)->Unit,exit:()->Unit,experimental:Boolean=true) {
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        item {WhitePanel{Text(profile.name.ifBlank{"My profile"},style=MaterialTheme.typography.headlineSmall);Text(if(experimental)"Local development profile · Not a verified account" else "On-device profile · No cloud account");Text("Contact details and preferences are stored on this device.",style=MaterialTheme.typography.bodySmall);TextButton(onClick={navigate(Page.PERSONAL)}){Text("Edit personal and contact details")}}}
        item {WhitePanel{Text("My information",style=MaterialTheme.typography.titleMedium);ProfileLink("My registered vehicles"){navigate(Page.GARAGE)};ProfileLink("Manage trusted contacts"){navigate(Page.CONTACTS)};Text("Vehicle records and trusted contacts are managed separately.",style=MaterialTheme.typography.bodySmall)}}
        item {WhitePanel{Text("Preferences",style=MaterialTheme.typography.titleMedium);ProfileLink("Application settings"){navigate(Page.PREFERENCES)};if(experimental)ProfileLink("Subscription and feature activation"){navigate(Page.SUBSCRIPTION)}}}
        item {WhitePanel{Text("Privacy and data",style=MaterialTheme.typography.titleMedium);ProfileLink("Manage local data"){navigate(Page.PRIVACY)};Text("Export or remove completed journey history and local records.",style=MaterialTheme.typography.bodySmall)}}
        if(experimental)item {WhitePanel{ProfileLink("Explore future features"){navigate(Page.FEATURES)};ProfileLink("View capabilities"){navigate(Page.CAPABILITIES)};ProfileLink("Exit local preview",exit)}}
    }
}
@Composable
private fun ProfileLink(label:String,action:()->Unit){TextButton(onClick=action,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(label);Spacer(Modifier.weight(1f));Text("›")}}

@Composable
internal fun PersonalDetails(profile:ConsumerProfile,experimental:Boolean=true,save:(ConsumerProfile)->Unit) {
    var name by rememberSaveable{mutableStateOf(profile.name)}
    var phone by rememberSaveable{mutableStateOf(profile.phone)}
    var email by rememberSaveable{mutableStateOf(profile.email)}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        item{Text("Personal details",style=MaterialTheme.typography.headlineSmall);Text(if(experimental)"Local debug profile. Use synthetic information; these details are not verified." else "Optional details stored on this device; not verified.")}
        item{OutlinedTextField(name,{name=it.take(80)},label={Text("Display name")},modifier=Modifier.fillMaxWidth())}
        item{OutlinedTextField(phone,{phone=it.take(20)},label={Text("Contact number")},modifier=Modifier.fillMaxWidth())}
        item{OutlinedTextField(email,{email=it.take(254)},label={Text("Contact email")},modifier=Modifier.fillMaxWidth())}
        item{Button(onClick={save(profile.copy(name=name.trim(),phone=phone.trim(),email=email.trim()))},enabled=email.isBlank()||android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches(),modifier=Modifier.fillMaxWidth()){Text("Save profile")}}
    }
}

@Composable
internal fun ConsumerSettings(profile:ConsumerProfile,vehicles:List<VehicleRow>,save:(ConsumerProfile)->Unit) {
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        item{Text("Default trip vehicle",style=MaterialTheme.typography.titleLarge);Text("Used when preparing a new trip. Existing trips retain their selected vehicle.")}
        item{Row(verticalAlignment=Alignment.CenterVertically){RadioButton(selected=profile.defaultVehicleId.isBlank()||vehicles.none{it.id==profile.defaultVehicleId},onClick={save(profile.copy(defaultVehicleId=""))});Text("Choose for each trip")}}
        if(vehicles.isEmpty())item{Text("Register a vehicle first.")}
        items(vehicles,key={it.id}){v->Row(verticalAlignment=Alignment.CenterVertically){RadioButton(selected=profile.defaultVehicleId==v.id,onClick={save(profile.copy(defaultVehicleId=v.id))});Text(v.name)}}
        item{Text("Advance facility reminder preference",style=MaterialTheme.typography.titleMedium);Text("Saved preference only. Live route reminders are not connected.")}
        item{Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf(3,5,10).forEach{km->FilterChip(selected=profile.advanceKm==km,onClick={save(profile.copy(advanceKm=km))},label={Text("$km km")})}}}
        item{RenewalNotificationSettings(vehicles)}
        item{Text("Language and retention controls require further implementation.")}
    }
}
@Composable
internal fun ConsumerExplore(features:()->Unit,shop:()->Unit,experimental:Boolean=true) {
    var section by rememberSaveable{mutableStateOf("Discover")}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        item{Text("Explore",style=MaterialTheme.typography.headlineSmall);Text("Ideas and equipment, separate from trip planning")}
        item{Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf("Discover","Essentials").forEach{label->FilterChip(selected=section==label,onClick={section=label},label={Text(label)},modifier=Modifier.weight(1f))}}}
        if(section=="Discover"){
        item{WhitePanel{Text("Weekend drives",style=MaterialTheme.typography.titleLarge);Text("Explore a hill destination, coastal drive or countryside break. Live destination recommendations are not connected.")}}
        item{WhitePanel{Text("Food, fuel and rest stops",style=MaterialTheme.typography.titleLarge);Text("Route-specific places and availability require a connected map provider.")}}
        }else{
        item{WhitePanel{Text("Vehicle essentials",style=MaterialTheme.typography.titleLarge);Text("Tyre inflator, emergency kit and compatible monitoring devices. Check manufacturer specifications; no product or compatibility is verified.");Button(onClick=shop,modifier=Modifier.fillMaxWidth()){Text("Browse travel essentials")};if(experimental)TextButton(onClick=features){Text("Explore future features")}}}
        }
    }
}
@Composable
internal fun RouteSchematic(origin:String,destination:String) {
    WhitePanel{
        Canvas(Modifier.fillMaxWidth().height(90.dp)){
            val w=size.width;val h=size.height
            val start=Offset(w*.12f,h*.7f);val finish=Offset(w*.88f,h*.22f)
            drawPath(Path().apply{moveTo(start.x,start.y);cubicTo(w*.32f,h*.1f,w*.58f,h*.95f,finish.x,finish.y)},Color(0xFF4F46E5),style=androidx.compose.ui.graphics.drawscope.Stroke(5.dp.toPx()))
            drawCircle(Color(0xFF4F46E5),7.dp.toPx(),start);drawCircle(Color(0xFFDC2626),7.dp.toPx(),finish)
        }
        Text(origin.ifBlank{"Origin"}+" → "+destination.ifBlank{"Destination"},style=MaterialTheme.typography.titleMedium)
        Text("Route sketch only · Not a map or calculated route",style=MaterialTheme.typography.bodySmall)
    }
}
