package com.spenmer.tripguard.domain
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
class FeatureReminderPolicyTest {
    private val date=LocalDate.parse("2026-12-02")
    @Test fun optOut(){assertEquals(PremiumAccess.DISABLED,FeatureAccessPolicy.premium(false,"a",VerifiedEntitlement("a",200,true),100))}
    @Test fun noEntitlement(){assertEquals(PremiumAccess.VERIFICATION_REQUIRED,FeatureAccessPolicy.premium(true,"a",null,100))}
    @Test fun foreignEntitlement(){assertEquals(PremiumAccess.VERIFICATION_REQUIRED,FeatureAccessPolicy.premium(true,"a",VerifiedEntitlement("b",200,true),100))}
    @Test fun expiredEntitlement(){assertEquals(PremiumAccess.VERIFICATION_REQUIRED,FeatureAccessPolicy.premium(true,"a",VerifiedEntitlement("a",100,true),100))}
    @Test fun permitted(){assertEquals(PremiumAccess.AVAILABLE,FeatureAccessPolicy.premium(true,"a",VerifiedEntitlement("a",200,true),100))}
    @Test fun safetyIndependent(){assertTrue(FeatureAccessPolicy.essentialSafetyAllowed())}
    @Test fun renewalAdvance(){assertEquals("2026-12-31:advance",RenewalNotificationPolicy.key("2026-12-31",date))}
    @Test fun renewalToday(){assertEquals("2026-12-02:today",RenewalNotificationPolicy.key("2026-12-02",date))}
    @Test fun renewalOverdue(){assertEquals("2026-12-01:overdue",RenewalNotificationPolicy.key("2026-12-01",date))}
    @Test fun renewalInvalid(){assertNull(RenewalNotificationPolicy.key("invalid",date))}
    @Test fun farFuture(){assertNull(RenewalNotificationPolicy.key("2027-02-01",date))}
}
