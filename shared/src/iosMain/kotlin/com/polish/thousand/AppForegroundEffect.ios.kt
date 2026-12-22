package com.polish.thousand

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import platform.Foundation.NSNotificationCenter
import platform.UIKit.UIApplicationDidBecomeActiveNotification
import platform.UIKit.UIApplicationDidEnterBackgroundNotification

@Composable
internal actual fun AppForegroundEffect(
    onForeground: () -> Unit,
    onBackground: () -> Unit
) {
    val currentOnForeground = rememberUpdatedState(onForeground)
    val currentOnBackground = rememberUpdatedState(onBackground)

    DisposableEffect(Unit) {
        val foregroundObserver = NSNotificationCenter.defaultCenter.addObserverForName(
            name = UIApplicationDidBecomeActiveNotification,
            `object` = null,
            queue = null
        ) {
            currentOnForeground.value()
        }
        val backgroundObserver = NSNotificationCenter.defaultCenter.addObserverForName(
            name = UIApplicationDidEnterBackgroundNotification,
            `object` = null,
            queue = null
        ) {
            currentOnBackground.value()
        }
        onDispose {
            NSNotificationCenter.defaultCenter.removeObserver(foregroundObserver)
            NSNotificationCenter.defaultCenter.removeObserver(backgroundObserver)
        }
    }
}
