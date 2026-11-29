package com.spenmer.tripguard

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp

@Composable
internal fun LoginPreview(continueLocal: () -> Unit) {
    var mobile by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var method by rememberSaveable { mutableStateOf("mobile") }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(method != "mobile") { method = "mobile" }
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(color = MaterialTheme.colorScheme.primary, shape = MaterialTheme.shapes.large, modifier = Modifier.size(56.dp).align(Alignment.CenterHorizontally)) {
                Box(contentAlignment = Alignment.Center) { Text("TG", color = Color.White, style = MaterialTheme.typography.titleLarge) }
            }
            Text("Welcome to TripGuard", style = MaterialTheme.typography.headlineSmall)
            Text("Sign in or create your account.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (method == "email") {
                OutlinedTextField(email, { email = it.take(254) }, label = { Text("Email address") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                Button(onClick = { notice = "Email verification" }, enabled = android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Continue with email") }
                TextButton(onClick = { method = "mobile" }) { Text("Use mobile number") }
            } else {
                OutlinedTextField(mobile, { mobile = it.filter { c -> c in '0'..'9' }.take(10) }, label = { Text("Mobile number") }, prefix = { Text("+91 ") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                Button(onClick = { notice = "Mobile OTP" }, enabled = mobile.length == 10, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Continue with OTP") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HorizontalDivider(Modifier.weight(1f)); Text("or continue with", style = MaterialTheme.typography.labelMedium); HorizontalDivider(Modifier.weight(1f))
            }
            OutlinedButton(onClick = { notice = "Google sign-in" }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Continue with Google") }
            OutlinedButton(onClick = { notice = "LinkedIn sign-in" }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Continue with LinkedIn") }
            if (method == "mobile") TextButton(onClick = { method = "email" }, modifier = Modifier.align(Alignment.CenterHorizontally)) { Text("Continue with email") }
            HorizontalDivider()
            Text("Development preview • Sign-in services are not connected. Use synthetic details only. Local preview is not authentication.", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { mobile = ""; email = ""; continueLocal() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Continue locally") }
        }
    }
    notice?.let { title ->
        AlertDialog(onDismissRequest = { notice = null }, title = { Text(title) },
            text = { Text("This provider is not configured in the development build. No verification request was sent and no account was created.") },
            confirmButton = { TextButton(onClick = { notice = null }) { Text("OK") } })
    }
}

@Composable
internal fun TripNavIcon(page: Page) {
    val ink = LocalContentColor.current
    Canvas(Modifier.size(24.dp)) {
        val u = size.width / 24f
        fun line(x: Float, y: Float, xx: Float, yy: Float) = drawLine(ink, Offset(x*u,y*u), Offset(xx*u,yy*u), 1.8f*u)
        fun rect(x: Float,y: Float,w: Float,h: Float) = drawRect(ink, Offset(x*u,y*u), Size(w*u,h*u), style=Stroke(1.8f*u))
        when(page) {
            Page.HOME -> { line(3f,11f,12f,3f); line(12f,3f,21f,11f); rect(6f,11f,12f,10f) }
            Page.GARAGE -> { rect(3f,9f,18f,10f); line(5f,9f,8f,4f); line(8f,4f,16f,4f); line(16f,4f,19f,9f); line(6f,19f,6f,22f); line(18f,19f,18f,22f) }
            Page.HISTORY -> { line(2f,12f,7f,12f); line(7f,12f,10f,5f); line(10f,5f,14f,19f); line(14f,19f,17f,12f); line(17f,12f,22f,12f) }
            Page.JOURNEY -> { line(3f,20f,20f,4f); line(20f,4f,20f,14f); line(20f,4f,10f,4f) }
            else -> { for (x in listOf(5f,12f,19f)) drawCircle(ink, 1.5f*u, Offset(x*u,12f*u)) }
        }
    }
}
