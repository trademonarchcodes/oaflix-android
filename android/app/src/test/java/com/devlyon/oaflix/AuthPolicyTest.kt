package com.devlyon.oaflix

import org.junit.Assert.*
import org.junit.Test

class AuthPolicyTest {
    @Test fun onlyUserTokensAreBearerTokens() {
        assertNull(AuthPolicy.authorization(null))
        assertEquals("Bearer fixture-token", AuthPolicy.authorization("fixture-token"))
    }
    @Test fun temporaryFailuresDoNotRevokeSession() {
        assertFalse(AuthPolicy.isRejectedRefresh(503, null))
        assertFalse(AuthPolicy.isRejectedRefresh(429, "over_request_rate_limit"))
        assertFalse(AuthPolicy.isRejectedRefresh(400, null))
        assertTrue(AuthPolicy.isRejectedRefresh(400, "refresh_token_not_found"))
        assertTrue(AuthPolicy.isRejectedRefresh(400, "refresh_token_already_used"))
    }
    @Test fun authErrorsAreSpecific() {
        assertTrue(AuthPolicy.message(400, "invalid_credentials").contains("Incorrect email or password"))
        assertTrue(AuthPolicy.message(400, "email_not_confirmed").contains("Verify your email"))
        assertTrue(AuthPolicy.message(429, null).contains("Too many attempts"))
    }
}
