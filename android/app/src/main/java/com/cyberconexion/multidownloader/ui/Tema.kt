package com.cyberconexion.multidownloader.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import com.cyberconexion.multidownloader.Config

val Azul = Color(0xFF1A73E8)
val Verde = Color(0xFF16A34A)
val Rojo = Color(0xFFE5383B)
val Gris = Color(0xFF8A96AD)

private val Claro = lightColorScheme(
    primary = Azul, onPrimary = Color.White,
    primaryContainer = Color(0xFFE3EEFD), onPrimaryContainer = Color(0xFF0B3C86),
    secondary = Color(0xFF5A6A87), secondaryContainer = Color(0xFFE6ECF7),
    background = Color(0xFFEAF2FD), onBackground = Color(0xFF0E1A33),
    surface = Color(0xFFFFFFFF), onSurface = Color(0xFF0E1A33),
    surfaceVariant = Color(0xFFF1F5FC), onSurfaceVariant = Color(0xFF5A6A87),
    surfaceContainer = Color(0xFFF6F9FF), surfaceContainerHigh = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFFFFFFF), surfaceContainerHighest = Color(0xFFE9EFF8),
    outline = Color(0xFFB9C7DC), outlineVariant = Color(0xFFDCE5F2),
    error = Rojo,
)

private val Oscuro = darkColorScheme(
    primary = Color(0xFF3D8BFF), onPrimary = Color.White,
    primaryContainer = Color(0xFF1D3157), onPrimaryContainer = Color(0xFFCFE0FF),
    secondary = Color(0xFF9AA7C3), secondaryContainer = Color(0xFF26324D),
    background = Color(0xFF0D1322), onBackground = Color(0xFFE9EEF8),
    surface = Color(0xFF172036), onSurface = Color(0xFFE9EEF8),
    surfaceVariant = Color(0xFF1E2944), onSurfaceVariant = Color(0xFF9AA7C3),
    surfaceContainer = Color(0xFF111829), surfaceContainerHigh = Color(0xFF172036),
    surfaceContainerLow = Color(0xFF172036), surfaceContainerHighest = Color(0xFF26324D),
    outline = Color(0xFF3A4A6B), outlineVariant = Color(0xFF26324D),
    error = Color(0xFFEF4444),
)

@Composable
fun esOscuro(): Boolean {
    val a by Config.estado.collectAsState()
    return when (a.tema) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
}

@Composable
fun TemaApp(contenido: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (esOscuro()) Oscuro else Claro, content = contenido)
}
