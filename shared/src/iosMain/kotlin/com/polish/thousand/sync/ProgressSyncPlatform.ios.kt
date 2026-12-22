package com.polish.thousand.sync

import kotlinx.cinterop.ExperimentalForeignApi
import org.koin.core.scope.Scope
import platform.posix.time

internal actual fun Scope.provideProgressSyncDependencies(): ProgressSyncDependencies =
    noOpProgressSyncDependencies()

@OptIn(ExperimentalForeignApi::class)
internal actual fun currentEpochMillis(): Long = time(null) * 1_000L
