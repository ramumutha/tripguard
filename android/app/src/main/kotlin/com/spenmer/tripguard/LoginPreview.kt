package com.spenmer.tripguard

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import android.content.pm.ApplicationInfo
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
    val context = LocalContext.current
    val debug = (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
    var mobile by rememberSaveable { mutableStateOf("") }
    var email by rememberSaveable { mutableStateOf("") }
    var method by rememberSaveable { mutableStateOf("mobile") }
    var notice by rememberSaveable { mutableStateOf<String?>(null) }
    BackHandler(method != "mobile") { method = "mobile" }
    Box(Modifier.fillMaxSize().background(Color.White), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Surface(color = MaterialTheme.colorScheme.primary, shape = MaterialTheme.shapes.large, modifier = Modifier.size(56.dp).align(Alignment.CenterHorizontally)) {
                Box(contentAlignment = Alignment.Center) {
                    Canvas(Modifier.size(42.dp)) {
                        val u = size.width / 48f
                        val shield = Path().apply { moveTo(24*u,2*u); lineTo(43*u,10*u); lineTo(43*u,24*u); quadraticTo(43*u,36*u,24*u,46*u); quadraticTo(5*u,36*u,5*u,24*u); lineTo(5*u,10*u); close() }
                        drawPath(shield, Color.White, style = Stroke(2.5f*u))
                        drawLine(Color.White, Offset(15*u,33*u), Offset(21*u,13*u), 2.5f*u)
                        drawLine(Color.White, Offset(33*u,33*u), Offset(27*u,13*u), 2.5f*u)
                        for (y in listOf(15f,23f,31f)) drawLine(Color.White, Offset(24*u,y*u), Offset(24*u,(y+3)*u), 2f*u)
                    }
                }
            }
            Text("TripGuard", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.align(Alignment.CenterHorizontally))
            Text("Drive with confidence.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.align(Alignment.CenterHorizontally))
            Text("Welcome", style = MaterialTheme.typography.headlineSmall)
            Text("Sign in or create your account.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text("Verification is required before an account can be created. Sign-in services are not connected in this build.",style=MaterialTheme.typography.bodySmall)
            if (method == "email") {
                OutlinedTextField(email, { email = it.take(254) }, label = { Text("Email address") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email), modifier = Modifier.fillMaxWidth())
                Button(onClick = { notice = "Email verification" }, enabled = android.util.Patterns.EMAIL_ADDRESS.matcher(email.trim()).matches(), modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Continue with email") }
                TextButton(onClick = { method = "mobile" }) { Text("Use mobile number") }
            } else {
                OutlinedTextField(mobile, { mobile = it.filter { c -> c in '0'..'9' }.take(10) }, label = { Text("Mobile number") }, leadingIcon = { Text("+91", modifier = Modifier.padding(start = 12.dp, end = 8.dp)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone), modifier = Modifier.fillMaxWidth())
                Button(onClick = { notice = "Mobile OTP" }, enabled = mobile.length == 10, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text("Continue with OTP") }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HorizontalDivider(Modifier.weight(1f)); Text("or continue with", style = MaterialTheme.typography.labelMedium); HorizontalDivider(Modifier.weight(1f))
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                SocialTile("Google", { notice = "Google sign-in" })
                SocialTile("LinkedIn", { notice = "LinkedIn sign-in" })
                SocialTile("Facebook", { notice = "Facebook sign-in" })
                SocialTile("Email", { method = "email" })
            }
            if (debug) {
                HorizontalDivider()
                Text("Development preview · Authentication not connected. Use synthetic details only.", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { mobile = ""; email = ""; method = "mobile"; notice = null; continueLocal() }, modifier = Modifier.align(Alignment.CenterHorizontally).heightIn(min = 48.dp)) { Text("Continue locally") }
            } else {
                Text("Sign-in services are not configured.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    notice?.let { title ->
        AlertDialog(onDismissRequest = { notice = null }, title = { Text(title) },
            text = { Text("This provider is not configured in the development build. No verification request was sent and no account was created.") },
            confirmButton = { TextButton(onClick = { notice = null }) { Text("OK") } })
    }
}

@Composable
private fun SocialTile(provider: String, action: () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        OutlinedButton(onClick = action, modifier = Modifier.size(52.dp).semantics { contentDescription = "Sign in with $provider" },
            shape = RoundedCornerShape(14.dp), contentPadding = PaddingValues(0.dp)) {
            when(provider) {
                "Google" -> Canvas(Modifier.size(25.dp)) {
                    val w = size.width; val stroke = w * .19f
                    val inset = stroke / 2
                    val arcSize = Size(w-stroke,w-stroke)
                    drawArc(Color(0xFF4285F4), 315f, 90f, false, Offset(inset,inset), arcSize, style=Stroke(stroke))
                    drawArc(Color(0xFF34A853), 45f, 90f, false, Offset(inset,inset), arcSize, style=Stroke(stroke))
                    drawArc(Color(0xFFFBBC05), 135f, 60f, false, Offset(inset,inset), arcSize, style=Stroke(stroke))
                    drawArc(Color(0xFFEA4335), 195f, 105f, false, Offset(inset,inset), arcSize, style=Stroke(stroke))
                    drawLine(Color(0xFF4285F4), Offset(w*.52f,w*.5f), Offset(w*.94f,w*.5f), stroke)
                }
                "LinkedIn" -> Surface(color=Color(0xFF0A66C2), shape=RoundedCornerShape(3.dp), modifier=Modifier.size(26.dp)) {
                    Box(contentAlignment=Alignment.Center) { Text("in", color=Color.White, style=MaterialTheme.typography.titleMedium) }
                }
                "Facebook" -> Surface(color=Color(0xFF1877F2), shape=RoundedCornerShape(13.dp), modifier=Modifier.size(26.dp)) {
                    Box(contentAlignment=Alignment.Center) { Text("f", color=Color.White, style=MaterialTheme.typography.titleLarge) }
                }
                else -> Canvas(Modifier.size(25.dp)) {
                    val w=size.width; val ink=Color(0xFF4F46E5)
                    drawRect(ink, Offset(w*.08f,w*.22f), Size(w*.84f,w*.58f), style=Stroke(w*.07f))
                    drawLine(ink, Offset(w*.08f,w*.22f), Offset(w*.5f,w*.55f), w*.07f)
                    drawLine(ink, Offset(w*.5f,w*.55f), Offset(w*.92f,w*.22f), w*.07f)
                }
            }
        }
        Text(provider, style=MaterialTheme.typography.labelSmall)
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
            Page.EXPLORE -> { drawCircle(ink,9f*u,Offset(12*u,12*u),style=Stroke(1.8f*u)); line(8f,16f,15f,8f); line(15f,8f,13f,14f); line(13f,14f,8f,16f) }
            Page.SETTINGS -> { drawCircle(ink,4f*u,Offset(12*u,7*u),style=Stroke(1.8f*u)); drawArc(ink,180f,180f,false,Offset(4*u,13*u),Size(16*u,14*u),style=Stroke(1.8f*u)) }
            else -> { for (x in listOf(5f,12f,19f)) drawCircle(ink, 1.5f*u, Offset(x*u,12f*u)) }
        }
    }
}
