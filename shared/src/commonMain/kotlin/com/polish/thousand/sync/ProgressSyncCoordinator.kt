package com.polish.thousand.sync

import com.polish.thousand.content.AppPersistence
import com.polish.thousand.content.GuestScope
import com.polish.thousand.core.mvi.AppDispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

internal enum class SyncStatus {
    LocalOnly,
    Syncing,
    Synced,
    NeedsRetry
}

internal data class SyncUiState(
    val isAvailable: Boolean,
    val userEmail: String? = null,
    val isSignedIn: Boolean = false,
    val status: SyncStatus = SyncStatus.LocalOnly,
    val error: SyncError? = null
)

/**
 * Keeps local progress and the optional cloud copy in step.
 *
 * Progress is always written locally first. The cloud is contacted only at the end of a lesson
 * or review, on reset, on language change, and when the app goes to the background or returns,
 * because every write counts against the free Firestore quota.
 *
 * The guest scope stays active after sign-in until the first successful sync. Only then is the
 * guest progress moved into the account, so a failed first sync never hides or loses anything.
 */
internal class ProgressSyncCoordinator(
    private val persistence: AppPersistence,
    private val dependencies: ProgressSyncDependencies,
    appDispatchers: AppDispatchers,
    private val currentTimeMillis: () -> Long = ::currentEpochMillis
) {
    private val scope = CoroutineScope(SupervisorJob() + appDispatchers.mainImmediate)

    // Guards every scope switch and cloud call.
    private val mutex = Mutex()
    private val auth = dependencies.authGateway

    private val _uiState = MutableStateFlow(SyncUiState(isAvailable = dependencies.isAvailable))
    val uiState: StateFlow<SyncUiState> = _uiState.asStateFlow()

    private val _progressChanged = MutableSharedFlow<Unit>(replay = 1, extraBufferCapacity = 1)

    /** Emits when persisted progress was replaced and in-memory state must be reloaded. */
    val progressChanged: SharedFlow<Unit> = _progressChanged.asSharedFlow()

    private var debounceJob: Job? = null
    private var retryJob: Job? = null
    private var failedAttempts = 0
    private var lastSyncMillis: Long? = null

    init {
        // Runs before the ViewModels read persistence, so a signed-in user never sees empty progress.
        auth.currentUser()?.let { user ->
            if (!persistence.readProgressSnapshot().hasProgress()) activateAccountScope(user)
            _uiState.value = _uiState.value.copy(isSignedIn = true, userEmail = user.email)
        }
    }

    fun signIn() {
        if (!dependencies.isAvailable || _uiState.value.status == SyncStatus.Syncing) return
        // Signed in already, but the first sync failed: no need to ask for the account again.
        if (auth.currentUser() != null) return retry()
        updateState { it.copy(status = SyncStatus.Syncing, error = null) }
        scope.launch {
            when (val result = auth.signIn()) {
                is AuthResult.SignedIn -> {
                    updateState { it.copy(isSignedIn = true, userEmail = result.user.email) }
                    synchronize(force = true)
                }
                AuthResult.Cancelled -> updateState { it.copy(status = SyncStatus.LocalOnly) }
                AuthResult.Failed -> updateState {
                    it.copy(status = SyncStatus.NeedsRetry, error = SyncError.SignInFailed)
                }
            }
        }
    }

    fun retry() {
        cancelScheduledWork()
        scope.launch { synchronize(force = true) }
    }

    fun signOut() {
        cancelScheduledWork()
        scope.launch {
            synchronize(force = false)
            mutex.withLock {
                cancelScheduledWork()
                auth.signOut()
                val language = persistence.loadSupportLanguage()
                persistence.switchScope(GuestScope)
                language?.let(persistence::saveSupportLanguage)
                becomeGuest()
            }
        }
    }

    /** Deletes the account and its cloud copy. The progress stays on this device. */
    fun deleteAccount() {
        if (_uiState.value.status == SyncStatus.Syncing) return
        cancelScheduledWork()
        scope.launch {
            mutex.withLock {
                val user = auth.currentUser() ?: return@withLock
                val previousState = _uiState.value
                updateState { it.copy(status = SyncStatus.Syncing, error = null) }
                when (auth.reauthenticate()) {
                    is AuthResult.SignedIn -> Unit
                    AuthResult.Cancelled -> {
                        _uiState.value = previousState
                        return@withLock
                    }
                    AuthResult.Failed -> {
                        failAccountDeletion()
                        return@withLock
                    }
                }
                try {
                    dependencies.cloudGateway.delete(user.uid)
                    auth.deleteUser()
                } catch (cancellation: CancellationException) {
                    throw cancellation
                } catch (_: Throwable) {
                    failAccountDeletion()
                    return@withLock
                }
                val snapshot = persistence.readProgressSnapshot()
                persistence.switchScope(accountScope(user))
                persistence.clearCurrentScope()
                persistence.switchScope(GuestScope)
                persistence.writeProgressSnapshot(snapshot.joiningGenerationOf(ProgressSyncMetadata()))
                becomeGuest()
            }
        }
    }

    /** Records a change of learning progress. Set [requestSync] at the end of a lesson or review. */
    fun onStableProgressChanged(
        requestSync: Boolean = false,
        supportLanguageChanged: Boolean = false,
        reviewStateWordIds: Set<String> = emptySet(),
        pendingReviewChanged: Boolean = false
    ) {
        val current = persistence.loadProgressSyncMetadata()
        val stamp = nextStamp(current)
        persistence.saveProgressSyncMetadata(
            current.copy(
                logicalCounter = stamp.logicalCounter,
                supportLanguageStamp = if (supportLanguageChanged) stamp else current.supportLanguageStamp,
                reviewStateStamps = current.reviewStateStamps + reviewStateWordIds.associateWith { stamp },
                pendingReviewStamp = if (pendingReviewChanged) stamp else current.pendingReviewStamp,
                isDirty = true
            )
        )
        if (requestSync) scheduleSync()
    }

    /** The position inside a lesson changes on every tap, so it is only sent with the next sync. */
    fun onResumeChanged() {
        val current = persistence.loadProgressSyncMetadata()
        val stamp = nextStamp(current)
        persistence.saveProgressSyncMetadata(
            current.copy(
                logicalCounter = stamp.logicalCounter,
                resumeStamp = stamp,
                isDirty = true
            )
        )
    }

    fun resetLocalProgress() {
        val stamp = nextStamp(persistence.loadProgressSyncMetadata())
        persistence.saveProgressSyncMetadata(
            ProgressSyncMetadata(
                generationId = "${dependencies.deviceId}-${stamp.wallTimeMillis}-${stamp.logicalCounter}",
                resetStamp = stamp,
                logicalCounter = stamp.logicalCounter,
                isDirty = true
            )
        )
        scheduleSync()
    }

    fun onForeground() {
        scope.launch { synchronize(force = false) }
    }

    fun onBackground() {
        if (!persistence.loadProgressSyncMetadata().isDirty) return
        debounceJob?.cancel()
        scope.launch { synchronize(force = false) }
    }

    private fun scheduleSync() {
        if (auth.currentUser() == null) return
        debounceJob?.cancel()
        debounceJob = scope.launch {
            delay(DebounceMillis)
            // Separate coroutine: cancelling the debounce must not abort a running sync.
            scope.launch { synchronize(force = false) }
        }
    }

    private suspend fun synchronize(force: Boolean) = mutex.withLock {
        val user = auth.currentUser() ?: return@withLock
        if (!force && !needsSync(user)) return@withLock
        updateState {
            it.copy(
                isSignedIn = true,
                userEmail = user.email,
                status = SyncStatus.Syncing,
                error = null
            )
        }
        try {
            if (persistence.currentScope == accountScope(user)) {
                synchronizeAccount(user)
            } else {
                moveGuestIntoAccount(user)
            }
            retryJob?.cancel()
            failedAttempts = 0
            lastSyncMillis = currentTimeMillis()
            updateState { it.copy(status = SyncStatus.Synced) }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (_: CloudSchemaTooNewException) {
            updateState { it.copy(status = SyncStatus.NeedsRetry, error = SyncError.AppUpdateRequired) }
        } catch (_: Throwable) {
            updateState { it.copy(status = SyncStatus.NeedsRetry, error = SyncError.SyncFailed) }
            scheduleRetry()
        }
    }

    private fun needsSync(user: SyncUser): Boolean {
        val lastSync = lastSyncMillis ?: return true
        return persistence.currentScope != accountScope(user) ||
            persistence.loadProgressSyncMetadata().isDirty ||
            currentTimeMillis() - lastSync >= FreshnessMillis
    }

    private suspend fun synchronizeAccount(user: SyncUser) {
        val sent = persistence.readProgressSnapshot()
        val synchronized = exchangeWithCloud(user, sent)
        // The learner may have answered while the request was running.
        val latest = persistence.readProgressSnapshot()
        val changedMeanwhile = latest.metadata.logicalCounter != sent.metadata.logicalCounter
        val merged = ProgressMergePolicy.merge(latest, synchronized)
        persistence.writeProgressSnapshot(
            merged.copy(metadata = merged.metadata.copy(isDirty = changedMeanwhile))
        )
        if (!merged.sameProgressAs(latest)) _progressChanged.tryEmit(Unit)
    }

    private suspend fun moveGuestIntoAccount(user: SyncUser) {
        persistence.switchScope(accountScope(user))
        val accountLocal = persistence.readProgressSnapshot()
        persistence.switchScope(GuestScope)

        val synchronized = exchangeWithCloud(user, accountLocal)

        val guest = persistence.readProgressSnapshot()
        val merged = if (guest.hasProgress()) {
            ProgressMergePolicy.merge(guest.joiningGenerationOf(synchronized.metadata), synchronized)
        } else {
            synchronized
        }
        val account = merged.copy(supportLanguage = merged.supportLanguage ?: guest.supportLanguage)
        val hasGuestChanges = !account.sameSyncStateAs(synchronized)
        persistence.switchScope(accountScope(user))
        persistence.writeProgressSnapshot(
            account.copy(metadata = account.metadata.copy(isDirty = hasGuestChanges))
        )
        // The account copy is on disk, so the guest copy can go. Merging twice would be harmless.
        persistence.switchScope(GuestScope)
        persistence.clearCurrentScope()
        persistence.switchScope(accountScope(user))
        _progressChanged.tryEmit(Unit)

        if (hasGuestChanges) synchronizeAccount(user)
    }

    private suspend fun exchangeWithCloud(user: SyncUser, local: ProgressSnapshot): ProgressSnapshot =
        withTimeoutOrNull(CloudTimeoutMillis) {
            dependencies.cloudGateway.synchronize(user.uid, local)
        } ?: error("Cloud sync timed out")

    private fun activateAccountScope(user: SyncUser) {
        val guestLanguage = persistence.loadSupportLanguage()
        persistence.switchScope(accountScope(user))
        if (guestLanguage != null && persistence.loadSupportLanguage() == null) {
            persistence.saveSupportLanguage(guestLanguage)
        }
    }

    private fun becomeGuest() {
        lastSyncMillis = null
        _uiState.value = SyncUiState(isAvailable = dependencies.isAvailable)
        _progressChanged.tryEmit(Unit)
    }

    private fun failAccountDeletion() {
        // The cloud copy may already be gone, so the next sync has to upload it again.
        lastSyncMillis = null
        updateState { it.copy(status = SyncStatus.NeedsRetry, error = SyncError.AccountDeletionFailed) }
    }

    private fun scheduleRetry() {
        if (failedAttempts >= MaxRetryAttempts) return
        val delayMillis = InitialRetryDelayMillis shl failedAttempts
        failedAttempts += 1
        retryJob?.cancel()
        retryJob = scope.launch {
            delay(delayMillis)
            scope.launch { synchronize(force = false) }
        }
    }

    private fun cancelScheduledWork() {
        debounceJob?.cancel()
        retryJob?.cancel()
        failedAttempts = 0
    }

    private fun nextStamp(metadata: ProgressSyncMetadata): VersionStamp = VersionStamp(
        wallTimeMillis = currentTimeMillis(),
        logicalCounter = metadata.logicalCounter + 1,
        deviceId = dependencies.deviceId
    )

    private fun accountScope(user: SyncUser): String = "$AccountScopePrefix${user.uid}"

    private fun updateState(reducer: (SyncUiState) -> SyncUiState) {
        _uiState.value = reducer(_uiState.value)
    }

    private companion object {
        const val AccountScopePrefix = "firebase:"
        const val DebounceMillis = 500L
        const val FreshnessMillis = 15 * 60 * 1_000L
        const val CloudTimeoutMillis = 30_000L
        const val InitialRetryDelayMillis = 30_000L
        const val MaxRetryAttempts = 5
    }
}
