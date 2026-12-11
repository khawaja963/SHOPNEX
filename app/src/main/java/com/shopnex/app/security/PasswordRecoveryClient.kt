package com.shopnex.app.security

import android.content.Context
import com.shopnex.app.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Talks only to the owner's HTTPS recovery service. OTP generation/delivery and verification
 * must happen on the server; the app never generates or trusts an OTP locally. */
class PasswordRecoveryClient(private val context: Context) {
    private val baseUrl: String
        get() = context.getString(R.string.recovery_api_base_url).trim().trimEnd('/')

    suspend fun requestCode(channel: String, destination: String): String = withContext(Dispatchers.IO) {
        requireConfigured()
        val response = post("/v1/auth/recovery/request", JSONObject().apply {
            put("channel", channel)
            put("destination", destination.trim())
        })
        response.optString("message", "If the account details match, a recovery code has been sent.")
    }

    suspend fun verifyCode(channel: String, destination: String, code: String) = withContext(Dispatchers.IO) {
        requireConfigured()
        val response = post("/v1/auth/recovery/verify", JSONObject().apply {
            put("channel", channel)
            put("destination", destination.trim())
            put("code", code.trim())
        })
        if (!response.optBoolean("verified", false)) {
            throw IllegalStateException(response.optString("message", "The recovery code is invalid or expired."))
        }
    }

    private fun requireConfigured() {
        check(baseUrl.startsWith("https://") && !baseUrl.contains("YOUR_", ignoreCase = true)) {
            "Password recovery server is not configured yet. The app owner must add the HTTPS server address."
        }
    }

    private fun post(path: String, body: JSONObject): JSONObject {
        val connection = (URL(baseUrl + path).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 15_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
        }
        try {
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = if (text.isBlank()) JSONObject() else JSONObject(text)
            if (status !in 200..299) throw IllegalStateException(json.optString("message", "Recovery service error ($status)."))
            return json
        } finally {
            connection.disconnect()
        }
    }
}
