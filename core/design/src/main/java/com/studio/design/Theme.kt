package com.studio.design

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier

private val StudioColorScheme = darkColorScheme(
    primary = StudioTextPrimary,
    onPrimary = StudioSurface,
    secondary = StudioTextSecondary,
    onSecondary = StudioSurface,
    background = StudioSurface,
    onBackground = StudioTextPrimary,
    surface = StudioSurface,
    onSurface = StudioTextPrimary,
    surfaceVariant = StudioSurfaceElevated,
    onSurfaceVariant = StudioTextSecondary,
    outline = StudioBorder,
    error = Accent,
    onError = StudioTextPrimary,
)

// Browser-only light scheme built from the interaction tokens
// (PageBackground / CardSurface / PrimaryAction / Accent). Studio never uses it.
private val BrowserColorScheme = lightColorScheme(
    primary = PrimaryAction,
    onPrimary = CardSurface,
    secondary = StudioTextSecondary,
    onSecondary = CardSurface,
    background = PageBackground,
    onBackground = PrimaryAction,
    surface = CardSurface,
    onSurface = PrimaryAction,
    surfaceVariant = CardSurface,
    onSurfaceVariant = StudioTextSecondary,
    outline = StudioBorder,
    error = Accent,
    onError = CardSurface,
)

// Dark-only by design: the Studio editor never shows a light background.
// Surface supplies the window colour and LocalContentColor so every Text
// inherits the correct on-colour without hard-coding it in typography.
@Composable
fun StudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = StudioColorScheme,
        typography = StudioTypography,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = StudioSurface,
            contentColor = StudioTextPrimary,
            content = content,
        )
    }
}

// Light interaction surface for the Project Browser (outside the editor).
@Composable
fun BrowserTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = BrowserColorScheme,
        typography = StudioTypography,
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = PageBackground,
            contentColor = PrimaryAction,
            content = content,
        )
    }
}
