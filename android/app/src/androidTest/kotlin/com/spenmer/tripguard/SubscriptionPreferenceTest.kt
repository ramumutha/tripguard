package com.spenmer.tripguard
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
class SubscriptionPreferenceTest{
    @get:Rule val rule=createComposeRule()
    @Test fun preferenceNeverClaimsPaidAccess(){
        var saved=false
        rule.setContent{MaterialTheme{var profile by remember{mutableStateOf(ConsumerProfile())};SubscriptionPreferences(profile){profile=it;saved=it.aiRequested}}}
        rule.onNode(isToggleable()).performClick()
        rule.onNodeWithText("Preference saved. Verified entitlement and AI service required.").assertExists()
        rule.onNodeWithText("No active paid subscription verified.",substring=true).assertExists()
        rule.runOnIdle{assertTrue(saved)}
    }
}
