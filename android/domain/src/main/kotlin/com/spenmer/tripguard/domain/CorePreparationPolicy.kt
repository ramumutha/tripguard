package com.spenmer.tripguard.domain

import java.time.LocalDate
import java.time.temporal.ChronoUnit

enum class ReminderState { NOT_RECORDED, INVALID, UPCOMING, DUE_SOON, DUE_TODAY, OVERDUE }
data class DateReminder(val state:ReminderState,val days:Long?=null)
object VehicleReminderPolicy {
    fun evaluate(value:String,today:LocalDate,window:Int=30):DateReminder{
        require(window in 1..90)
        if(value.isBlank())return DateReminder(ReminderState.NOT_RECORDED)
        val date=runCatching{LocalDate.parse(value)}.getOrNull() ?: return DateReminder(ReminderState.INVALID)
        val days=ChronoUnit.DAYS.between(today,date)
        return DateReminder(when{
            days<0->ReminderState.OVERDUE
            days==0L->ReminderState.DUE_TODAY
            days<=window->ReminderState.DUE_SOON
            else->ReminderState.UPCOMING
        },days)
    }
    fun validDate(value:String)=value.isBlank()||runCatching{LocalDate.parse(value);true}.getOrDefault(false)
}
data class OfflineJourneySummary(val itineraryAvailable:Boolean,val noteCount:Int,val reviewCount:Int)
object OfflineJourneyPolicy {
    fun summarize(origin:String,destination:String,notes:List<OfflineStop>,now:Long):OfflineJourneySummary =
        OfflineJourneySummary(origin.isNotBlank()&&destination.isNotBlank()&&!origin.trim().equals(destination.trim(),true),
            notes.count{OfflineNotePolicy.valid(it)},notes.count{OfflineNotePolicy.state(it,now)!=OfflineNoteState.CURRENT})
}
