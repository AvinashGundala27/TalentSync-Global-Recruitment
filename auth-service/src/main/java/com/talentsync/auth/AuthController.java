package com.talentsync.auth;

import com.talentsync.common.JwtService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private static final Pattern EMAIL_PATTERN = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");

    private final JdbcTemplate jdbc;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
    private final JwtService jwt;
    private final long ttlSeconds;
    private final String recruiterSignupCode;

    public AuthController(JdbcTemplate jdbc,
                          @Value("${app.jwt.secret}") String secret,
                          @Value("${app.jwt.ttl-seconds:3600}") long ttlSeconds,
                          @Value("${app.auth.recruiter-signup-code:}") String recruiterSignupCode) {
        this.jdbc = jdbc;
        this.ttlSeconds = ttlSeconds;
        this.recruiterSignupCode = recruiterSignupCode;
        this.jwt = new JwtService(secret, ttlSeconds);
    }

    @PostMapping("/register")
    public Map<String, String> register(@RequestBody Credentials credentials) {
        if (credentials == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Registration details are required");
        }
        String email = normalizeEmail(credentials.email());
        String role = credentials.role() == null ? "CANDIDATE"
                : credentials.role().trim().toUpperCase(Locale.ROOT);
        String password = credentials.password();

        if (!EMAIL_PATTERN.matcher(email).matches() || email.length() > 320) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Enter a valid email address");
        }
        if (!"CANDIDATE".equals(role) && !"RECRUITER".equals(role)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Role must be CANDIDATE or RECRUITER");
        }
        if ("RECRUITER".equals(role) && !validRecruiterCode(credentials.recruiterCode())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "A valid recruiter invite code is required");
        }
        if (password == null || password.length() < 8 || password.length() > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Password must be between 8 and 72 characters");
        }

        try {
            jdbc.update("INSERT INTO accounts (email, password_hash, role, created_at) VALUES (?, ?, ?, ?)",
                    email, encoder.encode(password), role, Instant.now().toString());
        } catch (DuplicateKeyException exception) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }
        return token(email, role);
    }

    @PostMapping("/login")
    public Map<String, String> login(@RequestBody Credentials credentials) {
        if (credentials == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }
        String email = normalizeEmail(credentials.email());
        String password = credentials.password();
        if (password == null || email.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }

        List<Account> matches = jdbc.query(
                "SELECT email, password_hash, role FROM accounts WHERE email = ?",
                (result, row) -> new Account(result.getString("email"),
                        result.getString("password_hash"), result.getString("role")),
                email);
        if (matches.isEmpty() || !encoder.matches(password, matches.get(0).passwordHash())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid email or password");
        }
        Account account = matches.get(0);
        return token(account.email(), account.role());
    }

    private String normalizeEmail(String email) {
        return email == null ? "" : email.trim().toLowerCase(Locale.ROOT);
    }

    private boolean validRecruiterCode(String suppliedCode) {
        if (recruiterSignupCode == null || recruiterSignupCode.isBlank() || suppliedCode == null) {
            return false;
        }
        return MessageDigest.isEqual(
                recruiterSignupCode.getBytes(StandardCharsets.UTF_8),
                suppliedCode.getBytes(StandardCharsets.UTF_8));
    }

    private Map<String, String> token(String email, String role) {
        return Map.of(
                "accessToken", jwt.issue(email, role),
                "tokenType", "Bearer",
                "role", role,
                "expiresIn", Long.toString(ttlSeconds));
    }

    public record Credentials(String email, String password, String role, String recruiterCode) { }
    private record Account(String email, String passwordHash, String role) { }
}
