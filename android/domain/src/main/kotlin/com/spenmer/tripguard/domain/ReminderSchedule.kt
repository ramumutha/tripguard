package com.spenmer.tripguard.domain
import java.time.ZonedDateTime
object ReminderSchedule{
    fun next(now:ZonedDateTime):ZonedDateTime{
        val today=now.toLocalDate().atTime(9,0).atZone(now.zone)
        return if(today.isAfter(now))today else now.toLocalDate().plusDays(1).atTime(9,0).atZone(now.zone)
    }
}
