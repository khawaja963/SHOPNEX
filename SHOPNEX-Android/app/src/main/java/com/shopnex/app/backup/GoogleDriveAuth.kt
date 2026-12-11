package com.shopnex.app.backup

import android.app.Activity
import android.content.Context
import android.content.Intent
import com.google.android.gms.auth.GoogleAuthUtil
import com.google.android.gms.auth.UserRecoverableAuthException
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInAccount
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.Scope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** OAuth helper. Configure a Web application OAuth client ID in strings.xml and
 * register the Android package + SHA-1/SHA-256 fingerprints in Google Cloud Console. */
class GoogleDriveAuth(private val context: Context) {
    companion object { const val DRIVE_SCOPE = "https://www.googleapis.com/auth/drive.appdata" }

    fun signInIntent(): Intent {
        val webClientId = context.getString(com.shopnex.app.R.string.google_web_client_id)
        require(webClientId.isNotBlank() && webClientId != "YOUR_WEB_CLIENT_ID.apps.googleusercontent.com") {
            "Google OAuth setup is incomplete. Add your Web client ID first."
        }
        val options = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail().requestIdToken(webClientId).requestScopes(Scope(DRIVE_SCOPE)).build()
        return GoogleSignIn.getClient(context, options).signInIntent
    }

    fun accountFromResult(data: Intent?): GoogleSignInAccount? =
        GoogleSignIn.getSignedInAccountFromIntent(data).getResult(com.google.android.gms.common.api.ApiException::class.java)

    suspend fun accessToken(account: GoogleSignInAccount): String = withContext(Dispatchers.IO) {
        try {
            GoogleAuthUtil.getToken(context, account.account!!, "oauth2:$DRIVE_SCOPE")
        } catch (e: UserRecoverableAuthException) {
            throw IllegalStateException("Google requires additional Drive permission. Sign in again and approve access.", e)
        }
    }
}
