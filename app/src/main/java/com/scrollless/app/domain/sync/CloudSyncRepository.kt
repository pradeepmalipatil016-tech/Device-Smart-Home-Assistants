package com.scrollless.app.domain.sync

sealed interface SyncResult {
    data object NothingToSync : SyncResult
    data class Success(val uploaded: Int, val downloaded: Int) : SyncResult
    data class Blocked(val message: String) : SyncResult
    data class Failure(val message: String, val retryable: Boolean = true) : SyncResult
}

/** Optional cloud sync boundary. Room remains the local source of truth. */
interface CloudSyncRepository {
    suspend fun sync(userId: String): SyncResult
}
