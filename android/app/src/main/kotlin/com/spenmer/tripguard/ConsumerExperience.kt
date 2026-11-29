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

data class ConsumerProfile(val name:String="",val phone:String="",val email:String="",val defaultVehicleId:String="",val advanceKm:Int=5)

internal class ConsumerPreferences(context:Context) {
    private val store=context.getSharedPreferences("tripguard-consumer-preview",Context.MODE_PRIVATE)
    fun read()=ConsumerProfile(store.getString("name","").orEmpty(),store.getString("phone","").orEmpty(),store.getString("email","").orEmpty(),store.getString("defaultVehicle","").orEmpty(),store.getInt("advanceKm",5))
    fun write(p:ConsumerProfile) { store.edit().putString("name",p.name).putString("phone",p.phone).putString("email",p.email).putString("defaultVehicle",p.defaultVehicleId).putInt("advanceKm",p.advanceKm).apply() }
    fun clear() {store.edit().clear().apply()}
}

@Composable
private fun WhitePanel(content:@Composable ColumnScope.()->Unit) {
    OutlinedCard(Modifier.fillMaxWidth(),shape=RoundedCornerShape(18.dp),colors=CardDefaults.outlinedCardColors(containerColor=Color.White)) {
        Column(Modifier.padding(16.dp),verticalArrangement=Arrangement.spacedBy(8.dp),content=content)
    }
}

@Composable
internal fun ConsumerHome(profile:ConsumerProfile,vehicle:VehicleRow?,active:JourneyRow?,history:List<CompletedJourneyRow>,navigate:(Page)->Unit,inspect:()->Unit) {
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(14.dp)) {
        item { Row(verticalAlignment=Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {Text(if(profile.name.isBlank()) "Ready for your next adventure?" else "Hello, "+profile.name,style=MaterialTheme.typography.headlineSmall);Text("Your travel companion",color=MaterialTheme.colorScheme.onSurfaceVariant)}
            TextButton(onClick={navigate(Page.SETTINGS)}){Text("My profile")}
        } }
        item { WhitePanel {
            Text("Default trip vehicle",style=MaterialTheme.typography.labelMedium)
            Row(verticalAlignment=Alignment.CenterVertically) { TripNavIcon(Page.GARAGE); Spacer(Modifier.width(12.dp)); Column(Modifier.weight(1f)){Text(vehicle?.name ?: "Choose your vehicle",style=MaterialTheme.typography.titleMedium);Text(vehicle?.let{it.registration.ifBlank{it.propulsion}} ?: "Add or select a vehicle",style=MaterialTheme.typography.bodySmall)};TextButton(onClick={navigate(Page.GARAGE)}){Text("Manage vehicles")} }
        } }
        item { Card(Modifier.fillMaxWidth(),shape=RoundedCornerShape(22.dp),colors=CardDefaults.cardColors(containerColor=Color(0xFF142B49))) {
            Column(Modifier.padding(18.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Canvas(Modifier.fillMaxWidth().height(88.dp)) {
                    val w=size.width;val h=size.height
                    drawCircle(Color(0xFFBFDBFE),h*.2f,Offset(w*.78f,h*.22f))
                    drawPath(Path().apply{moveTo(0f,h);lineTo(w*.25f,h*.13f);lineTo(w*.48f,h*.72f);lineTo(w*.7f,h*.22f);lineTo(w,h);close()},Color(0xFF31557C))
                    drawPath(Path().apply{moveTo(w*.35f,h);quadraticBezierTo(w*.85f,h*.55f,w*.52f,h*.15f);quadraticBezierTo(w*.95f,h*.55f,w*.65f,h);close()},Color(0xFF60A5FA))
                }
                Text(if(active==null) "YOUR NEXT ADVENTURE" else "CURRENT TRIP · LOCAL RECORD",color=Color(0xFFBFDBFE),style=MaterialTheme.typography.labelMedium)
                Text(active?.destination ?: "Where are we going?",color=Color.White,style=MaterialTheme.typography.headlineSmall)
                Text(if(active==null) "Plan a route and prepare your vehicle." else "From "+active.origin.ifBlank{"Unknown origin"},color=Color(0xFFE2E8F0))
                Button(onClick={navigate(Page.JOURNEY)},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(if(active==null)"Plan a new trip" else "View current trip")}
            }
        } }
        item { Text("Travel essentials",style=MaterialTheme.typography.titleLarge) }
        item { Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick=inspect,modifier=Modifier.weight(1f).heightIn(min=56.dp)){Text("Pre-trip check")}
            OutlinedButton(onClick={navigate(Page.RESCUE)},modifier=Modifier.weight(1f).heightIn(min=56.dp)){Text("Roadside help")}
        } }
        item { WhitePanel {Text("Discover your next trip",style=MaterialTheme.typography.titleMedium);Text(history.firstOrNull()?.let{"Revisit "+it.destination+" or explore somewhere new."} ?: "Your recent destinations will appear after you record a trip.");TextButton(onClick={navigate(Page.EXPLORE)}){Text("Explore travel ideas")} } }
        item { WhitePanel {Text("Travel essentials for your vehicle",style=MaterialTheme.typography.titleMedium);Text("Check tyre pressure equipment, emergency kit and manufacturer-compatible accessories before departure.");TextButton(onClick={navigate(Page.EXPLORE)}){Text("Explore accessories")} } }
    }
}

@Composable
internal fun ConsumerVehicles(vehicles:List<VehicleRow>,defaultId:String?,setDefault:(String)->Unit,add:()->Unit,capture:()->Unit,edit:(VehicleRow)->Unit,inspect:(VehicleRow)->Unit,history:(VehicleRow)->Unit) {
    var filter by rememberSaveable{mutableStateOf("All")}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
        item { Row(verticalAlignment=Alignment.CenterVertically){Column(Modifier.weight(1f)){Text("My vehicles",style=MaterialTheme.typography.headlineSmall);Text("${vehicles.size} registered on this device")};Button(onClick=add){Text("+ Add")} } }
        item { Row(horizontalArrangement=Arrangement.spacedBy(5.dp)){listOf("All","2W","4W","CV").forEach{value->FilterChip(selected=filter==value,onClick={filter=value},label={Text(value)},modifier=Modifier.weight(1f))}} }
        item { WhitePanel {Text("Register a vehicle",style=MaterialTheme.typography.titleMedium);Text("Select an RC image or capture a preview. Confirm details manually.");Button(onClick=capture,modifier=Modifier.fillMaxWidth()){Text("Optional RC capture")};TextButton(onClick=add){Text("Add vehicle")} } }
        val visible=vehicles.filter{filter=="All" || (filter=="2W"&&it.kind=="TWO_WHEELER") || (filter=="4W"&&it.kind=="CAR") || (filter=="CV"&&it.kind=="COMMERCIAL")}
        if(visible.isEmpty())item{WhitePanel{Text("No vehicles in this category");Text("Add a vehicle to prepare your first journey.")}}
        items(visible,key={it.id}){v->WhitePanel {
            Row(verticalAlignment=Alignment.CenterVertically){TripNavIcon(Page.GARAGE);Spacer(Modifier.width(12.dp));Column(Modifier.weight(1f)){Text(v.name,style=MaterialTheme.typography.titleLarge);Text(v.registration.ifBlank{v.domain().kind.label}+" · "+v.propulsion)}}
            if(v.id==defaultId)Text("Default trip vehicle",color=MaterialTheme.colorScheme.primary) else TextButton(onClick={setDefault(v.id)}){Text("Set as default")}
            TextButton(onClick={edit(v)}){Text("Vehicle passport · RC · Insurance · Service notes")}
            Row {TextButton(onClick={inspect(v)}){Text("Vehicle check")};TextButton(onClick={history(v)}){Text("Inspection records")}}
        }}
    }
}

@Composable
internal fun ConsumerProfileScreen(profile:ConsumerProfile,navigate:(Page)->Unit,exit:()->Unit) {
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
        item {WhitePanel{Text(profile.name.ifBlank{"My profile"},style=MaterialTheme.typography.headlineSmall);Text("Local development profile · Not a verified account");TextButton(onClick={navigate(Page.PERSONAL)}){Text("Edit personal and contact details")}}}
        item {WhitePanel{Text("My information",style=MaterialTheme.typography.titleMedium);ProfileLink("My registered vehicles"){navigate(Page.GARAGE)};ProfileLink("Manage trusted contacts"){navigate(Page.CONTACTS)};Text("Driving licence and optional medical information: not yet supported.",style=MaterialTheme.typography.bodySmall)}}
        item {WhitePanel{Text("Preferences and privacy",style=MaterialTheme.typography.titleMedium);ProfileLink("Application settings"){navigate(Page.PREFERENCES)};ProfileLink("Manage local data"){navigate(Page.PRIVACY)};Text("History retention and subscription settings: pending.",style=MaterialTheme.typography.bodySmall)}}
        item {WhitePanel{ProfileLink("Explore future features"){navigate(Page.FEATURES)};ProfileLink("View capabilities"){navigate(Page.CAPABILITIES)};ProfileLink("Exit local preview",exit)}}
    }
}
@Composable
private fun ProfileLink(label:String,action:()->Unit){TextButton(onClick=action,modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(label);Spacer(Modifier.weight(1f));Text("›")}}

@Composable
internal fun PersonalDetails(profile:ConsumerProfile,save:(ConsumerProfile)->Unit) {
    var name by rememberSaveable{mutableStateOf(profile.name)}
    var phone by rememberSaveable{mutableStateOf(profile.phone)}
    var email by rememberSaveable{mutableStateOf(profile.email)}
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        item{Text("Personal details",style=MaterialTheme.typography.headlineSmall);Text("Local debug profile. Use synthetic information; these details are not verified.")}
        item{OutlinedTextField(name,{name=it.take(80)},label={Text("Display name")},modifier=Modifier.fillMaxWidth())}
        item{OutlinedTextField(phone,{phone=it.take(20)},label={Text("Contact number")},modifier=Modifier.fillMaxWidth())}
        item{OutlinedTextField(email,{email=it.take(254)},label={Text("Contact email")},modifier=Modifier.fillMaxWidth())}
        item{Button(onClick={save(profile.copy(name=name.trim(),phone=phone.trim(),email=email.trim()))},enabled=email.isBlank()||android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches(),modifier=Modifier.fillMaxWidth()){Text("Save profile")}}
    }
}

@Composable
internal fun ConsumerSettings(profile:ConsumerProfile,vehicles:List<VehicleRow>,save:(ConsumerProfile)->Unit) {
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        item{Text("Default trip vehicle",style=MaterialTheme.typography.titleLarge)}
        if(vehicles.isEmpty())item{Text("Register a vehicle first.")}
        items(vehicles,key={it.id}){v->Row(verticalAlignment=Alignment.CenterVertically){RadioButton(selected=profile.defaultVehicleId==v.id,onClick={save(profile.copy(defaultVehicleId=v.id))});Text(v.name)}}
        item{Text("Advance facility reminder preference",style=MaterialTheme.typography.titleMedium);Text("Saved preference only. Live route reminders are not connected.")}
        item{Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){listOf(3,5,10).forEach{km->FilterChip(selected=profile.advanceKm==km,onClick={save(profile.copy(advanceKm=km))},label={Text("$km km")})}}}
        item{Text("Language, notification permissions and retention controls require further implementation.")}
    }
}
@Composable
internal fun ConsumerExplore(features:()->Unit) {
    LazyColumn(Modifier.fillMaxSize(),contentPadding=PaddingValues(16.dp),verticalArrangement=Arrangement.spacedBy(12.dp)){
        item{Text("Explore",style=MaterialTheme.typography.headlineSmall);Text("Ideas for your next journey")}
        item{WhitePanel{Text("Weekend drives",style=MaterialTheme.typography.titleLarge);Text("Explore a hill destination, coastal drive or countryside break. Live destination recommendations are not connected.")}}
        item{WhitePanel{Text("Food, fuel and rest stops",style=MaterialTheme.typography.titleLarge);Text("Route-specific places and availability require a connected map provider.")}}
        item{WhitePanel{Text("Vehicle essentials",style=MaterialTheme.typography.titleLarge);Text("Tyre inflator, emergency kit and compatible monitoring devices. Check manufacturer specifications; no product or compatibility is verified.");TextButton(onClick=features){Text("Explore future features")}}}
    }
}
@Composable
internal fun RouteSchematic(origin:String,destination:String) {
    WhitePanel{
        Canvas(Modifier.fillMaxWidth().height(90.dp)){
            val w=size.width;val h=size.height
            val start=Offset(w*.12f,h*.7f);val finish=Offset(w*.88f,h*.22f)
            drawPath(Path().apply{moveTo(start.x,start.y);cubicTo(w*.32f,h*.1f,w*.58f,h*.95f,finish.x,finish.y)},Color(0xFF2563EB),style=androidx.compose.ui.graphics.drawscope.Stroke(5.dp.toPx()))
            drawCircle(Color(0xFF2563EB),7.dp.toPx(),start);drawCircle(Color(0xFFDC2626),7.dp.toPx(),finish)
        }
        Text(origin.ifBlank{"Origin"}+" → "+destination.ifBlank{"Destination"},style=MaterialTheme.typography.titleMedium)
        Text("Route sketch only · Not a map or calculated route",style=MaterialTheme.typography.bodySmall)
    }
}
