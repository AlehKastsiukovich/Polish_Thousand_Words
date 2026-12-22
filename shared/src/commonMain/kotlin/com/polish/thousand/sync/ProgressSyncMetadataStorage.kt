package com.polish.thousand.sync

private const val FieldSeparator = "\u001F"
private const val EntrySeparator = "\u001E"
private const val EntryFieldSeparator = "\u001D"
private const val StampSeparator = ","

internal fun ProgressSyncMetadata.toStorageString(): String = listOf(
    generationId,
    resetStamp.toStorageString(),
    logicalCounter.toString(),
    supportLanguageStamp.toStorageString(),
    reviewStateStamps.entries.sortedBy { it.key }.joinToString(EntrySeparator) {
        "${it.key}$EntryFieldSeparator${it.value.toStorageString()}"
    },
    pendingReviewStamp.toStorageString(),
    resumeStamp.toStorageString(),
    isDirty.toString()
).joinToString(FieldSeparator)

internal fun String.toProgressSyncMetadataOrNull(): ProgressSyncMetadata? {
    val parts = split(FieldSeparator)
    if (parts.size != 8 || parts[0].isBlank()) return null
    val stamps = if (parts[4].isBlank()) {
        emptyMap()
    } else {
        parts[4].split(EntrySeparator).mapNotNull { entry ->
            val entryParts = entry.split(EntryFieldSeparator)
            if (entryParts.size != 2) return@mapNotNull null
            entryParts[0] to entryParts[1].toVersionStampOrNull()
        }.mapNotNull { (key, stamp) -> stamp?.let { key to it } }.toMap()
    }
    return ProgressSyncMetadata(
        generationId = parts[0],
        resetStamp = parts[1].toVersionStampOrNull() ?: return null,
        logicalCounter = parts[2].toLongOrNull() ?: return null,
        supportLanguageStamp = parts[3].toVersionStampOrNull() ?: return null,
        reviewStateStamps = stamps,
        pendingReviewStamp = parts[5].toVersionStampOrNull() ?: return null,
        resumeStamp = parts[6].toVersionStampOrNull() ?: return null,
        isDirty = parts[7].toBooleanStrictOrNull() ?: return null
    )
}

internal fun VersionStamp.toStorageString(): String = listOf(
    wallTimeMillis.toString(),
    logicalCounter.toString(),
    deviceId
).joinToString(StampSeparator)

private fun String.toVersionStampOrNull(): VersionStamp? {
    val parts = split(StampSeparator)
    if (parts.size != 3) return null
    return VersionStamp(
        wallTimeMillis = parts[0].toLongOrNull() ?: return null,
        logicalCounter = parts[1].toLongOrNull() ?: return null,
        deviceId = parts[2]
    )
}
