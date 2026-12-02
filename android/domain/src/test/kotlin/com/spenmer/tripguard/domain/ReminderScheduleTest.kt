package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime
class ReminderScheduleTest{
    @Test fun beforeNine(){val n=ZonedDateTime.parse("2026-12-02T08:00:00+05:30[Asia/Kolkata]");assertEquals(n.withHour(9),ReminderSchedule.next(n))}
    @Test fun exactlyNine(){val n=ZonedDateTime.parse("2026-12-02T09:00:00+05:30[Asia/Kolkata]");assertEquals(n.plusDays(1),ReminderSchedule.next(n))}
    @Test fun afterNine(){val n=ZonedDateTime.parse("2026-12-02T20:00:00+05:30[Asia/Kolkata]");assertEquals(n.plusDays(1).withHour(9),ReminderSchedule.next(n))}
    @Test fun dstTransition(){val n=ZonedDateTime.parse("2026-03-07T20:00:00-05:00[America/New_York]");val next=ReminderSchedule.next(n);assertEquals(9,next.hour);assertEquals(8,next.dayOfMonth);assertEquals(-4*3600,next.offset.totalSeconds)}
}
