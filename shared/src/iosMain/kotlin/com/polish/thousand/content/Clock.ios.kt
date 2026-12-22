package com.polish.thousand.content

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSTimeZone
import platform.Foundation.localTimeZone
import platform.Foundation.secondsFromGMT
import platform.posix.time

@OptIn(ExperimentalForeignApi::class)
internal actual fun currentEpochDay(): Long {
    val offset = NSTimeZone.localTimeZone.secondsFromGMT
    return (time(null) + offset).floorDiv(SecondsPerDay)
}

private const val SecondsPerDay = 86_400L
