package com.devlyon.oaflix

import java.io.IOException

internal class AuthRequestException(val status: Int, val code: String?, message: String) : IOException(message)

internal object AuthPolicy {
    // A publishable key identifies the app, not the signed-in user.
    fun authorization(accessToken: String?): String? = accessToken?.let { "Bearer $it" }
    fun isRejectedRefresh(status: Int, code: String?): Boolean =
        status in 400..499 && code in setOf("refresh_token_not_found", "refresh_token_already_used", "session_not_found", "session_expired", "user_not_found", "user_banned")
    fun message(status: Int, code: String?): String = when {
        status == 429 -> "Too many attempts. Wait a moment and try again."
        code == "invalid_credentials" -> "Incorrect email or password. Please check both and try again."
        code == "email_not_confirmed" -> "Verify your email address before signing in."
        code == "captcha_failed" -> "The security check could not be completed. Please retry."
        status >= 500 -> "OAFLIX authentication is temporarily unavailable. Please retry."
        else -> "OAFLIX authentication failed ($status). Please retry."
    }
}
