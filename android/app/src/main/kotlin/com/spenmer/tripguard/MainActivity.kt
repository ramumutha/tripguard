package com.spenmer.tripguard

import android.content.Intent
import androidx.core.net.toUri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import androidx.lifecycle.viewmodel.compose.viewModel
import com.spenmer.tripguard.domain.*
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            TripGuardTheme { TripGuard() }
        }
    }
}

private data class LocalSnapshot(val vehicles: List<VehicleRow>, val history: List<InspectionPreview>, val journey: JourneyRow?, val contacts: List<TrustedContactRow>, val completed: List<CompletedJourneyRow>)
data class InspectionPreview(val vehicle: String, val finding: Finding, val completed: Int, val total: Int, val vehicleId: String = "", val tripId: String = "", val phase: String = "", val recordedAt: Long = 0)
class TripGuardViewModel(application: Application) : AndroidViewModel(application) {
    private lateinit var dao: LocalDao
    internal var workspaceStarted = false; private set
    var vehicleRows by mutableStateOf(emptyList<VehicleRow>()); private set
    var vehicles by mutableStateOf(emptyList<Vehicle>()); private set
    var history by mutableStateOf(emptyList<InspectionPreview>()); private set
    var journey by mutableStateOf<JourneyRow?>(null); private set
    var contacts by mutableStateOf(emptyList<TrustedContactRow>()); private set
    var plans by mutableStateOf(emptyList<PlannedTripRow>()); private set
    var completedJourneys by mutableStateOf(emptyList<CompletedJourneyRow>()); private set
    var ready by mutableStateOf(false); private set
    var busy by mutableStateOf(false); private set
    var failure by mutableStateOf<String?>(null); private set
    // Do not initialize Room or collect history on welcome/SOS-only startup.
    fun startWorkspace() {
        if (workspaceStarted) return
        workspaceStarted = true
        viewModelScope.launch {
            try {
                dao = withContext(Dispatchers.IO) { LocalDatabase.get(getApplication<Application>()).dao() }
                val records = combine(dao.vehicles(), dao.inspections(), dao.journey(), dao.contacts(), dao.completedJourneys()) { v, h, j, contacts, completed ->
                    LocalSnapshot(v, h.map { InspectionPreview(it.vehicle, Finding.valueOf(it.finding), it.completed, it.total, it.vehicleId, it.tripId, it.phase, it.recordedAt) }, j, contacts, completed)
                }
                combine(records, dao.plannedTrips()) { snapshot, planned ->
                    Triple(snapshot, planned, snapshot.vehicles.map { it.domain() })
                }.flowOn(Dispatchers.Default).collect { (snapshot, planned, domainVehicles) ->
                    vehicleRows = snapshot.vehicles; vehicles = domainVehicles; history = snapshot.history
                    journey = snapshot.journey; contacts = snapshot.contacts; completedJourneys = snapshot.completed
                    plans = planned; ready = true
                }
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { ready = false; failure = "Local records unavailable. Restart the app to retry." }
        }
    }
    fun dismissFailure() { failure = null }
    private fun change(after: () -> Unit = {}, operation: suspend () -> Unit) {
        if (!ready || busy) return
        busy = true
        viewModelScope.launch {
            try { operation(); after() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { failure = "Local change could not be saved. Please retry." }
            finally { busy = false }
        }
    }
    fun save(v: VehicleRow, after: () -> Unit) = change(after) {
        dao.saveVehicle(v)
    }
    fun remove(id: String, after: () -> Unit) = change(after) { dao.deleteVehicle(id) }
    fun record(record: InspectionPreview, after: () -> Unit) = change(after) {
        dao.recordTripCheck(InspectionRow(vehicle = record.vehicle, finding = record.finding.name,
            completed = record.completed, total = record.total, recordedAt = System.currentTimeMillis(), vehicleId = record.vehicleId, tripId = record.tripId, phase = record.phase))
    }
    fun startJourney(plan: JourneyRow) = change {
        check(vehicles.any { it.id == plan.vehicleId })
        check(dao.start(plan.copy(startedAt = System.currentTimeMillis(), tripId = plan.tripId.ifBlank { UUID.randomUUID().toString() })) != -1L)
    }
    fun savePlan(plan: PlannedTripRow, after: () -> Unit) = change(after) { check(vehicles.any { it.id == plan.vehicleId }); dao.savePlanWithEvidence(plan, System.currentTimeMillis()) }
    fun beginPlan(plan: PlannedTripRow) = change { check(vehicles.any { it.id == plan.vehicleId }); dao.beginPlan(plan, System.currentTimeMillis()) }
    fun deletePlan(id: String) = change { dao.deletePlan(id) }
    fun tripEvents(id:String) = dao.tripEvents(id)
    fun saveOfflineStop(id:String,note:OfflineStop,after:()->Unit) = change(after){dao.saveOfflineStop(id,note)}
    fun telemetry(id:String) = dao.telemetry(id)
    internal fun saveDiagnosticSnapshot(tripId:String,vehicleId:String,phase:String,snapshot:ObdSnapshot,after:()->Unit) = change(after){
        val now=System.currentTimeMillis()
        check(DiagnosticSnapshotPolicy.freshForReview(snapshot.dtcAt,now)&&snapshot.readings.all{DiagnosticSnapshotPolicy.freshForReview(it.recordedAt,now)})
        val rows=snapshot.readings.map{TelemetryRow(tripId=tripId,vehicleId=vehicleId,phase=phase,metric=it.metric.name,value=it.value,unit=it.metric.unit,recordedAt=it.recordedAt,source="OBD_SPP_UNVERIFIED")}
        dao.recordDiagnosticSnapshot(rows,tripId,vehicleId,phase,snapshot.dtc,snapshot.dtcAt)
    }
    fun recordRouteAction(id:String,kind:String,detail:String,after:()->Unit) = change(after){dao.recordRouteAction(id,kind,detail,System.currentTimeMillis())}
    fun reviewOffline(id:String) = change { dao.recordOfflineReview(id,System.currentTimeMillis()) }
    fun endJourney() = change { dao.end(System.currentTimeMillis()) }
    fun saveContact(row: TrustedContactRow, after: () -> Unit) = change(after) { dao.saveContact(row) }
    fun removeContact(id: String, after: () -> Unit) = change(after) { dao.deleteContact(id) }
    internal suspend fun exportLocal():String=LocalDataExport.snapshot(getApplication<Application>(),LocalDatabase.get(getApplication<Application>()))
    var localProfile by mutableStateOf(ConsumerProfile()); private set
    var profileReady by mutableStateOf(false); private set
    private var profileLoading=false
    private val localPrefs by lazy { ConsumerPreferences(getApplication<Application>()) }
    fun loadLocalProfile(){
        if(profileReady||profileLoading)return
        profileLoading=true
        viewModelScope.launch{
            try{localProfile=kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){localPrefs.read()};profileReady=true}
            catch(e:CancellationException){throw e}catch(_:Exception){failure="Local profile unavailable. Existing records have not been overwritten."}
            finally{profileLoading=false}
        }
    }
    fun saveLocalProfile(value:ConsumerProfile,after:()->Unit={})=change(after){
        check(profileReady)
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){localPrefs.write(value)}
        localProfile=value
    }
    fun clearCompletedHistory(after:()->Unit)=change(after){dao.clearCompletedHistory()}
    fun clearPreview(after: () -> Unit) = change(after) {
        dao.clearInactiveLocalRecords()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){
            localPrefs.clear()
            PreviewServiceDates(getApplication<Application>()).clear()
            PreviewRenewalScheduler(getApplication<Application>()).clear()
            check(LocalOnboarding(getApplication<Application>()).reset())
        }
        localProfile=ConsumerProfile()
        profileReady=true
    }
}
enum class Page(val title: String) { FEATURES("Feature catalogue"), FEATURE("Feature preview"), RC_CAPTURE("RC capture"), VISUAL_CAPTURE("Visual capture"), CONTACTS("Trusted contacts"), PREPARE("Journey preparedness"), REST_STOP("Rest-stop check"), WELCOME("Welcome"), CAPABILITIES("Vehicle capabilities"), PRIVACY("Privacy and local data"), HOME("Home"), GARAGE("Vehicles"), ADD("Vehicle profile"),
    INSPECTION("Safety inspection"), HISTORY("Inspection history"), JOURNEY("Journey"),
    RESCUE("Emergency assistance"), SETTINGS("Profile"), EXPLORE("Explore"), PERSONAL("Personal details"), PREFERENCES("App settings"), PLAN("Plan a trip"), SUBSCRIPTION("Subscription"), SHOP("Travel essentials"), EVIDENCE("Trip evidence"), OFFLINE("Offline safety"), OBD("Vehicle diagnostics"), ROUTE("Route and stops") }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TripGuard(vm: TripGuardViewModel = viewModel()) {
    var page by rememberSaveable { mutableStateOf(Page.WELCOME) }
    var returnTo by rememberSaveable { mutableStateOf(Page.GARAGE) }
    var inspectionTrip by rememberSaveable { mutableStateOf("") }
    var inspectionPhase by rememberSaveable { mutableStateOf("VEHICLE") }
    var evidenceTrip by rememberSaveable { mutableStateOf("") }
    var planId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var selectedId by rememberSaveable { mutableStateOf<String?>(null) }
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }
    var feature by rememberSaveable { mutableStateOf(Feature.GUARDIAN) }
    var localPreview by rememberSaveable { mutableStateOf(false) }
    val plannerState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val context = LocalContext.current
    val debug = (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
    val account: AccountController = viewModel(factory = remember { object : androidx.lifecycle.ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T = AccountController(null) as T
    } })
    LaunchedEffect(account,account.stage) { while(account.stage!=AccountStage.SIGNED_OUT){ account.recheck(); kotlinx.coroutines.delay(1000) } }
    val onboarding=remember(context){LocalOnboarding(context)}
    var localAccepted by remember{mutableStateOf(onboarding.accepted())}
    val publicLocal=!debug && com.spenmer.tripguard.domain.OfflineReleasePolicy.localAllowed(localAccepted,account.stage)
    val previewAccess = publicLocal || AccountAccessPolicy.previewAllowed(debug,localPreview,account.stage)
    LaunchedEffect(publicLocal){if(publicLocal&&page==Page.WELCOME)page=Page.HOME}
    val experimental=com.spenmer.tripguard.domain.OfflineReleasePolicy.experimentalAllowed(debug)
    val unavailable= setOf(Page.FEATURES,Page.FEATURE,Page.SUBSCRIPTION,Page.CAPABILITIES,Page.OBD,Page.RC_CAPTURE,Page.VISUAL_CAPTURE)
    LaunchedEffect(page,experimental){if(!experimental&&page in unavailable)page=Page.HOME}
    LaunchedEffect(previewAccess){if(previewAccess){vm.startWorkspace();vm.loadLocalProfile()}}
    val profile=vm.localProfile
    val updateProfile: (ConsumerProfile) -> Unit = { vm.saveLocalProfile(it) }
    val defaultVehicle = vm.vehicleRows.firstOrNull { it.id == profile.defaultVehicleId }
    val openFeature: (Feature) -> Unit = { feature = it; page = Page.FEATURE }
    val navigate: (Page) -> Unit = { page = it }
    BackHandler(page != Page.HOME && page != Page.WELCOME) { page = if (!previewAccess) Page.WELCOME else when (page) { Page.FEATURE -> Page.FEATURES; Page.FEATURES -> Page.SETTINGS; Page.PERSONAL, Page.PREFERENCES, Page.SUBSCRIPTION -> Page.SETTINGS; Page.PLAN, Page.EVIDENCE, Page.OFFLINE, Page.OBD, Page.ROUTE -> Page.JOURNEY; Page.SHOP -> Page.EXPLORE; Page.HISTORY -> Page.GARAGE; Page.INSPECTION -> if (inspectionPhase == "VEHICLE") Page.GARAGE else Page.JOURNEY; Page.ADD -> returnTo; Page.RC_CAPTURE -> returnTo; Page.VISUAL_CAPTURE -> Page.INSPECTION; Page.PREPARE, Page.REST_STOP -> Page.JOURNEY; Page.CONTACTS -> Page.RESCUE; else -> Page.HOME } }
    Scaffold(
        topBar = { TopAppBar(title = { Text(if (page == Page.WELCOME) "" else if (page == Page.HOME) "TripGuard" else page.title) },
            actions = { if (page != Page.RESCUE) Button(onClick = { page = Page.RESCUE }, colors = ButtonDefaults.buttonColors(containerColor=MaterialTheme.colorScheme.error), shape=RoundedCornerShape(8.dp)) { Text("SOS") } }) },
        bottomBar = {
            if (previewAccess && page != Page.WELCOME) NavigationBar(containerColor = Color.White) {
                listOf(Page.HOME, Page.GARAGE, Page.JOURNEY, Page.EXPLORE, Page.SETTINGS).forEach { target ->
                    NavigationBarItem(selected = page == target, onClick = { page = target },
                        icon = { TripNavIcon(target) },
                        label = { Text(when(target) { Page.JOURNEY -> "Trips"; else -> target.title }) },
                        colors = NavigationBarItemDefaults.colors(indicatorColor = Color(0xFFE0E7FF)))
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            if (previewAccess && page != Page.WELCOME) Text(if(debug)"Local preview · No live monitoring" else "On-device records · No live monitoring", Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (previewAccess && vm.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if(previewAccess) vm.failure?.let { message -> Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) { Text(message, Modifier.weight(1f)); TextButton(onClick = vm::dismissFailure) { Text("Dismiss") } } }
            Box(Modifier.weight(1f)) {
                if(page!=Page.RESCUE && account.stage!=AccountStage.SIGNED_OUT){
                    VerifiedAccountPanel(account)
                } else if(page!=Page.RESCUE && !previewAccess){
                    if(debug)LoginPreview { localPreview=true;page=Page.HOME } else LocalWelcome { if(onboarding.accept()){localAccepted=true;page=Page.HOME;true}else false }
                } else if (page != Page.RESCUE && page != Page.WELCOME && (!vm.ready||!vm.profileReady)) {
                    Column(Modifier.padding(16.dp)) { Text("Local storage is loading or unavailable."); if (vm.failure != null) Text("Restart the app to retry.") }
                } else if(!experimental&&page in unavailable){Text("Not available in this release.")} else when(page) {
                    Page.HOME -> ConsumerHome(profile, defaultVehicle, vm.journey, vm.completedJourneys, navigate, { selectedId = defaultVehicle?.id; inspectionTrip = ""; inspectionPhase = "VEHICLE"; page = Page.INSPECTION }, vm.plans,{planId=UUID.randomUUID().toString();page=Page.PLAN},{evidenceTrip=it;page=Page.ROUTE})
                    Page.FEATURES -> FeatureCatalogue(openFeature)
                    Page.FEATURE -> FeaturePreview(feature, openFeature) { page = Page.FEATURES }
                    Page.GARAGE -> ConsumerVehicles(vm.vehicleRows, defaultVehicle?.id, { updateProfile(profile.copy(defaultVehicleId = it)) }, { returnTo = Page.GARAGE; editingId = null; page = Page.ADD }, { returnTo = Page.GARAGE; page = Page.RC_CAPTURE }, { returnTo = Page.GARAGE; editingId = it.id; page = Page.ADD }, { selectedId = it.id; inspectionTrip = ""; inspectionPhase = "VEHICLE"; page = Page.INSPECTION }, { selectedId = it.id; page = Page.HISTORY },experimental)
                    Page.ADD -> VehicleForm(vm.vehicleRows.firstOrNull { it.id == editingId }, {
                        vm.save(it) { PreviewRenewalScheduler(context).update(vm.vehicleRows.filterNot { row -> row.id==it.id }+it); page = returnTo }
                    }, { vm.remove(it) { PreviewServiceDates(context).remove(it); PreviewRenewalScheduler(context).removeVehicle(it); page = returnTo } }, { page = returnTo })
                    Page.INSPECTION -> Inspection(if(inspectionPhase=="VEHICLE") vm.vehicles else vm.vehicles.filter { it.id==selectedId }, selectedId, {
                        selectedId = it.vehicleId
                        vm.record(it.copy(tripId=inspectionTrip, phase=inspectionPhase)) { page = if (inspectionPhase == "VEHICLE") Page.HISTORY else Page.JOURNEY }
                    }, { editingId = null; page = Page.ADD }, { page = Page.VISUAL_CAPTURE },experimental)
                    Page.HISTORY -> History(vm.history.filter { selectedId == null || it.vehicleId == selectedId }, { page = Page.INSPECTION })
                    Page.RC_CAPTURE -> CapturePreview(true) { editingId = null; page = Page.ADD }
                    Page.VISUAL_CAPTURE -> CapturePreview(false) { page = Page.INSPECTION }
                    Page.JOURNEY -> TripCentre(vm.plans, vm.journey, vm.completedJourneys, vm.vehicleRows, vm.busy, { planId=UUID.randomUUID().toString(); page=Page.PLAN }, vm::beginPlan, vm::deletePlan, vm::endJourney,
                        { id, trip, phase -> selectedId=id; inspectionTrip=trip; inspectionPhase=phase; page=Page.INSPECTION }, { evidenceTrip=it; page=Page.EVIDENCE }, { page=Page.RESCUE }, { evidenceTrip=it; page=Page.OFFLINE }, { evidenceTrip=it; page=Page.OBD }, { evidenceTrip=it; page=Page.ROUTE },experimental)
                    Page.PLAN -> plannerState.SaveableStateProvider(planId) { JourneyPlanner(vm.vehicleRows, defaultVehicle?.id, null, emptyList(), vm.busy, vm::startJourney, vm::endJourney, { returnTo=Page.PLAN; editingId=null; page=Page.ADD }, { selectedId=it; inspectionTrip=""; inspectionPhase="VEHICLE"; page=Page.INSPECTION }, planId, { vm.savePlan(it) { page=Page.JOURNEY } }) }
                    Page.EVIDENCE -> { val events by remember(evidenceTrip){vm.tripEvents(evidenceTrip)}.collectAsState(initial=emptyList()); val samples by remember(evidenceTrip){vm.telemetry(evidenceTrip)}.collectAsState(initial=emptyList()); TripEvidence(evidenceTrip, vm.history, events, samples) }
                    Page.OBD -> { val plan=vm.plans.firstOrNull{it.id==evidenceTrip}; val active=vm.journey?.takeIf{it.tripId==evidenceTrip}; if(plan==null && active==null) Text("Trip unavailable") else ObdSnapshotScreen(evidenceTrip,plan?.vehicleId ?: active!!.vehicleId,if(plan!=null)"BEFORE" else "DURING",plan?.vehicleName ?: active!!.vehicleName,vm.busy){vm.saveDiagnosticSnapshot(evidenceTrip,plan?.vehicleId ?: active!!.vehicleId,if(plan!=null)"BEFORE" else "DURING",it){page=Page.EVIDENCE}} }
                    Page.ROUTE -> {
                        val plan=vm.plans.firstOrNull{it.id==evidenceTrip}
                        val active=vm.journey?.takeIf{it.tripId==evidenceTrip}
                        if(plan==null&&active==null) Text("Trip unavailable")
                        else key(evidenceTrip) { val routeEvents by remember(evidenceTrip){vm.tripEvents(evidenceTrip)}.collectAsState(initial=emptyList()); val routeSamples by remember(evidenceTrip){vm.telemetry(evidenceTrip)}.collectAsState(initial=emptyList()); RouteExperience(plan?.origin ?: active!!.origin,plan?.destination ?: active!!.destination,plan?.stops ?: active!!.stops,plan?.routePreference ?: active!!.routePreference,plan?.distanceKm ?: active!!.distanceKm,profile.advanceKm,vm.busy,routeEvents,{note,after->vm.saveOfflineStop(evidenceTrip,note,after)},evidenceTrip,plan?.vehicleId ?: active!!.vehicleId,routeSamples,{page=Page.OBD},{page=Page.EVIDENCE},{page=Page.RESCUE},experimental){kind,detail,after->vm.recordRouteAction(evidenceTrip,kind,detail,after)} }
                    }
                    Page.OFFLINE -> OfflineSafety(evidenceTrip, vm.busy, {vm.reviewOffline(evidenceTrip)}, {page=Page.RESCUE})
                    Page.SUBSCRIPTION -> SubscriptionPreferences(profile,updateProfile)
                    Page.SHOP -> AccessoryPreview()
                    Page.PREPARE -> JourneyPreparation { page = Page.JOURNEY }
                    Page.REST_STOP -> RestStop { selectedId = null; page = Page.INSPECTION }
                    Page.CONTACTS -> TrustedContacts(vm.contacts, vm.busy, vm::saveContact, vm::removeContact)
                    Page.RESCUE -> Rescue(if (previewAccess) ({ page = Page.CONTACTS }) else null)
                    Page.SETTINGS -> ConsumerProfileScreen(profile, navigate, { localPreview = false; selectedId = null; editingId = null; page = Page.WELCOME },experimental)
                    Page.PERSONAL -> PersonalDetails(profile,experimental) { vm.saveLocalProfile(it){page=Page.SETTINGS} }
                    Page.PREFERENCES -> ConsumerSettings(profile, vm.vehicleRows, updateProfile)
                    Page.EXPLORE -> ConsumerExplore({ page = Page.FEATURES }, { page=Page.SHOP },experimental)
                    Page.WELCOME -> if(debug)LoginPreview { localPreview=true;page=Page.HOME } else LocalWelcome { if(onboarding.accept()){localAccepted=true;page=Page.HOME;true}else false }
                    Page.CAPABILITIES -> Capabilities()
                    Page.PRIVACY -> Privacy(vm.busy,vm::exportLocal,vm.journey!=null,vm.completedJourneys.size,{after->vm.clearCompletedHistory(after)}) { vm.clearPreview { selectedId = null; editingId = null; if(!debug){localAccepted=false;page=Page.WELCOME}else page=Page.HOME } }
                }
            }
        }
    }
}
@Composable
private fun Body(content: LazyListScopeBody) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) { content.invoke(this) }
}
private typealias LazyListScopeBody = androidx.compose.foundation.lazy.LazyListScope.() -> Unit

@Composable
private fun ActionCard(title: String, detail: String, button: String, action: () -> Unit) {
    OutlinedCard(Modifier.fillMaxWidth(), colors = CardDefaults.outlinedCardColors(containerColor = Color.White)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyMedium)
            TextButton(onClick = action, modifier = Modifier.heightIn(min = 48.dp)) { Text(button + "") }
        }
    }
}
@Composable
private fun Inspection(vehicles: List<Vehicle>, initialId: String?, save: (InspectionPreview) -> Unit, add: () -> Unit, capture: () -> Unit,experimental:Boolean=true) {
    var chosen by rememberSaveable { mutableStateOf(initialId ?: vehicles.firstOrNull()?.id) }
    LaunchedEffect(vehicles) { if (vehicles.none { it.id == chosen }) chosen = vehicles.firstOrNull()?.id }
    val vehicle = vehicles.firstOrNull { it.id == chosen }
    val observationSaver = mapSaver(
        save = { state: SnapshotStateMap<String, Observation> -> state.mapValues { it.value.name } },
        restore = { saved -> mutableStateMapOf<String, Observation>().apply {
            saved.forEach { (key, value) -> this[key] = Observation.valueOf(value as String) }
        } }
    )
    val observations = rememberSaveable(chosen, saver = observationSaver) { mutableStateMapOf<String, Observation>() }
    var detailId by rememberSaveable(chosen) { mutableStateOf<String?>(null) }
    var pendingVehicle by remember { mutableStateOf<String?>(null) }
    val checks = vehicle?.let(SafetyPolicy::checklist).orEmpty()
    val result = SafetyPolicy.assess(checks.map { observations[it.id] ?: Observation.UNKNOWN })
    val detail = checks.firstOrNull { it.id == detailId }
    if (detail != null) {
        BackHandler { detailId = null }
        InspectionComponent(detail, observations[detail.id] ?: Observation.UNKNOWN, { choice -> observations[detail.id] = choice; detailId = null }, { detailId = null })
        return
    }
    Body {
        if (vehicles.isEmpty()) item { ActionCard("Add a vehicle", "Inspection guidance depends on vehicle type.", "Add vehicle", add) }
        else {
            item { Text("Select vehicle", style = MaterialTheme.typography.titleMedium) }
            items(vehicles, key = { it.id }) { v -> Row(verticalAlignment = Alignment.CenterVertically) {
                RadioButton(selected = chosen == v.id, onClick = { if (chosen != v.id && observations.isNotEmpty()) pendingVehicle = v.id else chosen = v.id }); Text(v.name)
            } }
            if(experimental)item { OutlinedButton(onClick = capture, enabled = observations.isEmpty(), modifier = Modifier.fillMaxWidth()) { Text("Preview visual capture") }; if (observations.isNotEmpty()) Text("Finish or leave this checklist before opening the separate camera preview.") }
            item { Text("Only inspect while safely parked. Follow the owner's manual. Unknown checks do not count as completed.") }
            if (vehicle != null) item {
                val observed = checks.count { observations[it.id] in listOf(Observation.NO_VISIBLE_CONCERN, Observation.POTENTIAL_CONCERN, Observation.CRITICAL) }
                Text("$observed of ${checks.size} components observed", style = MaterialTheme.typography.titleMedium)
                LinearProgressIndicator(progress = { if (checks.isEmpty()) 0f else observed.toFloat() / checks.size }, modifier = Modifier.fillMaxWidth())
            }
            items(checks, key = { it.id }) { check ->
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(check.title, style = MaterialTheme.typography.titleMedium)
                        Text(observationLabel(observations[check.id] ?: Observation.UNKNOWN))
                        OutlinedButton(onClick = { detailId = check.id }, modifier = Modifier.fillMaxWidth()) { Text("Check " + check.title) }
                    }
                }
            }
            if (vehicle != null) item {
                Text(result.name.replace('_', ' '), style = MaterialTheme.typography.titleLarge)
                Text(SafetyPolicy.advice(result))
                Button(onClick = { save(InspectionPreview(vehicle.name, result, checks.count {
                    val o = observations[it.id] ?: Observation.UNKNOWN
                    o != Observation.UNKNOWN && o != Observation.NOT_APPLICABLE
                }, checks.size, vehicle.id)) }, modifier = Modifier.fillMaxWidth()) { Text("Record observations") }
            }
        }
    }
    pendingVehicle?.let { target ->
        AlertDialog(onDismissRequest = { pendingVehicle = null }, title = { Text("Change inspection vehicle?") },
            text = { Text("Unsaved observations for the current vehicle will be discarded.") },
            confirmButton = { TextButton(onClick = { chosen = target; pendingVehicle = null }) { Text("Change vehicle") } },
            dismissButton = { TextButton(onClick = { pendingVehicle = null }) { Text("Cancel") } })
    }
}
@Composable
private fun History(history: List<InspectionPreview>, inspect: () -> Unit) = Body {
    if (history.isEmpty()) item { Text("No inspection records on this device.") }
    items(history.reversed()) { h ->
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp)) {
                Text(h.vehicle, style = MaterialTheme.typography.titleMedium)
                Text(if(h.vehicleId.isBlank()) "Legacy record · vehicle identity unverified" else h.phase.ifBlank{"Vehicle check"})
                if(h.recordedAt > 0) Text(java.text.DateFormat.getDateTimeInstance().format(java.util.Date(h.recordedAt)), style=MaterialTheme.typography.bodySmall)
                Text(h.finding.name.replace('_',' '))
                Text("${h.completed} observed / ${h.total} listed checks")
                Text(SafetyPolicy.advice(h.finding))
            }
        }
    }
    item { Button(onClick = inspect, modifier = Modifier.fillMaxWidth()) { Text("New inspection") } }
}
@Composable
private fun JourneyPreparation(back: () -> Unit) = Body {
    item { Text("Prepare before departure", style = MaterialTheme.typography.headlineSmall) }
    item { Text("Review your owner's manual, fuel or charge, tyre condition, warning lights and required professional maintenance.") }
    item { Text("Plan suitable rest stops and assistance options. Save essential contact numbers and offline directions before departure.") }
    item { Text("This is a manual checklist, not live route, weather, traffic or roadworthiness assessment.") }
    item { Button(onClick = back, modifier = Modifier.fillMaxWidth()) { Text("Back to journey") } }
}
@Composable
private fun RestStop(inspect: () -> Unit) = Body {
    item { Text("Check only when safely parked", style = MaterialTheme.typography.headlineSmall) }
    item { Text("Review dashboard warnings and unusual smells, leaks or visible damage. Never open a hot coolant cap. Stop travel and seek qualified assistance for critical concerns.") }
    item { Button(onClick = inspect, modifier = Modifier.fillMaxWidth()) { Text("Open safety inspection") } }
}
@Composable
private fun Rescue(contacts: (() -> Unit)?) {
    val context = LocalContext.current
    var confirmNumber by rememberSaveable { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf(false) }
    Body {
        item { Text("Emergency assistance", style = MaterialTheme.typography.headlineMedium) }
        item { Text("If driving, stop safely first. If there is fire, smoke, injury or immediate danger, move to safety when possible and contact emergency services.") }
        item { ActionCard("112 • India emergency", "Police, fire or medical emergency. Opens your phone dialer; no call is made automatically.", "Open 112 dialer") { confirmNumber = "112" } }
        item { ActionCard("1033 • National highways", "For applicable national highway assistance in India. Availability depends on location and network.", "Open 1033 dialer") { confirmNumber = "1033" } }
        item { Text("No network? Calls and messages may be unavailable. Do not assume help has been notified. Use safe alternatives or seek nearby assistance when possible.") }
        item { EmergencyLocation() }
        if (contacts != null) item { ActionCard("Trusted contacts", "Open a saved contact dialer manually. No automated alerts.", "Manage trusted contacts", contacts) }
        item { Text("Automated dispatch is not implemented. Sharing is user-controlled.") }
        item { Text("Overheating or steam: stop safely, switch off the engine, follow the manufacturer manual and seek assistance. Never open a hot coolant cap.") }
        item { Text("Tyre or brake concern: stop safely and arrange professional assistance; do not rely on a visual check to continue.") }
        if (error) item { Text("No dialer available. Use another phone if possible.", color = MaterialTheme.colorScheme.error) }
    }
    confirmNumber?.let { number ->
        AlertDialog(onDismissRequest = { confirmNumber = null }, title = { Text("Open phone dialer?") },
            text = { Text("You must choose to place the call. TripGuard cannot confirm delivery or dispatch.") },
            confirmButton = { TextButton(onClick = {
                confirmNumber = null
                try { context.startActivity(Intent(Intent.ACTION_DIAL, "tel:$number".toUri())); error = false }
                catch (_: android.content.ActivityNotFoundException) { error = true }
            }) { Text("Open dialer") } },
            dismissButton = { TextButton(onClick = { confirmNumber = null }) { Text("Cancel") } })
    }
}
@Composable
private fun Settings(privacy: () -> Unit, capabilities: () -> Unit, contacts: () -> Unit, features: () -> Unit, exitPreview: () -> Unit) = Body {
    item { ActionCard("Future features", "Explore non-operational feature previews.", "Explore future features", features) }
    item { ActionCard("Trusted contacts", "Manage local emergency contacts.", "Manage trusted contacts", contacts) }
    item { ActionCard("Privacy and local data", "Review or clear local records.", "Manage local data", privacy) }
    item { ActionCard("Vehicle capabilities", "Understand supported and unavailable checks.", "View capabilities", capabilities) }
    item { TextButton(onClick = exitPreview, modifier = Modifier.heightIn(min = 48.dp)) { Text("Exit local preview") } }
    item { Text("Local preview", style = MaterialTheme.typography.headlineSmall) }
    item { Text("No account, internet permission or cloud synchronisation. Records are stored locally on this device.") }
    item { Text("Device integrations, AI diagnosis and remote Guardian functionality are not available in this build.") }
    item { Text("Safety limitation: TripGuard is not a replacement for professional inspections, manufacturer warnings or emergency services.") }
}

@Composable
private fun Capabilities() = Body {
    item { Text("Supported in this preview", style = MaterialTheme.typography.titleLarge) }
    item { Text("Manual vehicle profiles, stationary visual observations and local destination recording.") }
    item { Text("Not available", style = MaterialTheme.typography.titleLarge) }
    item { Text("Automated camera diagnosis, live sensor data, automatic emergency dispatch and background monitoring. Foreground location sharing is available only when you request it.") }
    item { Text("Vehicle-specific checks depend on equipment fitted. Follow the manufacturer's manual; unknown checks cannot establish safety.") }
}
@Composable
private fun Privacy(busy:Boolean,export:suspend ()->String,activeTrip:Boolean,completedCount:Int,clearHistory:(()->Unit)->Unit,clear: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    var confirmHistory by remember { mutableStateOf(false) }
    val context=LocalContext.current
    val scope=rememberCoroutineScope()
    var exporting by remember{mutableStateOf(false)}
    var pending by remember{mutableStateOf<String?>(null)}
    var message by remember{mutableStateOf("")}
    val picker=androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json")){uri->
        val data=pending
        pending=null
        if(uri!=null&&data!=null){
            scope.launch{
                try{
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO){context.contentResolver.openOutputStream(uri,"wt")?.use{it.write(data.toByteArray(Charsets.UTF_8))}?:error("Output unavailable")}
                    message="Local records exported."
                }catch(e:CancellationException){throw e}catch(_:Exception){message="Export could not be saved; inspect the destination file."}finally{exporting=false}
            }
        }else{exporting=false;message="Export cancelled."}
    }
    Body {
        item { Text("Your local data", style = MaterialTheme.typography.titleLarge) }
        item { Text("Vehicle profiles, inspection summaries, journeys and trusted contacts are stored locally. No cloud transmission or account.") }
        item { Text("Export creates an unencrypted JSON file at a destination you choose. It may contain personal details, trip history and trusted contacts. Protect the file; TripGuard cannot delete external copies.") }
        item { OutlinedButton(enabled=!busy&&!exporting,onClick={
            exporting=true;message=""
            scope.launch{
                try{pending=export();picker.launch("tripguard-local-records.json")}
                catch(e:CancellationException){throw e}catch(_:Exception){pending=null;exporting=false;message="Export unavailable or exceeds the supported size limit."}
            }
        },modifier=Modifier.fillMaxWidth()){Text("Export local records")} }
        if(message.isNotBlank())item{Text(message)}
        item{Text("Completed journey retention",style=MaterialTheme.typography.titleMedium);Text("Remove completed trips and their linked evidence when no longer needed. Export first if you want a copy. Planned trips, vehicle profiles and independent vehicle inspections remain.")}
        item{OutlinedButton(enabled=!busy&&!exporting&&!activeTrip&&completedCount>0,onClick={confirmHistory=true},modifier=Modifier.fillMaxWidth()){Text("Delete completed trip history ("+completedCount+")")}}
        if(activeTrip)item{Text("End the active trip before clearing records.")}
        item { OutlinedButton(enabled=!busy&&!exporting&&!activeTrip,onClick = { confirm = true }, modifier = Modifier.fillMaxWidth()) { Text("Clear all local data") } }
    }
    if(confirmHistory)AlertDialog(onDismissRequest={confirmHistory=false},title={Text("Delete completed trip history?")},text={Text("Completed trips and their linked inspection records, notes and diagnostic evidence will be removed. This cannot be undone. Exported copies are unaffected.")},confirmButton={TextButton(enabled=!activeTrip&&!busy&&!exporting,onClick={confirmHistory=false;clearHistory{message="Completed trip history removed."}}){Text("Delete history")}},dismissButton={TextButton(onClick={confirmHistory=false}){Text("Cancel")}})
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        title = { Text("Clear local records?") },
        text = { Text("All vehicle profiles, observations, journeys and trusted contacts will be removed. This cannot be undone.") },
        confirmButton = { TextButton(enabled=!activeTrip&&!busy&&!exporting,onClick = { confirm = false; clear() }) { Text("Clear data") } },
        dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
}
