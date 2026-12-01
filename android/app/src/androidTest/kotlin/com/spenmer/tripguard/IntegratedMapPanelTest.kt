package com.spenmer.tripguard
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import com.spenmer.tripguard.domain.*
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class IntegratedMapPanelTest {
    @get:Rule val rule=createComposeRule()
    private val request=RoadRouteRequest("Fixture A","Fixture B",emptyList(),false)
    @Test fun unavailableProviderDisclosed(){
        rule.setContent{MaterialTheme{IntegratedRoutePanel(request,null,false)}}
        rule.onNodeWithText("In-app road distance and ETA: provider not connected.",substring=true).assertExists()
        rule.onNodeWithText("Calculate road route").assertDoesNotExist()
    }
    @Test fun consentBeforeProviderRequest(){
        var calls=0
        val gateway=object:RoadEstimateGateway{
            override suspend fun estimate(request:RoadRouteRequest):RoadRouteEstimate?{calls++;return null}
        }
        rule.setContent{MaterialTheme{IntegratedRoutePanel(request,gateway,false)}}
        rule.onNodeWithText("Calculate road route").performClick()
        rule.onNodeWithText("Share itinerary with map provider?").assertExists()
        rule.runOnIdle{assertEquals(0,calls)}
        rule.onNodeWithText("Cancel").performClick()
        rule.runOnIdle{assertEquals(0,calls)}
    }
    @Test fun facilityDistanceClearlyLabelled(){
        val result=FacilityResults("fixture",1000,901000,listOf(NearbyFacility("fixture","Fixture station",RouteFacility.FUEL,12.0,77.0,111)))
        rule.setContent{MaterialTheme{NearbyResultsPanel(RouteFacility.FUEL,result){2000}}}
        rule.onNodeWithText("Fixture station",substring=true).assertExists()
        rule.onNodeWithText("Straight-line distances only.",substring=true).assertExists()
    }
    @Test fun staleFacilityHidden(){
        val result=FacilityResults("fixture",1000,901000,emptyList())
        rule.setContent{MaterialTheme{NearbyResultsPanel(RouteFacility.FUEL,result){901000}}}
        rule.onNodeWithText("Facility results expired. Search again.").assertExists()
    }
}
