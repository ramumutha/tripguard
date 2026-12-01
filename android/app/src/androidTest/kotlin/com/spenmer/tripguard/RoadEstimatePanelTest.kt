package com.spenmer.tripguard
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.spenmer.tripguard.domain.*
import org.junit.Rule
import org.junit.Test

class RoadEstimatePanelTest {
    @get:Rule val rule=createComposeRule()
    private val estimate=RoadRouteEstimate(RouteGeometry("fixture","fixture",listOf(RoutePoint(12.0,77.0),RoutePoint(12.001,77.0)),1000,901000),120,30)
    @Test fun validEstimateShowsSourceAndSchematicDisclosure(){
        rule.setContent{MaterialTheme{RoadEstimatePanel(estimate){2000}}}
        rule.onNodeWithText("Source: fixture").assertExists()
        rule.onNodeWithText("Schematic route shape, not a street map. Not turn-by-turn navigation.").assertExists()
    }
    @Test fun expiredEstimateDoesNotShowDistance(){
        rule.setContent{MaterialTheme{RoadEstimatePanel(estimate){901000}}}
        rule.onNodeWithText("Route estimate expired or unavailable. Request a fresh route.").assertExists()
        rule.onNodeWithText("Source: fixture").assertDoesNotExist()
    }
}
