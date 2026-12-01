package com.spenmer.tripguard.domain
import java.time.LocalDate
import org.junit.Assert.*
import org.junit.Test
class CorePreparationPolicyTest {
    private val today=LocalDate.parse("2026-12-01")
    @Test fun missingDate(){assertEquals(ReminderState.NOT_RECORDED,VehicleReminderPolicy.evaluate("",today).state)}
    @Test fun invalidDate(){assertEquals(ReminderState.INVALID,VehicleReminderPolicy.evaluate("2026-02-30",today).state)}
    @Test fun overdue(){assertEquals(DateReminder(ReminderState.OVERDUE,-1),VehicleReminderPolicy.evaluate("2026-11-30",today))}
    @Test fun today(){assertEquals(ReminderState.DUE_TODAY,VehicleReminderPolicy.evaluate("2026-12-01",today).state)}
    @Test fun thirtyDays(){assertEquals(DateReminder(ReminderState.DUE_SOON,30),VehicleReminderPolicy.evaluate("2026-12-31",today))}
    @Test fun thirtyOneDays(){assertEquals(ReminderState.UPCOMING,VehicleReminderPolicy.evaluate("2027-01-01",today).state)}
    @Test fun serviceWindow(){assertEquals(ReminderState.DUE_SOON,VehicleReminderPolicy.evaluate("2026-12-08",today,7).state)}
    @Test fun validLeapDate(){assertTrue(VehicleReminderPolicy.validDate("2028-02-29"))}
    @Test fun itineraryAvailable(){assertTrue(OfflineJourneyPolicy.summarize("A","B",emptyList(),1000).itineraryAvailable)}
    @Test fun missingItinerary(){assertFalse(OfflineJourneyPolicy.summarize("","B",emptyList(),1000).itineraryAvailable)}
    @Test fun staleNote(){val note=OfflineStop(RouteFacility.REST_AREA,"Fixture","Area","",1000);assertEquals(OfflineJourneySummary(true,1,1),OfflineJourneyPolicy.summarize("A","B",listOf(note),1000+OfflineNotePolicy.REVIEW_AFTER_MS))}
    @Test fun currentNote(){val note=OfflineStop(RouteFacility.REST_AREA,"Fixture","Area","",1000);assertEquals(OfflineJourneySummary(true,1,0),OfflineJourneyPolicy.summarize("A","B",listOf(note),2000))}
}
