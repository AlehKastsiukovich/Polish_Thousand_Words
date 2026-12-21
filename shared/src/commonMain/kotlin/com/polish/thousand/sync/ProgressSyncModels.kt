package com.polish.thousand.sync

import com.polish.thousand.content.ActiveSession
import com.polish.thousand.content.AppPersistence
import com.polish.thousand.content.MvpContentVersion
import com.polish.thousand.content.PendingQuickReview
import com.polish.thousand.content.PersistedLessonPhase
import com.polish.thousand.content.PersistedLessonSession
import com.polish.thousand.content.ProgressCheckpoint
import com.polish.thousand.content.SupportLanguage
import com.polish.thousand.content.WordReviewState

internal const val ProgressSyncSchemaVersion = 1
internal const val InitialProgressGeneration = "initial"

internal data class VersionStamp(
    val wallTimeMillis: Long = 0,
    val logicalCounter: Long = 0,
    val deviceId: String = ""
)

internal val EmptyVersionStamp = VersionStamp()

internal fun VersionStamp.compareTo(other: VersionStamp): Int = compareValuesBy(
    this,
    other,
    VersionStamp::wallTimeMillis,
    VersionStamp::logicalCounter,
    VersionStamp::deviceId
)

internal data class ProgressSyncMetadata(
    val generationId: String = InitialProgressGeneration,
    val resetStamp: VersionStamp = EmptyVersionStamp,
    val logicalCounter: Long = 0,
    val supportLanguageStamp: VersionStamp = EmptyVersionStamp,
    val reviewStateStamps: Map<String, VersionStamp> = emptyMap(),
    val pendingReviewStamp: VersionStamp = EmptyVersionStamp,
    val resumeStamp: VersionStamp = EmptyVersionStamp,
    val isDirty: Boolean = false
)

internal data class ResumeEnvelope(
    val activeSession: ActiveSession?,
    val lessonSession: PersistedLessonSession?,
    val checkpoint: ProgressCheckpoint?
)

internal data class ProgressSnapshot(
    val supportLanguage: SupportLanguage?,
    val completedLessonIds: Set<String>,
    val learnedWordIds: Set<String>,
    val reviewStates: Map<String, WordReviewState>,
    val pendingQuickReview: PendingQuickReview?,
    val activeDays: Set<Long>,
    val resume: ResumeEnvelope?,
    val metadata: ProgressSyncMetadata = ProgressSyncMetadata()
)

internal fun AppPersistence.readProgressSnapshot(): ProgressSnapshot = ProgressSnapshot(
    supportLanguage = loadSupportLanguage(),
    completedLessonIds = loadCompletedLessonIds(),
    learnedWordIds = loadLearnedWordIds(),
    reviewStates = loadReviewStates(),
    pendingQuickReview = loadPendingQuickReview(),
    activeDays = loadActiveDays(),
    resume = ResumeEnvelope(
        activeSession = loadActiveSession(),
        lessonSession = loadLessonSession(),
        checkpoint = loadProgressCheckpoint()
    ).takeIf { it.activeSession != null || it.lessonSession != null || it.checkpoint != null },
    metadata = loadProgressSyncMetadata()
)

internal fun AppPersistence.writeProgressSnapshot(snapshot: ProgressSnapshot) {
    saveSupportLanguageIfPresent(snapshot.supportLanguage)
    saveCompletedLessonIds(snapshot.completedLessonIds)
    saveLearnedWordIds(snapshot.learnedWordIds)
    saveReviewStates(snapshot.reviewStates)
    savePendingQuickReview(snapshot.pendingQuickReview)
    saveActiveDays(snapshot.activeDays)
    saveActiveSession(snapshot.resume?.activeSession)
    saveLessonSession(snapshot.resume?.lessonSession)
    saveProgressCheckpoint(snapshot.resume?.checkpoint)
    saveProgressSyncMetadata(snapshot.metadata)
}

private fun AppPersistence.saveSupportLanguageIfPresent(language: SupportLanguage?) {
    if (language != null) saveSupportLanguage(language)
}

internal fun ProgressSnapshot.sanitized(): ProgressSnapshot {
    val knownLessonIds = com.polish.thousand.content.MvpSeedContent.lessons
        .mapTo(mutableSetOf()) { lesson -> lesson.id }
    val knownWordIds = com.polish.thousand.content.MvpSeedContent.lessons
        .flatMapTo(mutableSetOf()) { lesson -> lesson.items.map { item -> item.id } }
    val learned = learnedWordIds.intersect(knownWordIds)
    val completed = completedLessonIds.intersect(knownLessonIds)
    val reviews = reviewStates
        .filterKeys { it in learned }
        .filterValues { it.wordId in knownWordIds }
    val pending = pendingQuickReview
        ?.copy(wordIds = pendingQuickReview.wordIds.intersect(knownWordIds) - learned)
        ?.takeIf { it.wordIds.isNotEmpty() }
    val sanitizedResume = resume?.sanitize(knownLessonIds, knownWordIds)
    return copy(
        completedLessonIds = completed,
        learnedWordIds = learned,
        reviewStates = reviews,
        pendingQuickReview = pending,
        resume = sanitizedResume,
        metadata = metadata.copy(
            reviewStateStamps = metadata.reviewStateStamps.filterKeys { it in reviews.keys }
        )
    )
}

private fun ResumeEnvelope.sanitize(
    knownLessonIds: Set<String>,
    knownWordIds: Set<String>
): ResumeEnvelope? {
    val session = activeSession
        ?.takeIf { it.lessonId in knownLessonIds }
        ?.let { active ->
            active.copy(wordIds = active.wordIds.filter { it in knownWordIds })
        }
    val lesson = lessonSession
        ?.takeIf { session?.lessonId != null && it.sessionKey.isNotBlank() }
    val safeCheckpoint = checkpoint
        ?.takeIf { it.contentVersion == MvpContentVersion && it.lessonId in knownLessonIds }
        ?.copy(wordId = checkpoint.wordId?.takeIf { it in knownWordIds })
    return ResumeEnvelope(session, lesson, safeCheckpoint)
        .takeIf { it.activeSession != null || it.lessonSession != null || it.checkpoint != null }
}

internal fun ProgressSnapshot.sameProgressAs(other: ProgressSnapshot): Boolean =
    supportLanguage == other.supportLanguage &&
        completedLessonIds == other.completedLessonIds &&
        learnedWordIds == other.learnedWordIds &&
        reviewStates == other.reviewStates &&
        pendingQuickReview == other.pendingQuickReview &&
        activeDays == other.activeDays &&
        resume == other.resume

internal fun ProgressSnapshot.sameSyncStateAs(other: ProgressSnapshot): Boolean =
    sameProgressAs(other) &&
        metadata.copy(isDirty = false) == other.metadata.copy(isDirty = false)

internal fun ProgressSnapshot.hasProgress(): Boolean =
    completedLessonIds.isNotEmpty() ||
        learnedWordIds.isNotEmpty() ||
        reviewStates.isNotEmpty() ||
        pendingQuickReview != null ||
        activeDays.isNotEmpty() ||
        resume != null

/**
 * Makes a snapshot purely additive for [target]: a reset done before signing in must not
 * wipe the account, and a reset done in the account must not drop fresh guest progress.
 */
internal fun ProgressSnapshot.joiningGenerationOf(target: ProgressSyncMetadata): ProgressSnapshot = copy(
    metadata = metadata.copy(
        generationId = target.generationId,
        resetStamp = target.resetStamp
    )
)
