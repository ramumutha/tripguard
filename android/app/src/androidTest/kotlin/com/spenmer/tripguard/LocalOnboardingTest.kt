package com.spenmer.tripguard
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
class LocalOnboardingTest{
    @Test fun persistenceAndReset(){
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val original=LocalOnboarding(ctx).accepted()
        try{
            assertTrue(LocalOnboarding(ctx).reset())
            assertFalse(LocalOnboarding(ctx).accepted())
            assertTrue(LocalOnboarding(ctx).accept())
            assertTrue(LocalOnboarding(ctx).accepted())
        }finally{if(original)LocalOnboarding(ctx).accept() else LocalOnboarding(ctx).reset()}
    }
}
