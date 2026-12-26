package vn.utc.learning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFilePermissions;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.web.server.ResponseStatusException;

class AuthServiceTest {
    private static final User USER = new User(UUID.randomUUID(), "a@example.com", "Học viên", Roles.STUDENT, true);
    @TempDir Path directory;

    @Test void normalisesAndValidatesEmail() {
        assertEquals("a.b@example.com", AuthService.email("  A.B@Example.com "));
        assertThrows(ResponseStatusException.class, () -> AuthService.email("khong-phai-email"));
    }

    @Test void hashesPasswordsAndEnforcesLimits() {
        String hash = AuthService.hash("mat-khau-dai");
        assertNotEquals(hash, AuthService.hash("mat-khau-dai"));
        assertTrue(AuthService.matches("mat-khau-dai", hash));
        assertFalse(AuthService.matches("sai", hash));
        assertFalse(AuthService.matches("mat-khau-dai", null));
        assertThrows(ResponseStatusException.class, () -> AuthService.hash("ngan"));
        assertThrows(ResponseStatusException.class, () -> AuthService.hash("ă".repeat(40)));
    }

    @Test void signsTokensThatThePublicKeyVerifies() throws Exception {
        var config = new SigningKeyConfig();
        Path file = directory.resolve("jwt.json");
        var key = config.signingKey(file);
        var jwt = config.localJwtDecoder(key, "online-learning")
            .decode(new JwtIssuer(key, "online-learning", Duration.ofMinutes(15)).issueAccessToken(USER));
        assertEquals(USER.id().toString(), jwt.getSubject());
        assertEquals(Roles.STUDENT, jwt.getClaimAsString("role"));
        assertEquals("rw-------", PosixFilePermissions.toString(Files.getPosixFilePermissions(file)));
        assertEquals(key.value().getKeyID(), config.signingKey(file).value().getKeyID(), "the key survives a restart");
    }

    @Test void rejectsForeignExpiredAndWrongIssuerTokens() throws Exception {
        var config = new SigningKeyConfig();
        var decoder = config.localJwtDecoder(config.signingKey(directory.resolve("a.json")), "online-learning");
        var foreign = new JwtIssuer(config.signingKey(directory.resolve("b.json")), "online-learning", Duration.ofMinutes(15));
        var expired = new JwtIssuer(config.signingKey(directory.resolve("a.json")), "online-learning", Duration.ofMinutes(-20));
        var issuer = new JwtIssuer(config.signingKey(directory.resolve("a.json")), "khac", Duration.ofMinutes(15));
        assertThrows(JwtException.class, () -> decoder.decode(foreign.issueAccessToken(USER)));
        assertThrows(RuntimeException.class, () -> decoder.decode(expired.issueAccessToken(USER)));
        assertThrows(JwtException.class, () -> decoder.decode(issuer.issueAccessToken(USER)));
    }

    @Test void publishesOnlyThePublicKey() throws Exception {
        var key = new SigningKeyConfig().signingKey(directory.resolve("jwt.json"));
        String jwks = new JwtIssuer(key, "online-learning", Duration.ofMinutes(15)).publicJwkSet().toString();
        assertTrue(jwks.contains("kid"));
        assertFalse(jwks.contains(key.value().getPrivateExponent().toString()));
    }
}
