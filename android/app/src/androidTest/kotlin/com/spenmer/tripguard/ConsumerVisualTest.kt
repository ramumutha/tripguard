package com.spenmer.tripguard

import android.graphics.Bitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

@OptIn(ExperimentalTestApi::class)
class ConsumerVisualTest {
    @get:Rule val rule=createComposeRule()
    private val car=VehicleRow("fixture-car","Fixture car","CAR","PETROL",registration="TEST123",make="Fixture",model="Example")
    private val plan=PlannedTripRow("fixture-trip","Fixture origin","Fixture destination",car.id,car.name,"","","Mixed","120","No preference")
    private fun show(content:@Composable ()->Unit){
        rule.setContent{TripGuardTheme{Surface(Modifier.fillMaxSize()){content()}}}
    }
    private fun capture(name:String){
        rule.waitForIdle()
        val context=InstrumentationRegistry.getInstrumentation().targetContext
        val runId=InstrumentationRegistry.getArguments().getString("u3RunId") ?: "standalone"
        require(runId.matches(Regex("[a-zA-Z0-9_-]{1,64}")))
        val output=InstrumentationRegistry.getArguments().getString("additionalTestOutputDir")
        val folder=if(output.isNullOrBlank()) File(context.filesDir,"u3-visual/"+runId) else File(output,"u3-visual/"+runId)
        check(folder.isDirectory||folder.mkdirs())
        val automation=InstrumentationRegistry.getInstrumentation().uiAutomation
        val bitmap=checkNotNull(automation.takeScreenshot()){ "Display screenshot unavailable" }
        try { File(folder,name+".png").outputStream().use{check(bitmap.compress(Bitmap.CompressFormat.PNG,100,it))} } finally { bitmap.recycle() }
    }
    private fun scroll(text:String){rule.onNode(hasScrollAction()).performScrollToNode(hasText(text))}
    @Test fun welcomeScreenshot(){
        show{LoginPreview{}}
        rule.onNodeWithText("Welcome").assertExists()
        capture("01-welcome")
    }
    @Test fun homeCurrentTripShortcut(){
        var route=""
        show{ConsumerHome(ConsumerProfile(),car,plan.active(100),emptyList(),{}, {},emptyList(),{}, {route=it})}
        rule.onNodeWithText("View current trip").assertExists()
        capture("02-home-active")
        rule.onNodeWithText("Route and stops").performClick()
        rule.runOnIdle{assertEquals(plan.id,route)}
    }
    @Test fun vehicleSearchAndDefault(){
        var selected=""
        show{ConsumerVehicles(listOf(car),null,{selected=it},{},{},{},{},{})}
        capture("03-vehicles")
        rule.onNodeWithText("Search vehicles").performTextInput("unmatched")
        scroll("No matching vehicles")
        rule.onNodeWithText("No matching vehicles").assertExists()
        scroll("Search vehicles")
        rule.onNodeWithText("Search vehicles").performTextClearance()
        scroll("Set as default trip vehicle")
        rule.onNodeWithText("Set as default trip vehicle").performClick()
        rule.runOnIdle{assertEquals(car.id,selected)}
    }
    @Test fun plannerReviewAndSave(){
        var saved:PlannedTripRow?=null
        show{JourneyPlanner(listOf(car),car.id,null,emptyList(),false,{}, {}, {}, {},plan.id,{saved=it})}
        capture("04-planner")
        rule.onNodeWithText("Origin").performTextInput("Fixture origin")
        scroll("Destination")
        rule.onNodeWithText("Destination").performTextInput("Fixture destination")
        scroll("Review journey")
        rule.onNodeWithText("Review journey").performClick()
        rule.onNodeWithText("Review your journey").assertExists()
        rule.onNodeWithText("Save planned trip").performClick()
        rule.runOnIdle{assertEquals(plan.id,saved?.id);assertEquals(car.id,saved?.vehicleId)}
    }
    @Test fun tripStartAndEndConfirmation(){
        var active by mutableStateOf<JourneyRow?>(null)
        var plans by mutableStateOf(listOf(plan))
        show{TripCentre(plans,active,emptyList(),listOf(car),false,{}, {active=it.active(100);plans=emptyList()}, {}, {active=null}, {_,_,_->}, {}, {}, {}, {}, {})}
        rule.onNodeWithText("Planned").performClick()
        capture("05-trips-planned")
        scroll("Start trip")
        rule.onNodeWithText("Start trip").performClick()
        rule.onNodeWithText("Start local trip").performClick()
        scroll("Active")
        rule.onNodeWithText("Active").performClick()
        capture("06-trips-active")
        scroll("End trip")
        rule.onNodeWithText("End trip").performClick()
        rule.onNodeWithText("End this trip?").assertExists()
        rule.onNodeWithText("Cancel").performClick()
        rule.runOnIdle{assertEquals(plan.id,active?.tripId)}
    }
    @Test fun routeSectionsAndConsent(){
        var requests=0
        show{RouteExperience(plan.origin,plan.destination,"","No preference","120",5,false,emptyList(),{_,_->},plan.id,car.id,emptyList(),{},{},{}){_,_,_->requests++}}
        capture("07-route")
        rule.onNodeWithText("Open directions in Maps").performClick()
        rule.onNodeWithText("Open external Maps?").assertExists()
        rule.onNodeWithText("Cancel").performClick()
        rule.runOnIdle{assertEquals(0,requests)}
        rule.onNodeWithText("Stops").performClick()
        capture("08-stops")
        rule.onNodeWithText("Facilities near a planned area").assertExists()
        rule.onNodeWithText("Vehicle").performClick()
        capture("09-diagnostics")
        rule.onNodeWithText("No matching recorded readings.").assertExists()
    }
    @Test fun exploreScreens(){
        show{ConsumerExplore({}, {})}
        capture("10-explore-discover")
        rule.onNodeWithText("Essentials").performClick()
        rule.onNodeWithText("Browse travel essentials").assertExists()
        capture("11-explore-essentials")
    }
    @Test fun profileScreen(){
        show{ConsumerProfileScreen(ConsumerProfile(name="Fixture profile"),{}, {})}
        rule.onNodeWithText("Fixture profile").assertExists()
        capture("12-profile")
    }
}
