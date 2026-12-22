package com.polish.thousand.sync

import com.polish.thousand.content.ActiveSession
import com.polish.thousand.content.ActiveSessionType
import com.polish.thousand.content.MvpSeedContent
import com.polish.thousand.content.PendingQuickReview
import com.polish.thousand.content.PersistedLessonPhase
import com.polish.thousand.content.ProgressCheckpoint
import com.polish.thousand.content.SupportLanguage
import com.polish.thousand.content.WordReviewState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ProgressMergePolicyTest {
    private val lesson = MvpSeedContent.lessons.first()
    private val word = lesson.items.first()

    @Test
    fun mergeCombinesProgressAndIsIdempotent() {
        val local = snapshot(
            completedLessonIds = setOf(lesson.id),
            learnedWordIds = setOf(word.id),
            activeDays = setOf(10L)
        )
        val remote = snapshot(
            learnedWordIds = setOf(lesson.items[1].id),
            activeDays = setOf(11L),
            pendingQuickReview = PendingQuickReview(lesson.id, setOf(lesson.items[2].id), 10L)
        )

        val merged = ProgressMergePolicy.merge(local, remote)

        assertEquals(setOf(lesson.id), merged.completedLessonIds)
        assertEquals(setOf(word.id, lesson.items[1].id), merged.learnedWordIds)
        assertEquals(setOf(10L, 11L), merged.activeDays)
        assertEquals(setOf(lesson.items[2].id), merged.pendingQuickReview?.wordIds)
        assertEquals(merged, ProgressMergePolicy.merge(merged, merged))
        assertEquals(
            ProgressMergePolicy.merge(local, remote),
            ProgressMergePolicy.merge(remote, local)
        )
    }

    @Test
    fun newerReviewStampWins() {
        val older = snapshot(
            learnedWordIds = setOf(word.id),
            reviewStates = mapOf(word.id to reviewState(intervalDays = 1)),
            metadata = ProgressSyncMetadata(
                reviewStateStamps = mapOf(word.id to stamp(1))
            )
        )
        val newer = snapshot(
            learnedWordIds = setOf(word.id),
            reviewStates = mapOf(word.id to reviewState(intervalDays = 5)),
            metadata = ProgressSyncMetadata(
                reviewStateStamps = mapOf(word.id to stamp(2))
            )
        )

        assertEquals(5, ProgressMergePolicy.merge(older, newer).reviewStates[word.id]?.intervalDays)
    }

    @Test
    fun resetGenerationPreventsOldProgressFromReturning() {
        val old = snapshot(
            learnedWordIds = setOf(word.id),
            metadata = ProgressSyncMetadata(generationId = "old")
        )
        val reset = snapshot(
            metadata = ProgressSyncMetadata(
                generationId = "reset",
                resetStamp = stamp(3)
            )
        )

        val merged = ProgressMergePolicy.merge(old, reset)

        assertTrue(merged.learnedWordIds.isEmpty())
        assertEquals("reset", merged.metadata.generationId)
    }

    @Test
    fun activeLocalResumeIsNotReplacedByRemoteResume() {
        val local = snapshot(
            resume = ResumeEnvelope(
                activeSession = ActiveSession(ActiveSessionType.Lesson, "topic", lesson.id),
                lessonSession = null,
                checkpoint = null
            ),
            metadata = ProgressSyncMetadata(resumeStamp = stamp(1))
        )
        val remote = snapshot(
            resume = ResumeEnvelope(
                activeSession = ActiveSession(ActiveSessionType.Lesson, "topic", lesson.id),
                lessonSession = null,
                checkpoint = ProgressCheckpoint(
                    contentVersion = "unknown",
                    supportLanguage = SupportLanguage.Russian,
                    lessonId = lesson.id,
                    wordId = word.id,
                    phase = PersistedLessonPhase.Learn
                )
            ),
            metadata = ProgressSyncMetadata(resumeStamp = stamp(9))
        )

        assertEquals(local.resume, ProgressMergePolicy.merge(local, remote).resume)
    }

    @Test
    fun newerPendingReviewDeletionWins() {
        val pendingWord = lesson.items[1]
        val older = snapshot(
            pendingQuickReview = PendingQuickReview(lesson.id, setOf(pendingWord.id), 1L),
            metadata = ProgressSyncMetadata(pendingReviewStamp = stamp(1))
        )
        val newer = snapshot(
            pendingQuickReview = null,
            metadata = ProgressSyncMetadata(pendingReviewStamp = stamp(2))
        )

        assertEquals(null, ProgressMergePolicy.merge(older, newer).pendingQuickReview)
    }

    @Test
    fun newerResumeDeletionWinsWhenNoLocalLessonIsOpen() {
        val older = snapshot(
            resume = ResumeEnvelope(
                activeSession = null,
                lessonSession = null,
                checkpoint = ProgressCheckpoint(
                    contentVersion = com.polish.thousand.content.MvpContentVersion,
                    supportLanguage = SupportLanguage.Russian,
                    lessonId = lesson.id,
                    wordId = word.id,
                    phase = PersistedLessonPhase.Learn
                )
            ),
            metadata = ProgressSyncMetadata(resumeStamp = stamp(1))
        )
        val newer = snapshot(
            resume = null,
            metadata = ProgressSyncMetadata(resumeStamp = stamp(2))
        )

        assertEquals(null, ProgressMergePolicy.merge(older, newer).resume)
    }

    private fun snapshot(
        completedLessonIds: Set<String> = emptySet(),
        learnedWordIds: Set<String> = emptySet(),
        reviewStates: Map<String, WordReviewState> = emptyMap(),
        pendingQuickReview: PendingQuickReview? = null,
        activeDays: Set<Long> = emptySet(),
        resume: ResumeEnvelope? = null,
        metadata: ProgressSyncMetadata = ProgressSyncMetadata()
    ) = ProgressSnapshot(
        supportLanguage = SupportLanguage.Russian,
        completedLessonIds = completedLessonIds,
        learnedWordIds = learnedWordIds,
        reviewStates = reviewStates,
        pendingQuickReview = pendingQuickReview,
        activeDays = activeDays,
        resume = resume,
        metadata = metadata
    )

    private fun reviewState(intervalDays: Int) = WordReviewState(
        wordId = word.id,
        intervalDays = intervalDays,
        dueEpochDay = intervalDays.toLong(),
        successfulReviews = intervalDays
    )

    private fun stamp(counter: Long) = VersionStamp(
        wallTimeMillis = counter,
        logicalCounter = counter,
        deviceId = "test"
    )
}
