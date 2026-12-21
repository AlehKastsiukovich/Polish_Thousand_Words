package com.polish.thousand

import com.polish.thousand.content.BootstrapLanguage
import com.polish.thousand.content.SupportLanguage
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class SystemBackTest {
    private val lesson = AppRoute.LessonStudy("topic", "lesson")
    private val completion = AppRoute.LessonCompletion("topic", "lesson", 8, 10)

    @Test
    fun rootScreensLeaveTheApp() {
        assertNull(backIntent(AppRoute.Splash))
        assertNull(backIntent(AppRoute.LanguageSelection))
        assertNull(backIntent(AppRoute.Welcome))
    }

    @Test
    fun settingsAndSessionsGoBackLikeTheArrow() {
        listOf(
            AppRoute.Settings,
            lesson,
            AppRoute.ReviewOnly("topic", "lesson", listOf("word")),
            AppRoute.QuickReview("topic", "lesson", listOf("word"), 10),
            AppRoute.FreeReview("topic", "lesson", listOf("word"))
        ).forEach { route ->
            assertEquals(AppIntent.Back, backIntent(AppRoute.Welcome, route))
        }
    }

    @Test
    fun resultScreensNeverReopenTheFinishedLesson() {
        assertEquals(
            AppIntent.ReturnHomeFromCompletion,
            backIntent(AppRoute.Welcome, lesson, completion)
        )
        assertEquals(
            AppIntent.ContinueFromAchievement,
            backIntent(AppRoute.Welcome, lesson, AppRoute.AchievementCelebration(100, completion))
        )
    }

    @Test
    fun achievementAfterQuickReviewIsHandledEvenAsTheOnlyScreen() {
        assertEquals(
            AppIntent.ContinueFromAchievement,
            backIntent(AppRoute.AchievementCelebration(100, AppRoute.Welcome))
        )
    }

    @Test
    fun paywallsAreClosedInsteadOfPopped() {
        assertEquals(
            AppIntent.ClosePaywall,
            backIntent(AppRoute.Welcome, lesson, AppRoute.Paywall("topic", "lesson", 8, 10))
        )
        assertEquals(
            AppIntent.ClosePaywall,
            backIntent(AppRoute.Welcome, AppRoute.PaywallGate("topic", "lesson"))
        )
    }

    private fun backIntent(vararg backStack: AppRoute): AppIntent? = AppUiState(
        supportLanguage = SupportLanguage.Russian,
        hasSelectedLanguage = true,
        bootstrapLanguage = BootstrapLanguage.Russian,
        suggestedSupportLanguage = null,
        completedLessonIds = emptySet(),
        learnedWordIds = emptySet(),
        reviewStates = emptyMap(),
        pendingQuickReview = null,
        hasPremium = false,
        hasSeenPaywall = false,
        activeDays = emptySet(),
        fullUnlockProduct = null,
        isPaymentInProgress = false,
        paymentMessage = null,
        todayEpochDay = 0,
        restoredSession = null,
        backStack = backStack.toList()
    ).systemBackIntent
}
