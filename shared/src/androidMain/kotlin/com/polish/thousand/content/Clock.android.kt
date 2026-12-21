package com.polish.thousand.content

import java.time.LocalDate

internal actual fun currentEpochDay(): Long = LocalDate.now().toEpochDay()
