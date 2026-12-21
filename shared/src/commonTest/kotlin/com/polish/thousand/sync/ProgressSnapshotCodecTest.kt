package com.polish.thousand.sync

import com.polish.thousand.content.ActiveSession
import com.polish.thousand.content.ActiveSessionType
import com.polish.thousand.content.MvpContentVersion
import com.polish.thousand.content.MvpSeedContent
import com.polish.thousand.content.PendingQuickReview
import com.polish.thousand.content.PersistedLessonPhase
import com.polish.thousand.content.PersistedLessonSession
import com.polish.thousand.content.ProgressCheckpoint
import com.polish.thousand.content.SupportLanguage
import com.polish.thousand.content.WordReviewState
import com.polish.thousand.content.translationForSelectedLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ProgressSnapshotCodecTest {
    private val lessons = MvpSeedContent.lessons
    private val words = lessons.flatMap { lesson -> lesson.items.map { it.id } }
    private val phone = "0b6f2c1e-5a57-4d1c-9a53-0d6b1f0f7a11"
    private val tablet = "f3a1c7de-88e2-4b0a-8f0b-2f4f0f2e9b22"

    @Test
    fun everyFieldSurvivesTheRoundTrip() {
        val snapshot = fullSnapshot()

        val decoded = ProgressSnapshotCodec.decode(ProgressSnapshotCodec.encode(snapshot))

        assertEquals(snapshot, decoded)
        assertTrue(decoded.sameSyncStateAs(snapshot))
    }

    @Test
    fun emptySnapshotSurvivesTheRoundTrip() {
        val empty = learnedSnapshot(wordCount = 0).copy(supportLanguage = null)

        assertEquals(empty, ProgressSnapshotCodec.decode(ProgressSnapshotCodec.encode(empty)))
    }

    @Test
    fun learnedWordsWithoutReviewOrStampAreKept() {
        val snapshot = learnedSnapshot(wordCount = 2).copy(
            reviewStates = mapOf(words[0] to WordReviewState(words[0], 1, 20_001, 1)),
            metadata = ProgressSyncMetadata()
        )

        assertEquals(snapshot, ProgressSnapshotCodec.decode(ProgressSnapshotCodec.encode(snapshot)))
    }

    @Test
    fun sizeStaysSmall() {
        val typical = ProgressSnapshotCodec.encode(learnedSnapshot(wordCount = 300)).encodeToByteArray().size
        val complete = ProgressSnapshotCodec.encode(learnedSnapshot(wordCount = 1_000)).encodeToByteArray().size

        println("Encoded progress: 300 words = $typical bytes, 1000 words = $complete bytes")
        assertTrue(typical < 18_000, "300 words take $typical bytes")
        // firestore.rules rejects anything above 150,000 characters.
        assertTrue(complete < 60_000, "1000 words take $complete bytes")
    }

    @Test
    fun contentNeverContainsSeparators() {
        val identifiers = words + lessons.map { it.id } + MvpSeedContent.path.id
        assertTrue(identifiers.none { id -> id.any { it in "\t\n|" } })
        val answers = lessons.flatMap { it.items }.flatMap { item ->
            SupportLanguage.entries.map { item.translationForSelectedLanguage(it) }
        }
        assertTrue(answers.none { answer -> answer.any { it in "\t\n" } })
    }

    @Test
    fun unknownSectionsAreIgnored() {
        val snapshot = fullSnapshot()

        assertEquals(
            snapshot,
            ProgressSnapshotCodec.decode(ProgressSnapshotCodec.encode(snapshot) + "\nfuture\tvalue")
        )
    }

    @Test
    fun damagedDataIsReportedInsteadOfReadAsEmpty() {
        val encoded = ProgressSnapshotCodec.encode(fullSnapshot())

        listOf(
            "",
            "garbage",
            encoded.lines().drop(1).joinToString("\n"),
            encoded.substringBefore("words"),
            encoded.replace("${words[0]}|1|", "${words[0]}|x|")
        ).forEach { damaged ->
            assertFailsWith<UnreadableProgressException>(damaged.take(40)) {
                ProgressSnapshotCodec.decode(damaged)
            }
        }
    }

    private fun fullSnapshot(): ProgressSnapshot = learnedSnapshot(wordCount = 25).let { base ->
        base.copy(
            pendingQuickReview = PendingQuickReview(lessons[2].id, setOf(words[27], words[28]), 20_010),
            resume = ResumeEnvelope(
                activeSession = ActiveSession(
                    type = ActiveSessionType.QuickReview,
                    topicId = MvpSeedContent.path.id,
                    lessonId = lessons[2].id,
                    wordIds = listOf(words[28], words[27]),
                    learnedWordsBeforeReview = 25
                ),
                lessonSession = PersistedLessonSession(
                    sessionKey = "quick:${words[28]},${words[27]}",
                    phase = PersistedLessonPhase.Practice,
                    reviewIndex = 1,
                    learnIndex = 2,
                    practiceIndex = 3,
                    selectedAnswer = "уладить, решить вопрос",
                    submittedAnswer = null,
                    correctPracticeWordIds = setOf(words[21], words[22]),
                    isReviewAnswerVisible = true
                ),
                checkpoint = ProgressCheckpoint(
                    contentVersion = MvpContentVersion,
                    supportLanguage = SupportLanguage.Ukrainian,
                    lessonId = lessons[2].id,
                    wordId = null,
                    phase = PersistedLessonPhase.Learn
                )
            ),
            metadata = base.metadata.copy(
                generationId = "$phone-1797890000000-7",
                resetStamp = VersionStamp(1_797_890_000_000, 7, phone),
                pendingReviewStamp = VersionStamp(1_797_890_000_500, 8, tablet),
                resumeStamp = VersionStamp(1_797_890_000_900, 9, phone)
            )
        )
    }

    private fun learnedSnapshot(wordCount: Int): ProgressSnapshot {
        val learned = words.take(wordCount)
        return ProgressSnapshot(
            supportLanguage = SupportLanguage.Ukrainian,
            completedLessonIds = lessons.take(wordCount / 10).mapTo(mutableSetOf()) { it.id },
            learnedWordIds = learned.toSet(),
            reviewStates = learned.mapIndexed { index, id ->
                id to WordReviewState(id, 1 + index % 60, 20_000L + index, index % 9)
            }.toMap(),
            pendingQuickReview = null,
            activeDays = (0 until wordCount / 5).mapTo(mutableSetOf()) { 20_000L + it },
            resume = null,
            metadata = ProgressSyncMetadata(
                logicalCounter = 5_000,
                supportLanguageStamp = if (wordCount == 0) EmptyVersionStamp else VersionStamp(1_797_000_000_000, 1, phone),
                reviewStateStamps = learned.mapIndexed { index, id ->
                    id to VersionStamp(1_797_000_000_000 + index * 86_400L, 5L + index, if (index % 3 == 0) tablet else phone)
                }.toMap()
            )
        )
    }
}
