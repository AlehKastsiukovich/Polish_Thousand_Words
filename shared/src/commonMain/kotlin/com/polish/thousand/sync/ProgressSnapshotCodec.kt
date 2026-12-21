package com.polish.thousand.sync

import com.polish.thousand.content.ActiveSession
import com.polish.thousand.content.ActiveSessionType
import com.polish.thousand.content.PendingQuickReview
import com.polish.thousand.content.PersistedLessonPhase
import com.polish.thousand.content.PersistedLessonSession
import com.polish.thousand.content.ProgressCheckpoint
import com.polish.thousand.content.SupportLanguage
import com.polish.thousand.content.WordReviewState

/** The stored progress cannot be read. It must not be treated as empty and overwritten. */
internal class UnreadableProgressException(cause: Throwable? = null) :
    Exception("Stored progress cannot be read", cause)

/**
 * Compact text form of a snapshot for cloud storage. Size matters: every sync downloads the whole
 * snapshot, and traffic is the first free Firestore limit to run out.
 *
 * One section per line, fields separated by tabs. A learned word is a single record,
 * `id|interval|due|reviews|stamp`, and device ids are stored once and referenced by index.
 * Unknown sections are ignored. Any other change of the format needs a new
 * [ProgressSyncSchemaVersion].
 */
internal object ProgressSnapshotCodec {
    fun encode(snapshot: ProgressSnapshot): String {
        val value = snapshot.sanitized()
        val metadata = value.metadata
        val devices = (metadata.fieldStamps() + metadata.reviewStateStamps.values)
            .filter { it != EmptyVersionStamp }
            .map { it.deviceId }
            .distinct()
            .sorted()
        val deviceIndexes = devices.withIndex().associate { (index, device) -> device to index }

        fun VersionStamp.encoded(): String = if (this == EmptyVersionStamp) {
            EmptyStamp
        } else {
            listOf(
                wallTimeMillis.toString(Radix),
                logicalCounter.toString(Radix),
                deviceIndexes.getValue(deviceId).toString(Radix)
            ).joinToString(StampSeparator)
        }

        return buildList {
            add(section(Devices, devices))
            add(
                section(
                    Metadata,
                    listOf(metadata.generationId, metadata.logicalCounter.toString()) +
                        metadata.fieldStamps().map { it.encoded() }
                )
            )
            value.supportLanguage?.let { add(section(Language, listOf(it.name))) }
            add(section(Lessons, value.completedLessonIds.sorted()))
            add(
                section(
                    Words,
                    value.learnedWordIds.sorted().map { wordId ->
                        val review = value.reviewStates[wordId] ?: return@map wordId
                        listOf(
                            wordId,
                            review.intervalDays,
                            review.dueEpochDay,
                            review.successfulReviews,
                            (metadata.reviewStateStamps[wordId] ?: EmptyVersionStamp).encoded()
                        ).joinToString(WordSeparator)
                    }
                )
            )
            add(section(Days, value.activeDays.sorted().map { it.toString() }))
            value.pendingQuickReview?.let {
                add(section(Pending, listOf(it.lessonId, it.createdEpochDay.toString()) + it.wordIds.sorted()))
            }
            value.resume?.activeSession?.let {
                add(
                    section(
                        Session,
                        listOf(
                            it.type.name,
                            it.topicId,
                            it.lessonId,
                            it.learnedWordsBeforeReview?.toString().orEmpty()
                        ) + it.wordIds
                    )
                )
            }
            value.resume?.lessonSession?.let {
                add(
                    section(
                        LessonState,
                        listOf(
                            it.sessionKey,
                            it.phase.name,
                            it.reviewIndex.toString(),
                            it.learnIndex.toString(),
                            it.practiceIndex.toString(),
                            it.selectedAnswer.orEmpty(),
                            it.submittedAnswer.orEmpty(),
                            it.isReviewAnswerVisible.toString()
                        ) + it.correctPracticeWordIds.sorted()
                    )
                )
            }
            value.resume?.checkpoint?.let {
                add(
                    section(
                        Checkpoint,
                        listOf(
                            it.contentVersion,
                            it.supportLanguage.name,
                            it.lessonId,
                            it.wordId.orEmpty(),
                            it.phase.name
                        )
                    )
                )
            }
        }.joinToString(LineSeparator)
    }

    /** @throws UnreadableProgressException if [text] is damaged. */
    fun decode(text: String): ProgressSnapshot = try {
        decodeSections(
            text.split(LineSeparator).associate { line ->
                val fields = line.split(FieldSeparator)
                fields.first() to fields.drop(1)
            }
        )
    } catch (failure: IllegalArgumentException) {
        throw UnreadableProgressException(failure)
    } catch (failure: IndexOutOfBoundsException) {
        throw UnreadableProgressException(failure)
    } catch (failure: NoSuchElementException) {
        throw UnreadableProgressException(failure)
    }

    private fun decodeSections(sections: Map<String, List<String>>): ProgressSnapshot {
        val devices = sections.getValue(Devices)

        fun String.toStamp(): VersionStamp {
            if (this == EmptyStamp) return EmptyVersionStamp
            val parts = split(StampSeparator)
            require(parts.size == 3)
            return VersionStamp(
                wallTimeMillis = parts[0].toLong(Radix),
                logicalCounter = parts[1].toLong(Radix),
                deviceId = devices[parts[2].toInt(Radix)]
            )
        }

        val metadata = sections.getValue(Metadata)
        val words = sections.getValue(Words).map { it.split(WordSeparator) }
        val reviewed = words.filter { it.size > 1 }
        reviewed.forEach { require(it.size == 5) }
        return ProgressSnapshot(
            supportLanguage = sections[Language]?.let { fields ->
                SupportLanguage.entries.firstOrNull { it.name == fields[0] }
            },
            completedLessonIds = sections.getValue(Lessons).toSet(),
            learnedWordIds = words.mapTo(mutableSetOf()) { it[0] },
            reviewStates = reviewed.associate {
                it[0] to WordReviewState(
                    wordId = it[0],
                    intervalDays = it[1].toInt(),
                    dueEpochDay = it[2].toLong(),
                    successfulReviews = it[3].toInt()
                )
            },
            pendingQuickReview = sections[Pending]?.let { fields ->
                PendingQuickReview(
                    lessonId = fields[0],
                    wordIds = fields.drop(2).toSet(),
                    createdEpochDay = fields[1].toLong()
                )
            },
            activeDays = sections.getValue(Days).mapTo(mutableSetOf()) { it.toLong() },
            resume = ResumeEnvelope(
                activeSession = sections[Session]?.toActiveSession(),
                lessonSession = sections[LessonState]?.toLessonSession(),
                checkpoint = sections[Checkpoint]?.toCheckpoint()
            ),
            metadata = ProgressSyncMetadata(
                generationId = metadata[0],
                logicalCounter = metadata[1].toLong(),
                resetStamp = metadata[2].toStamp(),
                supportLanguageStamp = metadata[3].toStamp(),
                pendingReviewStamp = metadata[4].toStamp(),
                resumeStamp = metadata[5].toStamp(),
                reviewStateStamps = reviewed
                    .associate { it[0] to it[4].toStamp() }
                    .filterValues { it != EmptyVersionStamp }
            )
        ).sanitized()
    }

    private fun List<String>.toActiveSession() = ActiveSession(
        type = ActiveSessionType.valueOf(this[0]),
        topicId = this[1],
        lessonId = this[2],
        learnedWordsBeforeReview = this[3].ifEmpty { null }?.toInt(),
        wordIds = drop(4)
    )

    private fun List<String>.toLessonSession() = PersistedLessonSession(
        sessionKey = this[0],
        phase = PersistedLessonPhase.valueOf(this[1]),
        reviewIndex = this[2].toInt(),
        learnIndex = this[3].toInt(),
        practiceIndex = this[4].toInt(),
        selectedAnswer = this[5].ifEmpty { null },
        submittedAnswer = this[6].ifEmpty { null },
        isReviewAnswerVisible = this[7].toBooleanStrict(),
        correctPracticeWordIds = drop(8).toSet()
    )

    private fun List<String>.toCheckpoint() = ProgressCheckpoint(
        contentVersion = this[0],
        supportLanguage = SupportLanguage.valueOf(this[1]),
        lessonId = this[2],
        wordId = this[3].ifEmpty { null },
        phase = PersistedLessonPhase.valueOf(this[4])
    )

    // The order is part of the format.
    private fun ProgressSyncMetadata.fieldStamps(): List<VersionStamp> =
        listOf(resetStamp, supportLanguageStamp, pendingReviewStamp, resumeStamp)

    private fun section(name: String, fields: List<String>): String =
        (listOf(name) + fields).joinToString(FieldSeparator)

    private const val LineSeparator = "\n"
    private const val FieldSeparator = "\t"
    private const val WordSeparator = "|"
    private const val StampSeparator = "."
    private const val EmptyStamp = "-"
    private const val Radix = 36

    private const val Devices = "devices"
    private const val Metadata = "meta"
    private const val Language = "language"
    private const val Lessons = "lessons"
    private const val Words = "words"
    private const val Days = "days"
    private const val Pending = "pending"
    private const val Session = "session"
    private const val LessonState = "lesson"
    private const val Checkpoint = "checkpoint"
}
