package com.pihrt.ospy.mobile;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import org.junit.Test;

public class ApiClientSessionTest {
    @Test
    public void reusesSharedTokenUntilSafetyMargin() {
        long now = 1_000_000L;

        assertTrue(ApiClient.tokenStillUsable("access", now + 60_000L, now));
        assertFalse(ApiClient.tokenStillUsable("access", now + 20_000L, now));
        assertFalse(ApiClient.tokenStillUsable("", now + 60_000L, now));
    }

    @Test
    public void concurrentUnauthorizedRequestUsesNewerSharedToken() {
        assertTrue(ApiClient.shouldReuseAfterFailure("new-token", "old-token"));
        assertFalse(ApiClient.shouldReuseAfterFailure("same-token", "same-token"));
        assertFalse(ApiClient.shouldReuseAfterFailure("new-token", ""));
    }

    @Test
    public void retriesOnceWhenRefreshResponseIsLost() throws Exception {
        int[] calls = {0};
        String result = ApiClient.retryInterruptedRefresh(() -> {
            if (++calls[0] == 1) throw new java.net.SocketException("connection lost");
            return "replacement";
        });
        assertEquals("replacement", result);
        assertEquals(2, calls[0]);
    }

    @Test
    public void doesNotRetryAuthenticationRejection() throws Exception {
        int[] calls = {0};
        try {
            ApiClient.retryInterruptedRefresh(() -> {
                calls[0]++;
                throw new ApiClient.ApiException(401, "invalid_refresh_token", "rejected", null);
            });
            fail("Expected authentication error");
        } catch (ApiClient.ApiException expected) {
            assertEquals(1, calls[0]);
        }
    }

    @Test
    public void offlineFailureDoesNotLoop() throws Exception {
        int[] calls = {0};
        try {
            ApiClient.retryInterruptedRefresh(() -> {
                calls[0]++;
                throw new java.net.UnknownHostException("offline");
            });
            fail("Expected network error");
        } catch (java.net.UnknownHostException expected) {
            assertEquals(2, calls[0]);
        }
    }
}
