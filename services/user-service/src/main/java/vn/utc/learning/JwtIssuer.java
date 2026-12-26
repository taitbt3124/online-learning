package vn.utc.learning;

import com.nimbusds.jose.JOSEException;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.RSAKey;
import com.nimbusds.jose.jwk.gen.RSAKeyGenerator;
import com.nimbusds.jose.jwk.source.ImmutableJWKSet;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.PosixFilePermissions;
import java.text.ParseException;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** Signs access tokens (RS256). Only this service has the private key. */
@Component
class JwtIssuer {
    private final RSAKey key;
    private final NimbusJwtEncoder encoder;
    private final String issuer;
    private final Duration ttl;

    JwtIssuer(SigningKey key, @Value("${app.security.issuer}") String issuer,
        @Value("${app.security.access-token-ttl:15m}") Duration ttl) {
        this.key = key.value();
        this.encoder = new NimbusJwtEncoder(new ImmutableJWKSet<>(new JWKSet(this.key)));
        this.issuer = issuer;
        this.ttl = ttl;
    }

    String issueAccessToken(User user) {
        Instant now = Instant.now();
        var claims = JwtClaimsSet.builder().issuer(issuer).subject(user.id().toString())
            .issuedAt(now).expiresAt(now.plus(ttl))
            .claim("role", user.role()).claim("name", user.fullName()).build();
        var header = JwsHeader.with(SignatureAlgorithm.RS256).keyId(key.getKeyID()).build();
        return encoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
    }

    long ttlSeconds() { return ttl.toSeconds(); }

    Map<String, Object> publicJwkSet() { return new JWKSet(key.toPublicJWK()).toJSONObject(); }
}

@RestController
class JwksController {
    private final JwtIssuer issuer;
    JwksController(JwtIssuer issuer) { this.issuer = issuer; }
    @GetMapping("/.well-known/jwks.json") Map<String, Object> keys() { return issuer.publicJwkSet(); }
}

record SigningKey(RSAKey value) {}

@Configuration
class SigningKeyConfig {
    private static final Logger LOG = LoggerFactory.getLogger(SigningKeyConfig.class);

    /** Loads the RSA key from the file, or creates it on first start. The file lives in a Docker volume. */
    @Bean SigningKey signingKey(@Value("${app.security.key-file}") Path file) throws IOException, JOSEException, ParseException {
        if (Files.exists(file)) return new SigningKey(RSAKey.parse(Files.readString(file)));
        RSAKey key = new RSAKeyGenerator(2048).keyIDFromThumbprint(true).generate();
        Files.createDirectories(file.toAbsolutePath().getParent());
        // Write to a private temporary file first so a crash cannot leave half a key.
        Path temp = Files.createTempFile(file.toAbsolutePath().getParent(), "jwt", ".tmp",
            PosixFilePermissions.asFileAttribute(PosixFilePermissions.fromString("rw-------")));
        Files.writeString(temp, key.toJSONString());
        Files.move(temp, file, StandardCopyOption.ATOMIC_MOVE);
        LOG.info("Created signing key kid={}", key.getKeyID());
        return new SigningKey(key);
    }

    @Bean JwtDecoder localJwtDecoder(SigningKey key, @Value("${app.security.issuer}") String issuer) throws JOSEException {
        var decoder = NimbusJwtDecoder.withPublicKey(key.value().toRSAPublicKey()).build();
        decoder.setJwtValidator(JwtValidators.createDefaultWithIssuer(issuer));
        return decoder;
    }
}
