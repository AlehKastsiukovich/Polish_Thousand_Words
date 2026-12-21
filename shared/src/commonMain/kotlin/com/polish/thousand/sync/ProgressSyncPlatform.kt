package com.polish.thousand.sync

import org.koin.core.scope.Scope

internal data class SyncUser(
    val uid: String,
    val email: String?
)

internal enum class SyncError {
    SignInFailed,
    SyncFailed,
    AppUpdateRequired,
    AccountDeletionFailed
}

internal sealed interface AuthResult {
    data class SignedIn(val user: SyncUser) : AuthResult
    data object Cancelled : AuthResult
    data object Failed : AuthResult
}

/** The cloud copy was written by a newer app version and must not be overwritten. */
internal class CloudSchemaTooNewException : Exception("Cloud progress uses a newer schema version")

internal interface AuthGateway {
    fun currentUser(): SyncUser?
    suspend fun signIn(): AuthResult

    /** Confirms the identity of the current user. Required right before [deleteUser]. */
    suspend fun reauthenticate(): AuthResult
    suspend fun signOut()
    suspend fun deleteUser()
}

internal interface CloudProgressGateway {
    /** Merges [local] with the cloud copy, stores the result if it differs, and returns it. */
    suspend fun synchronize(uid: String, local: ProgressSnapshot): ProgressSnapshot
    suspend fun delete(uid: String)
}

internal data class ProgressSyncDependencies(
    val authGateway: AuthGateway,
    val cloudGateway: CloudProgressGateway,
    val deviceId: String,
    val isAvailable: Boolean
)

internal expect fun Scope.provideProgressSyncDependencies(): ProgressSyncDependencies

internal expect fun currentEpochMillis(): Long

internal fun noOpProgressSyncDependencies(): ProgressSyncDependencies = ProgressSyncDependencies(
    authGateway = object : AuthGateway {
        override fun currentUser(): SyncUser? = null
        override suspend fun signIn(): AuthResult = AuthResult.Failed
        override suspend fun reauthenticate(): AuthResult = AuthResult.Failed
        override suspend fun signOut() = Unit
        override suspend fun deleteUser() = Unit
    },
    cloudGateway = object : CloudProgressGateway {
        override suspend fun synchronize(
            uid: String,
            local: ProgressSnapshot
        ): ProgressSnapshot = local

        override suspend fun delete(uid: String) = Unit
    },
    deviceId = "local-device",
    isAvailable = false
)
