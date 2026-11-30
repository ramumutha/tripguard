package com.spenmer.tripguard

import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

@Composable
internal fun TripGuardTheme(content:@Composable ()->Unit){
    MaterialTheme(colorScheme = lightColorScheme(
                primary = Color(0xFF4F46E5), onPrimary = Color.White,
                primaryContainer = Color(0xFFE0E7FF), onPrimaryContainer = Color(0xFF1E293B),
                secondary = Color(0xFF64748B), secondaryContainer = Color(0xFFE2E8F0), onSecondaryContainer = Color(0xFF1E293B),
                tertiary = Color(0xFF0D9488), tertiaryContainer = Color(0xFFCCFBF1), onTertiaryContainer = Color(0xFF1E293B),
                background = Color(0xFFF6F7FC), onBackground = Color(0xFF1E293B),
                surface = Color.White, onSurface = Color(0xFF1E293B), surfaceVariant = Color(0xFFF6F7FC),
                onSurfaceVariant = Color(0xFF475569), outline = Color(0xFF64748B), error = Color(0xFFB3261E)
            ), shapes = Shapes(extraSmall=RoundedCornerShape(5.dp), small=RoundedCornerShape(8.dp), medium=RoundedCornerShape(10.dp), large=RoundedCornerShape(12.dp), extraLarge=RoundedCornerShape(16.dp)), typography = Typography().let { base -> base.copy(headlineSmall=base.headlineSmall.copy(fontWeight=FontWeight.Bold), titleLarge=base.titleLarge.copy(fontWeight=FontWeight.SemiBold), titleMedium=base.titleMedium.copy(fontWeight=FontWeight.SemiBold)) }, content=content)
}
