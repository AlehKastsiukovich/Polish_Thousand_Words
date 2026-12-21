package com.polish.thousand

import androidx.compose.runtime.Composable

/**
 * Handles the Android back button and gesture. The handler composed last wins.
 * iOS has no system-wide back action, so nothing happens there.
 */
@Composable
internal expect fun SystemBackHandler(enabled: Boolean = true, onBack: () -> Unit)
