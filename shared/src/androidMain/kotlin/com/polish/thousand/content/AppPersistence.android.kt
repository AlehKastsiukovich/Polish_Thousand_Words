package com.polish.thousand.content

import android.content.Context
import androidx.core.content.edit
import com.polish.thousand.sync.ProgressSyncMetadata
import com.polish.thousand.sync.toProgressSyncMetadataOrNull
import com.polish.thousand.sync.toStorageString
import org.koin.core.scope.Scope

internal actual fun Scope.provideAppPersistence(): AppPersistence = AndroidAppPersistence(get())

private class AndroidAppPersistence(context: Context) : AppPersistence {
    private val applicationContext = context.applicationContext
    override var currentScope: String = GuestScope
        private set

    override fun switchScope(scope: String) {
        currentScope = scope
    }

    init {
        moveAccessFlagsOutOfBackedUpPreferences()
    }

    override fun clearCurrentScope() {
        preferences().edit { clear() }
        resumePreferences().edit { clear() }
    }

    private fun preferences() = applicationContext.getSharedPreferences(
        preferencesName(currentScope),
        Context.MODE_PRIVATE
    )

    private fun resumePreferences() = applicationContext.getSharedPreferences(
        resumePreferencesName(currentScope),
        Context.MODE_PRIVATE
    )

    override fun loadSupportLanguage(): SupportLanguage? = preferences()
        .getString(SupportLanguageKey, null)
        ?.let { stored -> SupportLanguage.entries.firstOrNull { it.name == stored } }

    override fun saveSupportLanguage(language: SupportLanguage) {
        preferences().edit { putString(SupportLanguageKey, language.name) }
    }

    override fun loadCompletedLessonIds(): Set<String> =
        preferences().getStringSet(CompletedLessonsKey, emptySet()).orEmpty()

    override fun saveCompletedLessonIds(lessonIds: Set<String>) {
        preferences().edit { putStringSet(CompletedLessonsKey, lessonIds) }
    }

    override fun loadLearnedWordIds(): Set<String> =
        preferences().getStringSet(LearnedWordsKey, emptySet()).orEmpty()

    override fun saveLearnedWordIds(wordIds: Set<String>) {
        preferences().edit { putStringSet(LearnedWordsKey, wordIds) }
    }

    override fun loadReviewStates(): Map<String, WordReviewState> = preferences()
        .getStringSet(ReviewStatesKey, emptySet())
        .orEmpty()
        .mapNotNull { it.toWordReviewStateOrNull() }
        .associateBy { it.wordId }

    override fun saveReviewStates(states: Map<String, WordReviewState>) {
        preferences().edit {
            putStringSet(
                ReviewStatesKey,
                states.values.mapTo(mutableSetOf()) { it.toStorageString() })
        }
    }

    override fun loadPendingQuickReview(): PendingQuickReview? = preferences()
        .getString(PendingQuickReviewKey, null)
        ?.toPendingQuickReviewOrNull()

    override fun savePendingQuickReview(review: PendingQuickReview?) {
        preferences().edit {
            if (review == null) {
                remove(PendingQuickReviewKey)
            } else {
                putString(PendingQuickReviewKey, review.toStorageString())
            }
        }
    }

    override fun loadActiveSession(): ActiveSession? = preferences()
        .getString(ActiveSessionKey, null)
        ?.toActiveSessionOrNull()

    override fun saveActiveSession(session: ActiveSession?) {
        preferences().edit {
            if (session == null) remove(ActiveSessionKey)
            else putString(ActiveSessionKey, session.toStorageString())
        }
    }

    override fun loadLessonSession(): PersistedLessonSession? = preferences()
        .getString(LessonSessionKey, null)
        ?.toPersistedLessonSessionOrNull()

    override fun saveLessonSession(session: PersistedLessonSession?) {
        preferences().edit {
            if (session == null) remove(LessonSessionKey)
            else putString(LessonSessionKey, session.toStorageString())
        }
    }

    override fun loadHasPremium(): Boolean = accessPreferences()
        .getBoolean(HasPremiumKey, false)

    override fun saveHasPremium(hasPremium: Boolean) {
        accessPreferences().edit { putBoolean(HasPremiumKey, hasPremium) }
    }

    override fun loadHasSeenPaywall(): Boolean = accessPreferences()
        .getBoolean(HasSeenPaywallKey, false)

    override fun saveHasSeenPaywall(hasSeenPaywall: Boolean) {
        accessPreferences().edit { putBoolean(HasSeenPaywallKey, hasSeenPaywall) }
    }

    override fun loadActiveDays(): Set<Long> = preferences()
        .getStringSet(ActiveDaysKey, emptySet())
        .orEmpty()
        .mapNotNullTo(mutableSetOf()) { it.toLongOrNull() }

    override fun saveActiveDays(days: Set<Long>) {
        preferences().edit {
            putStringSet(ActiveDaysKey, days.mapTo(mutableSetOf()) { it.toString() })
        }
    }

    override fun loadProgressCheckpoint(): ProgressCheckpoint? = resumePreferences()
        .getString(ProgressCheckpointKey, null)
        ?.toProgressCheckpointOrNull()

    override fun saveProgressCheckpoint(checkpoint: ProgressCheckpoint?) {
        resumePreferences().edit {
            if (checkpoint == null) remove(ProgressCheckpointKey)
            else putString(ProgressCheckpointKey, checkpoint.toStorageString())
        }
    }

    override fun loadProgressSyncMetadata(): ProgressSyncMetadata = preferences()
        .getString(ProgressSyncMetadataKey, null)
        ?.toProgressSyncMetadataOrNull()
        ?: ProgressSyncMetadata()

    override fun saveProgressSyncMetadata(metadata: ProgressSyncMetadata) {
        preferences().edit { putString(ProgressSyncMetadataKey, metadata.toStorageString()) }
    }

    /** Deliberately absent from the backup rules: a restored backup must never grant premium. */
    private fun accessPreferences() = applicationContext.getSharedPreferences(
        AccessPreferencesName,
        Context.MODE_PRIVATE
    )

    private fun moveAccessFlagsOutOfBackedUpPreferences() {
        val legacy = applicationContext.getSharedPreferences(LegacyPreferencesName, Context.MODE_PRIVATE)
        if (!legacy.contains(HasPremiumKey) && !legacy.contains(HasSeenPaywallKey)) return
        if (legacy.getBoolean(HasSeenPaywallKey, false)) saveHasSeenPaywall(true)
        // Premium is not carried over: the store is the only source of the entitlement.
        legacy.edit {
            remove(HasPremiumKey)
            remove(HasSeenPaywallKey)
        }
    }
}

private const val LegacyPreferencesName = "polish_thousand_progress"
private const val AccessPreferencesName = "polish_thousand_access"
private const val LegacyResumePreferencesName = "polish_thousand_resume"
private const val ScopedPreferencesPrefix = "polish_thousand_progress_"
private const val ScopedResumePreferencesPrefix = "polish_thousand_resume_"
private const val SupportLanguageKey = "support_language"
private const val CompletedLessonsKey = "completed_lesson_ids"
private const val LearnedWordsKey = "learned_word_ids"
private const val ReviewStatesKey = "review_states"
private const val PendingQuickReviewKey = "pending_quick_review"
private const val ActiveSessionKey = "active_session"
private const val LessonSessionKey = "lesson_session"
private const val HasPremiumKey = "has_premium"
private const val HasSeenPaywallKey = "has_seen_paywall"
private const val ActiveDaysKey = "active_days"
private const val ProgressCheckpointKey = "progress_checkpoint"
private const val ProgressSyncMetadataKey = "progress_sync_metadata"
private const val ReviewStateSeparator = "|"
private const val PendingQuickReviewWordSeparator = ","
private const val SessionFieldSeparator = "\u001F"
private const val SessionItemSeparator = "\u001E"

private fun preferencesName(scope: String): String = if (scope == GuestScope) {
    LegacyPreferencesName
} else {
    ScopedPreferencesPrefix + scope.replace(Regex("[^A-Za-z0-9_.-]"), "_")
}

private fun resumePreferencesName(scope: String): String = if (scope == GuestScope) {
    LegacyResumePreferencesName
} else {
    ScopedResumePreferencesPrefix + scope.replace(Regex("[^A-Za-z0-9_.-]"), "_")
}

private fun WordReviewState.toStorageString(): String = listOf(
    wordId,
    intervalDays.toString(),
    dueEpochDay.toString(),
    successfulReviews.toString()
).joinToString(ReviewStateSeparator)

private fun String.toWordReviewStateOrNull(): WordReviewState? {
    val parts = split(ReviewStateSeparator)
    if (parts.size != 4) return null
    return WordReviewState(
        wordId = parts[0],
        intervalDays = parts[1].toIntOrNull() ?: return null,
        dueEpochDay = parts[2].toLongOrNull() ?: return null,
        successfulReviews = parts[3].toIntOrNull() ?: return null
    )
}

private fun PendingQuickReview.toStorageString(): String = listOf(
    lessonId,
    createdEpochDay.toString(),
    wordIds.sorted().joinToString(PendingQuickReviewWordSeparator)
).joinToString(ReviewStateSeparator)

private fun String.toPendingQuickReviewOrNull(): PendingQuickReview? {
    val parts = split(ReviewStateSeparator)
    if (parts.size != 3) return null
    return PendingQuickReview(
        lessonId = parts[0],
        createdEpochDay = parts[1].toLongOrNull() ?: return null,
        wordIds = parts[2]
            .split(PendingQuickReviewWordSeparator)
            .filterTo(mutableSetOf()) { it.isNotBlank() }
    )
}

private fun ActiveSession.toStorageString(): String = listOf(
    type.name,
    topicId,
    lessonId,
    wordIds.joinToString(SessionItemSeparator),
    learnedWordsBeforeReview?.toString().orEmpty()
).joinToString(SessionFieldSeparator)

private fun String.toActiveSessionOrNull(): ActiveSession? {
    val parts = split(SessionFieldSeparator)
    if (parts.size !in 4..5) return null
    return ActiveSession(
        type = ActiveSessionType.entries.firstOrNull { it.name == parts[0] } ?: return null,
        topicId = parts[1],
        lessonId = parts[2],
        wordIds = parts[3].split(SessionItemSeparator).filter { it.isNotBlank() },
        learnedWordsBeforeReview = parts.getOrNull(4)?.toIntOrNull()
    )
}

private fun PersistedLessonSession.toStorageString(): String = listOf(
    sessionKey,
    phase.name,
    reviewIndex.toString(),
    learnIndex.toString(),
    practiceIndex.toString(),
    selectedAnswer.orEmpty(),
    submittedAnswer.orEmpty(),
    correctPracticeWordIds.joinToString(SessionItemSeparator),
    isReviewAnswerVisible.toString()
).joinToString(SessionFieldSeparator)

private fun String.toPersistedLessonSessionOrNull(): PersistedLessonSession? {
    val parts = split(SessionFieldSeparator)
    if (parts.size != 9) return null
    return PersistedLessonSession(
        sessionKey = parts[0],
        phase = PersistedLessonPhase.entries.firstOrNull { it.name == parts[1] } ?: return null,
        reviewIndex = parts[2].toIntOrNull() ?: return null,
        learnIndex = parts[3].toIntOrNull() ?: return null,
        practiceIndex = parts[4].toIntOrNull() ?: return null,
        selectedAnswer = parts[5].ifBlank { null },
        submittedAnswer = parts[6].ifBlank { null },
        correctPracticeWordIds = parts[7]
            .split(SessionItemSeparator)
            .filterTo(mutableSetOf()) { it.isNotBlank() },
        isReviewAnswerVisible = parts[8].toBooleanStrictOrNull() ?: false
    )
}
