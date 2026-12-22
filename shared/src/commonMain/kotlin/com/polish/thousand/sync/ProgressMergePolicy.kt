package com.polish.thousand.sync

import com.polish.thousand.content.PendingQuickReview
import com.polish.thousand.content.WordReviewState

/**
 * Deterministic merge for local-first progress. The operation is intentionally
 * free of wall-clock reads so it can be tested for commutativity and idempotency.
 */
internal object ProgressMergePolicy {
    fun merge(local: ProgressSnapshot, remote: ProgressSnapshot): ProgressSnapshot {
        val left = local.sanitized()
        val right = remote.sanitized()
        val resetComparison = left.metadata.resetStamp.compareTo(right.metadata.resetStamp)
        val generationMismatch = left.metadata.generationId != right.metadata.generationId
        if (generationMismatch && resetComparison != 0) {
            return if (resetComparison > 0) {
                left.copy(metadata = left.metadata.copy(isDirty = true))
            } else {
                right.copy(metadata = right.metadata.copy(isDirty = true))
            }
        }

        val generation = when {
            left.metadata.generationId == right.metadata.generationId -> left.metadata.generationId
            left.metadata.generationId == InitialProgressGeneration -> right.metadata.generationId
            right.metadata.generationId == InitialProgressGeneration -> left.metadata.generationId
            else -> minOf(left.metadata.generationId, right.metadata.generationId)
        }
        val supportLanguage = chooseByStamp(
            left.supportLanguage,
            left.metadata.supportLanguageStamp,
            right.supportLanguage,
            right.metadata.supportLanguageStamp
        )
        val reviewStates = mergeReviewStates(left, right)
        val pending = mergePending(left, right)
        val resume = mergeResume(left, right)
        val metadata = ProgressSyncMetadata(
            generationId = generation,
            resetStamp = maxStamp(left.metadata.resetStamp, right.metadata.resetStamp),
            logicalCounter = maxOf(left.metadata.logicalCounter, right.metadata.logicalCounter),
            supportLanguageStamp = maxStamp(
                left.metadata.supportLanguageStamp,
                right.metadata.supportLanguageStamp
            ),
            reviewStateStamps = mergeStamps(
                left.metadata.reviewStateStamps,
                right.metadata.reviewStateStamps
            ).filterKeys { it in reviewStates.keys },
            pendingReviewStamp = maxStamp(
                left.metadata.pendingReviewStamp,
                right.metadata.pendingReviewStamp
            ),
            resumeStamp = maxStamp(left.metadata.resumeStamp, right.metadata.resumeStamp),
            isDirty = true
        )
        return ProgressSnapshot(
            supportLanguage = supportLanguage,
            completedLessonIds = left.completedLessonIds + right.completedLessonIds,
            learnedWordIds = left.learnedWordIds + right.learnedWordIds,
            reviewStates = reviewStates,
            pendingQuickReview = pending,
            activeDays = left.activeDays + right.activeDays,
            resume = resume,
            metadata = metadata
        ).sanitized()
    }

    private fun mergeReviewStates(
        left: ProgressSnapshot,
        right: ProgressSnapshot
    ): Map<String, WordReviewState> = (left.reviewStates.keys + right.reviewStates.keys)
        .associateWith { wordId ->
            val leftValue = left.reviewStates[wordId]
            val rightValue = right.reviewStates[wordId]
            when {
                leftValue == null -> rightValue!!
                rightValue == null -> leftValue
                else -> chooseReviewState(
                    leftValue,
                    left.metadata.reviewStateStamps[wordId] ?: EmptyVersionStamp,
                    rightValue,
                    right.metadata.reviewStateStamps[wordId] ?: EmptyVersionStamp
                )
            }
        }

    private fun chooseReviewState(
        left: WordReviewState,
        leftStamp: VersionStamp,
        right: WordReviewState,
        rightStamp: VersionStamp
    ): WordReviewState {
        val stampComparison = leftStamp.compareTo(rightStamp)
        if (stampComparison != 0) return if (stampComparison > 0) left else right
        return when {
            left.successfulReviews != right.successfulReviews ->
                if (left.successfulReviews > right.successfulReviews) left else right
            left.dueEpochDay != right.dueEpochDay ->
                if (left.dueEpochDay > right.dueEpochDay) left else right
            left.intervalDays != right.intervalDays ->
                if (left.intervalDays > right.intervalDays) left else right
            else -> minOf(left, right, compareBy { it.toCanonicalString() })
        }
    }

    private fun mergePending(
        left: ProgressSnapshot,
        right: ProgressSnapshot
    ): PendingQuickReview? {
        val leftPending = left.pendingQuickReview
        val rightPending = right.pendingQuickReview
        val stampComparison = left.metadata.pendingReviewStamp.compareTo(right.metadata.pendingReviewStamp)
        if (stampComparison != 0) return if (stampComparison > 0) leftPending else rightPending
        if (leftPending == null) return rightPending
        if (rightPending == null) return leftPending
        return PendingQuickReview(
            lessonId = minOf(leftPending.lessonId, rightPending.lessonId),
            wordIds = leftPending.wordIds + rightPending.wordIds,
            createdEpochDay = minOf(leftPending.createdEpochDay, rightPending.createdEpochDay)
        )
    }

    private fun mergeResume(
        left: ProgressSnapshot,
        right: ProgressSnapshot
    ): ResumeEnvelope? {
        // An active local lesson is never replaced by a remote resume while it is open.
        if (left.resume?.activeSession != null) return left.resume
        val stampComparison = left.metadata.resumeStamp.compareTo(right.metadata.resumeStamp)
        if (stampComparison != 0) return if (stampComparison > 0) left.resume else right.resume
        if (right.resume == null) return left.resume
        if (left.resume == null) return right.resume
        return minOf(left.resume, right.resume, compareBy { it.toCanonicalString() })
    }

    private fun <T> chooseByStamp(
        left: T?,
        leftStamp: VersionStamp,
        right: T?,
        rightStamp: VersionStamp
    ): T? {
        if (left == null) return right
        if (right == null) return left
        return if (leftStamp.compareTo(rightStamp) >= 0) left else right
    }

    private fun maxStamp(left: VersionStamp, right: VersionStamp): VersionStamp =
        if (left.compareTo(right) >= 0) left else right

    private fun mergeStamps(
        left: Map<String, VersionStamp>,
        right: Map<String, VersionStamp>
    ): Map<String, VersionStamp> = (left.keys + right.keys).associateWith { key ->
        maxStamp(left[key] ?: EmptyVersionStamp, right[key] ?: EmptyVersionStamp)
    }
}

private fun WordReviewState.toCanonicalString(): String =
    "$wordId:$intervalDays:$dueEpochDay:$successfulReviews"

private fun ResumeEnvelope.toCanonicalString(): String =
    listOf(
        activeSession?.let { session ->
            listOf(
                session.type.name,
                session.topicId,
                session.lessonId,
                session.wordIds.joinToString(","),
                session.learnedWordsBeforeReview.orEmptyString()
            ).joinToString(":")
        }.orEmpty(),
        lessonSession?.let { session ->
            listOf(
                session.sessionKey,
                session.phase.name,
                session.reviewIndex,
                session.learnIndex,
                session.practiceIndex,
                session.selectedAnswer.orEmpty(),
                session.submittedAnswer.orEmpty(),
                session.correctPracticeWordIds.sorted().joinToString(","),
                session.isReviewAnswerVisible
            ).joinToString(":")
        }.orEmpty(),
        checkpoint?.let { value ->
            listOf(
                value.contentVersion,
                value.supportLanguage.name,
                value.lessonId,
                value.wordId.orEmpty(),
                value.phase.name
            ).joinToString(":")
        }.orEmpty()
    ).joinToString("|")

private fun Int?.orEmptyString(): String = this?.toString().orEmpty()
