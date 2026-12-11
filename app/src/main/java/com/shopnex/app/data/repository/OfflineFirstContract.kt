package com.shopnex.app.data.repository

/** Contract for local-first data operations and later cloud synchronization. */
interface OfflineFirstRepository {
    suspend fun enqueuePendingSync()
    suspend fun pendingSyncCount(): Int
}

/** Cloud provider is intentionally abstract until Google OAuth/Drive configuration is supplied. */
interface CloudBackupProvider {
    suspend fun uploadEncryptedBackup(): Result<String>
    suspend fun listAvailableBackups(): Result<List<BackupEntry>>
    suspend fun restoreBackup(backupId: String): Result<Unit>
}

data class BackupEntry(val id: String, val createdAtEpochMillis: Long, val displayName: String)
