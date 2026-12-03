package com.spenmer.tripguard
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.*
import org.junit.Rule
import org.junit.Test
class NavigationTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    private fun enterLocalMode() {
        rule.waitUntil(15000) { rule.onAllNodesWithText("Welcome").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Continue locally").performScrollTo().performClick()
    }
    private fun scrollTo(text: String) {
        rule.onNode(hasScrollAction()).performScrollToNode(hasText(text))
    }
    @Test fun identityPreviewDoesNotAuthenticate() {
        rule.onNodeWithContentDescription("Sign in with Google").performScrollTo().performClick()
        rule.onNodeWithText("Google sign-in").assertExists()
        rule.onNodeWithText("OK").performClick()
        rule.onNodeWithContentDescription("Sign in with LinkedIn").performScrollTo().performClick()
        rule.onNodeWithText("LinkedIn sign-in").assertExists()
        rule.onNodeWithText("OK").performClick()
        rule.onNodeWithContentDescription("Sign in with Facebook").performScrollTo().performClick()
        rule.onNodeWithText("Facebook sign-in").assertExists()
        rule.onNodeWithText("OK").performClick()
        rule.onNodeWithText("Continue with OTP").assertIsNotEnabled()
        rule.onNodeWithText("Mobile number").performTextInput("9876543210")
        rule.onNodeWithText("Continue with OTP").performClick()
        rule.onNodeWithText("Mobile OTP").assertExists()
        rule.onNodeWithText("OK").performClick()
    }
    @Test fun workspaceDeferredUntilLocalAccess() {
        rule.runOnIdle {
            val vm = androidx.lifecycle.ViewModelProvider(rule.activity)[TripGuardViewModel::class.java]
            org.junit.Assert.assertFalse(vm.workspaceStarted)
        }
        rule.onNodeWithText("SOS").performClick()
        rule.onNodeWithText("Open 112 dialer").assertExists()
        rule.runOnIdle {
            val vm = androidx.lifecycle.ViewModelProvider(rule.activity)[TripGuardViewModel::class.java]
            org.junit.Assert.assertFalse(vm.workspaceStarted)
            rule.activity.onBackPressedDispatcher.onBackPressed()
        }
        enterLocalMode()
        rule.waitUntil(15000) {
            rule.onAllNodesWithText("Vehicles").fetchSemanticsNodes().isNotEmpty()
        }
        rule.runOnIdle {
            val vm = androidx.lifecycle.ViewModelProvider(rule.activity)[TripGuardViewModel::class.java]
            org.junit.Assert.assertTrue(vm.workspaceStarted)
        }
    }
    @Test fun rescueAccessibleWithoutVehicle() {
        rule.onNodeWithText("SOS").performClick()
        rule.onNodeWithText("Open 112 dialer").assertExists()
        rule.onNodeWithText("Open 112 dialer").performClick()
        rule.onNodeWithText("Open phone dialer?").assertExists()
        rule.onNodeWithText("Cancel").performClick()
    }
    @Test fun privacyClearRequiresConfirmation() {
        enterLocalMode()
        rule.onNodeWithText("Profile").performClick()
        scrollTo("Manage local data")
        rule.onNodeWithText("Manage local data").performClick()
        rule.onNodeWithText("Clear all local data").performClick()
        rule.onNodeWithText("Clear local records?").assertExists()
        rule.onNodeWithText("Cancel").performClick()
        rule.onNodeWithText("Clear all local data").assertExists()
    }
    @Test fun capabilitiesDiscloseMissingMonitoring() {
        enterLocalMode()
        rule.onNodeWithText("Profile").performClick()
        scrollTo("View capabilities")
        rule.onNodeWithText("View capabilities").performClick()
        scrollTo("Not available")
        rule.onNodeWithText("Not available").assertExists()
    }
    @Test fun rcCaptureAllowsManualFallbackWithoutCamera() {
        enterLocalMode()
        rule.onNodeWithText("Vehicles").performClick()
        scrollTo("Optional RC capture")
        rule.onNodeWithText("Optional RC capture").performClick()
        rule.onNodeWithText("Open camera").assertExists()
        rule.onNodeWithText("No image captured.").assertExists()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Continue manually"))
        rule.onNodeWithText("Continue manually").performClick()
        rule.onNodeWithText("Vehicle nickname").assertExists()
        scrollTo("Insurance expiry (YYYY-MM-DD)")
        rule.onNodeWithText("Insurance expiry (YYYY-MM-DD)").assertExists()
    }
    @Test fun guardianPreviewDoesNotClaimActiveMonitoring() {
        enterLocalMode()
        rule.onNodeWithText("Profile").performClick()
        scrollTo("Explore future features")
        rule.onNodeWithText("Explore future features").performClick()
        rule.onNodeWithText("Explore Guardian").performClick()
        rule.onNodeWithText("FUTURE FEATURE • INTERACTIVE PREVIEW").assertExists()
        rule.onNodeWithText("Preview consent review").assertDoesNotExist()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Sharing consent"))
        rule.onNodeWithText("Sharing consent").performClick()
        scrollTo("Preview consent review")
        rule.onNodeWithText("Preview consent review").performClick()
        rule.onNodeWithText("Selected: Preview consent review").assertExists()
    }
    @Test fun devicePreviewDisclosesUnverifiedCompatibility() {
        enterLocalMode()
        rule.onNodeWithText("Profile").performClick()
        scrollTo("Explore future features")
        rule.onNodeWithText("Explore future features").performClick()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Explore Connected devices"))
        rule.onNodeWithText("Explore Connected devices").performClick()
        rule.onNode(hasScrollAction()).performScrollToNode(hasText("Compatibility"))
        rule.onNodeWithText("Compatibility").performClick()
        scrollTo("Device unverified")
        rule.onNodeWithText("Device unverified").performClick()
        rule.onNodeWithText("Selected: Device unverified").assertExists()
    }
    @Test fun tripPlannerRequiresVehicleAndRouteDetails() {
        enterLocalMode()
        rule.onNodeWithText("Trips").performClick()
        rule.onNodeWithText("+ New trip").performClick()
        rule.onNodeWithText("Plan a journey").assertExists()
        rule.onNodeWithText("Origin").assertExists()
        scrollTo("Review journey")
        rule.onNodeWithText("Review journey").assertIsNotEnabled()
    }
    @Test fun profileAndPreferencesAreAccessible() {
        enterLocalMode()
        rule.onNodeWithText("Profile").performClick()
        scrollTo("Application settings")
        rule.onNodeWithText("Application settings").performClick()
        rule.onNodeWithText("Default trip vehicle").assertExists()
    }
    @Test fun homePrimaryActionOpensPlannerDirectly() {
        enterLocalMode()
        scrollTo("Plan a new trip")
        rule.onNodeWithText("Plan a new trip").performClick()
        rule.onNodeWithText("Plan a journey").assertExists()
    }
    @Test fun tripFiltersExposeDistinctLifecycleSections() {
        enterLocalMode()
        rule.onNodeWithText("Trips").performClick()
        rule.onNodeWithText("Planned").performClick()
        rule.onNodeWithText("Planned trips").assertExists()
        rule.onNodeWithText("Current trip").assertDoesNotExist()
        rule.onNodeWithText("Past").performClick()
        rule.onNodeWithText("Completed trips").assertExists()
        rule.onNodeWithText("Planned trips").assertDoesNotExist()
    }
    @Test fun exploreSeparatesDiscoveryFromEssentials() {
        enterLocalMode()
        rule.onNodeWithText("Explore").performClick()
        rule.onNodeWithText("Weekend drives").assertExists()
        rule.onNodeWithText("Browse travel essentials").assertDoesNotExist()
        rule.onNodeWithText("Essentials").performClick()
        rule.onNodeWithText("Browse travel essentials").assertExists()
        rule.onNodeWithText("Weekend drives").assertDoesNotExist()
    }
    @Test fun defaultVehicleCanBeUnspecified() {
        enterLocalMode()
        rule.onNodeWithText("Profile").performClick()
        scrollTo("Application settings")
        rule.onNodeWithText("Application settings").performClick()
        rule.onNodeWithText("Choose for each trip").assertExists()
    }
    @Test fun emailVerificationDoesNotCreateAccount() {
        rule.onNodeWithContentDescription("Sign in with Email").performScrollTo().performClick()
        rule.onNodeWithText("Continue with email").assertIsNotEnabled()
        rule.onNodeWithText("Email address").performTextInput("fixture@example.invalid")
        rule.onNodeWithText("Continue with email").performClick()
        rule.onNodeWithText("Email verification").assertExists()
        rule.onNodeWithText("OK").performClick()
        rule.onNodeWithText("Welcome").assertExists()
    }
    @Test fun garageAllowsAddingVehicle() {
        enterLocalMode()
        scrollTo("Manage vehicles")
        rule.onNodeWithText("Manage vehicles").performClick()
        rule.onNodeWithText("Add vehicle").assertExists()
    }
}
