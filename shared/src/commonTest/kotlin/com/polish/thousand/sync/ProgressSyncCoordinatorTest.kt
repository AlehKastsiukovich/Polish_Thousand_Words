package com.polish.thousand.sync

import com.polish.thousand.content.GuestScope
import com.polish.thousand.content.MvpSeedContent
import com.polish.thousand.content.SupportLanguage
import com.polish.thousand.FakePersistence
import com.polish.thousand.TestDispatchers
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class ProgressSyncCoordinatorTest {
    private val words = MvpSeedContent.lessons.first().items.map { it.id }
    private val user = SyncUser("uid", "user@example.com")
    private val accountScope = "firebase:uid"

    private val persistence = FakePersistence()
    private val auth = FakeAuth(user)
    private val cloud = FakeCloud()

    @Test
    fun signInMovesGuestProgressIntoAccount() = runTest {
        persistence.saveSupportLanguage(SupportLanguage.Ukrainian)
        persistence.saveLearnedWordIds(setOf(words[0]))
        cloud.document = snapshot(learned = setOf(words[1]))
        val coordinator = coordinator()

        coordinator.signIn()
        settle()

        assertEquals(accountScope, persistence.currentScope)
        assertEquals(setOf(words[0], words[1]), persistence.loadLearnedWordIds())
        assertEquals(setOf(words[0], words[1]), cloud.document?.learnedWordIds)
        assertEquals(SyncStatus.Synced, coordinator.uiState.value.status)
        assertFalse(persistence.loadProgressSyncMetadata().isDirty)
        persistence.switchScope(GuestScope)
        assertFalse(persistence.readProgressSnapshot().hasProgress())
    }

    @Test
    fun failedFirstSyncKeepsGuestProgressVisibleAndRetryMovesIt() = runTest {
        persistence.saveLearnedWordIds(setOf(words[0]))
        cloud.failure = IllegalStateException("offline")
        val coordinator = coordinator()

        coordinator.signIn()
        settle()

        assertEquals(GuestScope, persistence.currentScope)
        assertEquals(setOf(words[0]), persistence.loadLearnedWordIds())
        assertEquals(SyncError.SyncFailed, coordinator.uiState.value.error)

        cloud.failure = null
        coordinator.retry()
        settle()

        assertEquals(accountScope, persistence.currentScope)
        assertEquals(setOf(words[0]), cloud.document?.learnedWordIds)
        assertNull(coordinator.uiState.value.error)
    }

    @Test
    fun guestResetBeforeSignInDoesNotWipeTheAccount() = runTest {
        cloud.document = snapshot(learned = setOf(words[1]))
        val coordinator = coordinator()
        coordinator.resetLocalProgress()

        coordinator.signIn()
        settle()

        assertEquals(setOf(words[1]), persistence.loadLearnedWordIds())
        assertEquals(setOf(words[1]), cloud.document?.learnedWordIds)
    }

    @Test
    fun accountThatWasResetEarlierStillAcceptsGuestProgress() = runTest {
        cloud.document = snapshot(
            learned = setOf(words[1]),
            metadata = ProgressSyncMetadata(
                generationId = "after-reset",
                resetStamp = VersionStamp(5, 5, "other")
            )
        )
        persistence.saveLearnedWordIds(setOf(words[0]))
        val coordinator = coordinator()

        coordinator.signIn()
        settle()

        assertEquals(setOf(words[0], words[1]), cloud.document?.learnedWordIds)
        assertEquals("after-reset", cloud.document?.metadata?.generationId)
    }

    @Test
    fun resetInAccountReachesTheCloud() = runTest {
        val coordinator = signedInCoordinator(cloudWords = setOf(words[0]))

        persistence.saveLearnedWordIds(emptySet())
        coordinator.resetLocalProgress()
        settle()

        assertEquals(emptySet(), cloud.document?.learnedWordIds)
        assertEquals(emptySet(), persistence.loadLearnedWordIds())
    }

    @Test
    fun signedInUserStartsInTheAccountScope() = runTest {
        auth.user = user
        persistence.saveSupportLanguage(SupportLanguage.Ukrainian)

        val coordinator = coordinator()

        assertEquals(accountScope, persistence.currentScope)
        assertEquals(SupportLanguage.Ukrainian, persistence.loadSupportLanguage())
        assertTrue(coordinator.uiState.value.isSignedIn)
    }

    @Test
    fun lessonProducesOneWrite() = runTest {
        val coordinator = signedInCoordinator()
        val writesBefore = cloud.writes

        repeat(30) {
            coordinator.onResumeChanged()
            advanceTimeBy(5_000)
        }
        assertEquals(writesBefore, cloud.writes)

        persistence.saveLearnedWordIds(setOf(words[0]))
        coordinator.onResumeChanged()
        coordinator.onStableProgressChanged(requestSync = true)
        settle()

        assertEquals(writesBefore + 1, cloud.writes)
        assertEquals(setOf(words[0]), cloud.document?.learnedWordIds)
    }

    @Test
    fun returningToTheAppSyncsOnlyWhenDirtyOrStale() = runTest {
        val coordinator = signedInCoordinator()
        val callsBefore = cloud.calls
        val writesBefore = cloud.writes

        coordinator.onForeground()
        coordinator.onBackground()
        settle()
        assertEquals(callsBefore, cloud.calls)

        advanceTimeBy(15 * 60 * 1_000L)
        coordinator.onForeground()
        settle()
        assertEquals(callsBefore + 1, cloud.calls)
        assertEquals(writesBefore, cloud.writes)

        coordinator.onResumeChanged()
        coordinator.onBackground()
        settle()
        assertEquals(callsBefore + 2, cloud.calls)
        assertEquals(writesBefore + 1, cloud.writes)
    }

    @Test
    fun changesMadeDuringASyncSurviveAndStayDirty() = runTest {
        val coordinator = signedInCoordinator()
        val gate = CompletableDeferred<Unit>()
        cloud.gate = gate
        persistence.saveLearnedWordIds(setOf(words[0]))
        coordinator.onStableProgressChanged(requestSync = true)
        settle()

        persistence.saveLearnedWordIds(setOf(words[0], words[1]))
        coordinator.onStableProgressChanged(requestSync = true)
        gate.complete(Unit)
        runCurrent()
        assertEquals(setOf(words[0], words[1]), persistence.loadLearnedWordIds())
        assertTrue(persistence.loadProgressSyncMetadata().isDirty)
        assertNull(coordinator.uiState.value.error)

        settle()
        assertEquals(setOf(words[0], words[1]), cloud.document?.learnedWordIds)
        assertFalse(persistence.loadProgressSyncMetadata().isDirty)
    }

    @Test
    fun failedSyncIsRetriedMoreThanOnceAndThenStops() = runTest {
        val coordinator = signedInCoordinator()
        val callsBefore = cloud.calls
        cloud.failure = IllegalStateException("offline")
        persistence.saveLearnedWordIds(setOf(words[0]))
        coordinator.onStableProgressChanged(requestSync = true)

        advanceTimeBy(100_000)
        assertEquals(callsBefore + 3, cloud.calls)

        advanceTimeBy(24 * 60 * 60 * 1_000L)
        assertEquals(callsBefore + 6, cloud.calls)

        cloud.failure = null
        coordinator.onForeground()
        settle()
        assertEquals(setOf(words[0]), cloud.document?.learnedWordIds)
    }

    @Test
    fun hangingCloudCallTimesOut() = runTest {
        cloud.gate = CompletableDeferred()
        val coordinator = coordinator()

        coordinator.signIn()
        advanceTimeBy(30_001)
        runCurrent()

        assertEquals(SyncError.SyncFailed, coordinator.uiState.value.error)
    }

    @Test
    fun newerCloudSchemaAsksForAnUpdateWithoutRetrying() = runTest {
        cloud.failure = CloudSchemaTooNewException()
        val coordinator = coordinator()

        coordinator.signIn()
        advanceTimeBy(24 * 60 * 60 * 1_000L)

        assertEquals(1, cloud.calls)
        assertEquals(SyncError.AppUpdateRequired, coordinator.uiState.value.error)
    }

    @Test
    fun cancelledSignInIsNotAnError() = runTest {
        auth.nextResult = AuthResult.Cancelled
        val coordinator = coordinator()

        coordinator.signIn()
        settle()

        assertEquals(SyncUiState(isAvailable = true), coordinator.uiState.value)
        assertEquals(0, cloud.calls)
    }

    @Test
    fun signOutUploadsPendingChangesAndHidesAccountProgress() = runTest {
        val coordinator = signedInCoordinator()
        persistence.saveSupportLanguage(SupportLanguage.Ukrainian)
        persistence.saveLearnedWordIds(setOf(words[0]))
        coordinator.onStableProgressChanged()

        coordinator.signOut()
        settle()

        assertEquals(setOf(words[0]), cloud.document?.learnedWordIds)
        assertEquals(GuestScope, persistence.currentScope)
        assertEquals(emptySet(), persistence.loadLearnedWordIds())
        assertEquals(SupportLanguage.Ukrainian, persistence.loadSupportLanguage())
        assertFalse(coordinator.uiState.value.isSignedIn)
    }

    @Test
    fun deleteAccountRemovesCloudCopyAndKeepsLocalProgress() = runTest {
        val coordinator = signedInCoordinator(cloudWords = setOf(words[0]))

        coordinator.deleteAccount()
        settle()

        assertNull(cloud.document)
        assertNull(auth.user)
        assertEquals(GuestScope, persistence.currentScope)
        assertEquals(setOf(words[0]), persistence.loadLearnedWordIds())
        persistence.switchScope(accountScope)
        assertFalse(persistence.readProgressSnapshot().hasProgress())
    }

    @Test
    fun cancelledDeletionChangesNothing() = runTest {
        val coordinator = signedInCoordinator(cloudWords = setOf(words[0]))
        val stateBefore = coordinator.uiState.value
        auth.nextResult = AuthResult.Cancelled

        coordinator.deleteAccount()
        settle()

        assertEquals(stateBefore, coordinator.uiState.value)
        assertEquals(setOf(words[0]), cloud.document?.learnedWordIds)
        assertEquals(user, auth.user)
    }

    @Test
    fun failedUserDeletionReportsErrorAndRetryRestoresTheCloudCopy() = runTest {
        val coordinator = signedInCoordinator(cloudWords = setOf(words[0]))
        auth.deletionFailure = IllegalStateException("offline")

        coordinator.deleteAccount()
        settle()
        assertEquals(SyncError.AccountDeletionFailed, coordinator.uiState.value.error)
        assertEquals(setOf(words[0]), persistence.loadLearnedWordIds())

        coordinator.onForeground()
        settle()
        assertEquals(setOf(words[0]), cloud.document?.learnedWordIds)
    }

    private fun TestScope.settle() {
        advanceTimeBy(1_000)
        runCurrent()
    }

    private fun TestScope.coordinator() = ProgressSyncCoordinator(
        persistence = persistence,
        dependencies = ProgressSyncDependencies(auth, cloud, "device", isAvailable = true),
        appDispatchers = TestDispatchers(StandardTestDispatcher(testScheduler)),
        currentTimeMillis = { 1_000_000 + currentTime }
    )

    private fun TestScope.signedInCoordinator(
        cloudWords: Set<String> = emptySet()
    ): ProgressSyncCoordinator {
        cloud.document = snapshot(learned = cloudWords)
        return coordinator().also {
            it.signIn()
            settle()
            assertEquals(SyncStatus.Synced, it.uiState.value.status)
        }
    }

    private fun snapshot(
        learned: Set<String> = emptySet(),
        metadata: ProgressSyncMetadata = ProgressSyncMetadata()
    ) = ProgressSnapshot(
        supportLanguage = SupportLanguage.Russian,
        completedLessonIds = emptySet(),
        learnedWordIds = learned,
        reviewStates = emptyMap(),
        pendingQuickReview = null,
        activeDays = emptySet(),
        resume = null,
        metadata = metadata
    )
}

private class FakeAuth(private val account: SyncUser) : AuthGateway {
    var user: SyncUser? = null
    var nextResult: AuthResult = AuthResult.SignedIn(account)
    var deletionFailure: Throwable? = null

    override fun currentUser(): SyncUser? = user
    override suspend fun signIn(): AuthResult = nextResult.also {
        if (it is AuthResult.SignedIn) user = it.user
    }

    override suspend fun reauthenticate(): AuthResult = nextResult
    override suspend fun signOut() {
        user = null
    }

    override suspend fun deleteUser() {
        deletionFailure?.let { throw it }
        user = null
    }
}

/** Mirrors the contract of the Firestore gateway: merge, and write only when something differs. */
private class FakeCloud : CloudProgressGateway {
    var document: ProgressSnapshot? = null
    var failure: Throwable? = null
    var gate: CompletableDeferred<Unit>? = null
    var calls = 0
    var writes = 0

    override suspend fun synchronize(uid: String, local: ProgressSnapshot): ProgressSnapshot {
        calls += 1
        gate?.await()
        failure?.let { throw it }
        val remote = document
        val merged = remote?.let { ProgressMergePolicy.merge(local, it) } ?: local.sanitized()
        if (remote == null || !merged.sameSyncStateAs(remote)) {
            writes += 1
            document = ProgressSnapshotCodec.decode(ProgressSnapshotCodec.encode(merged))
        }
        return merged
    }

    override suspend fun delete(uid: String) {
        document = null
    }
}
