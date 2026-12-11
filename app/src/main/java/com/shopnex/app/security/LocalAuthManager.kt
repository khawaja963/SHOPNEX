package com.shopnex.app.security

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.first
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

private val Context.authStore by preferencesDataStore(name = "shopnex_auth")

/** Local owner-password gate. Only a salted PBKDF2 hash is persisted, never the password. */
class LocalAuthManager(private val context: Context) {
    private val saltKey = stringPreferencesKey("password_salt")
    private val hashKey = stringPreferencesKey("password_hash")
    private val attemptsKey = intPreferencesKey("failed_attempts")
    private val lockedUntilKey = longPreferencesKey("locked_until")

    suspend fun isPasswordConfigured(): Boolean =
        !context.authStore.data.first()[hashKey].isNullOrBlank()

    suspend fun setInitialPassword(password: CharArray) {
        require(password.size >= 6) { "Password must contain at least 6 characters" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(password, salt)
        context.authStore.edit { prefs ->
            prefs[saltKey] = salt.toHex()
            prefs[hashKey] = hash.toHex()
            prefs[attemptsKey] = 0
            prefs[lockedUntilKey] = 0L
        }
        password.fill('\u0000')
    }


    /** Replace the local owner password only after the remote recovery service has verified OTP. */
    suspend fun replacePasswordAfterVerifiedRecovery(password: CharArray) {
        require(password.size >= 6) { "Password must contain at least 6 characters" }
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val hash = derive(password, salt)
        context.authStore.edit { prefs ->
            prefs[saltKey] = salt.toHex()
            prefs[hashKey] = hash.toHex()
            prefs[attemptsKey] = 0
            prefs[lockedUntilKey] = 0L
        }
        password.fill('\u0000')
    }

    suspend fun authenticate(password: CharArray): AuthResult {
        val prefs = context.authStore.data.first()
        val lockUntil = prefs[lockedUntilKey] ?: 0L
        val now = System.currentTimeMillis()
        if (lockUntil > now) {
            password.fill('\u0000')
            return AuthResult.Locked((lockUntil - now) / 1000L + 1L)
        }
        val salt = prefs[saltKey]?.hexToBytes()
        val expected = prefs[hashKey]?.hexToBytes()
        if (salt == null || expected == null) {
            password.fill('\u0000')
            return AuthResult.NotConfigured
        }
        val actual = derive(password, salt)
        password.fill('\u0000')
        return if (MessageDigest.isEqual(expected, actual)) {
            context.authStore.edit { it[attemptsKey] = 0; it[lockedUntilKey] = 0L }
            AuthResult.Success
        } else {
            var remaining = 0
            context.authStore.edit { state ->
                val attempts = (state[attemptsKey] ?: 0) + 1
                remaining = (5 - attempts).coerceAtLeast(0)
                state[attemptsKey] = attempts
                if (attempts >= 5) {
                    state[attemptsKey] = 0
                    state[lockedUntilKey] = now + LOCK_DURATION_MS
                }
            }
            if (remaining == 0) AuthResult.Locked(LOCK_DURATION_MS / 1000L) else AuthResult.Invalid(remaining)
        }
    }

    private fun derive(password: CharArray, salt: ByteArray): ByteArray {
        val spec = PBEKeySpec(password, salt, ITERATIONS, KEY_BITS)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    private fun ByteArray.toHex(): String = joinToString("") { "%02x".format(it) }
    private fun String.hexToBytes(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    companion object {
        private const val ITERATIONS = 120_000
        private const val KEY_BITS = 256
        private const val LOCK_DURATION_MS = 5 * 60 * 1000L
    }
}

sealed interface AuthResult {
    data object Success : AuthResult
    data object NotConfigured : AuthResult
    data class Invalid(val attemptsRemaining: Int) : AuthResult
    data class Locked(val secondsRemaining: Long) : AuthResult
}
