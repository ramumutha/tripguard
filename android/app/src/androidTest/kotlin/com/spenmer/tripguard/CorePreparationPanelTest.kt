package com.spenmer.tripguard
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.util.UUID
import java.time.LocalDate
class CorePreparationPanelTest {
    @get:Rule val rule=createComposeRule()
    @Test fun insuranceReminderDisplayed(){
        val vehicle=VehicleRow(UUID.randomUUID().toString(),"Fixture","CAR","PETROL",insuranceExpiry="2026-12-10")
        rule.setContent{MaterialTheme{VehicleReminderPanel(vehicle){LocalDate.parse("2026-12-01")}}}
        rule.onNodeWithText("Insurance renewal: Due soon · 9 days").assertExists()
        rule.onNodeWithText("Next service: Not recorded").assertExists()
    }
    @Test fun serviceDatePersistsAndRemoves(){
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val id=UUID.randomUUID().toString()
        val store=PreviewServiceDates(ctx)
        try{assertTrue(store.set(id,"2026-12-10"));assertEquals("2026-12-10",PreviewServiceDates(ctx).get(id));assertTrue(store.remove(id));assertEquals("",store.get(id))}
        finally{store.remove(id)}
    }
    @Test fun offlineSummaryHonest(){
        rule.setContent{MaterialTheme{OfflineJourneyPanel("Fixture A","Fixture B",listOf("Fixture stop"),emptyList(),"trip","vehicle"){1000}}}
        rule.onNodeWithText("Saved itinerary: on device.").assertExists()
        rule.onNodeWithText("Map tiles, routing and facility results: not downloaded by TripGuard.",substring=true).assertExists()
        rule.onNodeWithText("Saved personal stop notes: 0").assertExists()
    }
}
