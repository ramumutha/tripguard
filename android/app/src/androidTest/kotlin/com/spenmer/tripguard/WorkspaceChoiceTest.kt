package com.spenmer.tripguard
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class WorkspaceChoiceTest {
    @get:Rule val rule=createComposeRule()
    @Test fun selectsFuel(){
        var selected="OTHER"
        rule.setContent{MaterialTheme{
            var fuel by remember{mutableStateOf("OTHER")}
            WorkspaceChoice("Fuel",fuel,listOf("OTHER","EV")){fuel=it;selected=it}
        }}
        rule.onNodeWithText("Fuel: OTHER").performClick()
        rule.onNodeWithText("EV").performClick()
        rule.onNodeWithText("Fuel: EV").assertExists()
        rule.runOnIdle{assertEquals("EV",selected)}
    }
}
