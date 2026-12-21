package com.polish.thousand

import com.polish.thousand.content.LessonContent
import com.polish.thousand.content.MvpSeedContent
import com.polish.thousand.content.ReviewQuality
import com.polish.thousand.content.SupportLanguage
import com.polish.thousand.content.itemsByIds
import com.polish.thousand.content.translationForSelectedLanguage
import com.polish.thousand.payments.PaymentClient
import com.polish.thousand.payments.PaymentProduct
import com.polish.thousand.payments.PaymentResult
import com.polish.thousand.sync.ProgressSyncCoordinator
import com.polish.thousand.sync.noOpProgressSyncDependencies
import com.polish.thousand.ui.LessonIntent
import com.polish.thousand.ui.LessonPhase
import com.polish.thousand.ui.LessonViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Drives both ViewModels the way the screens do. */
@OptIn(ExperimentalCoroutinesApi::class)
class LearningJourneyTest {
    private val persistence = FakePersistence()

    @Test
    fun wholePathCanBeCompleted() = runTest {
        persistence.saveHasPremium(true)
        val learner = Learner(this)

        repeat(MvpSeedContent.totalLessons) { learner.completeNextLesson() }

        assertEquals(1_000, learner.state.learnedWordIds.size)
        assertEquals(1_000, learner.state.reviewStates.size)
        assertNull(learner.state.nextLesson)
        assertEquals(AppRoute.Welcome, learner.state.currentRoute)

        learner.dispatch(AppIntent.OpenFreeReview)
        learner.answerReview(ReviewQuality.Know)
        assertEquals(AppRoute.Welcome, learner.state.currentRoute)
    }

    @Test
    fun freeLearnerIsStoppedAtOneHundredWords() = runTest {
        val learner = Learner(this)
        repeat(10) { learner.completeNextLesson() }

        learner.dispatch(AppIntent.ContinueFromHome)

        assertEquals(100, learner.state.learnedWordIds.size)
        assertIs<AppRoute.PaywallGate>(learner.state.currentRoute)
        learner.dispatch(AppIntent.ContinueFree)
        assertEquals(AppRoute.Welcome, learner.state.currentRoute)
    }

    @Test
    fun missedWordsCanBeLearnedInQuickReview() = runTest {
        val learner = Learner(this)
        learner.completeNextLesson(correct = false)
        assertEquals(0, learner.state.learnedWordIds.size)
        assertEquals(10, learner.state.quickReviewItems.size)

        learner.dispatch(AppIntent.OpenQuickReview)
        learner.answerReview(ReviewQuality.Know)

        assertEquals(10, learner.state.learnedWordIds.size)
        assertNull(learner.state.pendingQuickReview)
    }

    @Test
    fun repeatedQuickReviewStartsFromTheFirstWord() = runTest {
        val learner = Learner(this)
        learner.completeNextLesson(correct = false)
        learner.dispatch(AppIntent.OpenQuickReview)
        learner.answerReview(ReviewQuality.Forgot)
        assertEquals(10, learner.state.quickReviewItems.size)

        learner.dispatch(AppIntent.OpenQuickReview)

        assertEquals(0, learner.lesson.uiState.value.reviewIndex)
        assertEquals(false, learner.lesson.uiState.value.isReviewAnswerVisible)
        assertEquals(10, learner.answerReview(ReviewQuality.Know))
        assertEquals(10, learner.state.learnedWordIds.size)
    }

    @Test
    fun doubleTapOnTheLastReviewAnswerCountsOnce() = runTest {
        val learner = Learner(this)
        learner.completeNextLesson()
        learner.dispatch(AppIntent.Back)
        val lesson = MvpSeedContent.lessons.first()
        learner.open(lesson, reviewWordIds = listOf(lesson.items.first().id))
        val effectsBefore = learner.effectCount

        learner.lesson.dispatchIntent(LessonIntent.RevealReviewAnswer)
        repeat(2) { learner.lesson.dispatchIntent(LessonIntent.SubmitReviewAnswer(ReviewQuality.Know)) }

        assertEquals(effectsBefore + 1, learner.effectCount)
    }

    @Test
    fun lessonStartsOverAfterProgressReset() = runTest {
        val learner = Learner(this)
        learner.completeNextLesson()

        learner.dispatch(AppIntent.ResetProgress)
        learner.lesson.dispatchIntent(LessonIntent.DiscardSession)
        learner.dispatch(AppIntent.ContinueFromHome)

        val lesson = learner.lesson.uiState.value
        assertEquals(LessonPhase.Learn, lesson.phase)
        assertEquals(0, lesson.learnIndex)
        assertTrue(lesson.correctPracticeWordIds.isEmpty())
    }

    @Test
    fun interruptedLessonResumesAfterProcessDeath() = runTest {
        val first = Learner(this)
        first.dispatch(AppIntent.ContinueFromHome)
        repeat(4) { first.lesson.dispatchIntent(LessonIntent.PrimaryAction) }

        val second = Learner(this)

        assertIs<AppRoute.LessonStudy>(second.state.currentRoute)
        assertEquals(4, second.lesson.uiState.value.learnIndex)
    }

    @Test
    fun answerPickedBeforeALanguageChangeIsNotGraded() = runTest {
        val learner = Learner(this)
        learner.dispatch(AppIntent.ContinueFromHome)
        repeat(10) { learner.lesson.dispatchIntent(LessonIntent.PrimaryAction) }
        learner.lesson.dispatchIntent(
            LessonIntent.SelectAnswer(MvpSeedContent.lessons.first().items.first().russian)
        )

        learner.dispatch(AppIntent.Back)
        learner.dispatch(AppIntent.ChangeSupportLanguage(SupportLanguage.Ukrainian))
        learner.dispatch(AppIntent.ContinueFromHome)

        assertNull(learner.lesson.uiState.value.selectedAnswer)
    }

    private inner class Learner(scope: TestScope) {
        private val dispatchers = TestDispatchers(UnconfinedTestDispatcher(scope.testScheduler))
        private val sync = ProgressSyncCoordinator(persistence, noOpProgressSyncDependencies(), dispatchers)
        private val app = AppViewModel(persistence, NoStore, sync, dispatchers)
        val lesson = LessonViewModel(persistence, sync, dispatchers)
        val state get() = app.uiState.value
        var effectCount = 0
            private set

        init {
            scope.backgroundScope.launch(dispatchers.main) {
                lesson.uiEffect.collect { effect ->
                    effectCount += 1
                    effect.toAppIntents(state.currentRoute).forEach(app::dispatchIntent)
                }
            }
            dispatch(AppIntent.SplashFinished)
            if (state.currentRoute == AppRoute.LanguageSelection) {
                dispatch(AppIntent.SelectLanguage(SupportLanguage.Russian))
            }
        }

        fun dispatch(intent: AppIntent) {
            app.dispatchIntent(intent)
            startSessionIfNeeded()
        }

        fun open(content: LessonContent, reviewWordIds: List<String>) {
            lesson.dispatchIntent(
                LessonIntent.StartSession(
                    sessionKey = "test:${content.id}",
                    lesson = content,
                    reviewItems = MvpSeedContent.lessons.itemsByIds(reviewWordIds),
                    reviewOnly = true,
                    supportLanguage = state.supportLanguage
                )
            )
        }

        fun completeNextLesson(correct: Boolean = true) {
            val content = checkNotNull(state.nextLesson)
            dispatch(AppIntent.ContinueFromHome)
            assertIs<AppRoute.LessonStudy>(state.currentRoute)
            repeat(content.items.size) { lesson.dispatchIntent(LessonIntent.PrimaryAction) }
            assertEquals(LessonPhase.Practice, lesson.uiState.value.phase)
            content.items.forEach { item ->
                val answer = item.translationForSelectedLanguage(state.supportLanguage)
                lesson.dispatchIntent(LessonIntent.SelectAnswer(if (correct) answer else "wrong"))
                repeat(2) { lesson.dispatchIntent(LessonIntent.PrimaryAction) }
            }
            assertTrue(content.id in state.completedLessonIds)
            while (state.currentRoute != AppRoute.Welcome) {
                dispatch(checkNotNull(state.systemBackIntent) { "Stuck on ${state.currentRoute}" })
            }
        }

        /** Returns how many words were shown. */
        fun answerReview(quality: ReviewQuality): Int {
            var shown = 0
            while (state.currentRoute.toLessonSessionSpecification()?.reviewOnly == true) {
                shown += 1
                check(shown <= 1_000) { "Review never ends" }
                lesson.dispatchIntent(LessonIntent.RevealReviewAnswer)
                lesson.dispatchIntent(LessonIntent.SubmitReviewAnswer(quality))
            }
            return shown
        }

        private fun startSessionIfNeeded() {
            val session = state.currentRoute.toLessonSessionSpecification() ?: return
            val content = checkNotNull(resolveLessonRoute(session.topicId, session.lessonId)).lesson
            lesson.dispatchIntent(
                LessonIntent.StartSession(
                    sessionKey = session.sessionKey,
                    lesson = content,
                    reviewItems = MvpSeedContent.lessons.itemsByIds(session.wordIds),
                    reviewOnly = session.reviewOnly,
                    supportLanguage = state.supportLanguage
                )
            )
        }
    }

    private object NoStore : PaymentClient {
        override suspend fun loadFullUnlockProduct() = PaymentProduct("id", "$4.99", isStoreConfigured = false)
        override suspend fun isFullUnlockActive() = false
        override suspend fun purchaseFullUnlock() = PaymentResult.Unavailable("test")
        override suspend fun restoreFullUnlock() = PaymentResult.Unavailable("test")
    }
}
