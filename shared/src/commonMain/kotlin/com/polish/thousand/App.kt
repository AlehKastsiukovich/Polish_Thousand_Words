package com.polish.thousand

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import com.polish.thousand.audio.AppAudioPlayer
import com.polish.thousand.content.MvpSeedContent
import com.polish.thousand.content.itemsByIds
import com.polish.thousand.core.designsystem.PolishThousandTheme
import com.polish.thousand.ui.AchievementCelebrationScreen
import com.polish.thousand.ui.LanguageSelectionScreen
import com.polish.thousand.ui.LessonCompletionScreen
import com.polish.thousand.ui.LessonEffect
import com.polish.thousand.ui.LessonIntent
import com.polish.thousand.ui.LessonStudyScreen
import com.polish.thousand.ui.LessonUiState
import com.polish.thousand.ui.LessonViewModel
import com.polish.thousand.ui.SettingsScreen
import com.polish.thousand.ui.SoftPaywallScreen
import com.polish.thousand.ui.SplashScreen
import com.polish.thousand.ui.WelcomeScreen
import com.polish.thousand.sync.ProgressSyncCoordinator
import com.polish.thousand.sync.SyncUiState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import org.koin.compose.koinInject
import org.koin.compose.viewmodel.koinViewModel

@Composable
fun App() {
    PolishThousandTheme {
        val progressSync = koinInject<ProgressSyncCoordinator>()
        val appViewModel = koinViewModel<AppViewModel>()
        val lessonViewModel = koinViewModel<LessonViewModel>()
        val audioPlayer = koinInject<AppAudioPlayer>()
        val appState by appViewModel.uiState.collectAsState()
        val lessonState by lessonViewModel.uiState.collectAsState()
        val syncUiState by progressSync.uiState.collectAsState()

        LaunchedEffect(progressSync) {
            progressSync.progressChanged.collect {
                appViewModel.dispatchIntent(AppIntent.ProgressSyncUpdated)
            }
        }

        AppForegroundEffect(
            onForeground = {
                appViewModel.dispatchIntent(AppIntent.RefreshCurrentDay)
                progressSync.onForeground()
            },
            onBackground = progressSync::onBackground
        )

        DisposableEffect(audioPlayer) {
            onDispose {
                audioPlayer.stop()
            }
        }

        LaunchedEffect(appViewModel) {
            if (appViewModel.uiState.value.currentRoute == AppRoute.Splash) {
                delay(1100)
                appViewModel.dispatchIntent(AppIntent.SplashFinished)
            }
        }

        LaunchedEffect(appViewModel, lessonViewModel) {
            lessonViewModel.uiEffect.collect { effect ->
                effect.toAppIntents(appViewModel.uiState.value.currentRoute)
                    .forEach(appViewModel::dispatchIntent)
            }
        }

        val systemBackIntent = appState.systemBackIntent
        SystemBackHandler(enabled = systemBackIntent != null) {
            systemBackIntent?.let(appViewModel::dispatchIntent)
        }

        AppContent(
            appState = appState,
            lessonState = lessonState,
            dispatchAppIntent = appViewModel::dispatchIntent,
            dispatchLessonIntent = lessonViewModel::dispatchIntent,
            audioPlayer = audioPlayer,
            syncUiState = syncUiState,
            onSignInClick = progressSync::signIn,
            onRetrySyncClick = progressSync::retry,
            onSignOutClick = {
                lessonViewModel.dispatchIntent(LessonIntent.DiscardSession)
                progressSync.signOut()
            },
            onDeleteAccountClick = progressSync::deleteAccount
        )
    }
}

@Composable
private fun AppContent(
    appState: AppUiState,
    lessonState: LessonUiState,
    dispatchAppIntent: (AppIntent) -> Boolean,
    dispatchLessonIntent: (LessonIntent) -> Boolean,
    audioPlayer: AppAudioPlayer,
    syncUiState: SyncUiState,
    onSignInClick: () -> Unit,
    onRetrySyncClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onDeleteAccountClick: () -> Unit
) {
    when (val route = appState.currentRoute) {
        AppRoute.Splash -> SplashScreen()

        AppRoute.LanguageSelection -> LanguageSelectionScreen(
            selectedLanguage = appState.suggestedSupportLanguage,
            interfaceLanguage = appState.bootstrapLanguage,
            onLanguageSelected = { language ->
                dispatchAppIntent(AppIntent.SelectLanguage(language))
            },
            syncUiState = syncUiState,
            onSignInClick = onSignInClick
        )

        AppRoute.Welcome -> WelcomeScreen(
            supportLanguage = appState.supportLanguage,
            learnedWords = appState.learnedWordIds.size,
            activityOverview = appState.activityOverview,
            nextLesson = appState.nextLesson,
            completedLessonIds = appState.completedLessonIds,
            dueReviewCount = appState.dueReviewCount,
            quickReviewCount = appState.quickReviewItems.size,
            onContinueClick = { dispatchAppIntent(AppIntent.ContinueFromHome) },
            onOpenDueReviewClick = { dispatchAppIntent(AppIntent.OpenDueReview) },
            onOpenQuickReviewClick = { dispatchAppIntent(AppIntent.OpenQuickReview) },
            onOpenFreeReviewClick = { dispatchAppIntent(AppIntent.OpenFreeReview) },
            onOpenSettingsClick = { dispatchAppIntent(AppIntent.OpenSettings) }
        )

        is AppRoute.LessonStudy -> LessonRouteContent(
            route = route,
            appState = appState,
            lessonState = lessonState,
            dispatchAppIntent = dispatchAppIntent,
            dispatchLessonIntent = dispatchLessonIntent,
            audioPlayer = audioPlayer
        )

        is AppRoute.ReviewOnly -> LessonRouteContent(
            route = route,
            appState = appState,
            lessonState = lessonState,
            dispatchAppIntent = dispatchAppIntent,
            dispatchLessonIntent = dispatchLessonIntent,
            audioPlayer = audioPlayer
        )

        is AppRoute.QuickReview -> LessonRouteContent(
            route = route,
            appState = appState,
            lessonState = lessonState,
            dispatchAppIntent = dispatchAppIntent,
            dispatchLessonIntent = dispatchLessonIntent,
            audioPlayer = audioPlayer
        )

        is AppRoute.FreeReview -> LessonRouteContent(
            route = route,
            appState = appState,
            lessonState = lessonState,
            dispatchAppIntent = dispatchAppIntent,
            dispatchLessonIntent = dispatchLessonIntent,
            audioPlayer = audioPlayer
        )

        is AppRoute.LessonCompletion -> {
            val lessonRoute = resolveLessonRoute(route.topicId, route.lessonId)
            if (lessonRoute != null) {
                LessonCompletionScreen(
                    lesson = lessonRoute.lesson,
                    supportLanguage = appState.supportLanguage,
                    learnedWords = appState.learnedWordIds.size,
                    addedWords = route.addedWords,
                    attemptedWords = route.attemptedWords,
                    recognition = route.recognition,
                    quickReviewWords = appState.quickReviewItems.size,
                    continuesToNextLesson = appState.nextLesson != null,
                    onQuickReviewClick = {
                        dispatchAppIntent(AppIntent.OpenCompletionQuickReview)
                    },
                    onContinueClick = {
                        dispatchAppIntent(AppIntent.ContinueFromCompletion)
                    },
                    onHomeClick = {
                        dispatchAppIntent(AppIntent.ReturnHomeFromCompletion)
                    }
                )
            }
        }

        is AppRoute.AchievementCelebration -> AchievementCelebrationScreen(
            milestoneWordCount = route.milestoneWordCount,
            supportLanguage = appState.supportLanguage,
            onContinueClick = { dispatchAppIntent(AppIntent.ContinueFromAchievement) },
            onHomeClick = { dispatchAppIntent(AppIntent.ContinueFromAchievement) }
        )

        is AppRoute.Paywall -> PaywallContent(
            completedLessons = appState.completedLessonIds.size,
            appState = appState,
            dispatchAppIntent = dispatchAppIntent
        )

        is AppRoute.PaywallGate -> PaywallContent(
            completedLessons = appState.completedLessonIds.size,
            appState = appState,
            dispatchAppIntent = dispatchAppIntent
        )

        AppRoute.Settings -> SettingsScreen(
            supportLanguage = appState.supportLanguage,
            hasPremium = appState.hasPremium,
            isPaymentInProgress = appState.isPaymentInProgress,
            paymentMessage = appState.paymentMessage,
            completedLessonIds = appState.completedLessonIds,
            learnedWords = appState.learnedWordIds.size,
            onBackClick = { dispatchAppIntent(AppIntent.Back) },
            onRestorePurchasesClick = { dispatchAppIntent(AppIntent.RestorePurchases) },
            onUnlockClick = { dispatchAppIntent(AppIntent.PurchaseFullUnlock) },
            onPaymentMessageClick = { dispatchAppIntent(AppIntent.DismissPaymentMessage) },
            syncUiState = syncUiState,
            onSignInClick = onSignInClick,
            onRetrySyncClick = onRetrySyncClick,
            onSignOutClick = onSignOutClick,
            onDeleteAccountClick = onDeleteAccountClick,
            onLanguageChanged = { language ->
                dispatchAppIntent(AppIntent.ChangeSupportLanguage(language))
            },
            onResetProgressClick = {
                dispatchLessonIntent(LessonIntent.DiscardSession)
                dispatchAppIntent(AppIntent.ResetProgress)
            }
        )
    }
}

@Composable
private fun LessonRouteContent(
    route: AppRoute,
    appState: AppUiState,
    lessonState: LessonUiState,
    dispatchAppIntent: (AppIntent) -> Boolean,
    dispatchLessonIntent: (LessonIntent) -> Boolean,
    audioPlayer: AppAudioPlayer
) {
    val specification = route.toLessonSessionSpecification() ?: return
    val lessonRoute = resolveLessonRoute(specification.topicId, specification.lessonId) ?: return
    val reviewItems = MvpSeedContent.lessons.itemsByIds(specification.wordIds)

    LaunchedEffect(specification.sessionKey, appState.supportLanguage) {
        dispatchLessonIntent(
            LessonIntent.StartSession(
                sessionKey = specification.sessionKey,
                lesson = lessonRoute.lesson,
                reviewItems = reviewItems,
                reviewOnly = specification.reviewOnly,
                supportLanguage = appState.supportLanguage
            )
        )
    }

    if (lessonState.sessionKey == specification.sessionKey && lessonState.isReady) {
        LessonStudyScreen(
            state = lessonState,
            onBackClick = { dispatchAppIntent(AppIntent.Back) },
            onIntent = { intent -> dispatchLessonIntent(intent) },
            onPlayWordClick = audioPlayer::playWord,
            onPlayExampleClick = audioPlayer::playExample
        )
    } else {
        Box(modifier = Modifier.fillMaxSize())
    }
}

@Composable
private fun PaywallContent(
    completedLessons: Int,
    appState: AppUiState,
    dispatchAppIntent: (AppIntent) -> Boolean
) {
    SoftPaywallScreen(
        supportLanguage = appState.supportLanguage,
        completedLessons = completedLessons,
        productPrice = appState.fullUnlockProduct?.displayPrice,
        isStoreConfigured = appState.fullUnlockProduct?.isStoreConfigured == true,
        isPaymentInProgress = appState.isPaymentInProgress,
        paymentMessage = appState.paymentMessage,
        onUnlockClick = { dispatchAppIntent(AppIntent.PurchaseFullUnlock) },
        onRestoreClick = { dispatchAppIntent(AppIntent.RestorePurchases) },
        onPaymentMessageClick = { dispatchAppIntent(AppIntent.DismissPaymentMessage) },
        onContinueFreeClick = { dispatchAppIntent(AppIntent.ContinueFree) },
        onCloseClick = { dispatchAppIntent(AppIntent.ClosePaywall) }
    )
}

/** Translates the result of a lesson or review into changes of the overall progress. */
internal fun LessonEffect.toAppIntents(route: AppRoute): List<AppIntent> = when (this) {
    is LessonEffect.LessonCompleted -> listOf(AppIntent.LessonCompleted(correctWordIds))
    is LessonEffect.ReviewAnswered -> buildList {
        add(
            when (route) {
                is AppRoute.QuickReview -> AppIntent.QuickReviewAnswered(wordId, quality)
                is AppRoute.FreeReview -> AppIntent.FreeReviewAnswered(wordId, quality)
                else -> AppIntent.ScheduledReviewAnswered(wordId, quality)
            }
        )
        if (sessionCompleted) {
            add(
                when (route) {
                    is AppRoute.QuickReview -> AppIntent.QuickReviewCompleted
                    is AppRoute.FreeReview -> AppIntent.FreeReviewCompleted
                    else -> AppIntent.ReviewCompleted
                }
            )
        }
    }
}

internal data class LessonSessionSpecification(
    val sessionKey: String,
    val topicId: String,
    val lessonId: String,
    val wordIds: List<String>,
    val reviewOnly: Boolean
)

internal fun AppRoute.toLessonSessionSpecification(): LessonSessionSpecification? = when (this) {
    is AppRoute.LessonStudy -> LessonSessionSpecification(
        sessionKey = "lesson:$topicId:$lessonId",
        topicId = topicId,
        lessonId = lessonId,
        wordIds = emptyList(),
        reviewOnly = false
    )
    is AppRoute.ReviewOnly -> LessonSessionSpecification(
        sessionKey = "scheduled:$topicId:$lessonId:${wordIds.joinToString(",")}",
        topicId = topicId,
        lessonId = lessonId,
        wordIds = wordIds,
        reviewOnly = true
    )
    is AppRoute.QuickReview -> LessonSessionSpecification(
        sessionKey = "quick:$topicId:$lessonId:${wordIds.joinToString(",")}",
        topicId = topicId,
        lessonId = lessonId,
        wordIds = wordIds,
        reviewOnly = true
    )
    is AppRoute.FreeReview -> LessonSessionSpecification(
        sessionKey = "free:$topicId:$lessonId:${wordIds.joinToString(",")}",
        topicId = topicId,
        lessonId = lessonId,
        wordIds = wordIds,
        reviewOnly = true
    )
    else -> null
}
