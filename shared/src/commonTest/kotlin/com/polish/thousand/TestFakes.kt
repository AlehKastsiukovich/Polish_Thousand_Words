package com.polish.thousand

import com.polish.thousand.content.ActiveSession
import com.polish.thousand.content.AppPersistence
import com.polish.thousand.content.GuestScope
import com.polish.thousand.content.PendingQuickReview
import com.polish.thousand.content.PersistedLessonSession
import com.polish.thousand.content.ProgressCheckpoint
import com.polish.thousand.content.SupportLanguage
import com.polish.thousand.content.WordReviewState
import com.polish.thousand.core.mvi.AppDispatchers
import com.polish.thousand.sync.ProgressSyncMetadata
import kotlinx.coroutines.CoroutineDispatcher

internal class TestDispatchers(dispatcher: CoroutineDispatcher) : AppDispatchers {
    override val io = dispatcher
    override val default = dispatcher
    override val main = dispatcher
    override val mainImmediate = dispatcher
    override val unconfined = dispatcher
}

internal class FakePersistence : AppPersistence {
    private val values = mutableMapOf<Pair<String, String>, Any>()
    private var premium = false
    private var paywall = false

    override var currentScope: String = GuestScope
        private set

    override fun switchScope(scope: String) {
        currentScope = scope
    }

    override fun clearCurrentScope() {
        values.keys.removeAll { it.first == currentScope }
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> load(key: String): T? = values[currentScope to key] as T?
    private fun save(key: String, value: Any?) {
        if (value == null) values.remove(currentScope to key) else values[currentScope to key] = value
    }

    override fun loadSupportLanguage(): SupportLanguage? = load("language")
    override fun saveSupportLanguage(language: SupportLanguage) = save("language", language)
    override fun loadCompletedLessonIds(): Set<String> = load("completed") ?: emptySet()
    override fun saveCompletedLessonIds(lessonIds: Set<String>) = save("completed", lessonIds)
    override fun loadLearnedWordIds(): Set<String> = load("learned") ?: emptySet()
    override fun saveLearnedWordIds(wordIds: Set<String>) = save("learned", wordIds)
    override fun loadReviewStates(): Map<String, WordReviewState> = load("reviews") ?: emptyMap()
    override fun saveReviewStates(states: Map<String, WordReviewState>) = save("reviews", states)
    override fun loadPendingQuickReview(): PendingQuickReview? = load("pending")
    override fun savePendingQuickReview(review: PendingQuickReview?) = save("pending", review)
    override fun loadActiveSession(): ActiveSession? = load("session")
    override fun saveActiveSession(session: ActiveSession?) = save("session", session)
    override fun loadLessonSession(): PersistedLessonSession? = load("lesson")
    override fun saveLessonSession(session: PersistedLessonSession?) = save("lesson", session)
    override fun loadHasPremium(): Boolean = premium
    override fun saveHasPremium(hasPremium: Boolean) {
        premium = hasPremium
    }

    override fun loadHasSeenPaywall(): Boolean = paywall
    override fun saveHasSeenPaywall(hasSeenPaywall: Boolean) {
        paywall = hasSeenPaywall
    }

    override fun loadActiveDays(): Set<Long> = load("days") ?: emptySet()
    override fun saveActiveDays(days: Set<Long>) = save("days", days)
    override fun loadProgressCheckpoint(): ProgressCheckpoint? = load("checkpoint")
    override fun saveProgressCheckpoint(checkpoint: ProgressCheckpoint?) = save("checkpoint", checkpoint)
    override fun loadProgressSyncMetadata(): ProgressSyncMetadata = load("metadata") ?: ProgressSyncMetadata()
    override fun saveProgressSyncMetadata(metadata: ProgressSyncMetadata) = save("metadata", metadata)
}
