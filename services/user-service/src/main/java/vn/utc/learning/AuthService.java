package vn.utc.learning;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.HexFormat;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** Registration, login and refresh-token rotation. */
@Service
class AuthService {
    record Register(String email, String password, String fullName) {}
    record TokenPair(String accessToken, String refreshToken, String tokenType, long expiresIn, User user) {}
    private record Credentials(User user, String hash) {}

    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");
    private static final SecureRandom RANDOM = new SecureRandom();
    private static final PasswordEncoder ENCODER = new BCryptPasswordEncoder();
    /** Compared when the email is unknown, so response time does not reveal which emails exist. */
    private static final String UNKNOWN_USER_HASH = ENCODER.encode(UUID.randomUUID().toString());

    private final JdbcTemplate db;
    private final JwtIssuer issuer;
    private final Duration refreshTtl;

    AuthService(JdbcTemplate db, JwtIssuer issuer, @Value("${app.security.refresh-token-ttl:7d}") Duration refreshTtl) {
        this.db = db; this.issuer = issuer; this.refreshTtl = refreshTtl;
    }

    static String email(String value) {
        String email = ApiSupport.text(value, 254, "Email").toLowerCase(Locale.ROOT);
        ApiSupport.require(EMAIL.matcher(email).matches(), "Email không hợp lệ");
        return email;
    }

    static String hash(String password) {
        ApiSupport.require(password != null && password.length() >= 8, "Mật khẩu cần ít nhất 8 ký tự");
        // BCrypt ignores everything after 72 bytes.
        ApiSupport.require(password.getBytes(StandardCharsets.UTF_8).length <= 72, "Mật khẩu tối đa 72 byte");
        return ENCODER.encode(password);
    }

    static boolean matches(String password, String hash) {
        return password != null && password.getBytes(StandardCharsets.UTF_8).length <= 72 && hash != null
            && ENCODER.matches(password, hash);
    }

    User register(Register in) {
        var user = new User(ApiSupport.id(), email(in.email()), ApiSupport.text(in.fullName(), 120, "Họ tên"), Roles.STUDENT, true);
        String hash = hash(in.password());
        try {
            db.update("INSERT INTO users(id,name,role,email,password_hash) VALUES (?,?,?,?,?)",
                user.id(), user.fullName(), user.role(), user.email(), hash);
        } catch (DuplicateKeyException e) {
            throw Errors.conflict("Email đã được đăng ký");
        }
        return user;
    }

    @Transactional TokenPair login(String email, String password) {
        String key = email == null ? "" : email.strip().toLowerCase(Locale.ROOT);
        var rows = db.query("SELECT * FROM users WHERE email=?",
            (r, n) -> new Credentials(User.map(r, n), r.getString("password_hash")), key);
        var found = rows.isEmpty() ? new Credentials(null, UNKNOWN_USER_HASH) : rows.getFirst();
        boolean valid = matches(password, found.hash());
        if (!valid || found.user() == null) throw Errors.unauthorized("Email hoặc mật khẩu không đúng");
        if (!found.user().enabled()) throw Errors.unauthorized("Tài khoản đã bị khóa");
        db.update("DELETE FROM refresh_tokens WHERE user_id=? AND expires_at < now()", found.user().id());
        return issue(found.user());
    }

    /** The conditional UPDATE lets exactly one of several concurrent requests use a token. */
    @Transactional TokenPair rotate(String refreshToken) {
        var owners = db.queryForList("""
            UPDATE refresh_tokens SET revoked_at=now()
            WHERE token_hash=? AND revoked_at IS NULL AND expires_at > now() RETURNING user_id""", UUID.class, digest(refreshToken));
        if (owners.isEmpty()) throw Errors.unauthorized("Phiên đăng nhập đã hết hạn");
        var users = db.query("SELECT * FROM users WHERE id=? AND enabled", User::map, owners.getFirst());
        if (users.isEmpty()) throw Errors.unauthorized("Tài khoản đã bị khóa");
        return issue(users.getFirst());
    }

    void logout(String refreshToken) {
        db.update("UPDATE refresh_tokens SET revoked_at=now() WHERE token_hash=? AND revoked_at IS NULL", digest(refreshToken));
    }

    private TokenPair issue(User user) {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        String refresh = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        db.update("INSERT INTO refresh_tokens(token_hash,user_id,expires_at) VALUES (?,?,?)",
            digest(refresh), user.id(), OffsetDateTime.now().plus(refreshTtl));
        return new TokenPair(issuer.issueAccessToken(user), refresh, "Bearer", issuer.ttlSeconds(), user);
    }

    static String digest(String token) {
        ApiSupport.require(token != null && !token.isBlank(), "Thiếu refresh token");
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
