package com.talentsync.common;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class JwtServiceTest {
    private static final String SECRET = "unit-test-secret-that-is-at-least-thirty-two-characters";
    @Test void issuesVerifiableIdentityAndRoleClaims() {
        var claims = new JwtService(SECRET, 60).verify(new JwtService(SECRET, 60).issue("person@example.test", "CANDIDATE"));
        assertEquals("person@example.test", claims.getSubject());
        assertEquals("CANDIDATE", claims.get("role", String.class));
    }
    @Test void rejectsTokensSignedWithAnotherSecret() {
        String token = new JwtService(SECRET, 60).issue("person@example.test", "CANDIDATE");
        assertThrows(Exception.class, () -> new JwtService("a-different-secret-long-enough-to-pass-validation", 60).verify(token));
    }
    @Test void refusesWeakSecrets() { assertThrows(IllegalArgumentException.class, () -> new JwtService("too-short", 60)); }
}
